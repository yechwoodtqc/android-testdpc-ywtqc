package com.afwsamples.testdpc.policy;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Environment;
import android.os.UserManager;
import android.graphics.Color;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import com.afwsamples.testdpc.common.AppSecurity;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;

/** R2 update client. It offers installation only after the APK hash and signing certificate verify. */
public class UpdatesActivity extends Activity {
  private LinearLayout root;
  private TextView status;
  private String baseUrl;
  private boolean restoreInstallApps;
  private boolean restoreUnknownSources;

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    baseUrl = AppSecurity.getUpdateManifestUrl(this);
    root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    int pad = dp(18); root.setPadding(pad,pad,pad,pad);
    TextView title = new TextView(this);
    title.setText("Waze Device Updates"); title.setTextSize(23); title.setTextColor(Color.BLACK);
    root.addView(title);
    status = new TextView(this);
    status.setText("Check the R2 update feed for newer installed apps.");
    status.setPadding(0,dp(12),0,dp(12)); root.addView(status);
    Button check = new Button(this); check.setText("Check for updates"); check.setAllCaps(false);
    root.addView(check,new LinearLayout.LayoutParams(-1,dp(50)));
    check.setOnClickListener(v -> checkFeed());
    setContentView(root);
    checkFeed();
  }

  private void checkFeed() {
    if (baseUrl == null || !baseUrl.startsWith("https://")) {
      status.setText("Set a valid HTTPS manifest URL in Quick access settings.");
      return;
    }
    status.setText("Checking update feed…");
    new AsyncTask<Void,Void,JSONObject>() {
      String error;
      @Override protected JSONObject doInBackground(Void... ignored) {
        try {
          HttpURLConnection c=null;
          InputStream in=null;
          try {
            c=(HttpURLConnection)new URL(baseUrl).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(true);
            int response=c.getResponseCode();
            if(response!=200) throw new IllegalStateException("HTTP "+response);
            if(!"https".equalsIgnoreCase(c.getURL().getProtocol()))
              throw new SecurityException("Manifest redirects must remain HTTPS");
            if(c.getContentLength()>1024*1024)
              throw new IllegalStateException("Manifest exceeds the 1 MB limit");
            in=c.getInputStream();
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buf=new byte[4096]; int n;
            while((n=in.read(buf))!=-1) {
              if(out.size()+n>1024*1024) throw new IllegalStateException("Manifest exceeds the 1 MB limit");
              out.write(buf,0,n);
            }
            return new JSONObject(new String(out.toByteArray(),"UTF-8"));
          } finally {
            try { if(in!=null) in.close(); } catch(Exception closeError) {}
            if(c!=null) c.disconnect();
          }
        } catch(Exception e) { error=e.getClass().getSimpleName()+": "+e.getMessage(); return null; }
      }
      @Override protected void onPostExecute(JSONObject manifest) {
        root.removeViews(2,root.getChildCount()-2);
        if(manifest==null || !manifest.optBoolean("success",true)) {
          status.setText("Could not read the update manifest: "+(error==null?"invalid manifest":error));
          return;
        }
        if(manifest.optInt("schemaVersion",1)!=1) {
          status.setText("Unsupported update manifest schema version.");
          return;
        }
        JSONArray apps=manifest.optJSONArray("apps");
        if(apps==null || apps.length()>1000) {
          status.setText("The update manifest has an invalid apps list.");
          return;
        }
        status.setText(apps.length()+" app update record(s) found.");
        for(int i=0;i<apps.length();i++) addManifestEntry(apps.optJSONObject(i));
      }
    }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
  }

  private void addManifestEntry(JSONObject item) {
    if(item==null)return;
    String pkg=item.optString("packageName","");
    String name=item.optString("name",pkg);
    long remoteVersion=item.optLong("versionCode",-1L);
    if(pkg.length()==0 || remoteVersion<0)return;
    long installed=0;
    try { installed=getPackageManager().getPackageInfo(pkg,0).versionCode; }
    catch(PackageManager.NameNotFoundException missing) {
      TextView notInstalled=new TextView(this);
      notInstalled.setText(name+"\nNot installed — this feed only updates apps already on this device.");
      notInstalled.setPadding(0,dp(12),0,dp(8)); root.addView(notInstalled);
      return;
    }
    TextView label=new TextView(this);
    label.setText(name+"\nInstalled: "+installed+"   Available: "+remoteVersion);
    label.setTextSize(16); label.setPadding(0,dp(14),0,dp(4)); root.addView(label);
    if(remoteVersion<=installed) {
      TextView current=new TextView(this); current.setText("Up to date"); root.addView(current);
      return;
    }
    Button download=new Button(this); download.setText("Download update"); download.setAllCaps(false);
    root.addView(download,new LinearLayout.LayoutParams(-1,dp(48)));
    download.setOnClickListener(v -> downloadAndVerify(item));
  }

  private void downloadAndVerify(JSONObject item) {
    status.setText("Downloading "+item.optString("name","update")+"…");
    new AsyncTask<Void,Void,File>() {
      String error;
      @Override protected File doInBackground(Void... ignored) {
        HttpURLConnection c=null;
        InputStream in=null;
        FileOutputStream out=null;
        File file=null;
        try {
          String key=item.optString("apk","");
          String expectedHash=item.optString("sha256","");
          String packageName=item.optString("packageName","");
          if(key.length()==0 || key.startsWith("/") || key.contains("..")
              || !key.matches("[A-Za-z0-9._/-]+"))
            throw new IllegalArgumentException("Invalid APK object key");
          if(!expectedHash.matches("[A-Fa-f0-9]{64}"))
            throw new IllegalArgumentException("Manifest SHA-256 must be 64 hexadecimal characters");
          if(!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
            throw new IllegalArgumentException("Invalid package name in manifest");
          String url=baseUrl.substring(0,baseUrl.lastIndexOf('/')+1)+key;
          c=(HttpURLConnection)new URL(url).openConnection();
          c.setConnectTimeout(20000); c.setReadTimeout(60000); c.setInstanceFollowRedirects(true);
          int response=c.getResponseCode();
          if(response!=200) throw new IllegalStateException("HTTP "+response);
          if(!"https".equalsIgnoreCase(c.getURL().getProtocol()))
            throw new SecurityException("APK redirects must remain HTTPS");
          final long maxApkBytes=200L*1024L*1024L;
          if(c.getContentLength()>maxApkBytes)
            throw new IllegalStateException("APK exceeds the 200 MB download limit");
          File dir=new File(getFilesDir(),"verified-updates");
          if(!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cannot create update cache");
          file=new File(dir,packageName.replaceAll("[^A-Za-z0-9._-]","_")+".apk");
          in=c.getInputStream(); out=new FileOutputStream(file);
          MessageDigest digest=MessageDigest.getInstance("SHA-256");
          byte[] buf=new byte[8192]; int n; long total=0;
          while((n=in.read(buf))!=-1) {
            total+=n;
            if(total>maxApkBytes) throw new IllegalStateException("APK exceeds the 200 MB download limit");
            out.write(buf,0,n); digest.update(buf,0,n);
          }
          out.flush(); out.close(); out=null; in.close(); in=null; c.disconnect(); c=null;
          if(!hex(digest.digest()).equalsIgnoreCase(expectedHash))
            throw new SecurityException("APK SHA-256 does not match the manifest");
          PackageInfo installedInfo;
          try {
            installedInfo=getPackageManager().getPackageInfo(packageName,PackageManager.GET_SIGNATURES);
          } catch(PackageManager.NameNotFoundException missing) {
            throw new SecurityException("Updates are only allowed for apps already installed");
          }
          PackageInfo archive=getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNATURES);
          if(archive==null || !packageName.equals(archive.packageName))
            throw new SecurityException("APK package name does not match the manifest");
          if(archive.versionCode<=installedInfo.versionCode
              || archive.versionCode!=item.optLong("versionCode"))
            throw new SecurityException("APK version must exactly match the manifest and be newer than the installed version");
          if(!sameSigningCertificates(archive.signatures,installedInfo.signatures))
            throw new SecurityException("APK signing certificate does not match the currently installed app");
          return file;
        } catch(Exception e) {
          if(file!=null) file.delete();
          error=e.getClass().getSimpleName()+": "+e.getMessage();
          return null;
        } finally {
          try { if(out!=null) out.close(); } catch(Exception closeError) {}
          try { if(in!=null) in.close(); } catch(Exception closeError) {}
          if(c!=null) c.disconnect();
        }
      }
      @Override protected void onPostExecute(File file) {
        if(file==null){status.setText("Download rejected: "+error);return;}
        status.setText("Download complete. SHA-256, package name, version, and signing certificate verified.");
        Button install=new Button(UpdatesActivity.this);
        install.setText("Install "+item.optString("name","update")); install.setAllCaps(false);
        root.addView(install,new LinearLayout.LayoutParams(-1,dp(50)));
        install.setOnClickListener(v -> installVerifiedApk(file));
      }
    }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
  }

  private void installVerifiedApk(File file) {
    DevicePolicyManager dpm=(DevicePolicyManager)getSystemService(DEVICE_POLICY_SERVICE);
    ComponentName admin=new ComponentName(this,com.afwsamples.testdpc.DeviceAdminReceiver.class);
    if(dpm!=null && dpm.isDeviceOwnerApp(getPackageName())) {
      Bundle restrictions=dpm.getUserRestrictions(admin);
      restoreInstallApps=restrictions!=null && restrictions.getBoolean(UserManager.DISALLOW_INSTALL_APPS,false);
      restoreUnknownSources=restrictions!=null && restrictions.getBoolean(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,false);
      try {
        InstallRestrictionRestoreReceiver.schedule(this,restoreInstallApps,restoreUnknownSources);
        if(restoreInstallApps)dpm.clearUserRestriction(admin,UserManager.DISALLOW_INSTALL_APPS);
        if(restoreUnknownSources)dpm.clearUserRestriction(admin,UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
      } catch(Exception e) {
        restoreInstallRestrictions();
        status.setText("Could not temporarily allow installation: "+e.getMessage()); return;
      }
    }
    try {
      Uri uri=FileProvider.getUriForFile(this,"com.afwsamples.testdpc.fileprovider",file);
      Intent intent=new Intent(Intent.ACTION_INSTALL_PACKAGE);
      intent.setData(uri);
      intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      startActivityForResult(intent,901);
      status.setText("Android's package installer opened. The install restrictions will be restored when it returns.");
    } catch(Exception e) {
      restoreInstallRestrictions();
      status.setText("Could not open Android installer: "+e.getMessage());
    }
  }

  @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
    super.onActivityResult(requestCode,resultCode,data);
    if(requestCode==901) {
      if(restoreInstallRestrictions())
        status.setText("Installer finished. Previous app-install restrictions have been restored.");
    }
  }

  private boolean restoreInstallRestrictions() {
    try {
      InstallRestrictionRestoreReceiver.restoreNow(this);
      restoreInstallApps=false;restoreUnknownSources=false;
      return true;
    } catch(RuntimeException e) {
      status.setText("Install restrictions still need restoration: "+e.getMessage());
      return false;
    }
  }

  private static boolean sameSigningCertificates(Signature[] candidate, Signature[] installed)
      throws Exception {
    if(candidate==null || installed==null || candidate.length==0
        || candidate.length!=installed.length) return false;
    java.util.ArrayList<String> a=new java.util.ArrayList<>();
    java.util.ArrayList<String> b=new java.util.ArrayList<>();
    for(Signature signature:candidate)
      a.add(hex(MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())));
    for(Signature signature:installed)
      b.add(hex(MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())));
    java.util.Collections.sort(a); java.util.Collections.sort(b);
    return a.equals(b);
  }

  private static String hex(byte[] bytes) {
    StringBuilder s=new StringBuilder();
    for(byte b:bytes)s.append(String.format(Locale.US,"%02x",b&255));
    return s.toString();
  }
  private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
}

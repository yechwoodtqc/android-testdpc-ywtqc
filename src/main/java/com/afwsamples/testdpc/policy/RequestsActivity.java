package com.afwsamples.testdpc.policy;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.os.Build;
import android.os.AsyncTask;
import android.app.AlertDialog;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.EditText;
import android.text.InputType;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import com.afwsamples.testdpc.common.AppSecurity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds an explicit request summary; never changes device policy without verified admin approval. */
public class RequestsActivity extends Activity {
  private final ArrayList<ApplicationInfo> apps = new ArrayList<>();
  private final ArrayList<String> selectedApps = new ArrayList<>();
  private final LinkedHashMap<String, String> appActions = new LinkedHashMap<>();
  private final LinkedHashMap<String, Boolean> selectedRestrictions = new LinkedHashMap<>();
  private Spinner duration, vpnAction;
  private CheckBox requestVpn;
  private TextView appSummary, restrictionSummary;
  private float density;
  private JSONObject pendingPayload;
  private String pendingRequestId, pendingPayloadHash;
  private boolean requestInProgress;

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    density = getResources().getDisplayMetrics().density;
    if (!AppSecurity.areRequestsEnabled(this)) { finish(); return; }
    ScrollView scroll = new ScrollView(this);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(18),dp(16),dp(18),dp(24)); scroll.addView(root);
    TextView title = new TextView(this); title.setText("Request a change");
    title.setTextSize(24); title.setTextColor(Color.BLACK);
    root.addView(title,new LinearLayout.LayoutParams(-1,dp(52)));

    section(root,"Apps");
    Button choose = new Button(this); choose.setText("Choose installed apps"); choose.setAllCaps(false);
    root.addView(choose,buttonParams());
    appSummary = new TextView(this); appSummary.setText("No apps selected"); root.addView(appSummary);
    choose.setOnClickListener(v -> chooseApps());

    section(root,"Restrictions");
    TextView help = new TextView(this);
    help.setText("Select each restriction, then choose whether the administrator should turn that restriction on or off.");
    root.addView(help);
    restrictionSummary = new TextView(this);
    restrictionSummary.setText("No restrictions selected");
    restrictionSummary.setPadding(0,dp(6),0,dp(6)); root.addView(restrictionSummary);
    for (UserRestriction restriction : UserRestriction.ALL_USER_RESTRICTIONS) {
      if (!isRestrictionSupportedOnDevice(restriction.key)) continue;
      String label;
      try { label=getString(restriction.titleResId); } catch(Exception e) { label=restriction.key; }
      if(label==null || label.length()==0) label=restriction.key;
      final String dialogTitle = label;
      CheckBox cb=new CheckBox(this); cb.setText(label); cb.setTag(restriction.key);
      cb.setOnCheckedChangeListener((b,checked)->{
        String key=(String)b.getTag();
        if (!checked) {
          selectedRestrictions.remove(key);
          updateRestrictionSummary();
          return;
        }
        final String[] choices={"Turn restriction ON (block)","Turn restriction OFF (allow)"};
        final int[] choice={0};
        new AlertDialog.Builder(this).setTitle(dialogTitle)
          .setSingleChoiceItems(choices,0,(dialog,which)->choice[0]=which)
          .setPositiveButton("Save choice",(dialog,which)->{
            selectedRestrictions.put(key,choice[0]==0);
            updateRestrictionSummary();
          }).setNegativeButton("Cancel",(dialog,which)->cb.setChecked(false)).show();
      });
      root.addView(cb);
    }

    section(root,"VPN");
    requestVpn=new CheckBox(this); requestVpn.setText(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
        ? "Request a VPN change" : "VPN changes require Android 7.0 or later");
    requestVpn.setEnabled(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N); root.addView(requestVpn);
    vpnAction=spinner(root,new String[]{"Enable Always-on VPN","Disable Always-on VPN"});

    section(root,"How long should the changes last?");
    duration=spinner(root,new String[]{"Until manually changed","1 hour","6 hours","12 hours","1 day","3 days","7 days","30 days"});

    TextView admin=new TextView(this);
    String email=AppSecurity.getAdminEmail(this);
    admin.setText(email.length()==0?"Administrator email is not set.":"Administrator: "+email);
    admin.setPadding(0,dp(12),0,dp(12)); root.addView(admin);

    Button send=new Button(this); send.setText("Send request"); send.setAllCaps(false);
    root.addView(send,buttonParams()); send.setOnClickListener(v->submitRequest());
    setContentView(scroll);
  }

  private void handleRestrictionToggle(android.widget.CompoundButton button, boolean checked) {
    String key=(String)button.getTag();
    if (!checked) { selectedRestrictions.remove(key); updateRestrictionSummary(); }
  }

  private void updateRestrictionSummary() {
    if (selectedRestrictions.isEmpty()) { restrictionSummary.setText("No restrictions selected"); return; }
    StringBuilder value=new StringBuilder();
    for (Map.Entry<String,Boolean> entry:selectedRestrictions.entrySet()) {
      if(value.length()>0)value.append("\n");
      value.append(entry.getKey()).append(": ").append(entry.getValue()?"ON (block)":"OFF (allow)");
    }
    restrictionSummary.setText(value.toString());
  }

  private void chooseApps() {
    PackageManager pm=getPackageManager(); apps.clear();
    try { for(ApplicationInfo a:pm.getInstalledApplications(0))
      if(a.packageName!=null && !a.packageName.equals(getPackageName())) apps.add(a);
    } catch(Exception ignored) {}
    Collections.sort(apps,(a,b)->String.valueOf(pm.getApplicationLabel(a))
        .compareToIgnoreCase(String.valueOf(pm.getApplicationLabel(b))));
    String[] labels=new String[apps.size()]; boolean[] checked=new boolean[apps.size()];
    for(int i=0;i<apps.size();i++) {
      labels[i]=String.valueOf(pm.getApplicationLabel(apps.get(i)));
      checked[i]=selectedApps.contains(apps.get(i).packageName);
    }
    new AlertDialog.Builder(this).setTitle("Select apps")
      .setMultiChoiceItems(labels,checked,(d,which,on)->{
        String pkg=apps.get(which).packageName;
        if(on){if(!selectedApps.contains(pkg))selectedApps.add(pkg);}
        else { selectedApps.remove(pkg); appActions.remove(pkg); }
      }).setPositiveButton("Choose action for each app",(d,w)->configureAppAction(0))
      .setNegativeButton("Cancel",null).show();
  }

  private void configureAppAction(int index) {
    if (index>=selectedApps.size()) { updateAppSummary(); return; }
    String pkg=selectedApps.get(index);
    ApplicationInfo info=null;
    for(ApplicationInfo a:apps) if(pkg.equals(a.packageName)){info=a;break;}
    String label=info==null?pkg:String.valueOf(getPackageManager().getApplicationLabel(info));
    String[] actions=Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
        ? new String[]{"Unhide","Hide","Unsuspend","Suspend"}
        : new String[]{"Unhide","Hide"};
    String existing=appActions.get(pkg);
    int selected=0;
    if(existing!=null) for(int i=0;i<actions.length;i++) if(actions[i].equals(existing)) selected=i;
    final int[] choice={selected};
    new AlertDialog.Builder(this).setTitle("Action for "+label)
      .setSingleChoiceItems(actions,selected,(dialog,which)->choice[0]=which)
      .setPositiveButton("Next",(dialog,which)->{
        appActions.put(pkg,actions[choice[0]]);
        configureAppAction(index+1);
      }).setNegativeButton("Skip",(dialog,which)->{
        appActions.remove(pkg);
        configureAppAction(index+1);
      }).show();
  }

  private void updateAppSummary() {
    if(appActions.isEmpty()) { appSummary.setText(selectedApps.size()+" app(s) selected; no actions assigned"); return; }
    StringBuilder value=new StringBuilder();
    for(String pkg:selectedApps) if(appActions.containsKey(pkg)) {
      if(value.length()>0)value.append("\n");
      value.append(pkg).append(": ").append(appActions.get(pkg));
    }
    appSummary.setText(value.toString());
  }


  private boolean ensureNoActiveTimedRestore() {
    String saved = AppSecurity.getTimedRestore(this);
    if (saved == null) return true;
    try {
      JSONObject snapshot = new JSONObject(saved);
      long expiresAt = snapshot.optLong("expiresAt", 0L);
      if (expiresAt <= 0L) throw new IllegalStateException("The saved restoration record is invalid");
      if (expiresAt > System.currentTimeMillis()) {
        new AlertDialog.Builder(this).setTitle("A timed request is already active")
            .setMessage("Wait for its scheduled restoration before submitting or applying another request.")
            .setPositiveButton("OK", null).show();
        return false;
      }
      if (!TimedPolicyRestoreReceiver.restoreNow(this)) {
        new AlertDialog.Builder(this).setTitle("Previous restoration is still pending")
            .setMessage("The previous timed policy could not be restored yet. No new request was applied.")
            .setPositiveButton("OK", null).show();
        return false;
      }
      return true;
    } catch (Exception e) {
      new AlertDialog.Builder(this).setTitle("Could not restore previous policy")
          .setMessage(e.getMessage() + ". No new request was applied.")
          .setPositiveButton("OK", null).show();
      return false;
    }
  }

  private void submitRequest() {
    if (requestInProgress) return;
    if (requestVpn.isChecked() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
        && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
        && !"Until manually changed".equals(String.valueOf(duration.getSelectedItem()))) {
      new AlertDialog.Builder(this).setTitle("Timed VPN restoration unavailable")
          .setMessage("Android 7–9 cannot report the previous Always-on VPN lockdown state. Choose Until manually changed for VPN requests on these Android versions.")
          .setPositiveButton("OK", null).show();
      return;
    }
    String endpoint = AppSecurity.getRequestsServiceUrl(this);
    String apiKey = AppSecurity.getRequestsApiKey(this);
    if (endpoint.length() == 0 || apiKey.length() < 32) {
      new AlertDialog.Builder(this).setTitle("Requests not configured")
          .setMessage("Open Quick access settings and enter the deployed Apps Script Web app URL and private API key. No request was sent.")
          .setPositiveButton("OK", null).show();
      return;
    }
    if (!endpoint.startsWith("https://script.google.com/") || !endpoint.endsWith("/exec")) {
      new AlertDialog.Builder(this).setMessage("The approval URL must be the HTTPS Google Apps Script Web app URL ending in /exec.").setPositiveButton("OK", null).show();
      return;
    }
    if (!ensureNoActiveTimedRestore()) return;
    try {
      if (appActions.size() != selectedApps.size()) {
        new AlertDialog.Builder(this).setTitle("Choose an action for every app")
            .setMessage("One or more selected apps still need an action. Reopen Choose installed apps and finish each selection.")
            .setPositiveButton("OK", null).show();
        return;
      }
      pendingPayload = buildPayload();
      if (pendingPayload.getJSONArray("apps").length() == 0
          && pendingPayload.getJSONArray("restrictions").length() == 0
          && !pendingPayload.has("vpn")) {
        new AlertDialog.Builder(this).setMessage("Choose at least one app action, restriction, or VPN change.").setPositiveButton("OK", null).show();
        return;
      }
      JSONObject body = new JSONObject();
      body.put("action", "submit");
      body.put("apiKey", apiKey);
      body.put("adminEmail", AppSecurity.getAdminEmail(this));
      body.put("payload", pendingPayload);
      requestInProgress = true;
      postJson(endpoint, body, new NetworkCallback() {
        @Override public void onResult(JSONObject result, String error) {
          requestInProgress = false;
          if (error != null || result == null || !result.optBoolean("ok")) {
            String reason = error != null ? error : result == null ? "No response" : result.optString("error", "unknown_error");
            new AlertDialog.Builder(RequestsActivity.this).setTitle("Request could not be sent")
                .setMessage(reason).setPositiveButton("OK", null).show();
            return;
          }
          pendingRequestId = result.optString("requestId", "");
          pendingPayloadHash = result.optString("payloadHash", "");
          if (pendingRequestId.length() == 0 || pendingPayloadHash.length() == 0) {
            new AlertDialog.Builder(RequestsActivity.this).setMessage("The approval service returned an incomplete response.").setPositiveButton("OK", null).show();
            return;
          }
          promptForCode();
        }
      });
    } catch (Exception e) {
      requestInProgress = false;
      new AlertDialog.Builder(this).setMessage("Could not prepare request: " + e.getMessage()).setPositiveButton("OK", null).show();
    }
  }

  private JSONObject buildPayload() throws Exception {
    JSONObject payload = new JSONObject();
    JSONArray appsJson = new JSONArray();
    PackageManager pm = getPackageManager();
    for (String pkg : selectedApps) {
      String action = appActions.get(pkg);
      if (action == null) continue;
      JSONObject app = new JSONObject();
      app.put("packageName", pkg);
      try { app.put("label", String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)))); }
      catch (Exception e) { app.put("label", pkg); }
      app.put("action", action);
      appsJson.put(app);
    }
    JSONArray restrictions = new JSONArray();
    for (Map.Entry<String,Boolean> entry : selectedRestrictions.entrySet()) {
      JSONObject item = new JSONObject();
      item.put("key", entry.getKey());
      item.put("enabled", entry.getValue());
      restrictions.put(item);
    }
    payload.put("apps", appsJson);
    payload.put("restrictions", restrictions);
    if (requestVpn.isChecked()) {
      JSONObject vpn = new JSONObject();
      String action = String.valueOf(vpnAction.getSelectedItem());
      vpn.put("action", action);
      if ("Enable Always-on VPN".equals(action)) {
        String selectedPackage = AppSecurity.getEnforcedVpnPackage(this);
        if (selectedPackage == null || selectedPackage.length() == 0) {
          DevicePolicyManager currentDpm = (DevicePolicyManager)getSystemService(DEVICE_POLICY_SERVICE);
          if (currentDpm != null && currentDpm.isDeviceOwnerApp(getPackageName())) {
            selectedPackage = currentDpm.getAlwaysOnVpnPackage(new ComponentName(this,
                com.afwsamples.testdpc.DeviceAdminReceiver.class));
            if (selectedPackage != null && selectedPackage.length() > 0)
              AppSecurity.setEnforcedVpnPackage(this, selectedPackage);
          }
        }
        if (selectedPackage == null || selectedPackage.length() == 0)
          throw new IllegalStateException("Select a VPN app in the full policy editor before requesting Enable Always-on VPN.");
        vpn.put("packageName", selectedPackage);
      }
      payload.put("vpn", vpn);
    }
    payload.put("duration", String.valueOf(duration.getSelectedItem()));
    return payload;
  }

  private interface NetworkCallback { void onResult(JSONObject result, String error); }

  private void postJson(String endpoint, JSONObject body, NetworkCallback callback) {
    new AsyncTask<Void,Void,JSONObject>() {
      String error;
      @Override protected JSONObject doInBackground(Void... ignored) {
        HttpURLConnection connection = null;
        try {
          connection = (HttpURLConnection) new URL(endpoint).openConnection();
          connection.setRequestMethod("POST");
          connection.setConnectTimeout(20000);
          connection.setReadTimeout(20000);
          connection.setDoOutput(true);
          connection.setInstanceFollowRedirects(true);
          connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
          byte[] bytes = body.toString().getBytes(Charset.forName("UTF-8"));
          OutputStream out = connection.getOutputStream();
          out.write(bytes); out.flush(); out.close();
          int status = connection.getResponseCode();
          InputStream input = status >= 200 && status < 400
              ? connection.getInputStream() : connection.getErrorStream();
          if (input == null) throw new IllegalStateException("HTTP " + status);
          BufferedReader reader = new BufferedReader(new InputStreamReader(input, "UTF-8"));
          StringBuilder response = new StringBuilder();
          String line;
          while ((line = reader.readLine()) != null) {
            response.append(line);
            if (response.length() > 32768)
              throw new IllegalStateException("Approval service response is too large");
          }
          reader.close();
          return new JSONObject(response.toString());
        } catch (Exception e) {
          error = e.getClass().getSimpleName() + ": " + e.getMessage();
          return null;
        } finally { if (connection != null) connection.disconnect(); }
      }
      @Override protected void onPostExecute(JSONObject result) { callback.onResult(result, error); }
    }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
  }

  private void promptForCode() {
    EditText code = new EditText(this);
    code.setSingleLine(true);
    code.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    code.setHint("8-digit administrator code");
    new AlertDialog.Builder(this).setTitle("Administrator approval")
        .setMessage("The request was emailed to the administrator. After they approve it, enter the 8-digit code they provide. It expires in 15 minutes.")
        .setView(code).setPositiveButton("Verify", (dialog,which) -> verifyCode(code.getText().toString()))
        .setNegativeButton("Later", null).show();
  }

  private void verifyCode(String code) {
    if (code == null || !code.replaceAll("\\s","").matches("\\d{8}")) {
      new AlertDialog.Builder(this).setMessage("Enter the 8-digit code.").setPositiveButton("OK", null).show();
      return;
    }
    JSONObject body = new JSONObject();
    try {
      body.put("action", "verify");
      body.put("apiKey", AppSecurity.getRequestsApiKey(this));
      body.put("requestId", pendingRequestId);
      body.put("payloadHash", pendingPayloadHash);
      body.put("code", code);
    } catch (Exception e) { return; }
    requestInProgress = true;
    postJson(AppSecurity.getRequestsServiceUrl(this), body, new NetworkCallback() {
      @Override public void onResult(JSONObject result, String error) {
        requestInProgress = false;
        if (error != null || result == null || !result.optBoolean("ok")) {
          String reason = error != null ? error : result == null ? "No response" : result.optString("error", "verification_failed");
          new AlertDialog.Builder(RequestsActivity.this).setTitle("Code not accepted")
              .setMessage(reason).setPositiveButton("Retry", (d,w)->promptForCode())
              .setNegativeButton("Cancel", null).show();
          return;
        }
        JSONObject approved = result.optJSONObject("approvedPayload");
        if (approved == null || !jsonEquals(approved, pendingPayload)
            || !pendingPayloadHash.equals(result.optString("payloadHash"))) {
          new AlertDialog.Builder(RequestsActivity.this).setTitle("Request mismatch")
              .setMessage("The server response did not match the exact request. No policy changes were made.")
              .setPositiveButton("OK", null).show();
          return;
        }
        applyApprovedPayload(approved);
      }
    });
  }


  // JSONObject.similar() is not available on every Android API level supported here.
  // Compare JSON recursively so object key order is irrelevant and array order is preserved.
  private static boolean jsonEquals(Object left, Object right) {
    if (left == right) return true;
    if (left == null || right == null) return false;
    if (left == JSONObject.NULL || right == JSONObject.NULL)
      return left == JSONObject.NULL && right == JSONObject.NULL;
    if (left instanceof JSONObject && right instanceof JSONObject) {
      JSONObject a = (JSONObject) left, b = (JSONObject) right;
      if (a.length() != b.length()) return false;
      java.util.Iterator<String> keys = a.keys();
      while (keys.hasNext()) {
        String key = keys.next();
        if (!b.has(key) || !jsonEquals(a.opt(key), b.opt(key))) return false;
      }
      return true;
    }
    if (left instanceof JSONArray && right instanceof JSONArray) {
      JSONArray a = (JSONArray) left, b = (JSONArray) right;
      if (a.length() != b.length()) return false;
      for (int i = 0; i < a.length(); i++)
        if (!jsonEquals(a.opt(i), b.opt(i))) return false;
      return true;
    }
    if (left instanceof Number && right instanceof Number)
      return Double.compare(((Number) left).doubleValue(), ((Number) right).doubleValue()) == 0;
    return left.equals(right);
  }

  private void applyApprovedPayload(JSONObject payload) {
    DevicePolicyManager dpm = (DevicePolicyManager)getSystemService(DEVICE_POLICY_SERVICE);
    if (dpm == null || !dpm.isDeviceOwnerApp(getPackageName())) {
      showApplyResult("TestDPC is not the device owner. The request was approved, but no policy changes were applied.");
      return;
    }
    if (!ensureNoActiveTimedRestore()) return;
    ComponentName admin = new ComponentName(this, com.afwsamples.testdpc.DeviceAdminReceiver.class);
    long durationMs = durationMillis(payload.optString("duration", "Until manually changed"));
    if (payload.has("vpn") && durationMs > 0L
        && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
        && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      showApplyResult("Timed VPN changes require Android 10 or later so the previous lockdown state can be restored exactly. Choose Until manually changed instead.");
      return;
    }
    if (durationMs < 0L) {
      showApplyResult("The approved duration is unsupported. No changes were applied.");
      return;
    }
    if (durationMs > 0L) {
      try {
        JSONObject snapshot = capturePolicySnapshot(dpm, admin, payload);
        long expiry = System.currentTimeMillis() + durationMs;
        snapshot.put("expiresAt", expiry);
        if (!AppSecurity.setTimedRestore(this, snapshot.toString()))
          throw new IllegalStateException("Could not persist the policy restore snapshot");
        TimedPolicyRestoreReceiver.schedule(this, expiry);
      } catch (Exception e) {
        AppSecurity.setTimedRestore(this, null);
        showApplyResult("Could not schedule safe restoration: " + e.getMessage() + ". No changes were applied.");
        return;
      }
    }
    StringBuilder result = new StringBuilder();
    JSONArray appsJson = payload.optJSONArray("apps");
    if (appsJson != null) for (int i=0;i<appsJson.length();i++) {
      JSONObject app = appsJson.optJSONObject(i); if (app == null) continue;
      String pkg = app.optString("packageName", "");
      String action = app.optString("action", "");
      try {
        if ("Hide".equals(action) || "Unhide".equals(action)) {
          boolean ok = dpm.setApplicationHidden(admin, pkg, "Hide".equals(action));
          if (!ok) result.append("Could not ").append(action.toLowerCase()).append(" ").append(pkg).append(". ");
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
            && ("Suspend".equals(action) || "Unsuspend".equals(action))) {
          String[] failed = dpm.setPackagesSuspended(admin, new String[]{pkg}, "Suspend".equals(action));
          if (failed != null && failed.length > 0) result.append("Could not ").append(action.toLowerCase()).append(" ").append(pkg).append(". ");
        } else {
          result.append(action).append(" is not supported on this Android version for ").append(pkg).append(". ");
        }
      } catch (Exception e) { result.append("App ").append(pkg).append(": ").append(e.getMessage()).append(". "); }
    }
    JSONArray restrictions = payload.optJSONArray("restrictions");
    if (restrictions != null) for (int i=0;i<restrictions.length();i++) {
      JSONObject item = restrictions.optJSONObject(i); if (item == null) continue;
      String key = item.optString("key", "");
      if (!isRestrictionSupportedOnDevice(key)) {
        result.append("Restriction ").append(key).append(" is not supported on Android ").append(Build.VERSION.SDK_INT).append(". ");
        continue;
      }
      try {
        if (item.optBoolean("enabled")) dpm.addUserRestriction(admin, key);
        else dpm.clearUserRestriction(admin, key);
      } catch (Exception e) { result.append("Restriction ").append(key).append(": ").append(e.getMessage()).append(". "); }
    }
    JSONObject vpn = payload.optJSONObject("vpn");
    if (vpn != null) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
        result.append("Always-on VPN policy requires Android 7.0 or later. ");
      } else {
        try {
          String action = vpn.optString("action", "");
          if ("Enable Always-on VPN".equals(action)) {
            String packageName = vpn.optString("packageName", "");
            if (packageName.length() == 0) {
              result.append("No VPN app was included in the approved request. ");
            } else {
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                java.util.Set<String> whitelist = dpm.getAlwaysOnVpnLockdownWhitelist(admin);
                if (whitelist == null) whitelist = new java.util.HashSet<>();
                dpm.setAlwaysOnVpnPackage(admin, packageName, true, whitelist);
              } else {
                dpm.setAlwaysOnVpnPackage(admin, packageName, true);
              }
              AppSecurity.setVpnEnforcement(this, packageName);
              com.afwsamples.testdpc.VpnEnforcementService.enable(this);
            }
          } else if ("Disable Always-on VPN".equals(action)) {
            dpm.setAlwaysOnVpnPackage(admin, null, false);
            AppSecurity.disableVpnEnforcement(this);
            com.afwsamples.testdpc.VpnEnforcementService.disable(this);
          } else {
            result.append("Unsupported VPN action. ");
          }
        } catch (Exception e) { result.append("VPN: ").append(e.getMessage()).append(". "); }
      }
    }
    AppSecurity.markPolicyEdited(this);
    String message = result.length()==0
        ? "All approved, supported changes were applied."
        : "The approval was valid. Some changes may not have been applied: " + result;
    if (durationMs > 0L) message += "\n\nAutomatic restoration is scheduled for "
        + AppSecurity.formatTime(System.currentTimeMillis() + durationMs) + ".";
    showApplyResult(message);
  }

  private long durationMillis(String value) {
    if ("Until manually changed".equals(value)) return 0L;
    if ("1 hour".equals(value)) return 3600000L;
    if ("6 hours".equals(value)) return 21600000L;
    if ("12 hours".equals(value)) return 43200000L;
    if ("1 day".equals(value)) return 86400000L;
    if ("3 days".equals(value)) return 259200000L;
    if ("7 days".equals(value)) return 604800000L;
    if ("30 days".equals(value)) return 2592000000L;
    return -1L;
  }

  private JSONObject capturePolicySnapshot(DevicePolicyManager dpm, ComponentName admin,
      JSONObject payload) throws Exception {
    JSONObject snapshot = new JSONObject();
    JSONArray appStates = new JSONArray();
    JSONArray appsJson = payload.optJSONArray("apps");
    if (appsJson != null) for (int i=0;i<appsJson.length();i++) {
      JSONObject app = appsJson.optJSONObject(i);
      if (app == null) continue;
      String pkg = app.optString("packageName", "");
      if (pkg.length() == 0) continue;
      JSONObject state = new JSONObject();
      state.put("packageName", pkg);
      String action = app.optString("action", "");
      if ("Hide".equals(action) || "Unhide".equals(action))
        state.put("hidden", dpm.isApplicationHidden(admin, pkg));
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
          && ("Suspend".equals(action) || "Unsuspend".equals(action))) {
        state.put("suspended", dpm.isPackageSuspended(admin, pkg));
      }
      appStates.put(state);
    }
    snapshot.put("apps", appStates);
    JSONArray restrictionStates = new JSONArray();
    android.os.Bundle current = dpm.getUserRestrictions(admin);
    JSONArray requested = payload.optJSONArray("restrictions");
    if (requested != null) for (int i=0;i<requested.length();i++) {
      JSONObject item = requested.optJSONObject(i);
      if (item == null) continue;
      String key = item.optString("key", "");
      JSONObject state = new JSONObject();
      state.put("key", key);
      state.put("enabled", current != null && current.getBoolean(key, false));
      restrictionStates.put(state);
    }
    snapshot.put("restrictions", restrictionStates);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && payload.has("vpn")) {
      String previous = dpm.getAlwaysOnVpnPackage(admin);
      snapshot.put("vpnPackage", previous == null ? JSONObject.NULL : previous);
      snapshot.put("vpnEnforcement", AppSecurity.isVpnEnforcementEnabled(this));
      String remembered = AppSecurity.getEnforcedVpnPackage(this);
      snapshot.put("vpnEnforcementPackage", remembered == null ? JSONObject.NULL : remembered);
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        snapshot.put("vpnLockdown", dpm.isAlwaysOnVpnLockdownEnabled(admin));
        JSONArray whitelist = new JSONArray();
        java.util.Set<String> allowed = dpm.getAlwaysOnVpnLockdownWhitelist(admin);
        if (allowed != null) for (String packageName : allowed) whitelist.put(packageName);
        snapshot.put("vpnLockdownWhitelist", whitelist);
      }
    }
    return snapshot;
  }

  private boolean isRestrictionSupportedOnDevice(String key) {
    if (UserRestriction.getRestriction(key) == null) return false;
    String[][] later = {
      UserRestriction.NYC_PLUS_RESTRICTIONS, UserRestriction.PROFILE_OWNER_NYC_PLUS_RESTRICTIONS,
      UserRestriction.OC_PLUS_RESTRICTIONS, UserRestriction.PIC_PLUS_RESTRICTIONS,
      UserRestriction.QT_PLUS_RESTRICTIONS, UserRestriction.SC_PLUS_RESTRICTIONS,
      UserRestriction.TM_PLUS_RESTRICTIONS, UserRestriction.UDC_PLUS_RESTRICTIONS,
      UserRestriction.VIC_PLUS_RESTRICTIONS, UserRestriction.VIC_PLUS_PARENT_RESTRICTIONS
    };
    for (String[] group : later) for (String candidate : group) if (key.equals(candidate)) return false;
    return true;
  }

  private void showApplyResult(String message) {
    new AlertDialog.Builder(this).setTitle("Approved request")
        .setMessage(message).setPositiveButton("OK", null).show();
  }

  private void showNotConfigured() {
    StringBuilder s=new StringBuilder();
    for(String p:selectedApps) if(appActions.containsKey(p))
      s.append("App ").append(p).append(": ").append(appActions.get(p)).append("\n");
    for(Map.Entry<String,Boolean> entry:selectedRestrictions.entrySet())
      s.append("Restriction ").append(entry.getKey()).append(": ")
          .append(entry.getValue()?"ON (block)":"OFF (allow)").append("\n");
    if(requestVpn.isChecked())s.append("VPN: ").append(vpnAction.getSelectedItem()).append("\n");
    s.append("Duration: ").append(duration.getSelectedItem());
    new AlertDialog.Builder(this).setTitle("Request not sent")
      .setMessage("The secure administrator approval service is not connected. No request was sent and no policy was changed.\n\nRequested changes:\n"+s)
      .setPositiveButton("OK",null).show();
  }

  private Spinner spinner(LinearLayout root,String[] values) {
    Spinner s=new Spinner(this);
    ArrayAdapter<String>a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);
    a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);
    root.addView(s,new LinearLayout.LayoutParams(-1,dp(50)));return s;
  }
  private void section(LinearLayout root,String value) {
    TextView t=new TextView(this);t.setText(value);t.setTextSize(18);t.setTextColor(Color.DKGRAY);
    t.setPadding(0,dp(16),0,dp(6));root.addView(t);
  }
  private LinearLayout.LayoutParams buttonParams() {
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(50));
    p.topMargin=dp(6);p.bottomMargin=dp(6);return p;
  }
  private int dp(int n){return (int)(n*density+.5f);}
}

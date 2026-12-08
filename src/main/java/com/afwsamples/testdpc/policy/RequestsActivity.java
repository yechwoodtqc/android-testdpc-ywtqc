package com.afwsamples.testdpc.policy;

import android.app.Activity;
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
      String label;
      try { label=getString(restriction.titleResId); } catch(Exception e) { label=restriction.key; }
      if(label==null || label.length()==0) label=restriction.key;
      CheckBox cb=new CheckBox(this); cb.setText(label); cb.setTag(restriction.key);
      cb.setOnCheckedChangeListener((b,checked)->{
        String key=(String)b.getTag();
        if (!checked) {
          selectedRestrictions.remove(key);
          updateRestrictionSummary();
          return;
        }
        final String[] choices={"Turn restriction ON (block)","Turn restriction OFF (allow)"};
        new AlertDialog.Builder(this).setTitle(label)
          .setSingleChoiceItems(choices,-1,(dialog,which)->{
            selectedRestrictions.put(key,which==0);
            dialog.dismiss();
            updateRestrictionSummary();
          }).setNegativeButton("Cancel",(dialog,which)->{
            b.setOnCheckedChangeListener(null);
            b.setChecked(false);
            b.setOnCheckedChangeListener((button,isChecked)->handleRestrictionToggle(button,isChecked));
          }).show();
      });
      root.addView(cb);
    }

    section(root,"VPN");
    requestVpn=new CheckBox(this); requestVpn.setText("Request a VPN change"); root.addView(requestVpn);
    vpnAction=spinner(root,new String[]{"Enable Always-on VPN","Disable Always-on VPN"});

    section(root,"How long should the changes last?");
    duration=spinner(root,new String[]{"Until manually changed","1 hour","6 hours","12 hours","1 day","3 days","7 days","30 days"});

    TextView admin=new TextView(this);
    String email=AppSecurity.getAdminEmail(this);
    admin.setText(email.length()==0?"Administrator email is not set.":"Administrator: "+email);
    admin.setPadding(0,dp(12),0,dp(12)); root.addView(admin);

    Button send=new Button(this); send.setText("Send request"); send.setAllCaps(false);
    root.addView(send,buttonParams()); send.setOnClickListener(v->showNotConfigured());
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
    String[] actions={"Unhide","Hide","Unsuspend","Suspend"};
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

package com.afwsamples.testdpc.policy;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.afwsamples.testdpc.common.AppSecurity;

public class QuickAccessSettingsActivity extends Activity {
  private EditText adminEmail, requestsUrl, requestsApiKey;
  private CheckBox requests, androidAuto, vpn;

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    ScrollView scroll = new ScrollView(this);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    int pad = dp(20); root.setPadding(pad, pad, pad, pad);
    scroll.addView(root);
    TextView title = new TextView(this);
    title.setText("Quick access settings"); title.setTextSize(23);
    title.setTextColor(Color.BLACK);
    root.addView(title, new LinearLayout.LayoutParams(-1, dp(56)));
    requests = new CheckBox(this);
    requests.setText("Enable Requests on the lock screen");
    requests.setChecked(AppSecurity.areRequestsEnabled(this));
    root.addView(requests);
    TextView hint = new TextView(this);
    hint.setText("Requests are off by default. Configure the Apps Script URL and private API key below before sending requests.");
    hint.setTextSize(13); root.addView(hint);
    TextView emailLabel = new TextView(this);
    emailLabel.setText("Administrator email address");
    emailLabel.setTextSize(16); emailLabel.setPadding(0, dp(16), 0, dp(4));
    root.addView(emailLabel);
    adminEmail = new EditText(this);
    adminEmail.setSingleLine(true); adminEmail.setInputType(33);
    adminEmail.setHint("admin@example.com");
    adminEmail.setText(AppSecurity.getAdminEmail(this));
    root.addView(adminEmail, new LinearLayout.LayoutParams(-1, dp(52)));\n    TextView serviceLabel = new TextView(this);\n    serviceLabel.setText("Requests approval service URL");\n    serviceLabel.setPadding(0, dp(12), 0, dp(4)); root.addView(serviceLabel);\n    requestsUrl = new EditText(this);\n    requestsUrl.setSingleLine(true); requestsUrl.setInputType( android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);\n    requestsUrl.setHint("https://script.google.com/macros/s/.../exec");\n    requestsUrl.setText(AppSecurity.getRequestsServiceUrl(this));\n    root.addView(requestsUrl, new LinearLayout.LayoutParams(-1, dp(52)));\n    TextView keyLabel = new TextView(this);\n    keyLabel.setText("Requests service API key");\n    keyLabel.setPadding(0, dp(8), 0, dp(4)); root.addView(keyLabel);\n    requestsApiKey = new EditText(this);\n    requestsApiKey.setSingleLine(true);\n    requestsApiKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);\n    requestsApiKey.setHint("Paste the private key from Apps Script settings");\n    requestsApiKey.setText(AppSecurity.getRequestsApiKey(this));\n    root.addView(requestsApiKey, new LinearLayout.LayoutParams(-1, dp(52)));
    androidAuto = new CheckBox(this);
    androidAuto.setText("Show Android Auto mode on the lock screen");
    androidAuto.setChecked(AppSecurity.shouldShowAndroidAuto(this));
    root.addView(androidAuto);
    vpn = new CheckBox(this);
    vpn.setText("Show Always-on VPN enforcement on the lock screen");
    vpn.setChecked(AppSecurity.shouldShowVpnEnforcement(this));
    root.addView(vpn);
    TextView note = new TextView(this);
    note.setText("Hiding these buttons only removes the shortcuts; it does not change an existing Android Auto or VPN policy.");
    note.setTextSize(13); note.setPadding(0, dp(8), 0, dp(8)); root.addView(note);
    Button save = new Button(this);
    save.setText("Save"); save.setAllCaps(false);
    root.addView(save, new LinearLayout.LayoutParams(-1, dp(52)));
    save.setOnClickListener(v -> {
      AppSecurity.setRequestsEnabled(this, requests.isChecked());
      AppSecurity.setAdminEmail(this, adminEmail.getText().toString());\n      AppSecurity.setRequestsServiceUrl(this, requestsUrl.getText().toString());\n      AppSecurity.setRequestsApiKey(this, requestsApiKey.getText().toString());
      AppSecurity.setShowAndroidAuto(this, androidAuto.isChecked());
      AppSecurity.setShowVpnEnforcement(this, vpn.isChecked());
      Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
      finish();
    });
    setContentView(scroll);
  }
  private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
}

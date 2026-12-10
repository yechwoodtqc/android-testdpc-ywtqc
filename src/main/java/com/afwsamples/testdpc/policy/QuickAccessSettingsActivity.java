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
import com.afwsamples.testdpc.common.DpadFocus;

public class QuickAccessSettingsActivity extends Activity {
  private EditText adminEmail, requestsUrl, requestsApiKey, updateManifestUrl;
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
    DpadFocus.apply(requests);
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
    DpadFocus.apply(adminEmail);
    root.addView(adminEmail, new LinearLayout.LayoutParams(-1, dp(52)));
    TextView serviceLabel = new TextView(this);
    serviceLabel.setText("Requests approval service URL");
    serviceLabel.setPadding(0, dp(12), 0, dp(4)); root.addView(serviceLabel);
    requestsUrl = new EditText(this);
    requestsUrl.setSingleLine(true); requestsUrl.setInputType( android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
    requestsUrl.setHint("https://script.google.com/macros/s/.../exec");
    requestsUrl.setText(AppSecurity.getRequestsServiceUrl(this));
    DpadFocus.apply(requestsUrl);
    root.addView(requestsUrl, new LinearLayout.LayoutParams(-1, dp(52)));
    TextView keyLabel = new TextView(this);
    keyLabel.setText("Requests service API key");
    keyLabel.setPadding(0, dp(8), 0, dp(4)); root.addView(keyLabel);
    requestsApiKey = new EditText(this);
    requestsApiKey.setSingleLine(true);
    requestsApiKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    requestsApiKey.setHint("Paste the private key from Apps Script settings");
    requestsApiKey.setText(AppSecurity.getRequestsApiKey(this));
    DpadFocus.apply(requestsApiKey);
    root.addView(requestsApiKey, new LinearLayout.LayoutParams(-1, dp(52)));
    TextView updateLabel = new TextView(this);
    updateLabel.setText("Waze Device Updates manifest URL");
    updateLabel.setPadding(0, dp(12), 0, dp(4)); root.addView(updateLabel);
    updateManifestUrl = new EditText(this);
    updateManifestUrl.setSingleLine(true);
    updateManifestUrl.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
    updateManifestUrl.setText(AppSecurity.getUpdateManifestUrl(this));
    DpadFocus.apply(updateManifestUrl);
    root.addView(updateManifestUrl, new LinearLayout.LayoutParams(-1, dp(52)));
    androidAuto = new CheckBox(this);
    androidAuto.setText("Show Android Auto mode on the lock screen");
    androidAuto.setChecked(AppSecurity.shouldShowAndroidAuto(this));
    DpadFocus.apply(androidAuto);
    root.addView(androidAuto);
    vpn = new CheckBox(this);
    vpn.setText("Show Always-on VPN enforcement on the lock screen");
    vpn.setChecked(AppSecurity.shouldShowVpnEnforcement(this));
    DpadFocus.apply(vpn);
    root.addView(vpn);
    TextView note = new TextView(this);
    note.setText("Hiding these buttons only removes the shortcuts; it does not change an existing Android Auto or VPN policy.");
    note.setTextSize(13); note.setPadding(0, dp(8), 0, dp(8)); root.addView(note);
    Button save = new Button(this);
    save.setText("Save"); save.setAllCaps(false);
    DpadFocus.apply(save);
    root.addView(save, new LinearLayout.LayoutParams(-1, dp(52)));
    save.setOnClickListener(v -> {
      if (requests.isChecked()) {
        String email = adminEmail.getText().toString().trim();
        String service = requestsUrl.getText().toString().trim();
        String key = requestsApiKey.getText().toString().trim();
        android.net.Uri uri = android.net.Uri.parse(service);
        if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
            || !"https".equalsIgnoreCase(uri.getScheme())
            || !"script.google.com".equalsIgnoreCase(uri.getHost())
            || uri.getPath() == null || !uri.getPath().endsWith("/exec") || key.length() < 32) {
          Toast.makeText(this,
              "Enter a valid admin email, deployed HTTPS Apps Script /exec URL, and API key (32+ characters).",
              Toast.LENGTH_LONG).show();
          return;
        }
      }
      AppSecurity.setRequestsEnabled(this, requests.isChecked());
      AppSecurity.setAdminEmail(this, adminEmail.getText().toString());
      AppSecurity.setRequestsServiceUrl(this, requestsUrl.getText().toString());
      AppSecurity.setRequestsApiKey(this, requestsApiKey.getText().toString());
      AppSecurity.setUpdateManifestUrl(this, updateManifestUrl.getText().toString());
      AppSecurity.setShowAndroidAuto(this, androidAuto.isChecked());
      AppSecurity.setShowVpnEnforcement(this, vpn.isChecked());
      Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
      finish();
    });
    setContentView(scroll);
  }
  private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
}

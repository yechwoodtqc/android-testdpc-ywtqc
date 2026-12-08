package com.afwsamples.testdpc.policy;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import com.afwsamples.testdpc.common.AppSecurity;

/**
 * Request entry point. Policy changes must never be applied until a remote
 * administrator verification service approves the exact request.
 */
public class RequestsActivity extends Activity {
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    int pad = dp(20); root.setPadding(pad,pad,pad,pad);
    TextView title = new TextView(this);
    title.setText("Requests"); title.setTextSize(24); title.setTextColor(Color.BLACK);
    root.addView(title);
    TextView body = new TextView(this);
    body.setText("Request approval is not configured yet. No app, restriction, or VPN policy can be changed from this page. Configure and connect the administrator approval service before enabling Requests.");
    body.setTextSize(16); body.setPadding(0,dp(16),0,dp(16));
    root.addView(body);
    TextView email = new TextView(this);
    String address = AppSecurity.getAdminEmail(this);
    email.setText(address.length() == 0 ? "Administrator email: not set" : "Administrator email: " + address);
    root.addView(email);
    ScrollView scroll = new ScrollView(this); scroll.addView(root); setContentView(scroll);
  }
  private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
}

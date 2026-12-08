package com.afwsamples.testdpc.policy;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;

/** Update feed UI. Installs are intentionally unavailable until a signed R2 feed is configured. */
public class UpdatesActivity extends Activity {
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    int pad = dp(20); root.setPadding(pad,pad,pad,pad);
    TextView title = new TextView(this);
    title.setText("Updates"); title.setTextSize(24); title.setTextColor(Color.BLACK);
    root.addView(title);
    TextView body = new TextView(this);
    body.setText("The Waze Device Updates feed is not connected yet. No update has been downloaded. Install controls will appear only after a newer package has been downloaded and verified.");
    body.setTextSize(16); body.setPadding(0,dp(16),0,dp(16));
    root.addView(body);
    ScrollView scroll = new ScrollView(this); scroll.addView(root); setContentView(scroll);
  }
  private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
}

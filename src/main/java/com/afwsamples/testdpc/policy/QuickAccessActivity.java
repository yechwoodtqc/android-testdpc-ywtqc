package com.afwsamples.testdpc.policy;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.afwsamples.testdpc.PolicyManagementActivity;
import com.afwsamples.testdpc.common.DpadFocus;

public class QuickAccessActivity extends Activity {
  private static final String KEY_HIDE = "hide_apps";
  private static final String KEY_UNHIDE = "unhide_apps";
  private static final String KEY_SUSPEND = "suspend_apps";
  private static final String KEY_UNSUSPEND = "unsuspend_apps";
  private static final String KEY_VPN = "set_always_on_vpn";
  private static final String KEY_RESTRICTIONS = "set_user_restrictions";
  private static final String KEY_FRP = "set_factory_reset_protection_policy";
  private static final String KEY_UNINSTALL = "block_uninstallation_by_pkg";

  private static final int MENU_MAIN_SCREEN = 7101;
  private static final int MENU_SETTINGS = 7102;

  @Override public boolean onCreateOptionsMenu(Menu menu) {
    MenuItem main = menu.add(Menu.NONE, MENU_MAIN_SCREEN, Menu.NONE, "Main screen");
    main.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
    MenuItem settings = menu.add(Menu.NONE, MENU_SETTINGS, Menu.NONE, "Settings");
    settings.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
    return true;
  }

  @Override public boolean onOptionsItemSelected(MenuItem item) {
    if (item.getItemId() == MENU_SETTINGS) {
      startActivity(new Intent(this, QuickAccessSettingsActivity.class));
      return true;
    }
    if (item.getItemId() == MENU_MAIN_SCREEN) {
      Intent intent = new Intent(this, PolicyManagementActivity.class);
      intent.putExtra(PolicyManagementActivity.EXTRA_OPEN_FULL_MAIN, true);
      intent.putExtra(PolicyManagementActivity.EXTRA_RETURN_TO_QUICK_ACCESS, true);
      PolicyManagementActivity.authorizeQuickAccessIntent(intent);
      startActivity(intent);
      return true;
    }
    return super.onOptionsItemSelected(item);
  }

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(Color.WHITE);
    root.setPadding(dp(24), dp(24), dp(24), dp(24));
    TextView title = new TextView(this);
    title.setText("Quick access"); title.setTextSize(28);
    title.setTypeface(null, Typeface.BOLD); title.setTextColor(Color.DKGRAY);
    root.addView(title, new LinearLayout.LayoutParams(-1, dp(72)));
    TextView sub = new TextView(this);
    sub.setText("Your most-used device policies"); sub.setTextSize(15); sub.setTextColor(Color.GRAY);
    root.addView(sub, new LinearLayout.LayoutParams(-1, dp(48)));
    addButton(root, "Hide apps", KEY_HIDE);
    addButton(root, "Unhide apps", KEY_UNHIDE);
    addButton(root, "Suspend apps", KEY_SUSPEND);
    addButton(root, "Unsuspend apps", KEY_UNSUSPEND);
    addButton(root, "Set on-device VPN", KEY_VPN);
    addButton(root, "User restrictions", KEY_RESTRICTIONS);
    addButton(root, "Factory reset protection policy", KEY_FRP);
    addButton(root, "Restrict uninstalling an app", KEY_UNINSTALL);
    addButton(root, "Shizuku / elevated access", "shizuku");
    TextView note = new TextView(this);
    note.setText("These open the full policy editor so the change can be reviewed normally.");
    note.setTextSize(13); note.setTextColor(Color.GRAY); note.setPadding(dp(4), dp(20), dp(4), dp(4));
    root.addView(note, new LinearLayout.LayoutParams(-1, -2));
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.addView(root);
    setContentView(scroll);
    if (root.getChildCount() > 2) root.getChildAt(2).requestFocus();
  }

  private int dp(int value) {
    return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
  }

  private void addButton(LinearLayout root, String label, String key) {
    Button b = new Button(this);
    b.setText(label); b.setAllCaps(false); b.setTextSize(16);
    DpadFocus.apply(b);
    b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    b.setOnClickListener(v -> {
      if ("shizuku".equals(key)) {
        startActivity(new Intent(this, ShizukuActivity.class));
        return;
      }
      Intent i = new Intent(this, PolicyManagementActivity.class);
      i.putExtra(PolicyManagementActivity.EXTRA_QUICK_ACTION, key);
      i.putExtra(PolicyManagementActivity.EXTRA_RETURN_TO_QUICK_ACCESS, true);
      PolicyManagementActivity.authorizeQuickAccessIntent(i);
      startActivity(i);
    });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(58));
    lp.bottomMargin = dp(8); root.addView(b, lp);

  }
}

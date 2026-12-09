package com.afwsamples.testdpc.policy;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import org.json.JSONArray;
import org.json.JSONObject;

/** Restores the exact prior device-owner policy state after an approved timed request. */
public class TimedPolicyRestoreReceiver extends BroadcastReceiver {
  public static final String ACTION_RESTORE =
      "com.afwsamples.testdpc.action.RESTORE_TIMED_POLICY";
  private static final int REQUEST_CODE = 7321;

  public static void schedule(Context context, long when) {
    AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    if (alarms == null) throw new IllegalStateException("Alarm service unavailable");
    PendingIntent pending = pendingIntent(context);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
    } else {
      alarms.setExact(AlarmManager.RTC_WAKEUP, when, pending);
    }
  }

  public static void cancel(Context context) {
    AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    if (alarms != null) alarms.cancel(pendingIntent(context));
  }

  private static PendingIntent pendingIntent(Context context) {
    Intent intent = new Intent(context, TimedPolicyRestoreReceiver.class);
    intent.setAction(ACTION_RESTORE);
    return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  @Override public void onReceive(Context context, Intent intent) {
    String saved = com.afwsamples.testdpc.common.AppSecurity.getTimedRestore(context);
    if (saved == null) return;
    try {
      JSONObject snapshot = new JSONObject(saved);
      long expiresAt = snapshot.optLong("expiresAt", 0L);
      if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) && System.currentTimeMillis() < expiresAt) {
        schedule(context, expiresAt);
        return;
      }
      if (System.currentTimeMillis() < expiresAt) {
        schedule(context, expiresAt);
        return;
      }
      restore(context, snapshot);
      com.afwsamples.testdpc.common.AppSecurity.setTimedRestore(context, null);
    } catch (Exception e) {
      android.util.Log.e("TimedPolicyRestore", "Unable to restore timed policy", e);
      // Keep the record so a later boot or retry can attempt restoration again.
    }
  }

  private void restore(Context context, JSONObject snapshot) throws Exception {
    DevicePolicyManager dpm =
        (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
    if (dpm == null || !dpm.isDeviceOwnerApp(context.getPackageName())) return;
    ComponentName admin = new ComponentName(context,
        com.afwsamples.testdpc.DeviceAdminReceiver.class);

    JSONArray apps = snapshot.optJSONArray("apps");
    if (apps != null) for (int i = 0; i < apps.length(); i++) {
      JSONObject app = apps.optJSONObject(i);
      if (app == null) continue;
      String pkg = app.optString("packageName", "");
      if (pkg.length() == 0) continue;
      try { dpm.setApplicationHidden(admin, pkg, app.optBoolean("hidden")); }
      catch (Exception e) { android.util.Log.w("TimedPolicyRestore", "Could not restore hidden state for " + pkg, e); }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && app.has("suspended")) {
        try { dpm.setPackagesSuspended(admin, new String[]{pkg}, app.optBoolean("suspended")); }
        catch (Exception e) { android.util.Log.w("TimedPolicyRestore", "Could not restore suspended state for " + pkg, e); }
      }
    }

    JSONArray restrictions = snapshot.optJSONArray("restrictions");
    if (restrictions != null) for (int i = 0; i < restrictions.length(); i++) {
      JSONObject item = restrictions.optJSONObject(i);
      if (item == null) continue;
      String key = item.optString("key", "");
      if (key.length() == 0) continue;
      if (item.optBoolean("enabled")) dpm.addUserRestriction(admin, key);
      else dpm.clearUserRestriction(admin, key);
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && snapshot.has("vpnPackage")) {
      String previous = snapshot.isNull("vpnPackage") ? null : snapshot.optString("vpnPackage", null);
      try {
        dpm.setAlwaysOnVpnPackage(admin, previous, false);
      } catch (Exception e) {
        android.util.Log.w("TimedPolicyRestore", "Could not restore Always-on VPN state", e);
      }
    }
    com.afwsamples.testdpc.common.AppSecurity.markPolicyEdited(context);
  }
}

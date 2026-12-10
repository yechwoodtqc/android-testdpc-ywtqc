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
      if (expiresAt <= 0L) throw new IllegalStateException("Timed restore record has no expiry");
      if (System.currentTimeMillis() < expiresAt) {
        schedule(context, expiresAt);
        return;
      }
      if (!restoreNow(context))
        throw new IllegalStateException("Timed policy restoration is not yet complete");
    } catch (Exception e) {
      android.util.Log.e("TimedPolicyRestore", "Unable to restore timed policy; retrying", e);
      try { schedule(context, System.currentTimeMillis() + 15L * 60L * 1000L); }
      catch (Exception retryError) {
        android.util.Log.e("TimedPolicyRestore", "Unable to schedule restoration retry", retryError);
      }
    }
  }

  /** Restores an expired snapshot synchronously; refuses to overwrite a still-active one. */
  public static boolean restoreNow(Context context) throws Exception {
    String saved = com.afwsamples.testdpc.common.AppSecurity.getTimedRestore(context);
    if (saved == null) {
      cancel(context);
      return true;
    }
    JSONObject snapshot = new JSONObject(saved);
    long expiresAt = snapshot.optLong("expiresAt", 0L);
    if (expiresAt <= 0L) throw new IllegalStateException("Timed restore record has no expiry");
    if (System.currentTimeMillis() < expiresAt) return false;
    new TimedPolicyRestoreReceiver().restore(context, snapshot);
    if (!com.afwsamples.testdpc.common.AppSecurity.setTimedRestore(context, null))
      throw new IllegalStateException("Could not clear the restored policy snapshot");
    cancel(context);
    return true;
  }

  private void restore(Context context, JSONObject snapshot) throws Exception {
    DevicePolicyManager dpm =
        (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
    if (dpm == null || !dpm.isDeviceOwnerApp(context.getPackageName()))
      throw new IllegalStateException("TestDPC is not currently the device owner; restore record retained");
    ComponentName admin = new ComponentName(context,
        com.afwsamples.testdpc.DeviceAdminReceiver.class);

    JSONArray apps = snapshot.optJSONArray("apps");
    if (apps != null) for (int i = 0; i < apps.length(); i++) {
      JSONObject app = apps.optJSONObject(i);
      if (app == null) continue;
      String pkg = app.optString("packageName", "");
      if (pkg.length() == 0) continue;
      try { context.getPackageManager().getApplicationInfo(pkg, 0); }
      catch (android.content.pm.PackageManager.NameNotFoundException removed) { continue; }
      if (app.has("hidden")) {
        boolean wantedHidden = app.optBoolean("hidden");
        if (dpm.isApplicationHidden(admin, pkg) != wantedHidden) {
          boolean restored = dpm.setApplicationHidden(admin, pkg, wantedHidden);
          if (!restored && dpm.isApplicationHidden(admin, pkg) != wantedHidden)
            throw new IllegalStateException("Could not restore hidden state for " + pkg);
        }
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && app.has("suspended")) {
        boolean wantedSuspended = app.optBoolean("suspended");
        if (dpm.isPackageSuspended(admin, pkg) != wantedSuspended) {
          String[] failed = dpm.setPackagesSuspended(admin, new String[]{pkg}, wantedSuspended);
          if (failed != null && failed.length > 0
              && dpm.isPackageSuspended(admin, pkg) != wantedSuspended)
            throw new IllegalStateException("Could not restore suspended state for " + pkg);
        }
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
      if (previous != null) {
        try { context.getPackageManager().getApplicationInfo(previous, 0); }
        catch (android.content.pm.PackageManager.NameNotFoundException removed) { previous = null; }
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && previous != null) {
        java.util.HashSet<String> whitelist = new java.util.HashSet<>();
        JSONArray allowed = snapshot.optJSONArray("vpnLockdownWhitelist");
        if (allowed != null) for (int i = 0; i < allowed.length(); i++) {
          String value = allowed.optString(i, "");
          if (value.length() > 0) {
            try { context.getPackageManager().getApplicationInfo(value, 0); whitelist.add(value); }
            catch (android.content.pm.PackageManager.NameNotFoundException removed) { }
          }
        }
        dpm.setAlwaysOnVpnPackage(admin, previous, snapshot.optBoolean("vpnLockdown", false), whitelist);
      } else {
        dpm.setAlwaysOnVpnPackage(admin, previous, false);
      }
      String remembered = snapshot.isNull("vpnEnforcementPackage")
          ? null : snapshot.optString("vpnEnforcementPackage", null);
      if (remembered != null) {
        try { context.getPackageManager().getApplicationInfo(remembered, 0); }
        catch (android.content.pm.PackageManager.NameNotFoundException removed) { remembered = null; }
      }
      com.afwsamples.testdpc.common.AppSecurity.setEnforcedVpnPackage(context, remembered);
      boolean enforce = snapshot.optBoolean("vpnEnforcement", false)
          && remembered != null && previous != null && remembered.equals(previous);
      if (enforce) {
        com.afwsamples.testdpc.common.AppSecurity.setVpnEnforcement(context, remembered);
        com.afwsamples.testdpc.VpnEnforcementService.enable(context);
      } else {
        com.afwsamples.testdpc.common.AppSecurity.disableVpnEnforcement(context);
        com.afwsamples.testdpc.VpnEnforcementService.disable(context);
      }
    }
    com.afwsamples.testdpc.common.AppSecurity.markPolicyEdited(context);
  }
}

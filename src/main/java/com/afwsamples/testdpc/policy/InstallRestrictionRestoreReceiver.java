package com.afwsamples.testdpc.policy;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.UserManager;

/** Crash- and reboot-safe restoration of temporary install-policy exceptions. */
public class InstallRestrictionRestoreReceiver extends BroadcastReceiver {
  private static final String PREFS = "install_restriction_restore";
  private static final String KEY_APPS = "restore_install_apps";
  private static final String KEY_UNKNOWN = "restore_unknown_sources";
  private static final int REQUEST_CODE = 901;
  public static final String ACTION_RESTORE =
      "com.afwsamples.testdpc.action.RESTORE_INSTALL_RESTRICTIONS";

  public static void schedule(Context context, boolean restoreApps, boolean restoreUnknown) {
    SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    if (!prefs.edit().putBoolean(KEY_APPS, restoreApps)
        .putBoolean(KEY_UNKNOWN, restoreUnknown).commit()) {
      throw new IllegalStateException("Could not persist install restriction state");
    }
    if (!restoreApps && !restoreUnknown) return;
    AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    if (alarms == null) throw new IllegalStateException("Alarm service unavailable");
    long fallback = System.currentTimeMillis() + 30L * 60L * 1000L;
    PendingIntent pending = pendingIntent(context);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
      alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fallback, pending);
    else
      alarms.setExact(AlarmManager.RTC_WAKEUP, fallback, pending);
  }

  public static void restoreNow(Context context) {
    AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    boolean apps = prefs.getBoolean(KEY_APPS, false);
    boolean unknown = prefs.getBoolean(KEY_UNKNOWN, false);
    if (!apps && !unknown) {
      if (alarms != null) alarms.cancel(pendingIntent(context));
      return;
    }
    DevicePolicyManager dpm = (DevicePolicyManager)
        context.getSystemService(Context.DEVICE_POLICY_SERVICE);
    if (dpm == null || !dpm.isDeviceOwnerApp(context.getPackageName()))
      throw new IllegalStateException("TestDPC is not currently the device owner");
    ComponentName admin = new ComponentName(context,
        com.afwsamples.testdpc.DeviceAdminReceiver.class);
    try {
      if (apps) dpm.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS);
      if (unknown) dpm.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES);
      if (!prefs.edit().putBoolean(KEY_APPS, false).putBoolean(KEY_UNKNOWN, false).commit())
        throw new IllegalStateException("Could not clear persisted installer restore state");
      if (alarms != null) alarms.cancel(pendingIntent(context));
    } catch (RuntimeException failure) {
      android.util.Log.e("InstallRestrictionRestore",
          "Could not restore all installation restrictions; persisted state retained", failure);
      throw failure;
    }
  }

  private static PendingIntent pendingIntent(Context context) {
    Intent intent = new Intent(context, InstallRestrictionRestoreReceiver.class);
    intent.setAction(ACTION_RESTORE);
    return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  @Override public void onReceive(Context context, Intent intent) {
    if (intent != null && (ACTION_RESTORE.equals(intent.getAction())
        || Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))) {
      try { restoreNow(context); }
      catch (RuntimeException e) {
        android.util.Log.e("InstallRestrictionRestore", "Deferred restriction restoration failed", e);
      }
    }
  }
}

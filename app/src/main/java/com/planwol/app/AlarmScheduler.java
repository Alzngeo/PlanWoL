package com.planwol.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Thin wrapper around AlarmManager so exact alarms degrade gracefully. */
public final class AlarmScheduler {
    static final String ACTION_WAKE = "com.planwol.app.action.WAKE";
    static final String EXTRA_PLAN = "plan_id";

    private AlarmScheduler() {}

    public static boolean canScheduleExact(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return manager != null && manager.canScheduleExactAlarms();
    }

    public static void schedule(Context context, Store.Plan plan) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        PendingIntent intent = pendingIntent(context, plan.id);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, plan.at, intent);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, plan.at, intent);
        } else {
            manager.setExact(AlarmManager.RTC_WAKEUP, plan.at, intent);
        }
    }

    public static void cancel(Context context, String planId) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        manager.cancel(pendingIntent(context, planId));
    }

    private static PendingIntent pendingIntent(Context context, String planId) {
        Intent intent = new Intent(context, WakeReceiver.class)
                .setAction(ACTION_WAKE)
                .putExtra(EXTRA_PLAN, planId);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, planId.hashCode(), intent, flags);
    }
}

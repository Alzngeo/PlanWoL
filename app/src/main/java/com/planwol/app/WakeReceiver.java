package com.planwol.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Fires at the alarm time: wakes the plan's devices, then reschedules or drops the plan. */
public final class WakeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context context, Intent intent) {
        final String planId = intent.getStringExtra(AlarmScheduler.EXTRA_PLAN);
        if (planId == null) return;

        final PendingResult pending = goAsync();
        new Thread(() -> {
            String message;
            try {
                Store store = new Store(context);
                Store.Plan plan = store.plan(planId);
                if (plan == null) {
                    pending.finish();
                    return;
                }
                List<Store.Target> devices = new ArrayList<>();
                for (String id : plan.targets) {
                    Store.Target target = store.target(id);
                    if (target != null) devices.add(target);
                }
                if (devices.isEmpty()) {
                    message = Lang.get(context, "wake_no_devices");
                } else {
                    int sent = 0;
                    StringBuilder names = new StringBuilder();
                    for (Store.Target target : devices) {
                        try {
                            Wol.send(target.mac,
                                    Wol.wakeAddress(target.broadcast, target.mask),
                                    target.port, 3, target.token);
                            sent++;
                        } catch (Exception error) {
                            Log.w("WolScheduler", "wake " + target.name + " failed: " + error.getMessage());
                        }
                        if (names.length() > 0) names.append("、");
                        names.append(target.name);
                    }
                    message = String.format(Locale.CHINA, Lang.get(context, "woke_multi_format"),
                            sent, devices.size(), names);
                }
                if (Wol.MODE_ONCE.equals(plan.mode)) {
                    store.removePlan(planId);
                } else {
                    plan.at = Wol.nextOccurrence(plan.hour, plan.minute, plan.mode,
                            plan.weekdays, plan.intervalDays, plan.anchorEpochDay,
                            System.currentTimeMillis());
                    store.upsertPlan(plan);
                    AlarmScheduler.schedule(context, plan);
                }
            } catch (Exception error) {
                message = Lang.get(context, "wake_failed") + "：" + error.getMessage();
            }
            final String text = message;
            try {
                PushService.notifyAll(context, Lang.get(context, "event_scheduled"), message);
            } catch (RuntimeException ignored) {
                // A push failure must never break the wake path.
            }
            Log.i("WolScheduler", text);
            new Handler(Looper.getMainLooper()).post(
                    () -> Toast.makeText(context, text, Toast.LENGTH_LONG).show());
            pending.finish();
        }, "wol-wake").start();
    }
}

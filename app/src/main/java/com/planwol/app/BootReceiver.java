package com.planwol.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.List;

/** Re-registers every stored plan after a reboot, rolling past times forward. */
public final class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        Store store = new Store(context);
        List<Store.Plan> plans = store.plans();
        long now = System.currentTimeMillis();
        for (Store.Plan plan : plans) {
            if (plan.at <= now) {
                plan.at = Wol.nextOccurrence(plan.hour, plan.minute, plan.mode,
                        plan.weekdays, plan.intervalDays, plan.anchorEpochDay, now);
                store.upsertPlan(plan);
            }
            AlarmScheduler.schedule(context, plan);
        }
        if (store.serviceEnabled()) {
            try {
                WolService.start(context);
            } catch (RuntimeException ignored) {
                // Background-start restrictions: the alarm path still works.
            }
        }
    }
}

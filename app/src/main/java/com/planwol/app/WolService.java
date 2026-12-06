package com.planwol.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Optional resident foreground service. The alarm path works without it; this
 * keeps the process alive, shows the next wake, and gives the root watchdog a
 * target to restart.
 */
public final class WolService extends Service {
    static final String CHANNEL_ID = "wol_background";
    static final int NOTIFICATION_ID = 42;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Store store;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateNotification();
            handler.postDelayed(this, 30_000);
        }
    };

    public static void start(Context context) {
        Intent intent = new Intent(context, WolService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, WolService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        store = new Store(this);
        createChannel();
        startForeground(NOTIFICATION_ID, buildNotification());
        handler.post(ticker);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIFICATION_ID, buildNotification());
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "后台常驻", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("保持定时唤醒在后台运行，并显示下一次唤醒时间。");
        manager.createNotificationChannel(channel);
    }

    private void updateNotification() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) return;
        manager.notify(NOTIFICATION_ID, buildNotification());
    }

    private Notification buildNotification() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent content = PendingIntent.getActivity(
                this, 0, new Intent(this, MainActivity.class), flags);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_wol)
                .setContentTitle("定时唤醒正在后台运行")
                .setContentText(describeNext())
                .setContentIntent(content)
                .setOngoing(true)
                .setShowWhen(false)
                .build();
    }

    private String describeNext() {
        List<Store.Plan> plans = store.plans();
        if (plans.isEmpty()) return Lang.get(this, "no_plans");
        Store.Plan next = plans.get(0);
        SimpleDateFormat format = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA);
        String label = next.name == null || next.name.isEmpty()
                ? format.format(new Date(next.at))
                : next.name + " · " + format.format(new Date(next.at));
        return label + " · " + String.format(Locale.CHINA, Lang.get(this, "devices_count"), next.targets.size());
    }
}

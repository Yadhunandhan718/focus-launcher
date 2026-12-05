package com.example.focuslauncher;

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

/** Keeps an ongoing usage notification updated and warns when the daily allowance is reached. */
public class UsageTimerService extends Service {
    private static final String CHANNEL_ID = "focus_usage_timer";
    private static final int ONGOING_ID = 1001;
    private static final long TICK_MS = 30_000L;

    private Handler handler;
    private Runnable ticker;
    private int lastAlertThreshold;

    static void sync(Context context, Prefs prefs) {
        Intent intent = new Intent(context, UsageTimerService.class);
        if (prefs.isTimerEnabled()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent);
            else context.startService(intent);
        } else {
            context.stopService(intent);
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        handler = new Handler(Looper.getMainLooper());
        ticker = this::update;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Prefs prefs = new Prefs(this);
        if (!prefs.isTimerEnabled()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(ONGOING_ID, buildNotification(prefs));
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        return START_STICKY;
    }

    private void update() {
        Prefs prefs = new Prefs(this);
        if (!prefs.isTimerEnabled()) {
            stopSelf();
            return;
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(ONGOING_ID, buildNotification(prefs));
        maybeAlert(manager, prefs);
        handler.postDelayed(ticker, TICK_MS);
    }

    private Notification buildNotification(Prefs prefs) {
        long usage = UsageTimer.todayUsageMillis(this);
        long limit = UsageTimer.todayLimitMillis(prefs);
        long graceEnd = (long) (limit * 1.05);
        int percent = limit <= 0 ? 0 : (int) Math.round(usage * 100.0 / limit);

        String text;
        if (!UsageTimer.hasUsageAccess(this)) {
            text = "Grant usage access to track games & social time";
        } else if (usage >= graceEnd) {
            text = "Daily limit reached — games & social apps are locked";
        } else if (usage >= limit) {
            text = "Grace period: " + UsageTimer.formatDuration(graceEnd - usage) + " left before lockout";
        } else {
            text = UsageTimer.formatDuration(usage) + " of " + UsageTimer.formatDuration(limit) + " used today";
        }

        Intent open = new Intent(this, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.focus_mark)
                .setContentTitle("Focus timer · " + percent + "%")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setContentIntent(pending)
                .setProgress(100, Math.min(100, Math.max(0, percent)), false)
                .build();
    }

    private void maybeAlert(NotificationManager manager, Prefs prefs) {
        if (manager == null || !UsageTimer.hasUsageAccess(this)) return;
        int percent = UsageTimer.percentUsed(this, prefs);
        int threshold = percent >= 105 ? 105 : percent >= 100 ? 100 : percent >= 90 ? 90
                : percent >= 75 ? 75 : percent >= 50 ? 50 : 0;
        if (threshold <= lastAlertThreshold) return;
        lastAlertThreshold = threshold;

        String message;
        if (threshold >= 105) message = "Daily limit exceeded. Games & social apps are locked until tomorrow.";
        else if (threshold >= 100) message = "You've used 100% of your daily games & social allocation. 5% grace period started.";
        else message = "You've used " + threshold + "% of your daily games & social allocation.";

        Notification alert = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.focus_mark)
                .setContentTitle("Focus timer")
                .setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .build();
        manager.notify(2000 + threshold, alert);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Usage timer",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Ongoing games & social media usage timer");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    @Override public void onDestroy() {
        if (handler != null && ticker != null) handler.removeCallbacks(ticker);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}

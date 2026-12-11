package io.github.padraik99.cadence;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.json.JSONObject;

/**
 * Runs while a workout is in progress. A foreground service with an ongoing notification tells Android to treat
 * Cadence like a music player and not close it; a partial wake lock keeps the CPU awake with the screen off.
 * The web app sends its state (current step, next step, when it ends) and the notification shows it.
 */
public class RunService extends Service {
    private static final String CHANNEL = "run";
    private static final int ID = 7;
    private static final long MAX_HOLD_MS = 4L * 3600 * 1000;

    private static RunService me;
    private static volatile String state = "{}";
    private PowerManager.WakeLock wake;

    static void update(Context c, String json) {
        state = json;
        RunService s = me;
        if (s != null) s.show();
        else {
            // only allowed while the app is in front, which is when a workout starts
            try { c.startForegroundService(new Intent(c, RunService.class)); } catch (Exception ignored) { }
        }
    }

    static void stop() {
        RunService s = me;
        if (s != null) s.end();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        me = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Workout in progress", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Shows the current step while a workout runs");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cadence:workout");
        wake.setReferenceCounted(false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent != null ? intent.getAction() : null;
        if ("pause".equals(a) || "skip".equals(a)) {
            MainActivity.command(a);
            return START_NOT_STICKY;
        }
        Notification n = build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(ID, n);
        wake.acquire(MAX_HOLD_MS);
        return START_NOT_STICKY;
    }

    private void show() {
        getSystemService(NotificationManager.class).notify(ID, build());
        if (!wake.isHeld()) wake.acquire(MAX_HOLD_MS);
    }

    private void end() {
        if (wake.isHeld()) wake.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        me = null;
    }

    private Notification build() {
        String title = "Cadence", label = "", next = "";
        long endsAt = 0;
        boolean paused = false;
        try {
            JSONObject o = new JSONObject(state);
            title = o.optString("title", title);
            label = o.optString("label", "");
            next = o.optString("next", "");
            endsAt = o.optLong("endsAt", 0);
            paused = o.optBoolean("paused", false);
        } catch (Exception ignored) { }

        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Icon icon = Icon.createWithResource(this, R.drawable.ic_stat);

        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(label.isEmpty() ? title : label)
                .setContentText(paused ? "Paused" : next)
                .setSubText(title)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action.Builder(icon, paused ? "Resume" : "Pause", action("pause")).build())
                .addAction(new Notification.Action.Builder(icon, "Skip", action("skip")).build());
        if (!paused && endsAt > 0) b.setUsesChronometer(true).setChronometerCountDown(true).setWhen(endsAt).setShowWhen(true);
        else b.setShowWhen(false);
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    private PendingIntent action(String a) {
        return PendingIntent.getService(this, a.hashCode(), new Intent(this, RunService.class).setAction(a),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public void onDestroy() {
        if (wake != null && wake.isHeld()) wake.release();
        if (me == this) me = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}

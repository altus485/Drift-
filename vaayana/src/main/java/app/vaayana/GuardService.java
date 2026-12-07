package app.vaayana;

import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.provider.Settings;

import java.util.Collections;
import java.util.Set;

/**
 * The guard. Uses Usage access to learn WHICH app is in front (never screen
 * content). If it is a locked app and no unlock window is active, it opens
 * Vaayana's maths gate on top (allowed by "Display over other apps").
 * Runs as a small foreground service with a quiet notification.
 */
public class GuardService extends Service {

    static final String CHANNEL = "guard";
    private Handler handler;
    private String foreground = "";
    private long lastGate = 0;
    private boolean usingUnlocked = false;

    static boolean usageGranted(Context c) {
        AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        if (ops == null) return false;
        int mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    static boolean ready(Context c) {
        return usageGranted(c) && Settings.canDrawOverlays(c);
    }

    static void startIfReady(Context c) {
        if (!ready(c)) return;
        try {
            c.startForegroundService(new Intent(c, GuardService.class));
        } catch (Exception ignored) { }
    }

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            boolean on = pm == null || pm.isInteractive();
            if (on && usageGranted(GuardService.this)) {
                String top = topPackage();
                if (top != null) foreground = top;
                check(foreground);
            }
            handler.postDelayed(this, on ? 800 : 4000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        startAsForeground();
        handler.post(loop);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Vaayana guard", NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("Keeps your locked apps locked");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Vaayana is on")
                .setContentText("Locked apps need maths and minutes")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private String topPackage() {
        UsageStatsManager usm = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) return null;
        long now = System.currentTimeMillis();
        UsageEvents events = usm.queryEvents(now - 15000, now);
        if (events == null) return null;
        UsageEvents.Event e = new UsageEvents.Event();
        String last = null;
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) last = e.getPackageName();
        }
        return last;
    }

    private void check(String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(getPackageName())) {
            usingUnlocked = false;
            return;
        }
        SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
        Set<String> locked = prefs.getStringSet("locked", Collections.emptySet());
        if (locked == null || !locked.contains(pkg)) {
            usingUnlocked = false;
            return;
        }
        long now = System.currentTimeMillis();
        if (now < prefs.getLong("until", 0)) {
            usingUnlocked = true;
            return;
        }
        if (now - lastGate < 2000) return;
        lastGate = now;
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("gate", pkg);
        i.putExtra("timeup", usingUnlocked);
        usingUnlocked = false;
        try { startActivity(i); } catch (Exception ignored) { }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (handler != null) handler.removeCallbacks(loop);
        super.onDestroy();
    }
}

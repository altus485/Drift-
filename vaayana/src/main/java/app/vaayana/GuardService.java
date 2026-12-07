package app.vaayana;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

import java.util.Collections;
import java.util.Set;

/**
 * The guard: watches only WHICH app comes to the front (never screen content).
 * If it is a locked app and there is no active unlock window, it opens
 * Vaayana's maths gate on top. It also ends an unlock window when time is up.
 */
public class GuardService extends AccessibilityService {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String foreground = "";
    private long lastGate = 0;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            check(foreground, true);
            handler.postDelayed(this, 10000);
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 10000);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence p = event.getPackageName();
        if (p == null) return;
        String pkg = p.toString();
        if (ignore(pkg)) return;
        foreground = pkg;
        check(pkg, false);
    }

    private boolean ignore(String pkg) {
        if (pkg.equals("com.android.systemui") || pkg.equals("android")) return true;
        String ime = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return ime != null && ime.startsWith(pkg + "/");
    }

    private void check(String pkg, boolean fromTimer) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(getPackageName())) return;
        SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
        Set<String> locked = prefs.getStringSet("locked", Collections.emptySet());
        if (locked == null || !locked.contains(pkg)) return;
        long now = System.currentTimeMillis();
        if (now < prefs.getLong("until", 0)) return;
        if (now - lastGate < 1500) return;
        lastGate = now;
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("gate", pkg);
        i.putExtra("timeup", fromTimer);
        try { startActivity(i); } catch (Exception ignored) { }
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }
}

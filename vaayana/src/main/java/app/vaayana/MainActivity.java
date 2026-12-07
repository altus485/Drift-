package app.vaayana;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.Manifest;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.provider.Telephony;
import android.util.Base64;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Vaayana: a calm home screen (launcher) + app locks + reading/writing rewards.
 * UI lives in assets/index.html. This activity is also the HOME app and the
 * "gate" that GuardService opens when a locked app comes to the front.
 */
public class MainActivity extends Activity implements SensorEventListener {

    static final String PREFS = "vaayana";
    private static final String DATA_FILE = "vaayana.json";
    private static final int REQ_PHOTO = 11;
    private static final String BG = "#f4eee0";

    private WebView web;
    private boolean pageReady = false;
    private String pendingGate = null;
    private boolean pendingTimeUp = false;
    private SensorManager sensors;
    private Boolean lastFace = null;
    private Uri photoUri = null;
    private final HashMap<String, String> iconCache = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor(BG));
        getWindow().setNavigationBarColor(Color.parseColor(BG));
        getWindow().getDecorView().setSystemUiVisibility(
                android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor(BG));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                if (pendingGate != null) {
                    sendGate(pendingGate, pendingTimeUp);
                    pendingGate = null;
                }
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor(BG));
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
                return WindowInsets.CONSUMED;
            });
        }
        setContentView(root);
        sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        handleIntent(getIntent());
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        String gate = i.getStringExtra("gate");
        if (gate != null) {
            boolean timeUp = i.getBooleanExtra("timeup", false);
            i.removeExtra("gate");
            if (pageReady) sendGate(gate, timeUp);
            else { pendingGate = gate; pendingTimeUp = timeUp; }
        } else if (pageReady && i.hasCategory(Intent.CATEGORY_HOME)) {
            js("vaayana.home()");
        }
    }

    private void sendGate(String pkg, boolean timeUp) {
        js("vaayana.gate(" + JSONObject.quote(pkg) + "," + timeUp + ")");
    }

    private void js(String code) {
        if (web != null) web.evaluateJavascript("window.vaayana&&" + code, null);
    }

    @Override
    public void onBackPressed() {
        // As a home screen, back never leaves Vaayana; it moves back inside the UI.
        js("vaayana.back()");
    }

    @Override
    protected void onResume() {
        super.onResume();
        GuardService.startIfReady(this);
        if (pageReady) js("vaayana.resume()");
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    // ---------------- face-down sensor ----------------
    @Override
    public void onSensorChanged(SensorEvent e) {
        float x = e.values[0], y = e.values[1], z = e.values[2];
        boolean face = z < -7.0f && Math.abs(x) < 4.5f && Math.abs(y) < 4.5f;
        if (lastFace == null || face != lastFace) {
            lastFace = face;
            js("vaayana.face(" + face + ")");
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    // ---------------- camera result ----------------
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PHOTO) return;
        if (resultCode == RESULT_OK && photoUri != null) {
            js("vaayana.photo(" + JSONObject.quote(photoUri.toString()) + ")");
        } else {
            if (photoUri != null) {
                try { getContentResolver().delete(photoUri, null, null); } catch (Exception ignored) { }
            }
            js("vaayana.photo('')");
        }
        photoUri = null;
    }

    private class Bridge {
        // ---------- data ----------
        @JavascriptInterface
        public synchronized String loadData() {
            File f = new File(getFilesDir(), DATA_FILE);
            if (!f.exists()) return null;
            try { return readAll(new FileInputStream(f)); } catch (Exception e) { return null; }
        }

        @JavascriptInterface
        public synchronized boolean saveData(String json) {
            File tmp = new File(getFilesDir(), DATA_FILE + ".tmp");
            File dst = new File(getFilesDir(), DATA_FILE);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            } catch (Exception e) { return false; }
            return tmp.renameTo(dst);
        }

        // ---------- apps ----------
        @JavascriptInterface
        public String listApps() {
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
            JSONArray arr = new JSONArray();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : ris) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                try {
                    JSONObject o = new JSONObject();
                    o.put("pkg", pkg);
                    o.put("label", String.valueOf(ri.loadLabel(pm)));
                    arr.put(o);
                } catch (Exception ignored) { }
            }
            return arr.toString();
        }

        @JavascriptInterface
        public String appIcon(String pkg) {
            synchronized (iconCache) {
                if (iconCache.containsKey(pkg)) return iconCache.get(pkg);
            }
            String out = "";
            try {
                Drawable d = getPackageManager().getApplicationIcon(pkg);
                int size = 112;
                Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                d.setBounds(0, 0, size, size);
                d.draw(c);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.PNG, 100, bo);
                out = "data:image/png;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
            } catch (Exception ignored) { }
            synchronized (iconCache) { iconCache.put(pkg, out); }
            return out;
        }

        @JavascriptInterface
        public boolean launch(String pkg) {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(i); return true; } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public String defaults() {
            JSONObject o = new JSONObject();
            PackageManager pm = getPackageManager();
            try {
                ResolveInfo dial = pm.resolveActivity(new Intent(Intent.ACTION_DIAL), PackageManager.MATCH_DEFAULT_ONLY);
                if (dial != null && dial.activityInfo != null) o.put("dialer", dial.activityInfo.packageName);
                String sms = Telephony.Sms.getDefaultSmsPackage(MainActivity.this);
                if (sms != null) o.put("sms", sms);
                ResolveInfo cam = pm.resolveActivity(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), PackageManager.MATCH_DEFAULT_ONLY);
                if (cam != null && cam.activityInfo != null) o.put("camera", cam.activityInfo.packageName);
            } catch (Exception ignored) { }
            return o.toString();
        }

        // ---------- locks (read by GuardService) ----------
        @JavascriptInterface
        public void setLocked(String json) {
            Set<String> set = new HashSet<>();
            try {
                JSONArray a = new JSONArray(json);
                for (int i = 0; i < a.length(); i++) set.add(a.getString(i));
            } catch (Exception ignored) { }
            prefs().edit().putStringSet("locked", set).apply();
        }

        @JavascriptInterface
        public void unlockFor(int minutes) {
            prefs().edit().putLong("until", System.currentTimeMillis() + minutes * 60000L).apply();
        }

        @JavascriptInterface
        public double unlockUntil() {
            return (double) prefs().getLong("until", 0);
        }

        @JavascriptInterface
        public void relock() {
            prefs().edit().putLong("until", 0).apply();
        }

        @JavascriptInterface
        public boolean guardOn() {
            return GuardService.ready(MainActivity.this);
        }

        @JavascriptInterface
        public String guardStatus() {
            JSONObject o = new JSONObject();
            try {
                o.put("usage", GuardService.usageGranted(MainActivity.this));
                o.put("overlay", Settings.canDrawOverlays(MainActivity.this));
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                o.put("battery", pm != null && pm.isIgnoringBatteryOptimizations(getPackageName()));
            } catch (Exception ignored) { }
            return o.toString();
        }

        @JavascriptInterface
        public void openUsageSettings() {
            open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }

        @JavascriptInterface
        public void openOverlaySettings() {
            open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        }

        @JavascriptInterface
        public void openBatterySettings() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 21);
                }
            });
            open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        }

        @JavascriptInterface
        public boolean isDefaultHome() {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
        }

        @JavascriptInterface
        public void openHomeSettings() {
            open(new Intent(Settings.ACTION_HOME_SETTINGS));
        }

        @JavascriptInterface
        public void openAppInfo() {
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }

        private void open(Intent i) {
            runOnUiThread(() -> {
                try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
                catch (Exception e0) {
                    try { startActivity(new Intent(i.getAction()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (Exception ignored) { }
                    try { startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
                }
            });
        }

        // ---------- reading session ----------
        @JavascriptInterface
        public void startSensor() {
            runOnUiThread(() -> {
                lastFace = null;
                Sensor acc = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (acc != null) sensors.registerListener(MainActivity.this, acc, SensorManager.SENSOR_DELAY_NORMAL);
            });
        }

        @JavascriptInterface
        public void stopSensor() {
            runOnUiThread(() -> { if (sensors != null) sensors.unregisterListener(MainActivity.this); });
        }

        @JavascriptInterface
        public void keepScreen(boolean on) {
            runOnUiThread(() -> {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                if (on) {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    lp.screenBrightness = 0.02f; // nearly dark while face down
                } else {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
                }
                getWindow().setAttributes(lp);
            });
        }

        // ---------- writing: photo of the page ----------
        @JavascriptInterface
        public void takePhoto() {
            runOnUiThread(() -> {
                try {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, "Vaayana_" + System.currentTimeMillis() + ".jpg");
                    v.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Vaayana");
                    photoUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                    Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    cam.putExtra(MediaStore.EXTRA_OUTPUT, photoUri);
                    cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivityForResult(cam, REQ_PHOTO);
                } catch (Exception e) {
                    photoUri = null;
                    js("vaayana.photo('')");
                }
            });
        }
    }

    @Override
    protected void onDestroy() {
        if (sensors != null) sensors.unregisterListener(this);
        if (web != null) web.destroy();
        super.onDestroy();
    }
}

package dev.ambient.launcher;

import android.accessibilityservice.AccessibilityService;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Accessibility service that:
 *  1. brings the Home key back to Ambient (by intercepting the key and, in any case,
 *     by sending the Amazon home away as soon as it shows up);
 *  2. applies the remote shortcuts chosen in "Keys";
 *  3. in "listening" mode passes the pressed keys to the Keys screen.
 */
public class GuardService extends AccessibilityService {
    static final String TAG = "Ambient";
    static final String AMAZON = "com.amazon.tv.launcher";
    static final String AMAZON_HOME = "com.amazon.tv.launcher.ui.HomeActivity_vNext";
    private static final long LONG_PRESS_MS = 600;

    interface KeyListener { void onKey(int keyCode); }

    static volatile GuardService instance;
    static volatile KeyListener listener;

    private final Handler h = new Handler(Looper.getMainLooper());
    private long homeDownAt = -1;
    private long lastRedirect;
    private NightDim dim;

    @Override protected void onServiceConnected() {
        instance = this;
        dim = new NightDim(this, h);
        dim.refresh(); // timer already set (service restarted or app updated)
        Log.i(TAG, "guard connected");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = e.getPackageName(), cls = e.getClassName();
        if (pkg == null || !AMAZON.contentEquals(pkg)) return;
        if (cls == null || !cls.toString().contains("HomeActivity")) return;   // profiles, settings and so on are let through
        if (!Prefs.replaceHome(this)) return;
        if (System.currentTimeMillis() < Prefs.amazonUntil(this)) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastRedirect < 1500) return;
        lastRedirect = now;
        Log.i(TAG, "Amazon home appeared: back to Ambient");
        goHome(this, true);
    }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        final int code = e.getKeyCode();
        final int action = e.getAction();

        // sleep timer warning: any key postpones by 30 minutes (and does not reach the app)
        if (warnView != null && action == KeyEvent.ACTION_DOWN && code != KeyEvent.KEYCODE_POWER) {
            swallowUp = code;
            h.post(() -> {
                Sleep.postpone(this);
                removeWarning();
                android.widget.Toast.makeText(this, L.t("Turning off later, at ") + Sleep.clock(Sleep.at(this)), android.widget.Toast.LENGTH_LONG).show();
            });
            return true;
        }
        if (swallowUp == code && action == KeyEvent.ACTION_UP) {
            swallowUp = -1;
            return true;
        }

        // Back while the Amazon page is "allowed" (full settings or Amazon home):
        // if a moment later we are no longer in the settings, return to Ambient.
        if (code == KeyEvent.KEYCODE_BACK && action == KeyEvent.ACTION_UP
                && System.currentTimeMillis() < Prefs.amazonUntil(this)) {
            h.removeCallbacks(settingsCheck);
            h.postDelayed(settingsCheck, 900);
        }

        if (code == KeyEvent.KEYCODE_HOME) {
            if (!Prefs.replaceHome(this)) return false;
            if (action == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) homeDownAt = e.getEventTime();
            } else if (action == KeyEvent.ACTION_UP) {
                long held = homeDownAt < 0 ? 0 : e.getEventTime() - homeDownAt;
                homeDownAt = -1;
                lastRedirect = SystemClock.uptimeMillis();
                if (held >= LONG_PRESS_MS) h.post(() -> openStatus(this));
                else h.post(() -> goHome(this, false));
            }
            return true;
        }

        if (isReserved(code)) return false;

        KeyListener l = listener;
        if (l != null) {
            if (action == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                h.post(() -> {
                    KeyListener now = listener;
                    if (now != null) now.onKey(code);
                });
            }
            return true;
        }

        final String a = Prefs.keyAction(this, code);
        if (a == null) return false;
        if (action == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) h.post(() -> perform(this, a));
        return true;
    }

    private final Runnable settingsCheck = () -> {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            CharSequence pkg = root.getPackageName();
            if (pkg == null || !AMAZON.contentEquals(pkg)) return;
            boolean inSettings = !root.findAccessibilityNodeInfosByText("La mia Fire TV").isEmpty()
                    || !root.findAccessibilityNodeInfosByText("My Fire TV").isEmpty();
            if (!inSettings) {
                Log.i(TAG, "left the settings: back to Ambient");
                Prefs.setAmazonUntil(this, 0);
                goHome(this, true);
            }
        } finally {
            root.recycle();
        }
    };

    /** Keys that are never touched: navigation, volume, power. */
    static boolean isReserved(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_SLEEP:
            case KeyEvent.KEYCODE_WAKEUP:
                return true;
            default:
                return false;
        }
    }

    static void perform(Context c, String a) {
        if (a.equals("home")) goHome(c, false);
        else if (a.equals("status")) openStatus(c);
        else if (a.equals("sleep")) sleep(c);
        else if (a.startsWith("app:")) Apps.launch(c, a.substring(4));
    }

    static String describe(Context c, String a) {
        if (a == null) return L.t("None");
        if (a.equals("home")) return L.t("Open Ambient");
        if (a.equals("status")) return L.t("Status panel");
        if (a.equals("sleep")) return "Standby";
        if (a.startsWith("app:")) return L.t("Open ") + Apps.label(c, a.substring(4));
        return a;
    }

    /**
     * Brings Ambient to the front.
     * viaAlarm: once the Amazon home has appeared, Android blocks activity starts from the
     * background for ~5 s. A PendingIntent sent by AlarmManager starts right away instead
     * (needs alarm_manager_constants min_futurity=0, set by install.ps1).
     */
    static void goHome(Context c, boolean viaAlarm) {
        Intent i = new Intent(c, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (viaAlarm) {
            PendingIntent pi = PendingIntent.getActivity(c, 7, i, PendingIntent.FLAG_UPDATE_CURRENT);
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                am.setExact(AlarmManager.RTC_WAKEUP, System.currentTimeMillis(), pi);
                return;
            }
        }
        try {
            c.startActivity(i);
        } catch (Exception ex) {
            Log.w(TAG, "goHome", ex);
        }
    }

    static void openStatus(Context c) {
        try {
            c.startActivity(new Intent(c, StatusActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ex) {
            Log.w(TAG, "openStatus", ex);
        }
    }

    /** Standby, like the power key (API 28: GLOBAL_ACTION_LOCK_SCREEN). */
    static boolean sleep(Context c) {
        GuardService s = instance;
        return s != null && s.performGlobalAction(8);
    }

    /** Opens the Amazon home and leaves it alone for 10 minutes. */
    static void openAmazonHome(Context c) {
        Prefs.setAmazonUntil(c, System.currentTimeMillis() + 10 * 60 * 1000L);
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN)
                    .setClassName(AMAZON, AMAZON_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ex) {
            Log.w(TAG, "openAmazonHome", ex);
        }
    }

    /** The full settings page (it lives inside the Amazon home): leaves it alone for 10 minutes. */
    static void openAmazonSettings(Context c) {
        Prefs.setAmazonUntil(c, System.currentTimeMillis() + 10 * 60 * 1000L);
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN)
                    .setClassName(AMAZON, AMAZON + ".ui.SettingsActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ex) {
            Log.w(TAG, "openAmazonSettings", ex);
        }
    }

    // ---------- dim light while the timer runs ----------

    static void refreshDim() {
        GuardService s = instance;
        if (s != null) s.h.post(() -> { if (s.dim != null) s.dim.refresh(); });
    }

    static void previewDim(int level) {
        GuardService s = instance;
        if (s != null) s.h.post(() -> { if (s.dim != null) s.dim.preview(level); });
    }

    // ---------- sleep timer warning ----------

    private android.view.View warnView;
    private TextView warnTitle;
    private int swallowUp = -1;
    private long warnAt;

    private final Runnable warnTick = new Runnable() {
        @Override public void run() {
            if (warnView == null) return;
            long left = Math.max(0, (warnAt - System.currentTimeMillis() + 999) / 1000);
            warnTitle.setText(L.t("TV turns off in ") + left + " s");
            if (left > 0) h.postDelayed(this, 1000);
        }
    };

    static void showSleepWarning(long at) {
        GuardService s = instance;
        if (s != null) s.h.post(() -> s.addWarning(at));
    }

    static void hideSleepWarning() {
        GuardService s = instance;
        if (s != null) s.h.post(s::removeWarning);
    }

    private void addWarning(long at) {
        removeWarning();
        warnAt = at;
        LinearLayout box = Ui.vertical(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(Ui.panel(this));
        int p = Ui.dp(this, 22);
        box.setPadding(p + Ui.dp(this, 10), p, p + Ui.dp(this, 10), p);
        warnTitle = Ui.text(this, "", 22, Ui.WHITE, Ui.LIGHT);
        box.addView(warnTitle);
        TextView sub = Ui.text(this, L.t("Press any key to postpone by ") + Sleep.POSTPONE_MIN + L.t(" minutes"),
                14, NowPlayingView.ORCHID, Ui.REGULAR);
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.topMargin = Ui.dp(this, 6);
        box.addView(sub, lp);

        WindowManager.LayoutParams wl = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        wl.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        wl.y = Ui.dp(this, 48);
        try {
            ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(box, wl);
            warnView = box;
            h.post(warnTick);
        } catch (Exception ex) {
            Log.w(TAG, "sleep notice", ex);
        }
    }

    private void removeWarning() {
        h.removeCallbacks(warnTick);
        if (warnView == null) return;
        try {
            ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(warnView);
        } catch (Exception ignored) { }
        warnView = null;
    }

    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        instance = null;
        removeWarning();
        if (dim != null) dim.remove();
        super.onDestroy();
    }
}

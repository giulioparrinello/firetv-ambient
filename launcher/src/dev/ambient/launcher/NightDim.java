package dev.ambient.launcher;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;

/**
 * Dim light: while the sleep timer runs, lays a dark, warm veil over the whole screen (home,
 * YouTube, films) that grows stronger in the last half hour. It takes neither focus nor keys.
 * The stick cannot control the TV's backlight: only the picture changes.
 */
final class NightDim {
    /** Very dark amber brown: lowers white and above all blue, without lifting black too much. */
    private static final int TINT = 0xFF2A1000;
    /** Veil opacity per level: at the start and at the end. 0 = off. */
    private static final float[] START = {0f, 0.25f, 0.40f, 0.55f};
    private static final float[] END = {0f, 0.38f, 0.56f, 0.70f};
    private static final long RAMP_MS = 30 * 60_000L;
    static final int DEFAULT_LEVEL = 2;

    private final Context c;
    private final Handler h;
    private View veil;

    NightDim(Context c, Handler h) {
        this.c = c;
        this.h = h;
    }

    static int level(Context c) {
        return Math.max(0, Math.min(START.length - 1, Prefs.get(c).getInt("sleep_dim", DEFAULT_LEVEL)));
    }

    static void setLevel(Context c, int level) {
        Prefs.get(c).edit().putInt("sleep_dim", level).apply();
    }

    static int nextLevel(int level) { return (level + 1) % START.length; }

    static String levelName(int level) {
        switch (level) {
            case 0: return "no";
            case 1: return L.t("low");
            case 3: return L.t("high");
            default: return L.t("medium");
        }
    }

    static float opacity(int level, long leftMs) {
        float p = 1f - Math.max(0, Math.min(RAMP_MS, leftMs)) / (float) RAMP_MS;
        return START[level] + (END[level] - START[level]) * p;
    }

    private final Runnable tick = this::refresh;

    /** Aligns the veil with the timer: shows, updates or removes it. */
    void refresh() {
        h.removeCallbacks(tick);
        long at = Sleep.at(c);
        int level = level(c);
        if (at == 0 || level == 0) {
            fadeTo(0f, 600);
            return;
        }
        fadeTo(opacity(level, at - System.currentTimeMillis()), 2500);
        h.postDelayed(tick, 60_000);
    }

    /** Preview while choosing the level on the timer screen. */
    void preview(int level) {
        h.removeCallbacks(tick);
        fadeTo(START[level], 350);
    }

    private void fadeTo(float alpha, long ms) {
        if (veil == null) {
            if (alpha == 0f) return;
            View v = new View(c);
            v.setBackgroundColor(TINT);
            v.setAlpha(0f);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            try {
                wm().addView(v, lp);
                veil = v;
            } catch (Exception e) {
                Log.w(GuardService.TAG, "night dim", e);
                return;
            }
        }
        final View v = veil;
        v.animate().cancel();
        v.animate().alpha(alpha).setDuration(ms).withEndAction(() -> {
            if (alpha == 0f && veil == v) remove();
        }).start();
    }

    void remove() {
        h.removeCallbacks(tick);
        if (veil == null) return;
        try { wm().removeView(veil); } catch (Exception ignored) { }
        veil = null;
    }

    private WindowManager wm() { return (WindowManager) c.getSystemService(Context.WINDOW_SERVICE); }
}

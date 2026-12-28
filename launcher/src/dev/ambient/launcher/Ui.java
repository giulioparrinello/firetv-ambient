package dev.ambient.launcher;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;


/** Small visual building blocks: glass, texts, buttons. */
final class Ui {
    private Ui() {}

    static final Typeface THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    static final int WHITE = 0xFFFFFFFF;
    static final int TEXT = 0xE6FFFFFF;
    static final int TEXT_SOFT = 0xB3FFFFFF;
    static final int TEXT_FAINT = 0x80FFFFFF;
    static final int INK = 0xFF0B0E1A;
    static final int AMBER = 0xFFFFB45A;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable round(Context c, float radiusDp, int fill, int stroke, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, radiusDp));
        g.setColor(fill);
        if (stroke != 0) g.setStroke(Math.max(1, dp(c, strokeDp)), stroke);
        return g;
    }

    /** Light glass over the ambient background. */
    static GradientDrawable glass(Context c, float radiusDp) {
        return round(c, radiusDp, 0x1CFFFFFF, 0x2EFFFFFF, 1);
    }

    static GradientDrawable glassFocused(Context c, float radiusDp) {
        return round(c, radiusDp, 0x30FFFFFF, 0x99FFFFFF, 1.5f);
    }

    /** Dark, almost opaque glass: for panels that appear above another app. */
    static GradientDrawable panel(Context c) {
        return round(c, 28, 0xEB0F1324, 0x2EFFFFFF, 1);
    }

    static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        return t;
    }

    static TextView label(Context c, String s) {
        TextView t = text(c, s.toUpperCase(L.locale()), 11, 0x8CFFFFFF, MEDIUM);
        t.setLetterSpacing(0.18f);
        return t;
    }

    /** Pill button: glass at rest, solid white when focused. */
    static TextView chip(Context c, String s, View.OnClickListener l) {
        final TextView t = text(c, s, 15, TEXT, REGULAR);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        int ph = dp(c, 22), pv = dp(c, 11);
        t.setPadding(ph, pv, ph, pv);
        final GradientDrawable off = round(c, 24, 0x1AFFFFFF, 0x2EFFFFFF, 1);
        final GradientDrawable on = round(c, 24, 0xF2FFFFFF, 0, 0);
        t.setBackground(off);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(l);
        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(has ? on : off);
            t.setTextColor(has ? INK : TEXT);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(140).start();
        });
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    static LinearLayout.LayoutParams wrap() {
        return lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout vertical(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout horizontal(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(0x24FFFFFF);
        return v;
    }

    static int withAlpha(int color, float a) {
        return (Math.round(Math.max(0f, Math.min(1f, a)) * 255) << 24) | (color & 0x00FFFFFF);
    }

    static String mb(long mb) {
        return mb >= 1024 ? String.format(L.locale(), "%.1f GB", mb / 1024f) : mb + " MB";
    }
}

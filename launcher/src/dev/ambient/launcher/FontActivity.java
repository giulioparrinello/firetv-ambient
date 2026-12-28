package dev.ambient.launcher;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;

/** Clock font picker for the remote: each card shows the time in that font. */
public class FontActivity extends Activity {
    private static final int COLS = 5;

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> finish());

        LinearLayout panel = Ui.vertical(this);
        panel.setBackground(Ui.panel(this));
        panel.setPadding(dp(30), dp(24), dp(30), dp(26));
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panel.setClickable(true);
        root.addView(panel, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        LinearLayout head = Ui.horizontal(this);
        head.setGravity(Gravity.BOTTOM);
        head.addView(Ui.text(this, L.t("Clock font"), 26, Ui.WHITE, Ui.LIGHT));
        head.addView(new View(this), Ui.lp(0, 1, 1f));
        head.addView(Ui.text(this, L.t("OK to choose  ·  Back to close"), 12, Ui.TEXT_FAINT, Ui.REGULAR));
        panel.addView(head, Ui.lp(-1, -2));
        View div = Ui.divider(this);
        LinearLayout.LayoutParams dl = Ui.lp(-1, 1);
        dl.setMargins(0, dp(14), 0, dp(10));
        panel.addView(div, dl);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(COLS);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        panel.addView(grid);

        String now = new SimpleDateFormat("HH:mm", L.locale()).format(new Date());
        String current = ClockFonts.current(this);
        View focus = null;
        for (String[] f : ClockFonts.ALL) {
            View card = card(f[0], f[1], now, f[0].equals(current));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = dp(150);
            lp.height = dp(96);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            grid.addView(card, lp);
            if (f[0].equals(current) || focus == null && f == ClockFonts.ALL[0]) focus = card;
        }
        setContentView(root);
        if (focus != null) focus.requestFocus();
    }

    private View card(String name, String label, String time, boolean inUse) {
        final LinearLayout c = Ui.vertical(this);
        c.setGravity(Gravity.CENTER);
        final GradientDrawable off = Ui.round(this, 14, 0x14FFFFFF, inUse ? 0xCCA78BFA : 0x24FFFFFF, inUse ? 1.5f : 1f);
        final GradientDrawable on = Ui.round(this, 14, 0x33FFFFFF, 0xF2FFFFFF, 2f);
        c.setBackground(off);
        c.setFocusable(true);
        c.setClickable(true);

        TextView t = Ui.text(this, time, 34, Ui.WHITE, ClockFonts.load(this, name));
        t.setIncludeFontPadding(false);
        t.setMaxLines(1);
        t.setGravity(Gravity.CENTER);
        t.setAutoSizeTextTypeUniformWithConfiguration(18, 34, 1, TypedValue.COMPLEX_UNIT_SP);
        c.addView(t, Ui.lp(-1, dp(44)));
        TextView n = Ui.text(this, inUse ? label + L.t("  ·  in use") : label, 10, inUse ? NowPlayingView.VIOLET : Ui.TEXT_SOFT, Ui.REGULAR);
        n.setSingleLine(true);
        n.setGravity(Gravity.CENTER);
        n.setPadding(dp(6), dp(6), dp(6), 0);
        c.addView(n, Ui.lp(-1, -2));

        c.setOnFocusChangeListener((v, has) -> {
            c.setBackground(has ? on : off);
            v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).translationZ(has ? dp(10) : 0).setDuration(140).start();
        });
        c.setOnClickListener(v -> {
            Prefs.get(this).edit().putString("clock_font", name).apply();
            finish(); // the home applies it in onResume
        });
        return c;
    }
}

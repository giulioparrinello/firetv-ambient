package dev.ambient.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Choose when to switch off: ◀ ▶ changes the duration, OK starts it. Turns off stick and TV. */
public class SleepActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private int idx;
    private TextView value, when, status, dim;
    private View cancel;

    private int dp(float v) { return Ui.dp(this, v); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            h.postDelayed(this, 15_000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        idx = nearest(Sleep.lastMinutes(this));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> finish());

        LinearLayout body = Ui.vertical(this);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setBackground(Ui.panel(this));
        body.setPadding(dp(44), dp(30), dp(44), dp(28));
        body.setClickable(true);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        root.addView(body, new FrameLayout.LayoutParams(dp(600), -2, Gravity.CENTER));

        TextView label = Ui.text(this, L.t("SLEEP TIMER"), 11, NowPlayingView.ORCHID, Ui.MEDIUM);
        label.setLetterSpacing(0.16f);
        body.addView(label, Ui.wrap());
        status = Ui.text(this, "", 13, Ui.TEXT_SOFT, Ui.REGULAR);
        body.addView(status, m(Ui.wrap(), 0, 6, 0, 0));

        // value: ◀ 2 h ▶, takes focus and changes with left/right
        LinearLayout row = Ui.horizontal(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView less = Ui.text(this, "◀", 18, Ui.TEXT_FAINT, Ui.REGULAR);
        TextView more = Ui.text(this, "▶", 18, Ui.TEXT_FAINT, Ui.REGULAR);
        value = Ui.text(this, "", 54, Ui.WHITE, Ui.THIN);
        value.setGravity(Gravity.CENTER);
        value.setIncludeFontPadding(false);
        value.setPadding(dp(26), dp(8), dp(26), dp(10));
        value.setBackground(Ui.glass(this, 20));
        value.setFocusable(true);
        value.setClickable(true);
        value.setOnClickListener(v -> start());
        value.setOnFocusChangeListener((v, has) -> {
            value.setBackground(has ? Ui.glassFocused(this, 20) : Ui.glass(this, 20));
            less.setTextColor(has ? Ui.WHITE : Ui.TEXT_FAINT);
            more.setTextColor(has ? Ui.WHITE : Ui.TEXT_FAINT);
        });
        value.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) { step(-1); return true; }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { step(1); return true; }
            return false;
        });
        row.addView(less);
        row.addView(value, m(Ui.lp(dp(300), -2), 18, 0, 18, 0));
        row.addView(more);
        body.addView(row, m(Ui.wrap(), 0, 22, 0, 0));

        when = Ui.text(this, "", 15, Ui.TEXT_SOFT, Ui.LIGHT);
        body.addView(when, m(Ui.wrap(), 0, 12, 0, 0));

        // shortcuts
        LinearLayout presets = Ui.horizontal(this);
        presets.setClipChildren(false);
        int[] quick = {30, 60, 90, 120, 180};
        for (int i = 0; i < quick.length; i++) {
            final int min = quick[i];
            View c = Ui.chip(this, Sleep.duration(min), v -> {
                idx = nearest(min);
                refresh();
                value.requestFocus();
            });
            presets.addView(c, m(Ui.wrap(), i == 0 ? 0 : 8, 0, 0, 0));
        }
        body.addView(presets, m(Ui.wrap(), 0, 22, 0, 0));

        LinearLayout actions = Ui.horizontal(this);
        actions.setClipChildren(false);
        View go = Ui.chip(this, L.t("Start"), v -> start());
        actions.addView(go);
        cancel = Ui.chip(this, L.t("Cancel timer"), v -> {
            Sleep.cancel(this);
            finish();
        });
        actions.addView(cancel, m(Ui.wrap(), 10, 0, 0, 0));
        body.addView(actions, m(Ui.wrap(), 0, 14, 0, 0));

        // dim light: OK changes the level and shows it at once on the whole screen
        dim = Ui.chip(this, dimLabel(), v -> {
            int next = NightDim.nextLevel(NightDim.level(this));
            NightDim.setLevel(this, next);
            dim.setText(dimLabel());
            GuardService.previewDim(next);
        });
        body.addView(dim, m(Ui.wrap(), 0, 14, 0, 0));

        TextView hint = Ui.text(this, L.t("◀ ▶  change time      OK  start      Back  close"), 11, Ui.TEXT_FAINT, Ui.REGULAR);
        body.addView(hint, m(Ui.wrap(), 0, 20, 0, 0));

        setContentView(root);
        refresh();
        value.requestFocus();
    }

    @Override protected void onStart() {
        super.onStart();
        h.post(tick);
    }

    @Override protected void onStop() {
        super.onStop();
        h.removeCallbacks(tick);
        GuardService.refreshDim(); // end of the preview: only the timer counts
    }

    private String dimLabel() { return L.t("Dim light: ") + NightDim.levelName(NightDim.level(this)); }

    private void step(int d) {
        idx = Math.max(0, Math.min(Sleep.STEPS.length - 1, idx + d));
        refresh();
    }

    private void refresh() {
        int min = Sleep.STEPS[idx];
        value.setText(Sleep.duration(min));
        when.setText(L.t("Stick and TV turn off at ") + Sleep.clock(System.currentTimeMillis() + min * 60_000L));
        long at = Sleep.at(this);
        if (at > 0) {
            int left = (int) Math.ceil((at - System.currentTimeMillis()) / 60_000.0);
            status.setText(L.t("Active: turning off at ") + Sleep.clock(at) + L.t("  ·  in ") + Sleep.duration(left));
            status.setTextColor(NowPlayingView.VIOLET);
            cancel.setVisibility(View.VISIBLE);
        } else {
            status.setText(L.t("No timer set"));
            status.setTextColor(Ui.TEXT_FAINT);
            cancel.setVisibility(View.GONE);
        }
    }

    private void start() {
        int min = Sleep.STEPS[idx];
        Sleep.start(this, min);
        android.widget.Toast.makeText(this, L.t("Turning off at ") + Sleep.clock(Sleep.at(this)),
                android.widget.Toast.LENGTH_SHORT).show();
        finish();
    }

    private static int nearest(int min) {
        int best = 0;
        for (int i = 0; i < Sleep.STEPS.length; i++) {
            if (Math.abs(Sleep.STEPS[i] - min) < Math.abs(Sleep.STEPS[best] - min)) best = i;
        }
        return best;
    }

    private LinearLayout.LayoutParams m(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }
}

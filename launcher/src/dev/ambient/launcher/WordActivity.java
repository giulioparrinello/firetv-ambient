package dev.ambient.launcher;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;

/** The full word of the day: etymology, meanings, example. Left/right = nearby days. */
public class WordActivity extends Activity {
    private LinearLayout body;
    private int offset;

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> finish());

        body = Ui.vertical(this);
        body.setBackground(Ui.panel(this));
        body.setPadding(dp(44), dp(34), dp(44), dp(30));
        body.setClickable(true);
        body.setOnClickListener(v -> finish());
        root.addView(body, new FrameLayout.LayoutParams(dp(720), -2, Gravity.CENTER));
        setContentView(root);
        show();
    }

    private void show() {
        body.removeAllViews();
        Words.Entry e = Words.forDay(this, Words.today() + offset);
        if (e == null) {
            body.addView(Ui.text(this, L.t("Word list not found"), 16, Ui.TEXT, Ui.REGULAR));
            return;
        }
        String when;
        if (offset == 0) when = L.t("today");
        else if (offset == -1) when = L.t("yesterday");
        else if (offset == 1) when = L.t("tomorrow");
        else when = new SimpleDateFormat("EEEE d MMMM", L.locale())
                .format(new Date(System.currentTimeMillis() + offset * 86_400_000L));
        TextView label = Ui.text(this, (L.t("Word of the day  ·  ") + when).toUpperCase(L.locale()), 11, NowPlayingView.ORCHID, Ui.MEDIUM);
        label.setLetterSpacing(0.16f);
        body.addView(label);

        TextView word = Ui.text(this, e.word, 50, Ui.WHITE, Words.SERIF);
        word.setIncludeFontPadding(false);
        body.addView(word, m(Ui.wrap(), 0, 14, 0, 0));

        TextView meta = Ui.text(this, e.etym.isEmpty() ? e.gram : e.gram + "   ·   " + e.etym, 14, Ui.TEXT_SOFT, Words.SERIF_ITALIC);
        body.addView(meta, m(Ui.lp(-1, -2), 0, 10, 0, 0));

        body.addView(Ui.divider(this), m(Ui.lp(-1, 1), 0, 20, 0, 16));

        for (int i = 0; i < e.meanings.size(); i++) {
            LinearLayout row = Ui.horizontal(this);
            TextView n = Ui.text(this, String.valueOf(i + 1), 15, NowPlayingView.VIOLET, Ui.MEDIUM);
            row.addView(n, Ui.lp(dp(24), -2));
            TextView t = Ui.text(this, e.meanings.get(i), 17, Ui.TEXT, Ui.LIGHT);
            t.setLineSpacing(dp(3), 1f);
            row.addView(t, Ui.lp(0, -2, 1f));
            body.addView(row, m(Ui.lp(-1, -2), 0, i == 0 ? 0 : 12, 0, 0));
        }

        if (e.example != null && !e.example.isEmpty()) {
            LinearLayout ex = Ui.horizontal(this);
            android.view.View bar = new android.view.View(this);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{NowPlayingView.ORCHID, NowPlayingView.VIOLET});
            g.setCornerRadius(dp(2));
            bar.setBackground(g);
            ex.addView(bar, Ui.lp(dp(3), -1));
            TextView t = Ui.text(this, e.example, 15, Ui.TEXT_SOFT, Words.SERIF_ITALIC);
            t.setPadding(dp(14), dp(2), 0, dp(2));
            ex.addView(t, Ui.lp(0, -2, 1f));
            body.addView(ex, m(Ui.lp(-1, -2), 0, 22, 0, 0));
        }

        TextView hint = Ui.text(this, L.t("◀ ▶  other days      OK  close"), 11, Ui.TEXT_FAINT, Ui.REGULAR);
        body.addView(hint, m(Ui.wrap(), 0, 26, 0, 0));
    }

    private LinearLayout.LayoutParams m(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (offset > -30) { offset--; show(); }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (offset < 30) { offset++; show(); }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                finish();
                return true;
        }
        return super.onKeyDown(code, ev);
    }
}

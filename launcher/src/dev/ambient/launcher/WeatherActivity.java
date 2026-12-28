package dev.ambient.launcher;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;


/** Full weather: now, the sun's arc, next 12 hours, next days. */
public class WeatherActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout body;

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> finish());
        body = Ui.vertical(this);
        body.setBackground(Ui.panel(this));
        body.setPadding(dp(40), dp(24), dp(40), dp(20));
        body.setClickable(true);
        body.setOnClickListener(v -> finish());
        root.addView(body, new FrameLayout.LayoutParams(dp(860), -2, Gravity.CENTER));
        setContentView(root);

        show(Weather.parse(Prefs.weatherJson(this)));
        // data older than 10 minutes: refresh in the background and redraw
        if (System.currentTimeMillis() - Prefs.weatherTs(this) > 10 * 60 * 1000L) {
            final Context app = getApplicationContext();
            new Thread(() -> {
                String json = Weather.fetchJson(Prefs.lat(app), Prefs.lon(app));
                if (json == null) return;
                Prefs.setWeather(app, json, System.currentTimeMillis());
                h.post(() -> { if (!isFinishing()) show(Weather.parse(json)); });
            }, "weather").start();
        }
    }

    private void show(Weather.Forecast f) {
        body.removeAllViews();
        String city = Prefs.city(this);
        if (f == null) {
            body.addView(Ui.text(this, L.t("Loading weather…"), 18, Ui.TEXT, Ui.LIGHT));
            body.addView(Ui.text(this, city, 13, Ui.TEXT_FAINT, Ui.REGULAR), m(Ui.wrap(), 0, 6, 0, 0));
            return;
        }
        TextView label = Ui.text(this, (city + L.t("  ·  updated at ") + f.updated).toUpperCase(L.locale()), 11, 0xFFFFD36E, Ui.MEDIUM);
        label.setLetterSpacing(0.16f);
        body.addView(label);

        // ---- now ----
        LinearLayout now = Ui.horizontal(this);
        now.setGravity(Gravity.CENTER_VERTICAL);
        WeatherIcon icon = new WeatherIcon(this);
        icon.set(Weather.iconCode(f), f.day);
        now.addView(icon, Ui.lp(dp(84), dp(84)));
        TextView temp = Ui.text(this, f.temp + "°", 60, Ui.WHITE, Ui.THIN);
        temp.setIncludeFontPadding(false);
        now.addView(temp, m(Ui.wrap(), 18, 0, 0, 0));
        LinearLayout desc = Ui.vertical(this);
        desc.addView(Ui.text(this, Weather.describe(f.code), 20, Ui.WHITE, Ui.LIGHT));
        desc.addView(Ui.text(this, "Max " + f.max + "°   Min " + f.min + "°", 14, Ui.TEXT_SOFT, Ui.REGULAR), m(Ui.wrap(), 0, 4, 0, 0));
        desc.addView(Ui.text(this, L.t("Feels like ") + f.feels + L.t("°  ·  Humidity ") + f.humidity + L.t("%  ·  Wind ") + f.wind + " km/h",
                13, Ui.TEXT_FAINT, Ui.REGULAR), m(Ui.wrap(), 0, 4, 0, 0));
        if (f.rainAt != null) {
            desc.addView(Ui.text(this, L.t("Rain likely around ") + f.rainAt + " (" + f.rainPop + "%)",
                    13, 0xFF9CCBFF, Ui.MEDIUM), m(Ui.wrap(), 0, 4, 0, 0));
        }
        now.addView(desc, m(Ui.lp(0, -2, 1f), 22, 0, 0, 0));
        SunArcView sun = new SunArcView(this);
        sun.set(f.sunriseMs, f.sunsetMs, f.sunrise, f.sunset);
        now.addView(sun, Ui.lp(dp(220), dp(96)));
        body.addView(now, m(Ui.lp(-1, -2), 0, 8, 0, 0));

        // ---- next hours ----
        body.addView(Ui.divider(this), m(Ui.lp(-1, 1), 0, 12, 0, 10));
        body.addView(Ui.label(this, L.t("Next hours")));
        LinearLayout hours = Ui.horizontal(this);
        for (Weather.Hour x : f.hours) {
            hours.addView(cell(x.label, x.code, x.day, x.temp + "°", null, x.pop, 22), Ui.lp(0, -2, 1f));
        }
        body.addView(hours, m(Ui.lp(-1, -2), 0, 8, 0, 0));

        // ---- next days ----
        body.addView(Ui.divider(this), m(Ui.lp(-1, 1), 0, 6, 0, 10));
        body.addView(Ui.label(this, L.t("Next days")));
        LinearLayout days = Ui.horizontal(this);
        for (Weather.Day x : f.days) {
            days.addView(cell(x.label, x.code, true, x.max + "°", x.min + "°", x.pop, 28), Ui.lp(0, -2, 1f));
        }
        body.addView(days, m(Ui.lp(-1, -2), 0, 8, 0, 0));

        TextView hint = Ui.text(this, L.t("Data by Open-Meteo      OK  close"), 11, Ui.TEXT_FAINT, Ui.REGULAR);
        body.addView(hint, m(Ui.wrap(), 0, 10, 0, 0));
    }

    private View cell(String top, int code, boolean day, String main, String sub, int pop, int iconDp) {
        LinearLayout c = Ui.vertical(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.addView(Ui.text(this, top, 12, Ui.TEXT_SOFT, Ui.REGULAR), Ui.wrap());
        WeatherIcon i = new WeatherIcon(this);
        i.set(code, day);
        c.addView(i, m(Ui.lp(dp(iconDp), dp(iconDp)), 0, 5, 0, 3));
        LinearLayout t = Ui.horizontal(this);
        t.addView(Ui.text(this, main, 15, Ui.WHITE, Ui.REGULAR));
        if (sub != null) t.addView(Ui.text(this, "  " + sub, 14, Ui.TEXT_FAINT, Ui.REGULAR));
        c.addView(t, Ui.wrap());
        TextView p = Ui.text(this, pop >= 20 ? pop + "%" : " ", 11, 0xFF7FB8FF, Ui.REGULAR);
        c.addView(p, m(Ui.wrap(), 0, 2, 0, 0));
        return c;
    }

    private LinearLayout.LayoutParams m(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            finish();
            return true;
        }
        return super.onKeyDown(code, ev);
    }
}

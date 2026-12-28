package dev.ambient.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Hand-drawn weather icons (no emoji: on the stick they are small and inconsistent). */
final class WeatherIcon extends View {
    private static final int SUN = 0xFFFFC94D, MOON = 0xFFE6E1FF, CLOUD = 0xF2EEF1F8, CLOUD_BACK = 0x99B9C0D4,
            CLOUD_DARK = 0xFFA9B0C4, DROP = 0xFF7FB8FF, BOLT = 0xFFFFC94D;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int code = 3;
    private boolean day = true;

    WeatherIcon(Context c) {
        super(c);
    }

    void set(int code, boolean day) {
        if (code == this.code && day == this.day) return;
        this.code = code;
        this.day = day;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight());
        draw(c, p, Weather.kind(code), day, getWidth() / 2f, getHeight() / 2f, s / 2f);
    }

    static void draw(Canvas c, Paint p, int kind, boolean day, float cx, float cy, float r) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        switch (kind) {
            case Weather.CLEAR:
                if (day) sun(c, p, cx, cy, r); else moon(c, p, cx, cy, r);
                break;
            case Weather.PARTLY:
                if (day) sun(c, p, cx - r * 0.28f, cy - r * 0.26f, r * 0.72f);
                else moon(c, p, cx - r * 0.26f, cy - r * 0.26f, r * 0.72f);
                cloud(c, p, cx + r * 0.1f, cy + r * 0.16f, r * 0.82f, CLOUD);
                break;
            case Weather.CLOUDY:
                cloud(c, p, cx + r * 0.22f, cy - r * 0.2f, r * 0.62f, CLOUD_BACK);
                cloud(c, p, cx - r * 0.06f, cy + r * 0.1f, r * 0.86f, CLOUD);
                break;
            case Weather.FOG:
                cloud(c, p, cx, cy - r * 0.2f, r * 0.8f, CLOUD_BACK);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(r * 0.11f);
                p.setColor(CLOUD);
                c.drawLine(cx - r * 0.7f, cy + r * 0.38f, cx + r * 0.55f, cy + r * 0.38f, p);
                c.drawLine(cx - r * 0.5f, cy + r * 0.66f, cx + r * 0.72f, cy + r * 0.66f, p);
                break;
            case Weather.DRIZZLE:
            case Weather.RAIN:
            case Weather.SNOW:
            case Weather.STORM: {
                boolean storm = kind == Weather.STORM;
                cloud(c, p, cx, cy - r * 0.24f, r * 0.86f, storm ? CLOUD_DARK : CLOUD);
                float top = cy + r * 0.36f;
                if (kind == Weather.RAIN || kind == Weather.DRIZZLE) {
                    p.setColor(DROP);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeWidth(r * (kind == Weather.RAIN ? 0.1f : 0.08f));
                    float len = kind == Weather.RAIN ? r * 0.34f : r * 0.14f;
                    for (int i = -1; i <= 1; i++) {
                        float x = cx + i * r * 0.36f;
                        float y = top + (i == 0 ? r * 0.12f : 0);
                        c.drawLine(x, y, x - len * 0.35f, y + len, p);
                    }
                } else if (kind == Weather.SNOW) {
                    p.setColor(0xFFFFFFFF);
                    for (int i = -1; i <= 1; i++) {
                        float x = cx + i * r * 0.36f;
                        float y = top + r * 0.16f + (i == 0 ? r * 0.16f : 0);
                        c.drawCircle(x, y, r * 0.08f, p);
                    }
                } else {
                    Path b = new Path();
                    b.moveTo(cx + r * 0.08f, top - r * 0.08f);
                    b.lineTo(cx - r * 0.2f, top + r * 0.3f);
                    b.lineTo(cx + r * 0.0f, top + r * 0.3f);
                    b.lineTo(cx - r * 0.12f, top + r * 0.62f);
                    b.lineTo(cx + r * 0.24f, top + r * 0.18f);
                    b.lineTo(cx + r * 0.04f, top + r * 0.18f);
                    b.close();
                    p.setColor(BOLT);
                    c.drawPath(b, p);
                }
                break;
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void sun(Canvas c, Paint p, float cx, float cy, float r) {
        p.setColor(SUN);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, r * 0.42f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.1f);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            c.drawLine(cx + cos * r * 0.6f, cy + sin * r * 0.6f, cx + cos * r * 0.84f, cy + sin * r * 0.84f, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void moon(Canvas c, Paint p, float cx, float cy, float r) {
        Path a = new Path();
        a.addCircle(cx, cy, r * 0.56f, Path.Direction.CW);
        Path b = new Path();
        b.addCircle(cx + r * 0.3f, cy - r * 0.2f, r * 0.48f, Path.Direction.CW);
        a.op(b, Path.Op.DIFFERENCE);
        p.setColor(MOON);
        c.drawPath(a, p);
    }

    private static void cloud(Canvas c, Paint p, float cx, float cy, float r, int color) {
        Path a = new Path();
        a.addCircle(cx - r * 0.36f, cy + r * 0.08f, r * 0.32f, Path.Direction.CW);
        Path t = new Path();
        t.addCircle(cx + r * 0.04f, cy - r * 0.12f, r * 0.42f, Path.Direction.CW);
        a.op(t, Path.Op.UNION);
        t.reset();
        t.addCircle(cx + r * 0.42f, cy + r * 0.1f, r * 0.3f, Path.Direction.CW);
        a.op(t, Path.Op.UNION);
        t.reset();
        t.addRoundRect(new RectF(cx - r * 0.68f, cy + r * 0.04f, cx + r * 0.72f, cy + r * 0.4f),
                r * 0.18f, r * 0.18f, Path.Direction.CW);
        a.op(t, Path.Op.UNION);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        c.drawPath(a, p);
    }
}

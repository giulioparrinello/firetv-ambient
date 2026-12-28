package dev.ambient.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Round player button with hand-drawn icons: glass at rest, solid white when focused. */
final class MediaButton extends View {
    static final int PREV = 0, PLAY = 1, PAUSE = 2, NEXT = 3;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();
    private final float d;
    private int type;
    private boolean hasFocusNow;

    MediaButton(Context c, int type) {
        super(c);
        this.type = type;
        d = c.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(1f, d));
        setFocusable(true);
        setClickable(true);
        setOnFocusChangeListener((v, has) -> {
            hasFocusNow = has;
            v.animate().scaleX(has ? 1.12f : 1f).scaleY(has ? 1.12f : 1f).setDuration(140).start();
            invalidate();
        });
    }

    void setType(int t) {
        if (t == type) return;
        type = t;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f - d;
        if (hasFocusNow) {
            fill.setColor(0xF2FFFFFF);
            c.drawCircle(cx, cy, r, fill);
            icon.setColor(Ui.INK);
        } else {
            fill.setColor(type == PLAY || type == PAUSE ? 0x33FFFFFF : 0x1AFFFFFF);
            c.drawCircle(cx, cy, r, fill);
            stroke.setColor(0x38FFFFFF);
            c.drawCircle(cx, cy, r, stroke);
            icon.setColor(0xF2FFFFFF);
        }
        float s = r * 0.42f; // half the icon's height
        p.reset();
        switch (type) {
            case PLAY:
                p.moveTo(cx - s * 0.7f, cy - s);
                p.lineTo(cx + s, cy);
                p.lineTo(cx - s * 0.7f, cy + s);
                p.close();
                c.drawPath(p, icon);
                break;
            case PAUSE: {
                float bw = s * 0.42f, gap = s * 0.38f;
                c.drawRoundRect(cx - gap - bw, cy - s, cx - gap, cy + s, d, d, icon);
                c.drawRoundRect(cx + gap, cy - s, cx + gap + bw, cy + s, d, d, icon);
                break;
            }
            case NEXT:
            case PREV: {
                float dir = type == NEXT ? 1 : -1;
                float k = s * 0.78f;
                // triangle in the direction of travel + small bar
                p.moveTo(cx - dir * k, cy - k);
                p.lineTo(cx + dir * k * 0.75f, cy);
                p.lineTo(cx - dir * k, cy + k);
                p.close();
                c.drawPath(p, icon);
                float bx = cx + dir * k * 0.75f;
                float bw = k * 0.32f;
                if (dir > 0) c.drawRoundRect(bx, cy - k, bx + bw, cy + k, d, d, icon);
                else c.drawRoundRect(bx - bw, cy - k, bx, cy + k, d, d, icon);
                break;
            }
        }
    }
}

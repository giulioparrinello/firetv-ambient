package dev.ambient.launcher;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;

/** The sun's arc: from sunrise to sunset, with a dot where it is now. */
final class SunArcView extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private long rise, set;
    private String riseLabel = "", setLabel = "";

    SunArcView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null); // for the blurred glow
        text.setColor(Ui.TEXT_SOFT);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12, c.getResources().getDisplayMetrics()));
        glow.setColor(0xFFFFC94D);
        glow.setMaskFilter(new BlurMaskFilter(Ui.dp(c, 10), BlurMaskFilter.Blur.NORMAL));
    }

    void set(long riseMs, long setMs, String riseLabel, String setLabel) {
        rise = riseMs;
        set = setMs;
        this.riseLabel = riseLabel;
        this.setLabel = setLabel;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float pad = Ui.dp(getContext(), 12);
        float base = h - Ui.dp(getContext(), 26);
        float rx = (w - pad * 2) / 2f, ry = base - pad;
        oval.set(pad, base - ry, w - pad, base + ry);

        // horizon
        line.setShader(null);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(getContext(), 1));
        line.setColor(0x40FFFFFF);
        c.drawLine(0, base, w, base, line);

        // full arc, dashed
        line.setPathEffect(new DashPathEffect(new float[]{Ui.dp(getContext(), 3), Ui.dp(getContext(), 5)}, 0));
        line.setColor(0x59FFFFFF);
        line.setStrokeWidth(Ui.dp(getContext(), 1.5f));
        c.drawArc(oval, 180, 180, false, line);
        line.setPathEffect(null);

        long now = System.currentTimeMillis();
        float t = set > rise ? (now - rise) / (float) (set - rise) : -1;
        if (t > 0 && t < 1) {
            // travelled part, golden
            line.setShader(new LinearGradient(pad, 0, w - pad, 0, 0xFFFF8A5B, 0xFFFFD36E, Shader.TileMode.CLAMP));
            line.setStrokeWidth(Ui.dp(getContext(), 2.5f));
            line.setStrokeCap(Paint.Cap.ROUND);
            c.drawArc(oval, 180, 180 * t, false, line);
            double a = Math.PI * (1 - t);
            float x = (float) (w / 2f + Math.cos(a) * rx), y = (float) (base - Math.sin(a) * ry);
            c.drawCircle(x, y, Ui.dp(getContext(), 9), glow);
            line.setShader(null);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(0xFFFFE6A3);
            c.drawCircle(x, y, Ui.dp(getContext(), 5.5f), dot);
        }

        float ty = h - Ui.dp(getContext(), 6);
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(L.t("Sunrise ") + riseLabel, 0, ty, text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(L.t("Sunset ") + setLabel, w, ty, text);
    }
}

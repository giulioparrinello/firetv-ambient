package dev.ambient.launcher;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Crescent moon for the timer button; the colour follows the state (white, dark when focused). */
final class MoonDrawable extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    private ColorStateList tint = ColorStateList.valueOf(Ui.TEXT);

    MoonDrawable(int sizePx) {
        size = sizePx;
        p.setColor(Ui.TEXT);
    }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }

    /* The crescent is a disc with a second disc erased from it. */
    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float r = Math.min(b.width(), b.height()) / 2f, cx = b.exactCenterX(), cy = b.exactCenterY();
        int layer = c.saveLayer(b.left, b.top, b.right, b.bottom, null);
        c.drawCircle(cx, cy, r * 0.9f, p);
        c.drawCircle(cx + r * 0.5f, cy - r * 0.35f, r * 0.78f, cut);
        c.restoreToCount(layer);
    }

    private final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        cut.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT));
    }

    @Override public void setTintList(ColorStateList t) {
        if (t == null) return;
        tint = t;
        onStateChange(getState());
    }

    @Override public boolean isStateful() { return true; }

    @Override protected boolean onStateChange(int[] state) {
        int col = tint.getColorForState(state, tint.getDefaultColor());
        if (col == p.getColor()) return false;
        p.setColor(col);
        invalidateSelf();
        return true;
    }

    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

package dev.ambient.launcher;

import android.animation.ArgbEvaluator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * The "ambient" background: blobs of colour that drift slowly.
 *
 * To go easy on the stick's GPU, the scene is drawn into a tiny bitmap (160x90) at 15 frames
 * per second and then scaled to full screen with a bilinear filter: for soft gradients the
 * result looks the same as drawing at 1080p, at a negligible cost.
 */
final class AmbientView extends View {
    private static final int BW = 160, BH = 90;

    private final Bitmap buf = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
    private final Canvas bc = new Canvas(buf);
    private final Paint blob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vignette = new Paint();
    private final Paint out = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Rect dst = new Rect();
    private final ArgbEvaluator argb = new ArgbEvaluator();
    private final long t0 = SystemClock.uptimeMillis();

    // x, y (fractions of the screen), x/y amplitude, period (s), radius (fraction of the width), colour
    private final float[][] blobs = {
            {0.18f, 0.10f, 0.10f, 0.12f, 47f, 0.55f},
            {0.82f, 0.85f, 0.09f, 0.10f, 59f, 0.50f},
            {0.25f, 0.95f, 0.12f, 0.08f, 53f, 0.42f},
    };
    static final int[] DEFAULT_COLORS = {0xFF4C3AE0, 0xFF0B8E9C, 0xFFB0367E};
    private int[] colorsFrom = DEFAULT_COLORS.clone(), colorsTo = DEFAULT_COLORS.clone();
    private long paletteStart = 0;
    private static final long PALETTE_MS = 2500;

    private int accentFrom = 0xFF4C3AE0, accentTo = 0xFF4C3AE0;
    private long accentStart = 0;
    private static final long ACCENT_MS = 900;

    private boolean running;
    private View follower;
    private int tick;

    /**
     * A single beat for the whole home: the banner redraws in the same frame as the background,
     * so the stick composes 20 frames per second instead of two streams out of step.
     * The background changes slowly and redraws every other beat.
     */
    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = SystemClock.uptimeMillis();
            boolean fading = now - accentStart < ACCENT_MS || now - paletteStart < PALETTE_MS;
            if (fading || (tick++ & 1) == 0) invalidate();
            if (follower != null) follower.invalidate();
            postDelayed(this, fading ? 33 : 50);
        }
    };

    /** A view animated at the background's pace (the banner). */
    void setFollower(View v) { follower = v; }

    AmbientView(Context c) {
        super(c);
        vignette.setShader(new RadialGradient(BW * 0.5f, BH * 0.45f, BW * 0.75f,
                new int[]{0x00000000, 0x00000000, 0xA6000000}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        render();
    }

    /** Colours of the three background blobs (for example from the cover art): they fade in over 2.5 s. */
    void setPalette(int[] cols) {
        if (cols == null || cols.length < 3) cols = DEFAULT_COLORS;
        if (java.util.Arrays.equals(cols, colorsTo)) return;
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < 3; i++) colorsFrom[i] = paletteColor(i, now);
        colorsTo = cols.clone();
        paletteStart = now;
        if (running) {
            removeCallbacks(frame);
            post(frame);
        }
    }

    private int paletteColor(int i, long now) {
        float f = Math.min(1f, (now - paletteStart) / (float) PALETTE_MS);
        return (Integer) argb.evaluate(f, colorsFrom[i], colorsTo[i]);
    }

    /** Fades the main blob to the colour of the selected app. */
    void setAccent(int color) {
        if (color == accentTo) return;
        accentFrom = currentAccent();
        accentTo = color;
        accentStart = SystemClock.uptimeMillis();
        if (running) {
            removeCallbacks(frame);
            post(frame);
        }
    }

    private int currentAccent() {
        float f = Math.min(1f, (SystemClock.uptimeMillis() - accentStart) / (float) ACCENT_MS);
        return (Integer) argb.evaluate(f, accentFrom, accentTo);
    }

    void resume() {
        if (running) return;
        running = true;
        post(frame);
    }

    void pause() {
        running = false;
        removeCallbacks(frame);
    }

    private void render() {
        float t = (SystemClock.uptimeMillis() - t0) / 1000f;
        bc.drawColor(0xFF080B19);

        // blob in the selected app's colour, top right behind the grid
        float ax = BW * (0.66f + 0.06f * (float) Math.sin(t * 2 * Math.PI / 41f));
        float ay = BH * (0.30f + 0.10f * (float) Math.cos(t * 2 * Math.PI / 37f));
        drawBlob(ax, ay, BW * 0.62f, currentAccent(), 0.62f);

        for (int i = 0; i < blobs.length; i++) {
            float[] b = blobs[i];
            float ph = i * 1.7f;
            float x = BW * (b[0] + b[2] * (float) Math.sin(t * 2 * Math.PI / b[4] + ph));
            float y = BH * (b[1] + b[3] * (float) Math.cos(t * 2 * Math.PI / (b[4] * 0.83f) + ph));
            float r = BW * b[5] * (1f + 0.08f * (float) Math.sin(t * 2 * Math.PI / (b[4] * 1.3f)));
            drawBlob(x, y, r, paletteColor(i, SystemClock.uptimeMillis()), 0.50f);
        }
        bc.drawRect(0, 0, BW, BH, vignette);
    }

    private void drawBlob(float x, float y, float r, int color, float strength) {
        blob.setShader(new RadialGradient(x, y, r,
                new int[]{Ui.withAlpha(color, strength), Ui.withAlpha(color, strength * 0.4f), Ui.withAlpha(color, 0f)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        bc.drawCircle(x, y, r, blob);
    }

    @Override protected void onDraw(Canvas canvas) {
        render();
        dst.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(buf, null, dst, out);
    }

    @Override protected void onDetachedFromWindow() {
        pause();
        super.onDetachedFromWindow();
    }
}

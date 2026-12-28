package dev.ambient.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

/**
 * The banner's disc on a surface of its own, drawn by a dedicated thread.
 *
 * It used to spin together with the rest of the home: whenever the UI thread was busy
 * (stats, updates) the disc froze for a moment. This way the rotation depends on nothing
 * else: the compositor lays the surface over the window, which does not need redrawing.
 * The light reflection stays still while the artwork spins underneath.
 */
final class DiscView extends SurfaceView implements SurfaceHolder.Callback {
    private final float d;
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix am = new Matrix();

    private volatile Bitmap artBmp;
    private volatile boolean wanted;      // the home is visible
    private volatile boolean hasSurface;
    private Thread thread;
    private int w, h;
    private final long t0 = SystemClock.uptimeMillis();
    private static final long FRAME_MS = 33;
    private long lastFrame;

    DiscView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f * d);
        setZOrderOnTop(true);
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        getHolder().addCallback(this);
    }

    void setArt(Bitmap b) { artBmp = b; }

    void start() {
        wanted = true;
        maybeRun();
    }

    void stop() {
        wanted = false;
        join();
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        hasSurface = true;
        maybeRun();
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        synchronized (this) {
            w = width;
            h = height;
            float cx = w / 2f, cy = h / 2f, r = Math.min(cx, cy);
            int[] cols = {NowPlayingView.ORCHID, NowPlayingView.VIOLET, NowPlayingView.GOLD, NowPlayingView.ORCHID};
            disc.setShader(new SweepGradient(cx, cy, cols, null));
            ring.setShader(new SweepGradient(cx, cy, cols, null));
            gloss.setShader(new RadialGradient(cx - r * 0.35f, cy - r * 0.45f, r * 1.1f,
                    new int[]{0x55FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        }
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        hasSurface = false;
        join(); // the thread must have stopped drawing before the surface goes away
    }

    private synchronized void maybeRun() {
        if (!wanted || !hasSurface || thread != null) return;
        thread = new Thread(this::loop, "ambient-disc");
        thread.setPriority(Thread.NORM_PRIORITY + 1);
        thread.start();
    }

    private void join() {
        Thread t;
        synchronized (this) {
            t = thread;
            thread = null;
        }
        if (t == null) return;
        t.interrupt();
        try { t.join(500); } catch (InterruptedException ignored) { }
    }

    private void loop() {
        SurfaceHolder holder = getHolder();
        Bitmap shaderFor = null;
        while (wanted && hasSurface && !Thread.currentThread().isInterrupted()) {
            Canvas c;
            try {
                c = holder.lockHardwareCanvas(); // blocks until vsync
            } catch (Exception e) {
                c = null;
            }
            if (c == null) {
                SystemClock.sleep(16);
                continue;
            }
            try {
                synchronized (this) {
                    c.drawColor(0, PorterDuff.Mode.CLEAR);
                    float cx = w / 2f, cy = h / 2f, r = Math.min(cx, cy);
                    float t = (SystemClock.uptimeMillis() - t0) / 1000f;
                    Bitmap b = artBmp;
                    // conic: one turn every 4 s, like modern players; cover art: every 9 s, like a vinyl record
                    float deg = b == null ? (t * 90f) % 360f : (t * 40f) % 360f;
                    c.save();
                    c.rotate(deg, cx, cy);
                    if (b != null) {
                        if (b != shaderFor) {
                            BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                            float k = Math.min(w, h) / (float) Math.min(b.getWidth(), b.getHeight());
                            am.setScale(k, k);
                            am.postTranslate(cx - b.getWidth() * k / 2f, cy - b.getHeight() * k / 2f);
                            s.setLocalMatrix(am);
                            art.setShader(s);
                            shaderFor = b;
                        }
                        c.drawCircle(cx, cy, r - 2f * d, art);
                        c.drawCircle(cx, cy, r - 1.25f * d, ring);
                    } else {
                        c.drawCircle(cx, cy, r, disc);
                    }
                    c.restore();
                    c.drawCircle(cx, cy, r, gloss);
                }
            } finally {
                try { holder.unlockCanvasAndPost(c); } catch (Exception ignored) { }
            }
            // constant 30 fps: for a slow rotation the eye sees no difference, the CPU does
            long now = SystemClock.uptimeMillis();
            long wait = FRAME_MS - (now - lastFrame);
            lastFrame = now + Math.max(0, wait);
            if (wait > 0) SystemClock.sleep(wait);
        }
    }
}

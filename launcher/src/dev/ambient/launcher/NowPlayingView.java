package dev.ambient.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewOutlineProvider;


/**
 * "Now playing" pill in liquid glass: a spinning conic-gradient disc, purple label, title,
 * artist and equaliser bars. A light reflection runs along the border. All drawn by hand at
 * about 30 fps, and idle when the home is not visible.
 */
final class NowPlayingView extends View {

    static final int VIOLET = 0xFFA78BFA;
    static final int ORCHID = 0xFFC084FC;
    static final int GOLD = 0xFFFBBF24;
    private static final int INK = 0xFFE8E6F0;
    private static final int MUTED = 0xFFA6A2C0;

    private final float d;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint sub = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private final RectF pill = new RectF();
    private final RectF tmp = new RectF();
    private final Matrix m = new Matrix();
    private SweepGradient discShader, sheenShader;
    private LinearGradient wordShader;
    private BitmapShader artShader;
    private Bitmap artBmp;

    private String labelText = "AMBIENT", titleText = "", subText = "";
    private String titleFit = "", subFit = "";
    private final Matrix am = new Matrix(), wm = new Matrix();
    private float fitW = -1;
    private boolean playing, idle = true;
    private boolean running;
    private final long t0 = System.currentTimeMillis();

    private static final float[][] EQ = {{4, 9, 5, 4}, {6, 14, 7, 6}, {4, 8, 12, 4}, {9, 5, 14, 9}};

    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (!running) return;
            invalidate();
            postDelayed(this, 40);
        }
    };

    NowPlayingView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;

        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(Math.max(1f, d));
        border.setColor(0x38FFFFFF);
        sheen.setStyle(Paint.Style.STROKE);
        sheen.setStrokeWidth(1.6f * d);
        inner.setStyle(Paint.Style.STROKE);
        inner.setStrokeWidth(Math.max(1f, d));
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f * d);
        bar.setColor(VIOLET);

        label.setTypeface(Ui.MEDIUM);
        label.setTextSize(8.5f * d);
        label.setLetterSpacing(0.16f);
        label.setColor(VIOLET);
        title.setTypeface(Ui.MEDIUM);
        title.setTextSize(14f * d);
        title.setColor(INK);
        sub.setTypeface(Ui.REGULAR);
        sub.setTextSize(11.5f * d);
        sub.setColor(MUTED);

        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
                o.setAlpha(0.55f);
            }
        });
        setElevation(10 * d);
    }

    /** Brighter border when the banner has focus. */
    void setHighlighted(boolean on) {
        border.setColor(on ? 0xB3FFFFFF : 0x38FFFFFF);
        border.setStrokeWidth(on ? 1.5f * d : Math.max(1f, d));
        invalidate();
    }

    /** Music or video playing. */
    void showPlaying(String t, String s, boolean isPlaying, Bitmap cover) {
        labelText = isPlaying ? L.t("NOW PLAYING") : L.t("PAUSED");
        titleText = t == null ? "" : t;
        subText = s == null ? "" : s;
        boolean same = !idle && playing == isPlaying;
        playing = isPlaying;
        idle = false;
        setArt(cover);
        fit();
        if (!same) invalidate();
    }

    /** Nothing playing: a greeting in gradient text. */
    void showIdle(String greeting, String s) {
        labelText = "AMBIENT";
        titleText = greeting;
        subText = s;
        playing = false;
        idle = true;
        setArt(null);
        fit();
        invalidate();
    }

    private DiscView external;

    /** The disc as a separate view (spun by the GPU): no longer drawn here. */
    void attachDisc(DiscView v) {
        external = v;
        v.setArt(artBmp);
    }

    private void setArt(Bitmap b) {
        if (external != null) external.setArt(b);
        if (b == artBmp) return;
        artBmp = b;
        artShader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        art.setShader(artShader);
    }

    /** Self-driven animation: only when no background sets the beat (see AmbientView.setFollower). */
    void resume() {
        if (running || followed) return;
        running = true;
        post(frame);
    }

    private boolean followed;

    void setFollowed(boolean f) { followed = f; }

    void pause() {
        running = false;
        removeCallbacks(frame);
    }

    @Override protected void onDetachedFromWindow() {
        pause();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float in = d; // room for the border
        pill.set(in, in, w - in, h - in);
        // Glass: 155-degree gradient, light at the top left and purple smoke at the bottom.
        double a = Math.toRadians(155 - 90);
        float cx = w / 2f, cy = h / 2f, len = (float) (Math.abs(w * Math.sin(Math.toRadians(155))) + Math.abs(h * Math.cos(Math.toRadians(155)))) / 2f;
        float dx = (float) Math.cos(a) * len, dy = (float) Math.sin(a) * len;
        bg.setShader(new LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy,
                new int[]{0x29FFFFFF, 0x0AFFFFFF, 0x9E141221},
                new float[]{0f, 0.36f, 1f}, Shader.TileMode.CLAMP));
        inner.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0x47FFFFFF, 0x00FFFFFF, 0x00000000, 0x2E000000},
                new float[]{0f, 0.18f, 0.82f, 1f}, Shader.TileMode.CLAMP));

        float r = discR();
        float dcx = discCx(), dcy = h / 2f;
        discShader = new SweepGradient(dcx, dcy, new int[]{ORCHID, VIOLET, GOLD, ORCHID}, null);
        disc.setShader(discShader);
        ring.setShader(new SweepGradient(dcx, dcy, new int[]{ORCHID, VIOLET, GOLD, ORCHID}, null));
        gloss.setShader(new RadialGradient(dcx - r * 0.35f, dcy - r * 0.45f, r * 1.1f,
                new int[]{0x55FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));

        // Reflection running along the border: an arc of white light with a purple tail.
        sheenShader = new SweepGradient(w / 2f, h / 2f,
                new int[]{0x00FFFFFF, 0x00FFFFFF, 0x55C084FC, 0xE6FFFFFF, 0x55A78BFA, 0x00FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.30f, 0.40f, 0.46f, 0.52f, 0.62f, 1f});
        sheen.setShader(sheenShader);

        wordShader = new LinearGradient(0, 0, w * 0.9f, h * 0.9f,
                new int[]{0xFFFFFFFF, ORCHID, VIOLET, GOLD}, new float[]{0f, 0.4f, 0.6f, 1f},
                Shader.TileMode.MIRROR);
        fit();
    }

    /** Truncates the texts once, not on every frame. */
    private void fit() {
        int w = getWidth();
        if (w == 0) return;
        float x = discCx() + discR() + 11 * d;
        float eqW = idle ? 0 : 26 * d;
        fitW = w - x - 16 * d - eqW;
        titleFit = TextUtils.ellipsize(titleText, title, fitW, TextUtils.TruncateAt.END).toString();
        subFit = TextUtils.ellipsize(subText, sub, fitW, TextUtils.TruncateAt.END).toString();
    }

    private float discR() { return getHeight() * 0.5f - 7 * d; }

    private float discCx() { return 7 * d + discR(); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        float t = (System.currentTimeMillis() - t0) / 1000f;
        float rad = pill.height() / 2f;

        // Glass
        c.drawRoundRect(pill, rad, rad, bg);
        c.drawRoundRect(pill, rad, rad, border);
        tmp.set(pill.left + d, pill.top + d, pill.right - d, pill.bottom - d);
        c.drawRoundRect(tmp, rad - d, rad - d, inner);

        // Light running along the border (one turn every 7 seconds)
        m.setRotate((t * 360f / 7f) % 360f, w / 2f, h / 2f);
        sheenShader.setLocalMatrix(m);
        c.drawRoundRect(pill, rad, rad, sheen);

        // Conic disc (one turn every 4 seconds, like modern players)
        float r = discR(), dcx = discCx(), dcy = h / 2f;
        float deg = (t * 90f) % 360f;
        m.setRotate(deg, dcx, dcy);
        if (external != null) {
            // drawn by DiscView
        } else if (artShader != null) {
            float s = (2 * r) / Math.min(artBmp.getWidth(), artBmp.getHeight());
            am.setScale(s, s);
            am.postTranslate(dcx - artBmp.getWidth() * s / 2f, dcy - artBmp.getHeight() * s / 2f);
            am.postRotate(deg / 3f, dcx, dcy);
            artShader.setLocalMatrix(am);
            c.drawCircle(dcx, dcy, r - 2f * d, art);
            ring.getShader().setLocalMatrix(m);
            c.drawCircle(dcx, dcy, r - 1.25f * d, ring);
        } else {
            discShader.setLocalMatrix(m);
            c.drawCircle(dcx, dcy, r, disc);
        }
        if (external == null) c.drawCircle(dcx, dcy, r, gloss);

        // Texts
        float x = dcx + r + 11 * d;
        float lh = label.getTextSize(), th = title.getTextSize(), sh = sub.getTextSize();
        float block = lh + 3 * d + th + 3 * d + sh;
        float y = (h - block) / 2f;
        c.drawText(labelText, x, y + lh * 0.82f, label);
        y += lh + 3 * d;
        if (idle && wordShader != null) {
            wm.setTranslate((float) Math.sin(t * Math.PI / 3f) * w * 0.45f, 0);
            wordShader.setLocalMatrix(wm);
            title.setShader(wordShader);
        } else {
            title.setShader(null);
        }
        c.drawText(titleFit, x, y + th * 0.80f, title);
        y += th + 3 * d;
        c.drawText(subFit, x, y + sh * 0.80f, sub);

        // Equaliser bars
        if (!idle) {
            float bw = 2.5f * d, gap = 2f * d;
            float bx = w - 16 * d - 4 * bw - 3 * gap;
            float base = h / 2f + 7 * d;
            for (int i = 0; i < 4; i++) {
                float hh;
                if (playing) {
                    float p = ((t - i * 0.12f) / 0.8f) % 1f;
                    if (p < 0) p += 1f;
                    float seg = p * 4f;
                    int k = (int) seg;
                    float f = seg - k;
                    f = f * f * (3 - 2 * f);
                    float a0 = EQ[i][k], a1 = EQ[i][(k + 1) % 4];
                    hh = a0 + (a1 - a0) * f;
                } else {
                    hh = EQ[i][0];
                }
                hh *= d;
                tmp.set(bx, base - hh, bx + bw, base);
                c.drawRoundRect(tmp, d, d, bar);
                bx += bw + gap;
            }
        }
    }

    static String greeting() {
        int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (hr >= 5 && hr < 13) return L.t("Good morning");
        if (hr >= 13 && hr < 18) return L.t("Good afternoon");
        return L.t("Good evening");
    }

    static String upper(String s) { return s.toUpperCase(L.locale()); }
}

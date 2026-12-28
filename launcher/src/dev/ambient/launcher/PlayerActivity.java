package dev.ambient.launcher;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;


/**
 * Mini player above the home, connected to the Spotify account over the Web API:
 * shows and controls what is playing on any device, even if the TV's Spotify app is closed.
 * Previous / play-pause / next need Premium.
 */
public class PlayerActivity extends Activity {
    private static final int PREV = 0, TOGGLE = 1, NEXT = 2;

    private final Handler h = new Handler(Looper.getMainLooper());
    private SpotifyApi api;
    private SpotifyApi.State st;
    private boolean busy, alive;

    private ImageView cover;
    private TextView label, title, artist, elapsed, total;
    private View barFill, barRest;
    private MediaButton prev, play, next;
    private Bitmap shownArt;

    private int dp(float v) { return Ui.dp(this, v); }

    /** State from Spotify every 3 s; the progress moves locally every half second. */
    private int ticks;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (ticks++ % 6 == 0) fetch();
            progress();
            h.postDelayed(this, 500);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        api = SpotifyApi.get(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> finish());

        LinearLayout panel = Ui.horizontal(this);
        panel.setBackground(Ui.panel(this));
        panel.setPadding(dp(26), dp(26), dp(34), dp(26));
        panel.setClickable(true);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(panel, new FrameLayout.LayoutParams(dp(660), -2, Gravity.CENTER));

        cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(16));
            }
        });
        cover.setClipToOutline(true);
        cover.setElevation(dp(12));
        panel.addView(cover, Ui.lp(dp(190), dp(190)));

        LinearLayout col = Ui.vertical(this);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        LinearLayout.LayoutParams clp = Ui.lp(0, -2, 1f);
        clp.setMargins(dp(28), 0, 0, 0);
        panel.addView(col, clp);

        label = Ui.text(this, "", 11, NowPlayingView.VIOLET, Ui.MEDIUM);
        label.setLetterSpacing(0.16f);
        col.addView(label);
        title = Ui.text(this, "", 24, Ui.WHITE, Ui.MEDIUM);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title, m(Ui.lp(-1, -2), 0, 6, 0, 0));
        artist = Ui.text(this, "", 15, Ui.TEXT_SOFT, Ui.REGULAR);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(artist, m(Ui.lp(-1, -2), 0, 4, 0, 0));

        LinearLayout bar = Ui.horizontal(this);
        barFill = new View(this);
        barFill.setBackground(gradientBar());
        barRest = new View(this);
        barRest.setBackgroundColor(0x26FFFFFF);
        bar.addView(barFill, Ui.lp(0, -1, 0f));
        bar.addView(barRest, Ui.lp(0, -1, 1f));
        bar.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        bar.setBackground(Ui.round(this, 3, 0, 0, 0));
        bar.setClipToOutline(true);
        col.addView(bar, m(Ui.lp(-1, dp(4)), 0, 20, 0, 0));

        LinearLayout times = Ui.horizontal(this);
        elapsed = Ui.text(this, "", 11, Ui.TEXT_FAINT, Ui.REGULAR);
        total = Ui.text(this, "", 11, Ui.TEXT_FAINT, Ui.REGULAR);
        times.addView(elapsed);
        times.addView(new View(this), Ui.lp(0, 1, 1f));
        times.addView(total);
        col.addView(times, m(Ui.lp(-1, -2), 0, 6, 0, 0));

        LinearLayout btns = Ui.horizontal(this);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        prev = new MediaButton(this, MediaButton.PREV);
        play = new MediaButton(this, MediaButton.PLAY);
        next = new MediaButton(this, MediaButton.NEXT);
        prev.setOnClickListener(v -> command(PREV));
        next.setOnClickListener(v -> command(NEXT));
        play.setOnClickListener(v -> command(TOGGLE));
        btns.addView(prev, Ui.lp(dp(48), dp(48)));
        btns.addView(play, m(Ui.lp(dp(62), dp(62)), 18, 0, 18, 0));
        btns.addView(next, Ui.lp(dp(48), dp(48)));
        btns.addView(new View(this), Ui.lp(0, 1, 1f));
        TextView open = Ui.chip(this, L.t("Open Spotify"), v -> {
            Apps.launch(this, Media.SPOTIFY);
            finish();
        });
        btns.addView(open);
        col.addView(btns, m(Ui.lp(-1, -2), 0, 14, 0, 0));

        setContentView(root);
        play.requestFocus();
    }

    private LinearLayout.LayoutParams m(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    private GradientDrawable gradientBar() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFFFFFFF, NowPlayingView.ORCHID, NowPlayingView.VIOLET, NowPlayingView.GOLD});
        return g;
    }

    private GradientDrawable discDrawable() {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.SWEEP_GRADIENT);
        g.setColors(new int[]{NowPlayingView.ORCHID, NowPlayingView.VIOLET, NowPlayingView.GOLD, NowPlayingView.ORCHID});
        return g;
    }

    @Override protected void onStart() {
        super.onStart();
        alive = true;
        if (!SpotifyApi.configured(this)) {
            label.setText("SPOTIFY");
            title.setText(L.t("Spotify not connected"));
            artist.setText(L.t("On your PC: python spotify-login.py"));
            setCover(null);
            return;
        }
        if (st == null) {
            label.setText("SPOTIFY");
            title.setText(L.t("One moment..."));
            artist.setText("");
            setCover(null);
        }
        ticks = 0;
        h.removeCallbacks(tick);
        h.post(tick);
    }

    @Override protected void onStop() {
        super.onStop();
        alive = false;
        h.removeCallbacks(tick);
    }

    private void fetch() {
        SpotifyApi.IO.execute(() -> {
            SpotifyApi.State s = api.state();
            h.post(() -> {
                if (!alive) return;
                if (s.ok || st == null || s.limitedMs > 60_000) st = s;
                render();
            });
        });
    }

    /** Command to Spotify; the icon changes right away, then the real state is read again. */
    private void command(int what) {
        if (!SpotifyApi.configured(this) || busy) return;
        if (what == TOGGLE && st != null && st.active) {
            st.progress = st.position();
            st.at = android.os.SystemClock.elapsedRealtime();
            st.playing = !st.playing;
            play.setType(st.playing ? MediaButton.PAUSE : MediaButton.PLAY);
        }
        final boolean wasPlaying = st != null && st.active && !st.playing; // already inverted above
        busy = true;
        SpotifyApi.IO.execute(() -> {
            boolean ok;
            switch (what) {
                case PREV: ok = api.previous(); break;
                case NEXT: ok = api.next(); break;
                default:
                    boolean active = st != null && st.active;
                    ok = active && wasPlaying ? api.pause() : api.play();
            }
            final boolean done = ok;
            final long limited = api.limitedMs;
            h.post(() -> {
                busy = false;
                if (!alive) return;
                if (!done && limited == 0 && what == TOGGLE && (st == null || !st.active)) {
                    // no Spotify device on: open the app on the TV
                    Apps.launch(this, Media.SPOTIFY);
                    finish();
                    return;
                }
                if (!done && limited > 0) {
                    if (what == TOGGLE && st != null && st.active) { // undo the change made above
                        st.progress = st.position();
                        st.at = android.os.SystemClock.elapsedRealtime();
                        st.playing = !st.playing;
                    }
                    render();
                    artist.setText(SpotifyApi.limitText(limited));
                    return;
                }
                if (!done) artist.setText(L.t("Spotify refused the command (needs Premium and an active device)"));
                h.postDelayed(this::fetch, 350);
            });
        });
    }

    private void render() {
        if (st == null) return;
        if (!st.ok) {
            label.setText("SPOTIFY");
            title.setText(L.t("Can't reach Spotify"));
            artist.setText(st.error == null ? "" : st.error);
            return;
        }
        if (!st.active || st.title == null) {
            label.setText("SPOTIFY");
            title.setText(L.t("Nothing playing"));
            artist.setText(L.t("Press play to resume on the TV"));
            setCover(null);
            play.setType(MediaButton.PLAY);
            progress();
            return;
        }
        String where = st.device == null ? "" : "  ·  " + st.device;
        label.setText(((st.playing ? L.t("now playing") : L.t("paused")) + where).toUpperCase(L.locale()));
        title.setText(st.title);
        String a = st.artist == null ? "" : st.artist;
        if (st.album != null && !st.album.equals(st.title)) a = a.isEmpty() ? st.album : a + "  ·  " + st.album;
        artist.setText(a);
        setCover(st.art);
        play.setType(st.playing ? MediaButton.PAUSE : MediaButton.PLAY);
        progress();
    }

    private void setCover(Bitmap b) {
        if (b != null && b == shownArt) return;
        shownArt = b;
        if (b != null) {
            cover.setImageBitmap(b);
            cover.setBackground(null);
        } else {
            cover.setImageDrawable(null);
            cover.setBackground(discDrawable());
        }
    }

    private void progress() {
        long pos = -1, dur = -1;
        if (st != null && st.active) {
            pos = st.position();
            dur = st.duration;
        }
        float f = (pos >= 0 && dur > 0) ? Math.min(1f, pos / (float) dur) : 0f;
        ((LinearLayout.LayoutParams) barFill.getLayoutParams()).weight = f;
        ((LinearLayout.LayoutParams) barRest.getLayoutParams()).weight = 1f - f;
        barFill.requestLayout();
        elapsed.setText(pos >= 0 && dur > 0 ? time(pos) : "");
        total.setText(dur > 0 ? time(dur) : "");
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return String.format(L.locale(), "%d:%02d", s / 60, s % 60);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        // the remote's media keys control the Spotify account
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: command(TOGGLE); return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: command(NEXT); return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND: command(PREV); return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}

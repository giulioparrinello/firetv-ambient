package dev.ambient.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;

import java.util.List;

/** Reads the active media session (needs the notification listener enabled). */
final class Media {
    private final Context c;
    private final MediaSessionManager msm;
    private final ComponentName listener;
    private Bitmap lastSrc, lastArt;

    Media(Context c) {
        this.c = c.getApplicationContext();
        msm = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
        listener = new ComponentName(c, NowPlayingListener.class);
    }

    static final String SPOTIFY = "com.spotify.tv.android";

    static boolean isPlaying(MediaController mc) {
        PlaybackState st = mc == null ? null : mc.getPlaybackState();
        if (st == null) return false;
        int s = st.getState();
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING;
    }

    private List<MediaController> sessions() {
        try {
            return msm.getActiveSessions(listener);
        } catch (SecurityException | NullPointerException e) {
            return java.util.Collections.emptyList(); // listener not enabled
        }
    }

    /**
     * For the player: whatever is playing now; otherwise the Spotify session, even stopped
     * (play restarts it); otherwise any paused session.
     */
    MediaController forPlayer() {
        MediaController spotify = null, paused = null;
        for (MediaController mc : sessions()) {
            if (c.getPackageName().equals(mc.getPackageName())) continue;
            if (isPlaying(mc)) return mc;
            if (SPOTIFY.equals(mc.getPackageName()) && spotify == null) spotify = mc;
            PlaybackState st = mc.getPlaybackState();
            if (paused == null && st != null && st.getState() == PlaybackState.STATE_PAUSED) paused = mc;
        }
        return spotify != null ? spotify : paused;
    }

    void update(NowPlayingView v) {
        MediaController best = null;
        boolean bestPlaying = false;
        {
            List<MediaController> list = sessions();
            for (MediaController mc : list) {
                if (c.getPackageName().equals(mc.getPackageName())) continue;
                PlaybackState st = mc.getPlaybackState();
                MediaMetadata md = mc.getMetadata();
                if (md == null || st == null) continue;
                int s = st.getState();
                boolean isPlaying = s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING;
                boolean isPaused = s == PlaybackState.STATE_PAUSED;
                if (!isPlaying && !isPaused) continue;
                if (best == null || (isPlaying && !bestPlaying)) {
                    best = mc;
                    bestPlaying = isPlaying;
                }
            }
        }

        if (best == null) {
            v.showIdle(NowPlayingView.greeting(), L.t("Nothing playing"));
            return;
        }
        MediaMetadata md = best.getMetadata();
        String t = first(md, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String s = first(md, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
                MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_ALBUM);
        String app = appLabel(best.getPackageName());
        if (t == null) t = app;
        if (s == null) s = app; else if (app != null && !s.equals(app)) s = s + "  ·  " + app;
        v.showPlaying(t, s, bestPlaying, art(md));
    }

    Bitmap art(MediaMetadata md) {
        Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (b == null) { lastSrc = null; lastArt = null; return null; }
        if (b == lastSrc) return lastArt;
        lastSrc = b;
        int side = Math.min(b.getWidth(), b.getHeight());
        try {
            Bitmap sq = Bitmap.createBitmap(b, (b.getWidth() - side) / 2, (b.getHeight() - side) / 2, side, side);
            lastArt = Bitmap.createScaledBitmap(sq, 128, 128, true);
        } catch (Exception e) {
            lastArt = null;
        }
        return lastArt;
    }

    static String first(MediaMetadata md, String... keys) {
        for (String k : keys) {
            CharSequence v = md.getText(k);
            if (v != null && v.toString().trim().length() > 0) return v.toString().trim();
        }
        return null;
    }

    String appLabel(String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return null;
        }
    }
}

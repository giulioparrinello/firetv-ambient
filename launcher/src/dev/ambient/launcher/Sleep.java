package dev.ambient.launcher;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Sleep timer: one minute before, a warning appears over any app (press a key to postpone by
 * 30 minutes); when time is up it pauses whatever is playing and puts the stick in standby.
 * With hdmi_control_auto_device_off_enabled=1 the stick also turns the TV off over HDMI-CEC.
 */
final class Sleep {
    private Sleep() {}

    static final int[] STEPS = {15, 30, 45, 60, 75, 90, 105, 120, 150, 180, 210, 240};
    static final long WARN_MS = 60_000;
    static final int POSTPONE_MIN = 30;
    private static final String WARN = "dev.ambient.SLEEP_WARN", FIRE = "dev.ambient.SLEEP_FIRE";

    /** Switch-off time in ms, or 0 if no timer is set. */
    static long at(Context c) {
        long a = Prefs.get(c).getLong("sleep_at", 0);
        return a > System.currentTimeMillis() ? a : 0;
    }

    /** Last duration chosen, to offer it again. */
    static int lastMinutes(Context c) { return Prefs.get(c).getInt("sleep_minutes", 120); }

    static String clock(long ms) { return new SimpleDateFormat("HH:mm", L.locale()).format(new Date(ms)); }

    static String duration(int min) {
        if (min < 60) return min + " min";
        int h = min / 60, m = min % 60;
        return m == 0 ? h + " h" : h + " h " + m + " min";
    }

    static void start(Context c, int minutes) {
        long at = System.currentTimeMillis() + minutes * 60_000L;
        Prefs.get(c).edit().putLong("sleep_at", at).putInt("sleep_minutes", minutes).apply();
        schedule(c, at);
        Log.i(GuardService.TAG, "sleep timer: " + clock(at));
    }

    /** Only for tests over adb: exact time, without touching the last duration chosen. */
    static void startAt(Context c, long at) {
        Prefs.get(c).edit().putLong("sleep_at", at).apply();
        schedule(c, at);
    }

    /** Postpones by POSTPONE_MIN minutes from now (key pressed during the warning). */
    static void postpone(Context c) {
        long at = System.currentTimeMillis() + POSTPONE_MIN * 60_000L;
        Prefs.get(c).edit().putLong("sleep_at", at).apply();
        schedule(c, at);
    }

    static void cancel(Context c) {
        Prefs.get(c).edit().remove("sleep_at").apply();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pending(c, WARN, 0));
            am.cancel(pending(c, FIRE, 0));
        }
        GuardService.hideSleepWarning();
        GuardService.refreshDim();
    }

    /** After a reboot the alarms are gone: sets the timer again if its time has not passed. */
    static void restore(Context c) {
        long at = at(c);
        if (at > 0) schedule(c, at);
        else Prefs.get(c).edit().remove("sleep_at").apply();
    }

    private static void schedule(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at - WARN_MS, pending(c, WARN, at));
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c, FIRE, at));
        GuardService.refreshDim();
    }

    private static PendingIntent pending(Context c, String action, long at) {
        Intent i = new Intent(c, Receiver.class).setAction(action).putExtra("at", at);
        return PendingIntent.getBroadcast(c, action.equals(WARN) ? 31 : 32, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Pauses whatever is playing, then standby (and TV off over HDMI-CEC). */
    static void execute(Context c) {
        Prefs.get(c).edit().remove("sleep_at").apply();
        GuardService.hideSleepWarning();
        pauseAll(c);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            boolean ok = GuardService.sleep(c);
            Log.i(GuardService.TAG, "sleep timer expired, standby: " + ok);
        }, 1500);
        // the veil stays until the screen is off, so there is no flash of light
        new Handler(Looper.getMainLooper()).postDelayed(GuardService::refreshDim, 5000);
    }

    private static void pauseAll(Context c) {
        try {
            MediaSessionManager msm = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm != null) {
                for (MediaController mc : msm.getActiveSessions(new ComponentName(c, NowPlayingListener.class))) {
                    PlaybackState s = mc.getPlaybackState();
                    if (s != null && s.getState() == PlaybackState.STATE_PLAYING) mc.getTransportControls().pause();
                }
            }
        } catch (Exception e) {
            Log.w(GuardService.TAG, "pausing sessions", e);
        }
        // Spotify plays on the TV but is controlled elsewhere: the account stops it. Other devices (Echo...) are left alone.
        if (SpotifyApi.configured(c)) {
            final SpotifyApi api = SpotifyApi.get(c);
            SpotifyApi.IO.execute(() -> {
                SpotifyApi.State st = api.state();
                if (!st.ok || !st.playing) return;
                String name = st.device == null ? "" : st.device.toLowerCase(Locale.ROOT);
                boolean tv = "tv".equalsIgnoreCase(st.deviceType) || name.contains("fire") || name.contains("aftss");
                if (tv) api.pause();
            });
        }
    }

    /** Timer alarms: checks that the time matches (a cancelled or moved timer does not fire). */
    public static class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            long want = i.getLongExtra("at", -1);
            long at = Prefs.get(c).getLong("sleep_at", 0);
            if (want != at || at == 0) return;
            if (WARN.equals(i.getAction())) GuardService.showSleepWarning(at);
            else if (FIRE.equals(i.getAction())) execute(c);
        }
    }
}

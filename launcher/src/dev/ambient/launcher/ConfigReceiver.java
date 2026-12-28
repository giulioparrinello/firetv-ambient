package dev.ambient.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Configuration over adb (only holders of the DUMP permission, i.e. the adb shell, can send it):
 *   am broadcast -a dev.ambient.CONFIG -n dev.ambient.launcher/.ConfigReceiver
 *       --es city Bologna --es lat 44.49 --es lon 11.34 [--es replace_home true|false]
 *       [--es pinned org.smarttube.beta,com.spotify.tv.android,com.stremio.one]
 *       [--es spotify_client ID --es spotify_refresh TOKEN] [--es spotify_logout 1]
 */
public class ConfigReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        SharedPreferences.Editor e = Prefs.get(c).edit();
        if (i.hasExtra("city")) e.putString("city", i.getStringExtra("city"));
        if (i.hasExtra("lat") && i.hasExtra("lon")) {
            String lat = i.getStringExtra("lat"), lon = i.getStringExtra("lon");
            try {
                Double.parseDouble(lat);
                Double.parseDouble(lon);
                e.putString("lat", lat).putString("lon", lon);
            } catch (Exception ex) {
                e.remove("lat").remove("lon");
            }
            e.putLong("weather_ts", 0).putString("weather_json", "");
        }
        // Spotify (Web API, PKCE): client id of the Spotify app + refresh token, from spotify-login.py
        if (i.hasExtra("spotify_client")) e.putString("sp_client", i.getStringExtra("spotify_client"));
        if (i.hasExtra("spotify_refresh")) e.putString("sp_refresh", i.getStringExtra("spotify_refresh"));
        if (i.hasExtra("spotify_logout")) e.remove("sp_client").remove("sp_refresh");
        if (i.hasExtra("clock_font")) e.putString("clock_font", i.getStringExtra("clock_font"));
        if (i.hasExtra("pinned")) e.putString("pinned", i.getStringExtra("pinned"));
        if (i.hasExtra("replace_home")) e.putBoolean("replace_home", Boolean.parseBoolean(i.getStringExtra("replace_home")));
        // language and modules: --es lang en|it --es mod_weather 1|0 --es mod_words 1|0 --es words_lang en|it --es sleep_dim 0..3
        if (i.hasExtra("lang")) e.putString("lang", i.getStringExtra("lang"));
        if (i.hasExtra("mod_weather")) e.putBoolean("mod_weather", flag(i, "mod_weather"));
        if (i.hasExtra("mod_words")) e.putBoolean("mod_words", flag(i, "mod_words"));
        if (i.hasExtra("words_lang")) e.putString("words_lang", i.getStringExtra("words_lang"));
        if (i.hasExtra("sleep_dim")) {
            try { e.putInt("sleep_dim", Integer.parseInt(i.getStringExtra("sleep_dim"))); } catch (NumberFormatException ignored) { }
        }
        e.apply();
        L.load(c);
        GuardService.refreshDim();
        HomeActivity.rebuild();
        // sleep timer test: --es sleep_seconds 90 (0 = cancel)
        if (i.hasExtra("sleep_seconds")) {
            try {
                long sec = Long.parseLong(i.getStringExtra("sleep_seconds"));
                if (sec <= 0) Sleep.cancel(c);
                else Sleep.startAt(c, System.currentTimeMillis() + sec * 1000);
            } catch (NumberFormatException ignored) { }
        }
        setResultData("ok");
    }

    private static boolean flag(Intent i, String key) {
        String v = i.getStringExtra(key);
        return "1".equals(v) || "true".equals(v);
    }
}

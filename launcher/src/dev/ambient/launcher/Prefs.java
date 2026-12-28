package dev.ambient.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** All the app's preferences in one place. */
final class Prefs {
    private Prefs() {}

    static SharedPreferences get(Context c) {
        return c.getApplicationContext().getSharedPreferences("ambient", Context.MODE_PRIVATE);
    }

    // --- how many times each app has been opened (sorts the grid) ---
    static int launches(Context c, String pkg) {
        return get(c).getInt("n_" + pkg, 0);
    }

    static void countLaunch(Context c, String pkg) {
        SharedPreferences p = get(c);
        p.edit().putInt("n_" + pkg, p.getInt("n_" + pkg, 0) + 1).apply();
    }

    // --- remote keys ---
    static String keyAction(Context c, int code) {
        return get(c).getString("key_" + code, null);
    }

    static void setKeyAction(Context c, int code, String action) {
        SharedPreferences.Editor e = get(c).edit();
        if (action == null) e.remove("key_" + code); else e.putString("key_" + code, action);
        e.apply();
    }

    static Map<Integer, String> keyMap(Context c) {
        Map<Integer, String> out = new TreeMap<>();
        for (Map.Entry<String, ?> e : get(c).getAll().entrySet()) {
            if (e.getKey().startsWith("key_") && e.getValue() instanceof String) {
                try {
                    out.put(Integer.parseInt(e.getKey().substring(4)), (String) e.getValue());
                } catch (NumberFormatException ignored) { }
            }
        }
        return out;
    }

    // --- pinned apps (large row at the top) ---
    static final String DEFAULT_PINNED = "org.smarttube.stable,org.smarttube.beta,com.limelight,com.spotify.tv.android,com.stremio.one";

    static List<String> pinned(Context c) {
        List<String> out = new ArrayList<>();
        for (String p : get(c).getString("pinned", DEFAULT_PINNED).split(",")) {
            if (!p.trim().isEmpty()) out.add(p.trim());
        }
        return out;
    }

    // --- Home key ---
    static boolean replaceHome(Context c) {
        return get(c).getBoolean("replace_home", true);
    }

    static void setReplaceHome(Context c, boolean v) {
        get(c).edit().putBoolean("replace_home", v).apply();
    }

    /** Until when the Amazon home may stay open without being sent back to Ambient. */
    static long amazonUntil(Context c) {
        return get(c).getLong("amazon_until", 0);
    }

    static void setAmazonUntil(Context c, long t) {
        get(c).edit().putLong("amazon_until", t).apply();
    }

    // --- weather ---
    static String lat(Context c) { return get(c).getString("lat", "41.8919"); } // Rome if not set
    static String lon(Context c) { return get(c).getString("lon", "12.5113"); }
    static String city(Context c) { return get(c).getString("city", "Rome"); }
    // --- modules chosen in install.ps1 (all on if not set) ---
    static boolean moduleOn(Context c, String name) { return get(c).getBoolean("mod_" + name, true); }

    /** Interface language: "en" (default) or "it". */
    static String lang(Context c) { return get(c).getString("lang", "en"); }

    /** Language of the word of the day; if not chosen, the interface language. */
    static String wordsLang(Context c) { return get(c).getString("words_lang", lang(c)); }

    static String weatherJson(Context c) { return get(c).getString("weather_json", ""); }
    static long weatherTs(Context c) { return get(c).getLong("weather_ts", 0); }

    static void setWeather(Context c, String text, long ts) {
        get(c).edit().putString("weather_json", text).putLong("weather_ts", ts).apply();
    }
}

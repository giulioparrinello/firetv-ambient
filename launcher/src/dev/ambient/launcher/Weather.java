package dev.ambient.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Weather from open-meteo.com (free, no account and no key): current conditions, next hours,
 * next days, sunrise and sunset. The raw JSON is cached in Prefs.
 */
final class Weather {
    private Weather() {}

    static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, FOG = 3, DRIZZLE = 4, RAIN = 5, SNOW = 6, STORM = 7;

    static final class Hour {
        String label;
        int temp, code, pop;
        boolean day;
    }

    static final class Day {
        String label;
        int max, min, code, pop;
    }

    static final class Forecast {
        int temp, feels, humidity, wind, code, max, min;
        boolean day;
        /** Raining now; otherwise rainAt is the hour (e.g. "21") of the first likely rain within 3 hours. */
        boolean rainNow;
        String rainAt;
        int rainPop;
        String sunrise = "", sunset = "", updated = "";
        long sunriseMs, sunsetMs;
        final List<Hour> hours = new ArrayList<>();
        final List<Day> days = new ArrayList<>();
    }

    /** Downloads the full JSON, or null. */
    static String fetchJson(String lat, String lon) {
        HttpURLConnection c = null;
        try {
            double la = Double.parseDouble(lat), lo = Double.parseDouble(lon);
            URL u = new URL(String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,is_day,precipitation"
                            + "&hourly=temperature_2m,weather_code,precipitation_probability,is_day"
                            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_probability_max"
                            + "&timezone=auto&forecast_days=7", la, lo));
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            String s = sb.toString();
            parse(s); // drop malformed answers
            return s;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** null if the JSON is missing or unreadable. */
    static Forecast parse(String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(json);
            Forecast f = new Forecast();
            JSONObject cur = o.getJSONObject("current");
            f.temp = (int) Math.round(cur.getDouble("temperature_2m"));
            f.feels = (int) Math.round(cur.getDouble("apparent_temperature"));
            f.humidity = cur.optInt("relative_humidity_2m");
            f.wind = (int) Math.round(cur.optDouble("wind_speed_10m", 0));
            f.code = cur.getInt("weather_code");
            f.day = cur.optInt("is_day", 1) == 1;
            f.rainNow = cur.optDouble("precipitation", 0) > 0.05 || wet(f.code);
            String now = cur.getString("time"); // "2026-12-08T17:45", local time
            f.updated = now.length() >= 16 ? now.substring(11, 16) : "";

            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
            JSONObject d = o.getJSONObject("daily");
            JSONArray dt = d.getJSONArray("time");
            String today = now.substring(0, 10);
            int first = 0;
            while (first < dt.length() && dt.getString(first).compareTo(today) < 0) first++;
            for (int i = first; i < dt.length() && f.days.size() < 6; i++) {
                Day x = new Day();
                x.code = d.getJSONArray("weather_code").getInt(i);
                x.max = (int) Math.round(d.getJSONArray("temperature_2m_max").getDouble(i));
                x.min = (int) Math.round(d.getJSONArray("temperature_2m_min").getDouble(i));
                x.pop = d.getJSONArray("precipitation_probability_max").optInt(i, 0);
                if (i == first) {
                    x.label = L.t("Today");
                    f.max = x.max;
                    f.min = x.min;
                    String sr = d.getJSONArray("sunrise").getString(i), ss = d.getJSONArray("sunset").getString(i);
                    f.sunrise = sr.substring(11, 16);
                    f.sunset = ss.substring(11, 16);
                    f.sunriseMs = iso.parse(sr).getTime();
                    f.sunsetMs = iso.parse(ss).getTime();
                } else {
                    Date day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dt.getString(i));
                    String l = new SimpleDateFormat("EEE", L.locale()).format(day).replace(".", "");
                    x.label = Character.toUpperCase(l.charAt(0)) + l.substring(1);
                }
                f.days.add(x);
            }

            JSONObject h = o.getJSONObject("hourly");
            JSONArray ht = h.getJSONArray("time");
            String hourNow = now.substring(0, 13);
            int start = 0;
            while (start < ht.length() && ht.getString(start).substring(0, 13).compareTo(hourNow) < 0) start++;
            for (int i = start + 1; i < ht.length() && f.hours.size() < 12; i++) {
                Hour x = new Hour();
                x.label = ht.getString(i).substring(11, 13);
                x.temp = (int) Math.round(h.getJSONArray("temperature_2m").getDouble(i));
                x.code = h.getJSONArray("weather_code").getInt(i);
                x.pop = h.getJSONArray("precipitation_probability").optInt(i, 0);
                x.day = h.getJSONArray("is_day").optInt(i, 1) == 1;
                f.hours.add(x);
                if (!f.rainNow && f.rainAt == null && f.hours.size() <= 3 && (x.pop >= 50 || wet(x.code))) {
                    f.rainAt = x.label;
                    f.rainPop = x.pop;
                }
            }
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    /** WMO codes used by open-meteo, grouped by icon. */
    static int kind(int code) {
        if (code == 0) return CLEAR;
        if (code <= 2) return PARTLY;
        if (code == 3) return CLOUDY;
        if (code == 45 || code == 48) return FOG;
        if (code >= 51 && code <= 57) return DRIZZLE;
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return RAIN;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if (code >= 95) return STORM;
        return CLOUDY;
    }

    /** Code with rain, drizzle or a thunderstorm. */
    static boolean wet(int code) {
        int k = kind(code);
        return k == DRIZZLE || k == RAIN || k == STORM;
    }

    /** Code to use for the icon: if rain is close, the icon already shows rain. */
    static int iconCode(Forecast f) {
        return !f.rainNow && f.rainAt != null ? 61 : f.code;
    }

    static String describe(int code) {
        if (code == 0) return L.t("Clear");
        if (code == 1) return L.t("Mostly clear");
        if (code == 2) return L.t("Partly cloudy");
        if (code == 3) return L.t("Cloudy");
        if (code == 45 || code == 48) return L.t("Fog");
        if (code >= 51 && code <= 57) return L.t("Drizzle");
        if (code >= 61 && code <= 67) return code >= 65 ? L.t("Heavy rain") : L.t("Rain");
        if (code >= 71 && code <= 77) return L.t("Snow");
        if (code >= 80 && code <= 82) return L.t("Showers");
        if (code == 85 || code == 86) return L.t("Snow");
        if (code >= 95) return L.t("Thunderstorm");
        return L.t("Changeable");
    }
}

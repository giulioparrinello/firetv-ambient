package dev.ambient.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Spotify Web API: reads what you are listening to on any device (phone, PC, the TV) and
 * controls it (needs Premium).
 *
 * Access with PKCE: the stick only keeps the client id of your Spotify app and the refresh
 * token, never a client secret. The login happens once on the PC with spotify-login.py,
 * which sends the two values over adb (ConfigReceiver).
 * Spotify sometimes rotates the refresh token: the new one is saved right away.
 */
final class SpotifyApi {
    static final String SCOPES = "user-read-currently-playing user-read-playback-state user-modify-playback-state";

    /** One thread for all calls: no network on the UI thread, and never two refreshes at once. */
    static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private static SpotifyApi instance;
    private final Context c;
    private String access;
    private long accessUntil;
    private final Backoff backoff = new Backoff();
    /** Wait imposed by Spotify on the last call, 0 if it was not limited. Read it on the IO thread. */
    long limitedMs;
    private String artUrl;
    private Bitmap artBmp;

    static synchronized SpotifyApi get(Context c) {
        if (instance == null) instance = new SpotifyApi(c.getApplicationContext());
        return instance;
    }

    private SpotifyApi(Context c) { this.c = c; }

    static boolean configured(Context c) {
        SharedPreferences p = Prefs.get(c);
        return p.getString("sp_client", null) != null && p.getString("sp_refresh", null) != null;
    }

    /** State of the account's Spotify player. */
    static final class State {
        boolean ok;          // the call succeeded
        boolean active;      // there is a Spotify session on some device
        boolean playing;
        String title, artist, album, device, deviceType, error;
        long progress, duration, at;
        long limitedMs;      // Spotify's request limit was hit: how long until the next attempt
        Bitmap art;

        long position() {
            if (!playing) return progress;
            return Math.min(duration, progress + (SystemClock.elapsedRealtime() - at));
        }
    }

    // ---------- reading ----------

    State state() {
        State s = new State();
        try {
            Resp r = call("GET", "/me/player?additional_types=episode", null);
            s.ok = r.code == 200 || r.code == 204;
            if (r.code == 429) { s.limitedMs = limitedMs; s.error = limitText(limitedMs); return s; }
            if (r.code == 204 || r.body == null || r.body.isEmpty()) return s;
            if (r.code != 200) { s.error = "HTTP " + r.code; return s; }
            JSONObject j = new JSONObject(r.body);
            s.active = true;
            s.at = SystemClock.elapsedRealtime();
            s.playing = j.optBoolean("is_playing");
            s.progress = j.optLong("progress_ms");
            JSONObject dev = j.optJSONObject("device");
            if (dev != null) {
                s.device = dev.optString("name", null);
                s.deviceType = dev.optString("type", null);
            }
            JSONObject item = j.optJSONObject("item");
            if (item != null) {
                s.title = item.optString("name", null);
                s.duration = item.optLong("duration_ms");
                JSONArray artists = item.optJSONArray("artists");
                if (artists != null && artists.length() > 0) {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < artists.length() && i < 3; i++) {
                        if (i > 0) b.append(", ");
                        b.append(artists.getJSONObject(i).optString("name"));
                    }
                    s.artist = b.toString();
                }
                JSONObject album = item.optJSONObject("album");
                if (album == null) album = item.optJSONObject("show"); // podcast
                if (album != null) {
                    s.album = album.optString("name", null);
                    if (s.artist == null) s.artist = album.optString("publisher", null);
                    s.art = art(pickImage(album.optJSONArray("images")));
                }
            } else if ("ad".equals(j.optString("currently_playing_type"))) {
                s.title = L.t("Advertisement");
            }
        } catch (Exception e) {
            s.error = e.getClass().getSimpleName();
        }
        return s;
    }

    private static String pickImage(JSONArray imgs) {
        if (imgs == null || imgs.length() == 0) return null;
        // the smallest one that is at least 300 px; otherwise the first
        String best = imgs.optJSONObject(0).optString("url", null);
        int bestW = Integer.MAX_VALUE;
        for (int i = 0; i < imgs.length(); i++) {
            JSONObject o = imgs.optJSONObject(i);
            int w = o.optInt("width", 0);
            if (w >= 300 && w < bestW) { bestW = w; best = o.optString("url", best); }
        }
        return best;
    }

    private Bitmap art(String url) {
        if (url == null) return null;
        if (url.equals(artUrl)) return artBmp;
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(5000);
            h.setReadTimeout(8000);
            try (InputStream in = h.getInputStream()) {
                Bitmap b = BitmapFactory.decodeStream(in);
                if (b != null) { artUrl = url; artBmp = b; }
                return b;
            }
        } catch (Exception e) {
            return artBmp;
        }
    }

    // ---------- commands ----------

    boolean next() { return ok(call0("POST", "/me/player/next", null)); }

    boolean previous() { return ok(call0("POST", "/me/player/previous", null)); }

    boolean pause() { return ok(call0("PUT", "/me/player/pause", null)); }

    /**
     * Resumes playback. If no device is active it moves it to the Fire TV (if the TV's Spotify
     * app is among the devices). Returns false if there is no device to play on: the caller
     * then opens the app.
     */
    boolean play() {
        Resp r = call0("PUT", "/me/player/play", null);
        if (ok(r)) return true;
        if (limitedMs > 0) return false;
        String id = tvDevice();
        if (id == null) return false;
        return ok(call0("PUT", "/me/player", "{\"device_ids\":[\"" + id + "\"],\"play\":true}"));
    }

    private String tvDevice() {
        try {
            Resp r = call("GET", "/me/player/devices", null);
            if (r.code != 200) return null;
            JSONArray ds = new JSONObject(r.body).optJSONArray("devices");
            if (ds == null) return null;
            String any = null;
            for (int i = 0; i < ds.length(); i++) {
                JSONObject d = ds.getJSONObject(i);
                if (d.optBoolean("is_restricted")) continue;
                String type = d.optString("type", "");
                String name = d.optString("name", "").toLowerCase();
                if (type.equalsIgnoreCase("TV") || name.contains("fire") || name.contains("aftss")) return d.optString("id");
                if (any == null) any = d.optString("id");
            }
            return any;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean ok(Resp r) { return r != null && r.code >= 200 && r.code < 300; }

    private Resp call0(String method, String path, String json) {
        try { return call(method, path, json); } catch (Exception e) { return null; }
    }

    // ---------- HTTP ----------

    private static final class Resp {
        int code;
        String body, retryAfter;
    }

    private Resp call(String method, String path, String json) throws Exception {
        int q = path.indexOf('?');
        String endpoint = method + " " + (q < 0 ? path : path.substring(0, q));
        limitedMs = backoff.remaining(endpoint, SystemClock.elapsedRealtime());
        if (limitedMs > 0) return limited();
        String tok = token();
        if (tok == null) return limited();
        Resp r = request(method, path, json, tok);
        if (r.code == 401) { // token expired or revoked: one new attempt only
            access = null;
            tok = token();
            if (tok == null) return limited();
            r = request(method, path, json, tok);
        }
        if (r.code == 429) hit(endpoint, r.retryAfter, r.body);
        return r;
    }

    private static Resp limited() {
        Resp r = new Resp();
        r.code = 429;
        return r;
    }

    private void hit(String endpoint, String retryAfter, String body) {
        limitedMs = backoff.hit(endpoint, retryAfter, body, SystemClock.elapsedRealtime());
        Log.w(GuardService.TAG, "Spotify limit on " + endpoint + ": waiting " + limitedMs / 1000 + " s");
    }

    /** "Spotify request limit reached: back at 18:40" */
    static String limitText(long ms) {
        return L.t("Spotify request limit reached: back at ")
                + new SimpleDateFormat("HH:mm", L.locale()).format(new Date(System.currentTimeMillis() + ms));
    }

    private Resp request(String method, String path, String json, String tok) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("https://api.spotify.com/v1" + path).openConnection();
        h.setRequestMethod(method);
        h.setConnectTimeout(5000);
        h.setReadTimeout(8000);
        h.setRequestProperty("Authorization", "Bearer " + tok);
        if (!"GET".equals(method)) {
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            byte[] b = (json == null ? "" : json).getBytes("UTF-8");
            h.setFixedLengthStreamingMode(b.length);
            try (OutputStream o = h.getOutputStream()) { o.write(b); }
        }
        Resp r = new Resp();
        r.code = h.getResponseCode();
        r.retryAfter = h.getHeaderField("Retry-After");
        r.body = read(r.code >= 400 ? h.getErrorStream() : h.getInputStream());
        h.disconnect();
        return r;
    }

    /** A valid access token, renewed with the refresh token when about to expire. Null while Spotify limits the renewal. */
    private synchronized String token() throws Exception {
        long now = SystemClock.elapsedRealtime();
        if (access != null && now < accessUntil) return access;
        limitedMs = backoff.remaining("token", now);
        if (limitedMs > 0) return null;
        SharedPreferences p = Prefs.get(c);
        String client = p.getString("sp_client", null), refresh = p.getString("sp_refresh", null);
        if (client == null || refresh == null) throw new IllegalStateException(L.t("Spotify not connected"));

        HttpURLConnection h = (HttpURLConnection) new URL("https://accounts.spotify.com/api/token").openConnection();
        h.setRequestMethod("POST");
        h.setConnectTimeout(5000);
        h.setReadTimeout(8000);
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        String form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8")
                + "&client_id=" + URLEncoder.encode(client, "UTF-8");
        byte[] b = form.getBytes("UTF-8");
        h.setFixedLengthStreamingMode(b.length);
        try (OutputStream o = h.getOutputStream()) { o.write(b); }
        int code = h.getResponseCode();
        String body = read(code >= 400 ? h.getErrorStream() : h.getInputStream());
        String retryAfter = h.getHeaderField("Retry-After");
        h.disconnect();
        if (code == 429) { hit("token", retryAfter, body); return null; }
        if (code != 200) {
            if (code == 400 && body != null && body.contains("invalid_grant")) {
                p.edit().remove("sp_refresh").apply(); // revoked: a new login from the PC is needed
            }
            throw new IllegalStateException("token HTTP " + code);
        }
        JSONObject j = new JSONObject(body);
        access = j.getString("access_token");
        accessUntil = now + (j.optLong("expires_in", 3600) - 120) * 1000L;
        String rotated = j.optString("refresh_token", null);
        if (rotated != null && !rotated.isEmpty() && !rotated.equals(refresh)) {
            p.edit().putString("sp_refresh", rotated).commit();
        }
        return access;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return null;
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        }
    }
}

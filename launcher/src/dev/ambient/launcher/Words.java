package dev.ambient.launcher;

import android.content.Context;
import android.graphics.Typeface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/** Word of the day: lists in assets/words.json (Italian) and words_en.json, one word per day, the same all day long. */
final class Words {
    private Words() {}

    static final class Entry {
        String word, gram, etym, example;
        final List<String> meanings = new ArrayList<>();
    }

    private static List<Entry> all;

    static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    static final Typeface SERIF_ITALIC = Typeface.create("serif", Typeface.ITALIC);

    private static String loadedLang;

    static synchronized List<Entry> all(Context c) {
        String lang = Prefs.wordsLang(c);
        if (all != null && lang.equals(loadedLang)) return all;
        loadedLang = lang;
        List<Entry> out = new ArrayList<>();
        String asset = "en".equals(lang) ? "words_en.json" : "words.json";
        try (InputStream in = c.getAssets().open(asset)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            JSONArray a = new JSONArray(b.toString("UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.word = o.getString("w");
                e.gram = o.optString("g");
                e.etym = o.optString("e");
                e.example = o.optString("x");
                JSONArray m = o.getJSONArray("m");
                for (int j = 0; j < m.length(); j++) e.meanings.add(m.getString(j));
                out.add(e);
            }
        } catch (Exception ignored) { }
        all = out;
        return all;
    }

    /** Days since the epoch, in the local time zone: changes at midnight. */
    static long today() {
        long now = System.currentTimeMillis();
        return (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L;
    }

    /** The word for a day: step 37 (coprime with the length), on a list already shuffled in the file. */
    static Entry forDay(Context c, long day) {
        List<Entry> l = all(c);
        if (l.isEmpty()) return null;
        int n = l.size();
        int step = 37;
        while (gcd(step, n) != 1) step++;
        long i = ((day % n) * step + 11) % n;
        if (i < 0) i += n;
        return l.get((int) i);
    }

    private static int gcd(int a, int b) { return b == 0 ? a : gcd(b, a % b); }
}

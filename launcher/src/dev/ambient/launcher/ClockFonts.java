package dev.ambient.launcher;

import android.content.Context;
import android.graphics.Typeface;

/**
 * Clock fonts. The bundled ones (assets/clock_*.ttf: aapt2 on Windows breaks subfolders) are cut down to digits and colon,
 * ~3 KB each, all under the SIL OFL licence. The stick's own fonts work too, with "sys:File.ttf".
 */
final class ClockFonts {
    private ClockFonts() {}

    static final String DEFAULT = "roboto-thin";

    /** name, label */
    static final String[][] ALL = {
            {"roboto-thin", L.t("Roboto Thin (default)")},
            {"geist", "Geist"},
            {"bigshoulders", "Big Shoulders Display"},
            {"unbounded", "Unbounded"},
            {"fraunces", "Fraunces"},
            {"monasans", "Mona Sans"},
            {"archivo", "Archivo"},
            {"dmsans", "DM Sans"},
            {"sourceserif", "Source Serif 4"},
            {"geistmono", "Geist Mono"},
            {"sys:AndroidClock.ttf", "Android Clock"},
            {"sys:Amazon-Ember-Thin.ttf", "Amazon Ember Thin"},
            {"sys:AmazonEmberDisplay_Lt.ttf", "Amazon Ember Display"},
            {"sys:RobotoCondensed-Light.ttf", "Roboto Condensed Light"},
    };

    static String current(Context c) {
        return Prefs.get(c).getString("clock_font", DEFAULT);
    }

    static Typeface load(Context c, String name) {
        try {
            if (name == null || DEFAULT.equals(name)) return Ui.THIN;
            if (name.startsWith("sys:")) return Typeface.createFromFile("/system/fonts/" + name.substring(4));
            return Typeface.createFromAsset(c.getAssets(), "clock_" + name + ".ttf");
        } catch (Exception e) {
            return Ui.THIN;
        }
    }
}

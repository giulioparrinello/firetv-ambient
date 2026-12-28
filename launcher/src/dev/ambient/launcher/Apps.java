package dev.ambient.launcher;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The list of apps to show, with banner and dominant colour. */
final class Apps {
    private Apps() {}

    static final class Entry {
        String pkg;
        String activity;
        String label;
        Drawable banner;   // 16:9 banner of TV apps, if there is one
        Drawable icon;
        int color;         // dominant colour, for the background
        int launches;
    }

    /** System apps worth showing. All other system apps stay hidden. */
    private static final Set<String> SYSTEM_ALLOWED = new HashSet<>(Arrays.asList(
            "com.amazon.venezia"   // Appstore
    ));

    /**
     * Custom look: package -> {package to take the banner from, name to show}.
     * SmartTube is shown with the YouTube banner.
     */
    private static final Map<String, String[]> LOOK = new HashMap<>();
    static {
        LOOK.put("org.smarttube.stable", new String[]{"com.amazon.firetv.youtube", "YouTube"});
        LOOK.put("org.smarttube.beta", new String[]{"com.amazon.firetv.youtube", "YouTube"});
        LOOK.put("com.liskovsoft.smarttubetv.beta", new String[]{"com.amazon.firetv.youtube", "YouTube"});
    }

    private static final Set<String> HIDDEN = new HashSet<>(Arrays.asList(
            "com.amazon.tv.launcher",
            "dev.ambient.launcher"
    ));

    static List<Entry> load(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, Entry> map = new LinkedHashMap<>();
        addAll(c, pm, map, Intent.CATEGORY_LEANBACK_LAUNCHER, true);
        addAll(c, pm, map, Intent.CATEGORY_LAUNCHER, false);

        List<Entry> out = new ArrayList<>(map.values());
        for (Entry e : out) e.launches = Prefs.launches(c, e.pkg);
        final Collator coll = Collator.getInstance(L.locale());
        Collections.sort(out, (a, b) -> {
            if (a.launches != b.launches) return b.launches - a.launches;
            return coll.compare(a.label, b.label);
        });
        return out;
    }

    private static void addAll(Context c, PackageManager pm, Map<String, Entry> map, String category, boolean tv) {
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(category);
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (map.containsKey(pkg) || HIDDEN.contains(pkg)) continue;
            ApplicationInfo ai = ri.activityInfo.applicationInfo;
            boolean system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            if (system && !SYSTEM_ALLOWED.contains(pkg)) continue;
            if (!ai.enabled) continue;

            Entry e = new Entry();
            e.pkg = pkg;
            e.activity = ri.activityInfo.name;
            CharSequence l = ri.loadLabel(pm);
            e.label = l == null ? pkg : l.toString().trim();
            if (tv) {
                try { e.banner = ri.activityInfo.loadBanner(pm); } catch (Exception ignored) { }
            }
            try { e.icon = ri.loadIcon(pm); } catch (Exception ignored) { }
            String[] look = LOOK.get(pkg);
            if (look != null) {
                Drawable b = borrowedBanner(c, look[0], pkg);
                if (b != null) e.banner = b;
                e.label = look[1];
            }
            Drawable src = e.banner != null ? e.banner : e.icon;
            e.color = src == null ? 0xFF4C3AE0 : dominant(src);
            map.put(pkg, e);
        }
    }

    /** Banner taken from another app; saved to a file, so it stays even if that app is uninstalled. */
    private static Drawable borrowedBanner(Context c, String donor, String forPkg) {
        File f = new File(c.getFilesDir(), "banner_" + forPkg + ".png");
        PackageManager pm = c.getPackageManager();
        Drawable d = null;
        try {
            Intent i = pm.getLeanbackLaunchIntentForPackage(donor);
            if (i != null) d = pm.getActivityBanner(i);
            if (d == null) d = pm.getApplicationBanner(donor);
        } catch (Exception ignored) { }
        if (d != null) {
            Bitmap bm = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bm);
            d.setBounds(0, 0, 320, 180);
            d.draw(cv);
            try (FileOutputStream out = new FileOutputStream(f)) {
                bm.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (Exception ignored) { }
            return new BitmapDrawable(c.getResources(), bm);
        }
        if (f.exists()) {
            Bitmap bm = BitmapFactory.decodeFile(f.getPath());
            if (bm != null) return new BitmapDrawable(c.getResources(), bm);
        }
        return null;
    }

    /** Average colour weighted by saturation, then made vivid but dark enough for the background. */
    static int dominant(Drawable d) {
        try {
            Drawable copy = d.getConstantState() != null ? d.getConstantState().newDrawable().mutate() : d;
            Bitmap bm = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bm);
            copy.setBounds(0, 0, 32, 18);
            copy.draw(cv);
            float[] hsv = new float[3];
            double r = 0, g = 0, b = 0, w = 0;
            for (int y = 0; y < 18; y++) {
                for (int x = 0; x < 32; x++) {
                    int p = bm.getPixel(x, y);
                    if (Color.alpha(p) < 128) continue;
                    Color.colorToHSV(p, hsv);
                    double wt = 0.03 + hsv[1] * hsv[2] * hsv[2];
                    r += Color.red(p) * wt;
                    g += Color.green(p) * wt;
                    b += Color.blue(p) * wt;
                    w += wt;
                }
            }
            bm.recycle();
            if (w <= 0) return 0xFF4C3AE0;
            int c = Color.rgb((int) (r / w), (int) (g / w), (int) (b / w));
            Color.colorToHSV(c, hsv);
            if (hsv[1] < 0.12f) {           // almost grey: keep it neutral and cool
                hsv[0] = 230f;
                hsv[1] = 0.25f;
            } else {
                hsv[1] = Math.max(hsv[1], 0.55f);
            }
            hsv[2] = 0.78f;
            return Color.HSVToColor(hsv);
        } catch (Exception e) {
            return 0xFF4C3AE0;
        }
    }

    static String label(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    static boolean launch(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) {
            Toast.makeText(c, L.t("Can't open ") + label(c, pkg), Toast.LENGTH_SHORT).show();
            return false;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            c.startActivity(i);
            Prefs.countLaunch(c, pkg);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(c, L.t("Can't open ") + label(c, pkg), Toast.LENGTH_SHORT).show();
            return false;
        }
    }
}

package dev.ambient.launcher;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * Three colours from the cover art for the ambient background: hues grouped in 12 slices,
 * weighted by saturation and amount, then brought to a brightness that suits the dark backdrop.
 */
final class CoverPalette {
    private CoverPalette() {}

    static int[] of(Bitmap src, int[] fallback) {
        if (src == null) return fallback;
        Bitmap b = Bitmap.createScaledBitmap(src, 24, 24, true);
        float[] weight = new float[12];
        float[][] sum = new float[12][3]; // sum of h(x,y on a circle), s, v
        float[] hsv = new float[3];
        float greyW = 0, greyV = 0;
        for (int y = 0; y < 24; y++) {
            for (int x = 0; x < 24; x++) {
                Color.colorToHSV(b.getPixel(x, y), hsv);
                if (hsv[2] < 0.12f) continue;                 // black
                if (hsv[1] < 0.18f) { greyW += 1; greyV += hsv[2]; continue; }
                int k = ((int) (hsv[0] / 30f)) % 12;
                float w = hsv[1] * (0.4f + hsv[2]);
                weight[k] += w;
                double rad = Math.toRadians(hsv[0]);
                sum[k][0] += (float) Math.cos(rad) * w;
                sum[k][1] += (float) Math.sin(rad) * w;
                sum[k][2] += hsv[1] * w;
            }
        }
        if (b != src) b.recycle();

        int[] out = new int[3];
        int n = 0;
        boolean[] used = new boolean[12];
        for (int i = 0; i < 3; i++) {
            int best = -1;
            for (int k = 0; k < 12; k++) {
                if (used[k] || weight[k] < 2f) continue;
                if (best < 0 || weight[k] > weight[best]) best = k;
            }
            if (best < 0) break;
            used[best] = true;
            // neighbouring slices are almost the same colour: skip them
            used[(best + 1) % 12] = true;
            used[(best + 11) % 12] = true;
            float h = (float) Math.toDegrees(Math.atan2(sum[best][1], sum[best][0]));
            if (h < 0) h += 360;
            float s = Math.max(0.55f, Math.min(0.9f, sum[best][2] / weight[best]));
            out[n++] = Color.HSVToColor(new float[]{h, s, 0.78f});
        }
        if (n == 0) {
            // black and white cover: soft purple
            return new int[]{0xFF5B4B9A, 0xFF3A3F6E, 0xFF6E4A7E};
        }
        // fewer than three hues: darker, shifted variants of the first
        float[] base = new float[3];
        Color.colorToHSV(out[0], base);
        while (n < 3) {
            float h = (base[0] + (n == 1 ? 28 : -32) + 360) % 360;
            out[n] = Color.HSVToColor(new float[]{h, base[1] * 0.9f, n == 1 ? 0.62f : 0.70f});
            n++;
        }
        return out;
    }
}

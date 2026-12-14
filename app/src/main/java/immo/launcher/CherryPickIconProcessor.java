package immo.launcher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import java.lang.reflect.Field;
import java.util.WeakHashMap;

/**
 * Icon Plate & Foreground Glyph separator ported from CherryPick-Icons 0.3.4 (IconBitmapProcessor.kt).
 *
 * Separates any OOS15 app icon into:
 *  - plateMaskBitmap: exact anti-aliased squircle outline mask (fed into Kyant Liquid Glass lens)
 *  - glyphBitmap: crisp unblended foreground logo drawn cleanly above the refracted glass plate
 * Full-bleed photos/artwork with no flat plate are flagged as isArtwork=true so they keep
 * their full artwork with a subtle glass lens rim instead of stripping content.
 */
final class CherryPickIconProcessor {
    static final class ProcessedIcon {
        final Bitmap glyphBitmap;
        final Bitmap plateMaskBitmap;
        final int bgColor;
        final boolean isArtwork;

        ProcessedIcon(Bitmap glyphBitmap, Bitmap plateMaskBitmap, int bgColor, boolean isArtwork) {
            this.glyphBitmap = glyphBitmap;
            this.plateMaskBitmap = plateMaskBitmap;
            this.bgColor = bgColor;
            this.isArtwork = isArtwork;
        }
    }

    private static final class CacheEntry {
        final int generationId;
        final ProcessedIcon processed;
        CacheEntry(int generationId, ProcessedIcon processed) {
            this.generationId = generationId;
            this.processed = processed;
        }
    }

    private static final WeakHashMap<Bitmap, CacheEntry> CACHE = new WeakHashMap<>();

    private CherryPickIconProcessor() {}

    /** Extracts the underlying Bitmap from FastBitmapDrawable / OplusFastBitmapDrawable / BitmapDrawable. */
    static Bitmap extractBitmap(Drawable d) {
        if (d == null) return null;
        if (d instanceof BitmapDrawable bd) {
            Bitmap b = bd.getBitmap();
            if (b != null && !b.isRecycled()) return b;
        }
        // Check OOS15 FastBitmapDrawable / OplusFastBitmapDrawable mBitmapInfo.icon or mBitmap
        Class<?> cls = d.getClass();
        while (cls != null && cls != Object.class) {
            for (String fn : new String[]{"mBitmap", "mIconBitmap"}) {
                try {
                    Field f = cls.getDeclaredField(fn);
                    f.setAccessible(true);
                    Object v = f.get(d);
                    if (v instanceof Bitmap b && !b.isRecycled()) return b;
                } catch (Throwable ignored) {}
            }
            try {
                Field fInfo = cls.getDeclaredField("mBitmapInfo");
                fInfo.setAccessible(true);
                Object info = fInfo.get(d);
                if (info != null) {
                    Field fIcon = info.getClass().getField("icon");
                    Object v = fIcon.get(info);
                    if (v instanceof Bitmap b && !b.isRecycled()) return b;
                }
            } catch (Throwable ignored) {}
            cls = cls.getSuperclass();
        }
        return null;
    }

    /** Rasterizes a small drawable if no backing bitmap was exposed via reflection. */
    static Bitmap rasterizeFallback(Drawable d, int maxSize) {
        if (d == null) return null;
        int w = d.getIntrinsicWidth();
        int h = d.getIntrinsicHeight();
        if (w <= 0 || h <= 0) {
            w = maxSize;
            h = maxSize;
        }
        int size = Math.min(maxSize, Math.max(w, h));
        if (size <= 4) return null;
        try {
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            android.graphics.Rect prev = new android.graphics.Rect(d.getBounds());
            d.setBounds(0, 0, size, size);
            d.draw(c);
            d.setBounds(prev);
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static synchronized ProcessedIcon process(Bitmap src) {
        if (src == null || src.isRecycled()) return null;
        int gen = src.getGenerationId();
        CacheEntry existing = CACHE.get(src);
        if (existing != null && existing.generationId == gen) {
            return existing.processed;
        }
        ProcessedIcon result = compute(src);
        CACHE.put(src, new CacheEntry(gen, result));
        return result;
    }

    private static ProcessedIcon compute(Bitmap src) {
        int width = src.getWidth();
        int height = src.getHeight();
        if (width < 8 || height < 8) return null;

        // Downscale oversized icons cleanly to <= 192px for fast 1-time analysis
        Bitmap working = src;
        boolean needRecycle = false;
        if (src.getConfig() == Bitmap.Config.HARDWARE) {
            Bitmap cp = src.copy(Bitmap.Config.ARGB_8888, false);
            if (cp == null || cp.isRecycled()) return null;
            working = cp;
            needRecycle = true;
        }
        if (width > 192 || height > 192) {
            float sc = 192f / Math.max(width, height);
            int nw = Math.max(16, Math.round(width * sc));
            int nh = Math.max(16, Math.round(height * sc));
            Bitmap scaled = Bitmap.createScaledBitmap(working, nw, nh, true);
            if (needRecycle && !working.isRecycled()) working.recycle();
            working = scaled;
            needRecycle = true;
            width = nw;
            height = nh;
        }

        int[] pixels = new int[width * height];
        try {
            working.getPixels(pixels, 0, width, 0, 0, width, height);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (needRecycle && !working.isRecycled()) working.recycle();
        }

        // 1. 32,768-bucket 5-bit RGB histogram for dominant background plate color
        int[] buckets = new int[32768];
        int opaqueCount = 0;
        for (int p : pixels) {
            int a = (p >>> 24) & 0xff;
            if (a < 180) continue;
            opaqueCount++;
            int r = (p >>> 16) & 0xff;
            int g = (p >>> 8) & 0xff;
            int b = p & 0xff;
            int key = ((r >>> 3) << 10) | ((g >>> 3) << 5) | (b >>> 3);
            buckets[key]++;
        }
        if (opaqueCount < 50) return null;

        int maxBucketCount = 0;
        int topKey = -1;
        for (int i = 0; i < buckets.length; i++) {
            if (buckets[i] > maxBucketCount) {
                maxBucketCount = buckets[i];
                topKey = i;
            }
        }

        float topRatio = maxBucketCount / (float) opaqueCount;
        // Full-bleed artwork/photo detection (same rule as CherryPick IconBitmapProcessor.kt)
        boolean isArtwork = topRatio < 0.14f || topKey < 0;
        if (!isArtwork && topRatio < 0.24f) {
            int minHits = Math.max(2, opaqueCount / 12000);
            int populated = 0;
            for (int c : buckets) if (c >= minHits) populated++;
            if (populated >= 160) isArtwork = true;
        }

        int[] maskPixels = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int a = (pixels[i] >>> 24) & 0xff;
            maskPixels[i] = a == 0 ? 0 : ((a << 24) | 0x00FFFFFF);
        }

        if (isArtwork) {
            Bitmap maskBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            maskBmp.setPixels(maskPixels, 0, width, 0, 0, width, height);
            return new ProcessedIcon(null, maskBmp, 0x00000000, true);
        }

        long sumR = 0, sumG = 0, sumB = 0;
        int matchCount = 0;
        for (int p : pixels) {
            int a = (p >>> 24) & 0xff;
            if (a < 180) continue;
            int r = (p >>> 16) & 0xff;
            int g = (p >>> 8) & 0xff;
            int b = p & 0xff;
            int key = ((r >>> 3) << 10) | ((g >>> 3) << 5) | (b >>> 3);
            if (key == topKey) {
                sumR += r;
                sumG += g;
                sumB += b;
                matchCount++;
            }
        }
        if (matchCount == 0) return null;

        int bgR = (int) (sumR / matchCount);
        int bgG = (int) (sumG / matchCount);
        int bgB = (int) (sumB / matchCount);
        int bgColor = (0xFF << 24) | (bgR << 16) | (bgG << 8) | bgB;

        // 2. Find maximum contrast color (foreground glyph)
        double maxDist = 0.0;
        int fgR = 255, fgG = 255, fgB = 255;
        for (int p : pixels) {
            int a = (p >>> 24) & 0xff;
            if (a < 180) continue;
            int r = (p >>> 16) & 0xff;
            int g = (p >>> 8) & 0xff;
            int b = p & 0xff;
            double dr = r - bgR, dg = g - bgG, db = b - bgB;
            double d = Math.sqrt(dr * dr + dg * dg + db * db);
            if (d > maxDist) {
                maxDist = d;
                fgR = r;
                fgG = g;
                fgB = b;
            }
        }

        if (maxDist < 26.0) {
            Bitmap maskBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            maskBmp.setPixels(maskPixels, 0, width, 0, 0, width, height);
            return new ProcessedIcon(null, maskBmp, bgColor, true);
        }

        double bgThreshold = Math.max(16.0, maxDist * 0.09);
        int[] glyphPixels = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int a = (p >>> 24) & 0xff;
            if (a == 0) continue;
            int r = (p >>> 16) & 0xff;
            int g = (p >>> 8) & 0xff;
            int b = p & 0xff;
            double dr = r - bgR, dg = g - bgG, db = b - bgB;
            double d = Math.sqrt(dr * dr + dg * dg + db * db);
            if (d > bgThreshold) {
                double t = Math.max(0.0, Math.min(1.0, (d - bgThreshold) / (maxDist - bgThreshold)));
                int gAlpha = Math.max(0, Math.min(255, (int) (t * (a / 255.0) * 255.0)));
                int ur = t > 0.15 ? clamp255((int) ((r - (1.0 - t) * bgR) / t)) : fgR;
                int ug = t > 0.15 ? clamp255((int) ((g - (1.0 - t) * bgG) / t)) : fgG;
                int ub = t > 0.15 ? clamp255((int) ((b - (1.0 - t) * bgB) / t)) : fgB;
                glyphPixels[i] = (gAlpha << 24) | (ur << 16) | (ug << 8) | ub;
            }
        }

        Bitmap glyphBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        glyphBmp.setPixels(glyphPixels, 0, width, 0, 0, width, height);
        Bitmap maskBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        maskBmp.setPixels(maskPixels, 0, width, 0, 0, width, height);
        return new ProcessedIcon(glyphBmp, maskBmp, bgColor, false);
    }

    private static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }
}

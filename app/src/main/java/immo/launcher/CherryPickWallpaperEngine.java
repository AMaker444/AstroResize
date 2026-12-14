package immo.launcher;

import android.annotation.SuppressLint;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Point;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OOS 15 Wallpaper-Backed Blur Engine ported from CherryPick-Icons 0.3.4.
 *
 * Captures the real system wallpaper via ColorOS/OOS15 OplusWallpaperManager (with
 * WallpaperManager & file fallbacks), blurs it cleanly off-thread via StackBlur,
 * and maps any Dock, Folder, or Icon view's exact screen coordinates into a
 * wallpaper crop RectF for zero-flicker GPU Kyant Liquid Glass refraction.
 */
final class CherryPickWallpaperEngine {
    private static final String TAG = "AstroResize-CPWall";
    private static final int WORK_WIDTH = 360;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AstroResize-CPWall");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final Object LOCK = new Object();
    private static Bitmap sRawScaled;
    private static final Map<Integer, Bitmap> sBlurredByBucket = new HashMap<>();
    private static int sLastWallpaperId = Integer.MIN_VALUE;
    private static volatile boolean sLoading = false;
    private static volatile long sRevision = 0L;
    private static volatile Runnable sOnReadyCallback;

    private CherryPickWallpaperEngine() {}

    static void setOnReadyCallback(Runnable callback) {
        sOnReadyCallback = callback;
    }

    static long revision() {
        return sRevision;
    }

    static void invalidateAndReload(Context context) {
        synchronized (LOCK) {
            sLastWallpaperId = Integer.MIN_VALUE;
            sRawScaled = null;
            sBlurredByBucket.clear();
        }
        requestLoad(context, 18);
    }

    /**
     * Returns a blurred screen-aspect wallpaper bitmap for the given blurPercent (0..100).
     * Never blocks the UI thread; triggers background generation on cache miss and notifies callback.
     */
    static Bitmap getBlurredWallpaper(Context context, int blurPercent) {
        if (context == null) return null;
        int bucket = quantizeRadius(blurPercent);

        synchronized (LOCK) {
            Bitmap cached = sBlurredByBucket.get(bucket);
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
            if (sRawScaled != null && !sRawScaled.isRecycled()) {
                if (bucket == 0) return sRawScaled;
                if (!sLoading) {
                    sLoading = true;
                    final Bitmap rawRef = sRawScaled;
                    WORKER.execute(() -> blurBucketAsync(rawRef, bucket));
                }
                // Return closest available blurred bucket while the exact bucket renders (~6ms)
                for (Bitmap alt : sBlurredByBucket.values()) {
                    if (alt != null && !alt.isRecycled()) return alt;
                }
                return sRawScaled;
            }
        }

        requestLoad(context, bucket);
        return null;
    }

    static void checkWallpaperIdChanged(Context context) {
        if (context == null) return;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context.getApplicationContext());
            int id = wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            if (id != -1 && sLastWallpaperId != Integer.MIN_VALUE && id != sLastWallpaperId) {
                invalidateAndReload(context);
            }
        } catch (Throwable ignored) {}
    }

    private static int quantizeRadius(int blurPercent) {
        int clamped = Math.max(0, Math.min(100, blurPercent));
        if (clamped <= 2) return 0;
        // Map 3..100% -> StackBlur radius 4..32 on 360px-wide bitmap (matches smooth 16..64dp blur)
        int r = Math.round(4f + (clamped / 100f) * 28f);
        return ((r + 1) / 2) * 2; // bucket by 2px steps
    }

    private static void requestLoad(Context context, int initialBucket) {
        if (context == null) return;
        synchronized (LOCK) {
            if (sLoading) return;
            sLoading = true;
        }
        final Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        WORKER.execute(() -> {
            try {
                Bitmap raw = loadRawWallpaper(app);
                if (raw == null || raw.isRecycled()) return;
                DisplayMetrics dm = app.getResources().getDisplayMetrics();
                int screenW = Math.max(1, dm.widthPixels);
                int screenH = Math.max(1, dm.heightPixels);
                Bitmap scaled = centerCropToWorkBitmap(raw, screenW, screenH);
                if (scaled != raw && !raw.isRecycled()) {
                    try { raw.recycle(); } catch (Throwable ignored) {}
                }
                if (scaled == null || scaled.isRecycled()) return;

                Bitmap blurred = initialBucket > 0 ? stackBlurCopy(scaled, initialBucket) : scaled;
                int wpId = Integer.MIN_VALUE;
                try {
                    wpId = WallpaperManager.getInstance(app).getWallpaperId(WallpaperManager.FLAG_SYSTEM);
                } catch (Throwable ignored) {}

                synchronized (LOCK) {
                    sRawScaled = scaled;
                    sBlurredByBucket.clear();
                    sBlurredByBucket.put(0, scaled);
                    if (blurred != null) sBlurredByBucket.put(initialBucket, blurred);
                    if (wpId != -1) sLastWallpaperId = wpId;
                    sRevision++;
                }
                Log.i(TAG, "Wallpaper backdrop ready: " + scaled.getWidth() + "x" + scaled.getHeight() + " r=" + initialBucket);
                notifyReady();
            } catch (Throwable t) {
                Log.w(TAG, "Wallpaper load failed: " + t.getMessage());
            } finally {
                sLoading = false;
            }
        });
    }

    private static void blurBucketAsync(Bitmap rawRef, int bucket) {
        try {
            if (rawRef == null || rawRef.isRecycled()) return;
            Bitmap blurred = stackBlurCopy(rawRef, bucket);
            if (blurred != null && !blurred.isRecycled()) {
                synchronized (LOCK) {
                    if (sRawScaled == rawRef) {
                        if (sBlurredByBucket.size() >= 6) {
                            sBlurredByBucket.clear();
                            sBlurredByBucket.put(0, rawRef);
                        }
                        sBlurredByBucket.put(bucket, blurred);
                        sRevision++;
                    }
                }
                notifyReady();
            }
        } catch (Throwable ignored) {
        } finally {
            sLoading = false;
        }
    }

    private static void notifyReady() {
        Runnable cb = sOnReadyCallback;
        if (cb != null) MAIN.post(cb);
    }

    /**
     * Maps a screen-space rectangle [screenLeft, screenTop, screenRight, screenBottom]
     * onto the blurred wallpaper's pixel coordinates.
     */
    static void mapScreenRectToCrop(Bitmap wallpaper, int screenW, int screenH,
                                    float screenLeft, float screenTop,
                                    float screenRight, float screenBottom,
                                    RectF outCrop) {
        if (wallpaper == null || screenW <= 0 || screenH <= 0) {
            outCrop.set(0f, 0f, 1f, 1f);
            return;
        }
        float sx = wallpaper.getWidth() / (float) screenW;
        float sy = wallpaper.getHeight() / (float) screenH;
        float l = clamp(screenLeft * sx, 0f, Math.max(0f, wallpaper.getWidth() - 1f));
        float t = clamp(screenTop * sy, 0f, Math.max(0f, wallpaper.getHeight() - 1f));
        float r = clamp(screenRight * sx, l + 1f, wallpaper.getWidth());
        float b = clamp(screenBottom * sy, t + 1f, wallpaper.getHeight());
        outCrop.set(l, t, r, b);
    }

    /** Resolves a view's live screen coordinates into [out2] = {x, y}. */
    static boolean resolveViewScreenOrigin(View view, int[] out2) {
        if (view == null || !view.isAttachedToWindow()) return false;
        try {
            view.getLocationOnScreen(out2);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressLint("MissingPermission")
    private static Bitmap loadRawWallpaper(Context context) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        // 1. OOS15 / ColorOS native OplusWallpaperManager.getWallpaperBitmap (exact processed wallpaper!)
        try {
            Class<?> mgrCls = Class.forName("android.app.OplusWallpaperManager");
            Object mgr = mgrCls.getDeclaredConstructor().newInstance();
            Class<?> uhCls = Class.forName("android.os.UserHandle");
            int userId = (int) uhCls.getDeclaredMethod("myUserId").invoke(null);
            List<Point> sizes = new ArrayList<>(1);
            sizes.add(new Point(dm.widthPixels, dm.heightPixels));
            Method m = mgrCls.getMethod("getWallpaperBitmap", Context.class, List.class, int.class, int.class);
            Object res = m.invoke(mgr, context, sizes, WallpaperManager.FLAG_SYSTEM, userId);
            if (res instanceof Bitmap bmp && !bmp.isRecycled() && bmp.getWidth() > 0 && bmp.getHeight() > 0) {
                return ensureSoftwareArgb(bmp);
            }
        } catch (Throwable ignored) {}

        // 2. Standard WallpaperManager.getDrawable / peekDrawable (launcher holds READ_WALLPAPER_INTERNAL!)
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context);
            Drawable d = wm.getDrawable();
            if (d == null) d = wm.peekDrawable();
            if (d != null && d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0) {
                int dw = d.getIntrinsicWidth();
                int dh = d.getIntrinsicHeight();
                float scale = Math.min(1f, 720f / Math.max(dw, dh));
                int tw = Math.max(1, Math.round(dw * scale));
                int th = Math.max(1, Math.round(dh * scale));
                Bitmap bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                d.setBounds(0, 0, tw, th);
                d.draw(c);
                return bmp;
            }
        } catch (Throwable ignored) {}

        // 3. Direct system wallpaper file fallback
        try {
            File f = new File("/data/system/users/0/wallpaper");
            if (f.exists() && f.canRead()) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 2;
                Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
                if (bmp != null && !bmp.isRecycled()) return ensureSoftwareArgb(bmp);
            }
        } catch (Throwable ignored) {}

        return null;
    }

    private static Bitmap ensureSoftwareArgb(Bitmap src) {
        if (src.getConfig() == Bitmap.Config.ARGB_8888 && src.isMutable()) return src;
        Bitmap copy = src.copy(Bitmap.Config.ARGB_8888, false);
        return copy != null ? copy : src;
    }

    private static Bitmap centerCropToWorkBitmap(Bitmap src, int screenW, int screenH) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        if (sw <= 0 || sh <= 0) return null;

        float targetAspect = screenW / (float) Math.max(1, screenH);
        int outW = WORK_WIDTH;
        int outH = Math.max(1, Math.round(outW / targetAspect));

        float srcAspect = sw / (float) sh;
        int cropX = 0, cropY = 0, cropW = sw, cropH = sh;
        if (srcAspect > targetAspect * 1.01f) {
            cropW = Math.max(1, Math.round(sh * targetAspect));
            cropX = (sw - cropW) / 2;
        } else if (srcAspect < targetAspect * 0.99f) {
            cropH = Math.max(1, Math.round(sw / targetAspect));
            cropY = (sh - cropH) / 2;
        }

        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        android.graphics.Rect srcRect = new android.graphics.Rect(cropX, cropY, cropX + cropW, cropY + cropH);
        android.graphics.Rect dstRect = new android.graphics.Rect(0, 0, outW, outH);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, srcRect, dstRect, p);
        return out;
    }

    /** Fast StackBlur ported from CherryPick-Icons FastBlur.kt (zero native/RenderScript dependency). */
    private static Bitmap stackBlurCopy(Bitmap src, int radius) {
        if (radius < 1) return src;
        int w = src.getWidth();
        int h = src.getHeight();
        int[] pix = new int[w * h];
        src.getPixels(pix, 0, w, 0, 0, w, h);

        int wm = w - 1;
        int hm = h - 1;
        int wh = w * h;
        int div = radius + radius + 1;
        int[] r = new int[wh];
        int[] g = new int[wh];
        int[] b = new int[wh];
        int[] vmin = new int[Math.max(w, h)];

        int divsum = (div + 1) >> 1;
        divsum *= divsum;
        int[] dv = new int[256 * divsum];
        for (int i = 0; i < dv.length; i++) dv[i] = i / divsum;

        int[][] stack = new int[div][3];
        int r1 = radius + 1;
        int yw = 0, yi = 0;

        for (int y = 0; y < h; y++) {
            int rinsum = 0, ginsum = 0, binsum = 0;
            int routsum = 0, goutsum = 0, boutsum = 0;
            int rsum = 0, gsum = 0, bsum = 0;
            for (int i = -radius; i <= radius; i++) {
                int p = pix[yi + Math.min(wm, Math.max(i, 0))];
                int[] sir = stack[i + radius];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = p & 0x0000ff;
                int rbs = r1 - Math.abs(i);
                rsum += sir[0] * rbs;
                gsum += sir[1] * rbs;
                bsum += sir[2] * rbs;
                if (i > 0) {
                    rinsum += sir[0];
                    ginsum += sir[1];
                    binsum += sir[2];
                } else {
                    routsum += sir[0];
                    goutsum += sir[1];
                    boutsum += sir[2];
                }
            }
            int stackpointer = radius;
            for (int x = 0; x < w; x++) {
                r[yi] = dv[rsum];
                g[yi] = dv[gsum];
                b[yi] = dv[bsum];
                rsum -= routsum;
                gsum -= goutsum;
                bsum -= boutsum;

                int stackstart = stackpointer - radius + div;
                int[] sir = stack[stackstart % div];
                routsum -= sir[0];
                goutsum -= sir[1];
                boutsum -= sir[2];

                if (y == 0) vmin[x] = Math.min(x + radius + 1, wm);
                int p = pix[yw + vmin[x]];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = p & 0x0000ff;

                rinsum += sir[0];
                ginsum += sir[1];
                binsum += sir[2];
                rsum += rinsum;
                gsum += ginsum;
                bsum += binsum;

                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer % div];
                routsum += sir[0];
                goutsum += sir[1];
                boutsum += sir[2];
                rinsum -= sir[0];
                ginsum -= sir[1];
                binsum -= sir[2];
                yi++;
            }
            yw += w;
        }

        for (int x = 0; x < w; x++) {
            int rinsum = 0, ginsum = 0, binsum = 0;
            int routsum = 0, goutsum = 0, boutsum = 0;
            int rsum = 0, gsum = 0, bsum = 0;
            int yp = -radius * w;
            for (int i = -radius; i <= radius; i++) {
                yi = Math.max(0, yp) + x;
                int[] sir = stack[i + radius];
                sir[0] = r[yi];
                sir[1] = g[yi];
                sir[2] = b[yi];
                int rbs = r1 - Math.abs(i);
                rsum += r[yi] * rbs;
                gsum += g[yi] * rbs;
                bsum += b[yi] * rbs;
                if (i > 0) {
                    rinsum += sir[0];
                    ginsum += sir[1];
                    binsum += sir[2];
                } else {
                    routsum += sir[0];
                    goutsum += sir[1];
                    boutsum += sir[2];
                }
                if (i < hm) yp += w;
            }
            yi = x;
            int stackpointer = radius;
            for (int y = 0; y < h; y++) {
                pix[yi] = (0xff000000) | (dv[rsum] << 16) | (dv[gsum] << 8) | dv[bsum];
                rsum -= routsum;
                gsum -= goutsum;
                bsum -= boutsum;

                int stackstart = stackpointer - radius + div;
                int[] sir = stack[stackstart % div];
                routsum -= sir[0];
                goutsum -= sir[1];
                boutsum -= sir[2];

                if (x == 0) vmin[y] = Math.min(y + r1, hm) * w;
                int p = x + vmin[y];
                sir[0] = r[p];
                sir[1] = g[p];
                sir[2] = b[p];

                rinsum += sir[0];
                ginsum += sir[1];
                binsum += sir[2];
                rsum += rinsum;
                gsum += ginsum;
                bsum += binsum;

                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer];
                routsum += sir[0];
                goutsum += sir[1];
                boutsum += sir[2];
                rinsum -= sir[0];
                ginsum -= sir[1];
                binsum -= sir[2];
                yi += w;
            }
        }

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(pix, 0, w, 0, 0, w, h);
        return out;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}

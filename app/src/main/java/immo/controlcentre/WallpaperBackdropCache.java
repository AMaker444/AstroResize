package immo.controlcentre;

import android.annotation.SuppressLint;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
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
 * High-speed off-thread Wallpaper Backdrop Cache shared by SystemUI (Control Centre,
 * Notification Panel, Volume Panel) and System Launcher (Dock, Folders, Icons).
 */
public final class WallpaperBackdropCache {
    private static final String TAG = "AstroResize-WP";
    private static final int WORK_WIDTH = 320;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AstroResize-WP");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final Object LOCK = new Object();
    private static Bitmap sRawScaled;
    private static final Map<Integer, Bitmap> sBlurredByBucket = new HashMap<>();
    private static int sLastWallpaperId = Integer.MIN_VALUE;
    private static volatile boolean sLoading = false;
    private static volatile long sLastFailMs = 0L;
    private static volatile long sRevision = 0L;
    private static volatile Runnable sOnReadyCallback;
    private static volatile Runnable sOnLiveScreenBlurCallback;
    private static Bitmap sDummyBitmap;

    // Live behind-panel blurred framebuffer captured directly from OOS15 UniRender BlurDrawable / StaticBlurManager!
    private static final Object LIVE_LOCK = new Object();
    private static Bitmap sLiveScreenBlur;
    private static int sLastLiveSourceId = 0;
    private static long sLastLiveCaptureMs = 0L;
    private static volatile long sLiveScreenRevision = 0L;

    // Dedicated Lock Screen Wallpaper cache (WallpaperManager.FLAG_LOCK) so Lock Screen cards & Capsule
    // NEVER bleed unlocked apps behind Keyguard!
    private static final Object LOCK_WP_MUTEX = new Object();
    private static Bitmap sLockRawScaled;
    private static Bitmap sLockBlurred;
    private static int sLastLockWpId = Integer.MIN_VALUE;
    private static volatile boolean sLockWpLoading = false;
    private static volatile long sLastLockWpFailMs = 0L;

    private WallpaperBackdropCache() {}

    public static synchronized Bitmap getDummyBitmap() {
        if (sDummyBitmap == null || sDummyBitmap.isRecycled()) {
            sDummyBitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
            sDummyBitmap.eraseColor(0xFF404452);
        }
        return sDummyBitmap;
    }

    public static void setOnReadyCallback(Runnable callback) {
        sOnReadyCallback = callback;
    }

    public static void setOnLiveScreenBlurCallback(Runnable callback) {
        sOnLiveScreenBlurCallback = callback;
    }

    /**
     * Called from hooked OOS15 BlurDrawable.drawBlur() and StaticBlurManager.setScreenBlurredBitmap().
     * Safely snapshots the already-downscaled (~120x260) live UniRender blurred screen framebuffer
     * into an owned ARGB_8888 bitmap so Control Centre, Notification Panel & Volume Panel contour
     * glow reacts in REAL TIME to whatever app, video, or wallpaper is behind the panel!
     */
    public static void onLiveScreenBlurBitmap(Bitmap source, boolean forceAccept) {
        if (source == null || source.isRecycled()) return;
        int w = source.getWidth();
        int h = source.getHeight();
        if (w < 16 || h < 16) return;

        long now = SystemClock.uptimeMillis();
        int srcIdentity = System.identityHashCode(source) ^ (source.getGenerationId() * 31);
        synchronized (LIVE_LOCK) {
            if (!forceAccept && srcIdentity == sLastLiveSourceId && (now - sLastLiveCaptureMs) < 120L) {
                return;
            }
            if (!forceAccept && (now - sLastLiveCaptureMs) < 65L) {
                return;
            }
        }

        try {
            Bitmap owned;
            if (source.getConfig() == Bitmap.Config.HARDWARE) {
                owned = source.copy(Bitmap.Config.ARGB_8888, false);
            } else if (w > 320 || h > 640) {
                float sc = Math.min(1f, 240f / Math.max(w, h));
                owned = Bitmap.createScaledBitmap(source, Math.max(16, Math.round(w * sc)), Math.max(16, Math.round(h * sc)), true);
            } else {
                owned = source.copy(Bitmap.Config.ARGB_8888, false);
            }
            if (owned == null || owned.isRecycled()) return;

            boolean changed = false;
            synchronized (LIVE_LOCK) {
                sLiveScreenBlur = owned;
                sLastLiveSourceId = srcIdentity;
                sLastLiveCaptureMs = now;
                sLiveScreenRevision++;
                changed = true;
            }
            if (changed) {
                Runnable cb = sOnLiveScreenBlurCallback;
                if (cb != null) MAIN.post(cb);
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Returns the REAL live blurred screen behind the shade in SystemUI (whatever app or wallpaper
     * is currently open!), falling back to static wallpaper ONLY if no live blur frame exists yet.
     */
    public static Bitmap getLiveScreenBackdrop(Context context, int fallbackBlurPercent) {
        synchronized (LIVE_LOCK) {
            if (sLiveScreenBlur != null && !sLiveScreenBlur.isRecycled()) {
                return sLiveScreenBlur;
            }
        }
        return getBlurredWallpaper(context, fallbackBlurPercent);
    }

    public static boolean hasLiveScreenBackdrop() {
        synchronized (LIVE_LOCK) {
            return sLiveScreenBlur != null && !sLiveScreenBlur.isRecycled();
        }
    }

    public static boolean isLiveScreenBackdropFresh(long maxAgeMs) {
        synchronized (LIVE_LOCK) {
            return sLiveScreenBlur != null && !sLiveScreenBlur.isRecycled()
                    && (SystemClock.uptimeMillis() - sLastLiveCaptureMs) <= maxAgeMs;
        }
    }

    /**
     * Captures the REAL Lock Screen wallpaper directly from OOS 15 SystemUI's
     * OplusKeyguardStyleClock.setBlurWallpaperBitmap / setWallpaperBitmap (works on Flux, Depth & Live!).
     */
    public static void onLockWallpaperBitmap(Context context, Bitmap source, boolean alreadyBlurred) {
        if (source == null || source.isRecycled() || source.getWidth() < 16 || source.getHeight() < 16) return;
        try {
            Bitmap owned;
            int w = source.getWidth(), h = source.getHeight();
            if (source.getConfig() == Bitmap.Config.HARDWARE) {
                owned = source.copy(Bitmap.Config.ARGB_8888, false);
            } else if (w > 320 || h > 640) {
                float sc = Math.min(1f, 240f / Math.max(w, h));
                owned = Bitmap.createScaledBitmap(source, Math.max(16, Math.round(w * sc)), Math.max(16, Math.round(h * sc)), true);
            } else {
                owned = source.copy(Bitmap.Config.ARGB_8888, false);
            }
            if (owned == null || owned.isRecycled()) return;
            Bitmap blurred = alreadyBlurred ? owned : stackBlurCopy(owned, 14);
            synchronized (LOCK_WP_MUTEX) {
                sLockRawScaled = owned;
                sLockBlurred = blurred != null ? blurred : owned;
                sLastLockWpFailMs = 0L;
            }
            notifyReady();
        } catch (Throwable ignored) {}
    }

    public static Bitmap getBlurredLockWallpaper(Context context, int blurPercent) {
        if (context == null) return null;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context.getApplicationContext());
            int curId = wm.getWallpaperId(WallpaperManager.FLAG_LOCK);
            // On OOS 15, when Lock Screen shares Home wallpaper, FLAG_LOCK returns -1 -> track FLAG_SYSTEM ID!
            if (curId == -1) curId = wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            if (curId != -1 && sLastLockWpId != Integer.MIN_VALUE && curId != sLastLockWpId) {
                synchronized (LOCK_WP_MUTEX) {
                    sLockRawScaled = null;
                    sLockBlurred = null;
                    sLastLockWpId = Integer.MIN_VALUE;
                    sLastLockWpFailMs = 0L;
                }
            }
        } catch (Throwable ignored) {}

        synchronized (LOCK_WP_MUTEX) {
            if (sLockBlurred != null && !sLockBlurred.isRecycled()) return sLockBlurred;
            if (sLockRawScaled != null && !sLockRawScaled.isRecycled()) return sLockRawScaled;
        }
        long now = SystemClock.uptimeMillis();
        if (!sLockWpLoading && (sLastLockWpFailMs == 0L || now - sLastLockWpFailMs > 4000L)) {
            requestLockWallpaperLoad(context, quantizeRadius(Math.max(36, blurPercent)));
        }
        return getBlurredWallpaper(context, blurPercent);
    }

    private static void requestLockWallpaperLoad(Context context, int radius) {
        synchronized (LOCK_WP_MUTEX) {
            if (sLockWpLoading) return;
            sLockWpLoading = true;
        }
        final Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        WORKER.execute(() -> {
            try {
                Bitmap raw = loadRawLockWallpaper(app);
                if (raw == null || raw.isRecycled()) {
                    sLastLockWpFailMs = SystemClock.uptimeMillis();
                    return;
                }
                DisplayMetrics dm = app.getResources().getDisplayMetrics();
                Bitmap scaled = centerCropToWorkBitmap(raw, Math.max(1, dm.widthPixels), Math.max(1, dm.heightPixels));
                if (scaled != raw && !raw.isRecycled()) {
                    try { raw.recycle(); } catch (Throwable ignored) {}
                }
                if (scaled == null || scaled.isRecycled()) return;
                Bitmap blurred = radius > 0 ? stackBlurCopy(scaled, radius) : scaled;
                int lockId = Integer.MIN_VALUE;
                try {
                    WallpaperManager wm2 = WallpaperManager.getInstance(app);
                    lockId = wm2.getWallpaperId(WallpaperManager.FLAG_LOCK);
                    if (lockId == -1) lockId = wm2.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
                } catch (Throwable ignored) {}
                synchronized (LOCK_WP_MUTEX) {
                    sLockRawScaled = scaled;
                    sLockBlurred = blurred != null ? blurred : scaled;
                    if (lockId != -1) sLastLockWpId = lockId;
                    sLastLockWpFailMs = 0L;
                }
                notifyReady();
            } catch (Throwable ignored) {
                sLastLockWpFailMs = SystemClock.uptimeMillis();
            } finally {
                sLockWpLoading = false;
            }
        });
    }

    @SuppressLint("MissingPermission")
    private static Bitmap loadRawLockWallpaper(Context context) {
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context);
            ParcelFileDescriptor pfd = wm.getWallpaperFile(WallpaperManager.FLAG_LOCK);
            if (pfd != null) {
                try (ParcelFileDescriptor autoClose = pfd) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = 2;
                    Bitmap bmp = BitmapFactory.decodeFileDescriptor(autoClose.getFileDescriptor(), null, opts);
                    if (bmp != null && !bmp.isRecycled() && bmp.getWidth() > 4 && bmp.getHeight() > 4) {
                        return ensureSoftwareArgb(bmp);
                    }
                }
            }
        } catch (Throwable ignored) {}
        try {
            int userId = 0;
            try {
                userId = (int) Class.forName("android.os.UserHandle").getDeclaredMethod("myUserId").invoke(null);
            } catch (Throwable ignored) {}
            File f = new File("/data/system/users/" + userId + "/wallpaper_lock");
            if (!f.canRead()) f = new File("/data/system/users/0/wallpaper_lock");
            if (f.exists() && f.canRead()) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 2;
                Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
                if (bmp != null && !bmp.isRecycled()) return ensureSoftwareArgb(bmp);
            }
        } catch (Throwable ignored) {}
        return loadRawWallpaper(context);
    }

    public static long revision() {
        return sRevision;
    }

    public static void invalidateAndReload(Context context) {
        synchronized (LOCK) {
            sLastWallpaperId = Integer.MIN_VALUE;
            sRawScaled = null;
            sBlurredByBucket.clear();
            sLastFailMs = 0L;
        }
        requestLoad(context, 18);
    }

    public static void checkWallpaperIdChanged(Context context) {
        if (context == null) return;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context.getApplicationContext());
            int id = wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            if (id != -1 && sLastWallpaperId != Integer.MIN_VALUE && id != sLastWallpaperId) {
                invalidateAndReload(context);
            }
        } catch (Throwable ignored) {}
    }

    public static Bitmap getBlurredWallpaper(Context context, int blurPercent) {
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
                for (Bitmap alt : sBlurredByBucket.values()) {
                    if (alt != null && !alt.isRecycled()) return alt;
                }
                return sRawScaled;
            }
        }

        long now = SystemClock.uptimeMillis();
        if (sLastFailMs == 0L || now - sLastFailMs > 4000L) {
            requestLoad(context, bucket);
        }
        return null;
    }

    public static void mapScreenRectToCrop(Bitmap wallpaper, int screenW, int screenH,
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

    public static boolean resolveViewScreenOrigin(View view, int[] out2) {
        if (view == null || !view.isAttachedToWindow()) return false;
        try {
            view.getLocationOnScreen(out2);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int quantizeRadius(int blurPercent) {
        int clamped = Math.max(0, Math.min(100, blurPercent));
        if (clamped <= 2) return 0;
        int r = Math.round(6f + (clamped / 100f) * 26f);
        return ((r + 1) / 2) * 2;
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
                if (raw == null || raw.isRecycled()) {
                    sLastFailMs = SystemClock.uptimeMillis();
                    return;
                }
                DisplayMetrics dm = app.getResources().getDisplayMetrics();
                int screenW = Math.max(1, dm.widthPixels);
                int screenH = Math.max(1, dm.heightPixels);
                Bitmap scaled = centerCropToWorkBitmap(raw, screenW, screenH);
                if (scaled != raw && !raw.isRecycled()) {
                    try { raw.recycle(); } catch (Throwable ignored) {}
                }
                if (scaled == null || scaled.isRecycled()) {
                    sLastFailMs = SystemClock.uptimeMillis();
                    return;
                }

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
                    sLastFailMs = 0L;
                }
                Log.i(TAG, "Backdrop ready (" + app.getPackageName() + "): " + scaled.getWidth() + "x" + scaled.getHeight());
                notifyReady();
            } catch (Throwable t) {
                sLastFailMs = SystemClock.uptimeMillis();
                Log.w(TAG, "Backdrop load error: " + t.getMessage());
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

    @SuppressLint("MissingPermission")
    private static Bitmap loadRawWallpaper(Context context) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int userId = 0;
        try {
            Class<?> uhCls = Class.forName("android.os.UserHandle");
            userId = (int) uhCls.getDeclaredMethod("myUserId").invoke(null);
        } catch (Throwable ignored) {}

        // 1. OOS15 OplusWallpaperManager.getWallpaperScreenShot(userId) — works on Flux & Live Wallpapers!
        try {
            Class<?> mgrCls = Class.forName("android.app.OplusWallpaperManager");
            Object mgr = mgrCls.getDeclaredConstructor().newInstance();
            Method shotM = mgrCls.getMethod("getWallpaperScreenShot", int.class);
            Object res = shotM.invoke(mgr, userId);
            if (res instanceof ParcelFileDescriptor pfd) {
                try (ParcelFileDescriptor autoClose = pfd) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = 2;
                    Bitmap bmp = BitmapFactory.decodeFileDescriptor(autoClose.getFileDescriptor(), null, opts);
                    if (bmp != null && !bmp.isRecycled() && bmp.getWidth() > 4 && bmp.getHeight() > 4) {
                        return ensureSoftwareArgb(bmp);
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. OOS15 OplusWallpaperManager.getWallpaperBitmap(Context, List<Point>, int, int)
        try {
            Class<?> mgrCls = Class.forName("android.app.OplusWallpaperManager");
            Object mgr = mgrCls.getDeclaredConstructor().newInstance();
            List<Point> sizes = new ArrayList<>(1);
            sizes.add(new Point(dm.widthPixels, dm.heightPixels));
            Method m = mgrCls.getMethod("getWallpaperBitmap", Context.class, List.class, int.class, int.class);
            Object res = m.invoke(mgr, context, sizes, WallpaperManager.FLAG_SYSTEM, userId);
            if (res instanceof Bitmap bmp && !bmp.isRecycled() && bmp.getWidth() > 4 && bmp.getHeight() > 4) {
                return ensureSoftwareArgb(bmp);
            }
        } catch (Throwable ignored) {}

        // 3. WallpaperManager.getWallpaperFile(FLAG_SYSTEM)
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context);
            ParcelFileDescriptor pfd = wm.getWallpaperFile(WallpaperManager.FLAG_SYSTEM);
            if (pfd != null) {
                try (ParcelFileDescriptor autoClose = pfd) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = 2;
                    Bitmap bmp = BitmapFactory.decodeFileDescriptor(autoClose.getFileDescriptor(), null, opts);
                    if (bmp != null && !bmp.isRecycled() && bmp.getWidth() > 4 && bmp.getHeight() > 4) {
                        return ensureSoftwareArgb(bmp);
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 4. WallpaperManager drawable fallbacks
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context);
            Drawable d = null;
            try { d = wm.getDrawable(); } catch (Throwable ignored) {}
            if (d == null) try { d = wm.peekDrawable(); } catch (Throwable ignored) {}
            if (d == null) try { d = wm.getFastDrawable(); } catch (Throwable ignored) {}
            if (d == null) try { d = wm.peekFastDrawable(); } catch (Throwable ignored) {}
            if (d != null && d.getIntrinsicWidth() > 4 && d.getIntrinsicHeight() > 4) {
                int dw = d.getIntrinsicWidth();
                int dh = d.getIntrinsicHeight();
                float scale = Math.min(1f, 640f / Math.max(dw, dh));
                int tw = Math.max(4, Math.round(dw * scale));
                int th = Math.max(4, Math.round(dh * scale));
                Bitmap bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                d.setBounds(0, 0, tw, th);
                d.draw(c);
                return bmp;
            }
        } catch (Throwable ignored) {}

        // 5. Direct system wallpaper file fallback
        try {
            File f = new File("/data/system/users/" + userId + "/wallpaper");
            if (!f.canRead()) f = new File("/data/system/users/0/wallpaper");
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
        if (src.getConfig() == Bitmap.Config.ARGB_8888) return src;
        Bitmap copy = src.copy(Bitmap.Config.ARGB_8888, false);
        return copy != null ? copy : src;
    }

    private static Bitmap centerCropToWorkBitmap(Bitmap src, int screenW, int screenH) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        if (sw <= 0 || sh <= 0) return null;

        float targetAspect = screenW / (float) Math.max(1, screenH);
        int outW = WORK_WIDTH;
        int outH = Math.max(4, Math.round(outW / targetAspect));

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
        Rect srcRect = new Rect(cropX, cropY, cropX + cropW, cropY + cropH);
        Rect dstRect = new Rect(0, 0, outW, outH);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, srcRect, dstRect, p);
        return out;
    }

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
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2];
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2];
                }
            }
            int stackpointer = radius;
            for (int x = 0; x < w; x++) {
                r[yi] = dv[rsum]; g[yi] = dv[gsum]; b[yi] = dv[bsum];
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum;

                int stackstart = stackpointer - radius + div;
                int[] sir = stack[stackstart % div];
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2];

                if (y == 0) vmin[x] = Math.min(x + radius + 1, wm);
                int p = pix[yw + vmin[x]];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = p & 0x0000ff;

                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2];
                rsum += rinsum; gsum += ginsum; bsum += binsum;

                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer % div];
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2];
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2];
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
                sir[0] = r[yi]; sir[1] = g[yi]; sir[2] = b[yi];
                int rbs = r1 - Math.abs(i);
                rsum += r[yi] * rbs; gsum += g[yi] * rbs; bsum += b[yi] * rbs;
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2];
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2];
                }
                if (i < hm) yp += w;
            }
            yi = x;
            int stackpointer = radius;
            for (int y = 0; y < h; y++) {
                pix[yi] = (0xff000000) | (dv[rsum] << 16) | (dv[gsum] << 8) | dv[bsum];
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum;

                int stackstart = stackpointer - radius + div;
                int[] sir = stack[stackstart % div];
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2];

                if (x == 0) vmin[y] = Math.min(y + r1, hm) * w;
                int p = x + vmin[y];
                sir[0] = r[p]; sir[1] = g[p]; sir[2] = b[p];

                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2];
                rsum += rinsum; gsum += ginsum; bsum += binsum;

                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer];
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2];
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2];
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

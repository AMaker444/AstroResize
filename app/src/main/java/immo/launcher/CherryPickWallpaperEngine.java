package immo.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.view.View;
import immo.controlcentre.WallpaperBackdropCache;

final class CherryPickWallpaperEngine {
    private CherryPickWallpaperEngine() {}

    static void setOnReadyCallback(Runnable callback) {
        WallpaperBackdropCache.setOnReadyCallback(callback);
    }

    static long revision() {
        return WallpaperBackdropCache.revision();
    }

    static void invalidateAndReload(Context context) {
        WallpaperBackdropCache.invalidateAndReload(context);
    }

    static Bitmap getBlurredWallpaper(Context context, int blurPercent) {
        return WallpaperBackdropCache.getBlurredWallpaper(context, blurPercent);
    }

    static void checkWallpaperIdChanged(Context context) {
        WallpaperBackdropCache.checkWallpaperIdChanged(context);
    }

    static void mapScreenRectToCrop(Bitmap wallpaper, int screenW, int screenH,
                                    float screenLeft, float screenTop,
                                    float screenRight, float screenBottom,
                                    RectF outCrop) {
        WallpaperBackdropCache.mapScreenRectToCrop(
                wallpaper, screenW, screenH, screenLeft, screenTop, screenRight, screenBottom, outCrop);
    }

    static boolean resolveViewScreenOrigin(View view, int[] out2) {
        return WallpaperBackdropCache.resolveViewScreenOrigin(view, out2);
    }
}

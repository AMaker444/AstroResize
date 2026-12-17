package immo.controlcentre;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.UserManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * V11-pre3 SystemUI Liquid Glass & Synced Background Blur Hooker (exact OOS15 15.00.13 signatures).
 *
 * Pre-Release 3 Fixes:
 *  1. Notification Panel Pure Card Replacement + ZERO Home-Screen Ghost Blur:
 *     - Completely replaces stock grey/white notification card backgrounds (skips stock card draw
 *       and disables OOS15 ViewBlurProxy grey mask/double-blur) with our single Kyant0 AGSL Liquid Glass card.
 *     - Hooks NotificationBackgroundView.onVisibilityAggregated/onDetachedFromWindow AND
 *       OplusSeparateNotificationAndQSExImpl.updateNotifyExpandFraction/onSeparateNotifyExpandChange
 *       to immediately zero & hide ALL SurfaceFlinger BackgroundBlurDrawables on close (zero ghost blur!).
 *     - Fast-in Frame-1 blur curve matching native open/close animations with zero lag.
 *  2. Volume Panel Clean Replacement (fixes misaligned hollow capsule & solid white bar):
 *     - Hooks OplusVolumeSeekBar.onDraw(Canvas) using its exact live animated mOutLineRect & mOutLineRadius
 *       so the Liquid Glass capsule hugs thick/thin animations pixel-for-pixel while keeping active fill crisp.
 *     - Clears opaque stock grey layers from OplusVolumeDialogImpl (preserving native blur) and applies
 *       pure circular Liquid Glass to More (...) and Ringer buttons.
 *  3. Fluid Cloud Pill-Only Glass:
 *     - Targets ONLY compact CapsuleView pills (< 52% width, <= 48dp height), never status bar container.
 */
final class SystemUiGlassHooker {
    private static final String TAG = ControlCentreModule.TAG;
    private static volatile float sNotifExpandFraction = 0f;
    private static volatile float sQsExpandFraction = 0f;

    private final XposedModule module;
    private final SharedPreferences prefs;
    private final List<HookHandle> hooks = new ArrayList<>();
    private final WeakHashMap<View, NotifGlassState> notifStates = new WeakHashMap<>();
    private final WeakHashMap<View, VolumeSeekState> volumeSeekStates = new WeakHashMap<>();
    private final WeakHashMap<View, LiquidGlassEngine.LiquidGlassDrawable> capsuleDrawables = new WeakHashMap<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener;

    private volatile PanelSettings.LiquidGlass glassConfig = PanelSettings.DEFAULT_LIQUID_GLASS;
    private volatile PanelSettings.BackgroundBlur bgBlurConfig = PanelSettings.DEFAULT_BG_BLUR;
    private volatile boolean closed;
    private volatile boolean capsuleViewHooked;

    private static final class NotifGlassState {
        final LiquidGlassEngine.GlassShaderPainter painter = new LiquidGlassEngine.GlassShaderPainter();
        final RectF rect = new RectF();
        final float[] spotOut = new float[4];
        Drawable hwBlur;
        int lastBlurPx = -1;
        float lastRadius = -1f;
        boolean lastHeadsUp;
    }

    private static final class VolumeSeekState {
        final LiquidGlassEngine.GlassShaderPainter painter = new LiquidGlassEngine.GlassShaderPainter();
        final RectF rect = new RectF();
    }

    static boolean isNotificationOrQsOpen() {
        return sNotifExpandFraction > 0.01f || sQsExpandFraction > 0.01f;
    }

    static float notificationExpandFraction() {
        return sNotifExpandFraction;
    }

    private static boolean isUserUnlocked(Context context) {
        if (context == null) return false;
        try {
            UserManager um = context.getSystemService(UserManager.class);
            return um == null || um.isUserUnlocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private SystemUiGlassHooker(XposedModule module, SharedPreferences prefs) {
        this.module = module;
        this.prefs = prefs;
        reloadPrefs();
        prefsListener = (p, key) -> {
            if (closed) return;
            reloadPrefs();
            if (!glassConfig.enabled() || !glassConfig.notifCardsGlass()) {
                clearAllNotificationBlurs(false);
            }
        };
        try {
            prefs.registerOnSharedPreferenceChangeListener(prefsListener);
        } catch (RuntimeException ignored) {}
    }

    private void reloadPrefs() {
        try {
            glassConfig = PanelSettings.readLiquidGlass(prefs);
            bgBlurConfig = PanelSettings.readBackgroundBlur(prefs);
        } catch (RuntimeException ignored) {}
    }

    static SystemUiGlassHooker install(XposedModule module, ClassLoader loader) {
        try {
            SharedPreferences remote = module.getRemotePreferences(PanelSettings.PREFERENCES);
            SystemUiGlassHooker hooker = new SystemUiGlassHooker(module, remote);
            int groups = 0;
            if (hooker.hookLiveScreenBlurCapture(loader)) groups++;
            if (hooker.hookSeparatePanelSync(loader)) groups++;
            if (hooker.hookNotificationCards(loader)) groups++;
            if (hooker.hookVolumePanel(loader)) groups++;
            if (hooker.hookFluidCloud(loader)) groups++;
            module.log(Log.INFO, TAG, "AstroResize V11-pre3 SystemUiGlassHooker active (" + groups + " groups)");
            return hooker;
        } catch (Throwable t) {
            Log.w(TAG, "SystemUiGlassHooker init error", t);
            return null;
        }
    }

    void close() {
        closed = true;
        try {
            prefs.unregisterOnSharedPreferenceChangeListener(prefsListener);
        } catch (RuntimeException ignored) {}
        for (int i = hooks.size() - 1; i >= 0; i--) {
            try {
                hooks.get(i).unhook();
            } catch (RuntimeException ignored) {}
        }
        hooks.clear();
        clearAllNotificationBlurs(false);
        notifStates.clear();
        volumeSeekStates.clear();
        for (View v : new ArrayList<>(capsuleDrawables.keySet())) {
            detachForeground(v, capsuleDrawables.get(v));
        }
        capsuleDrawables.clear();
    }

    private static void detachForeground(View v, Drawable d) {
        if (v == null || d == null) return;
        try {
            if (v.getForeground() == d) {
                v.setForeground(null);
            }
        } catch (Throwable ignored) {}
    }

    private void zeroNotifStateBlur(NotifGlassState st) {
        if (st == null || st.hwBlur == null) return;
        if (st.lastBlurPx != 0) {
            LiquidGlassEngine.updateHardwareBlurDrawable(st.hwBlur, 0, 0f, Color.TRANSPARENT);
            st.hwBlur.setAlpha(0);
            st.hwBlur.setVisible(false, false);
            st.lastBlurPx = 0;
        }
    }

    private void clearNotifViewBlur(View bgView) {
        if (bgView == null) return;
        synchronized (notifStates) {
            NotifGlassState st = notifStates.get(bgView);
            if (st != null) zeroNotifStateBlur(st);
        }
    }

    private void clearAllNotificationBlurs(boolean keepPinnedHeadsUp) {
        synchronized (notifStates) {
            for (Map.Entry<View, NotifGlassState> entry : notifStates.entrySet()) {
                View v = entry.getKey();
                NotifGlassState st = entry.getValue();
                if (st == null) continue;
                if (keepPinnedHeadsUp && st.lastHeadsUp && v != null && v.isShown()) continue;
                zeroNotifStateBlur(st);
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. SYNCED CONTROL CENTRE + NOTIFICATION PANEL EXPAND & SCRIM OPACITY
    // -------------------------------------------------------------------------
    /**
     * Captures the REAL live blurred screen framebuffer behind Control Centre, Notification Panel,
     * and Volume Panel directly from OOS 15's own UniRender BlurDrawable & StaticBlurManager!
     * Zero extra screenshot cost — makes ColorOS 17 EdgeType.OVERLAY contour glow react dynamically
     * to ANY open app (dark AstroResize, white Settings, YouTube, WhatsApp) or wallpaper!
     */
    private boolean hookLiveScreenBlurCapture(ClassLoader loader) {
        boolean any = false;

        // 1. OOS15 UniRender BlurDrawable.drawBlur(Canvas, Paint, BlurImage, ForegroundBlurParam)
        Class<?> blurDrCls = findClass(loader, "com.oplus.posteffect.BlurDrawable");
        Class<?> blurImgCls = findClass(loader, "com.oplus.posteffect.image.BlurImage");
        if (blurDrCls != null && blurImgCls != null) {
            Field fCurPos = findField(blurDrCls, "curPosition");
            Field fScreenW = findField(blurDrCls, "screenWidth");
            Field fScreenH = findField(blurDrCls, "screenHeight");
            Method mGetBmp = findMethod(blurImgCls, "get");
            for (Method m : blurDrCls.getDeclaredMethods()) {
                if (!"drawBlur".equals(m.getName()) || m.getParameterCount() < 3) continue;
                hooks.add(module.hook(m).intercept(chain -> {
                    try {
                        Object imgObj = chain.getArg(2);
                        Object self = chain.getThisObject();
                        if (imgObj != null && mGetBmp != null && self != null) {
                            boolean accept = false;
                            int sw = readIntField(fScreenW, self, 0);
                            int sh = readIntField(fScreenH, self, 0);
                            if (fCurPos != null && sw > 100 && sh > 100) {
                                Object posObj = fCurPos.get(self);
                                if (posObj instanceof Rect r) {
                                    // Accept full-screen / large shade backdrop blur drawables!
                                    if (r.width() >= sw * 0.65f && r.height() >= sh * 0.60f) {
                                        accept = true;
                                    }
                                }
                            }
                            Object bmpObj = accept ? mGetBmp.invoke(imgObj) : null;
                            if (bmpObj instanceof Bitmap bmp && !bmp.isRecycled()) {
                                WallpaperBackdropCache.onLiveScreenBlurBitmap(bmp, false);
                            } else if (!accept && !WallpaperBackdropCache.hasLiveScreenBackdrop()) {
                                // Fallback: if no full-screen blur drawable fired yet, check bitmap aspect ratio
                                Object b2 = mGetBmp.invoke(imgObj);
                                if (b2 instanceof Bitmap bmp2 && !bmp2.isRecycled()
                                        && sw > 100 && sh > 100) {
                                    float screenAsp = sw / (float) sh;
                                    float bmpAsp = bmp2.getWidth() / (float) Math.max(1, bmp2.getHeight());
                                    if (Math.abs(screenAsp - bmpAsp) < 0.25f) {
                                        WallpaperBackdropCache.onLiveScreenBlurBitmap(bmp2, false);
                                    }
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
        }

        // 2. OOS15 StaticBlurManager.setScreenBlurredBitmap(Bitmap)
        Class<?> staticMgrCls = findClass(loader, "com.oplusos.systemui.common.blurability.screenshot.StaticBlurManager");
        if (staticMgrCls != null) {
            Method mSetBmp = findMethod(staticMgrCls, "setScreenBlurredBitmap", Bitmap.class);
            if (mSetBmp != null) {
                hooks.add(module.hook(mSetBmp).intercept(chain -> {
                    try {
                        if (chain.getArg(0) instanceof Bitmap bmp && !bmp.isRecycled()) {
                            WallpaperBackdropCache.onLiveScreenBlurBitmap(bmp, true);
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
        }

        // Notify live SystemUI glass views whenever a fresh blurred app screen arrives!
        if (any) {
            WallpaperBackdropCache.setOnLiveScreenBlurCallback(LiquidGlassEngine::invalidateAllLiveViews);
        }
        return any;
    }

    private boolean hookSeparatePanelSync(ClassLoader loader) {
        boolean any = false;
        try {
            Class<?> sepCls = loader.loadClass("com.oplus.systemui.separate.OplusSeparateNotificationAndQSExImpl");
            Method updateNotify = findMethod(sepCls, "updateNotifyExpandFraction", boolean.class, float.class);
            if (updateNotify != null) {
                hooks.add(module.hook(updateNotify).intercept(chain -> {
                    try {
                        if (chain.getArg(1) instanceof Float f) {
                            float clamped = Math.max(0f, Math.min(1f, f));
                            sNotifExpandFraction = clamped;
                            if (clamped <= 0.015f && sQsExpandFraction <= 0.015f) {
                                clearAllNotificationBlurs(true);
                            }
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
            Method onNotifyChange = findMethod(sepCls, "onSeparateNotifyExpandChange", boolean.class);
            if (onNotifyChange != null) {
                hooks.add(module.hook(onNotifyChange).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (Boolean.FALSE.equals(chain.getArg(0))) {
                            sNotifExpandFraction = 0f;
                            if (sQsExpandFraction <= 0.015f) {
                                clearAllNotificationBlurs(true);
                            }
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
            Method updateQs = findMethod(sepCls, "updateQSExpandFraction", boolean.class, float.class, float.class, float.class);
            if (updateQs != null) {
                hooks.add(module.hook(updateQs).intercept(chain -> {
                    try {
                        if (chain.getArg(1) instanceof Float f) {
                            float clamped = Math.max(0f, Math.min(1f, f));
                            sQsExpandFraction = clamped;
                            if (clamped <= 0.015f && sNotifExpandFraction <= 0.015f) {
                                clearAllNotificationBlurs(true);
                            }
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
        } catch (ClassNotFoundException ignored) {}

        // Sync scrim opacity across both Control Centre & Notification Panel
        try {
            Class<?> scrimEx = loader.loadClass("com.oplus.systemui.statusbar.phone.ScrimControllerExImp");
            for (String mName : new String[]{"getBehindAlpha", "getNotificationsAlpha"}) {
                Method m = findMethod(scrimEx, mName, float.class, float.class);
                if (m != null) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            PanelSettings.BackgroundBlur cfg = bgBlurConfig;
                            if (cfg != null && cfg.enabled() && cfg.scrimOpacityPercent() != 100
                                    && isNotificationOrQsOpen() && res instanceof Float f) {
                                return Math.max(0f, Math.min(1f, f * (cfg.scrimOpacityPercent() / 100f)));
                            }
                        } catch (Throwable ignored) {}
                        return res;
                    }));
                    any = true;
                }
            }
            Method setNotifAlpha = findMethod(scrimEx, "setNotificationsAlpha", float.class);
            if (setNotifAlpha != null) {
                hooks.add(module.hook(setNotifAlpha).intercept(chain -> {
                    try {
                        PanelSettings.BackgroundBlur cfg = bgBlurConfig;
                        if (cfg != null && cfg.enabled() && cfg.scrimOpacityPercent() != 100
                                && isNotificationOrQsOpen() && chain.getArg(0) instanceof Float orig) {
                            float scaled = Math.max(0f, Math.min(1f, orig * (cfg.scrimOpacityPercent() / 100f)));
                            return chain.proceed(new Object[]{scaled});
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
        } catch (ClassNotFoundException ignored) {}

        return any;
    }

    // -------------------------------------------------------------------------
    // 2. NOTIFICATION CARDS & HEADS-UP BANNERS — COMPLETE LIQUID GLASS REPLACEMENT
    //    Zero stock card layering + zero ghost blur on home screen!
    // -------------------------------------------------------------------------
    private boolean hookNotificationCards(ClassLoader loader) {
        Class<?> bgViewCls = findClass(loader, "com.android.systemui.statusbar.notification.row.NotificationBackgroundView");
        Class<?> extImpCls = findClass(loader, "com.oplus.systemui.statusbar.notification.row.NotificationBackgroundViewExtImp");
        if (bgViewCls == null && extImpCls == null) return false;

        Field fActualW = findField(bgViewCls, "mActualWidth");
        Field fActualH = findField(bgViewCls, "mActualHeight");
        Field fClipTop = findField(bgViewCls, "mClipTopAmount");
        Field fClipBot = findField(bgViewCls, "mClipBottomAmount");
        Field fRadii = findField(bgViewCls, "mCornerRadii");
        Field fDrawableAlpha = findField(bgViewCls, "mDrawableAlpha");
        Field fExt = findField(bgViewCls, "mExt");

        Class<?> rowCls = findClass(loader, "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow");
        Method mIsHeadsUp = findMethod(rowCls, "isHeadsUpState");
        Method mIsPinned = findMethod(rowCls, "isPinned");
        Field fRowBgNormal = findField(rowCls, "mBackgroundNormal");

        boolean any = false;

        // ColorOS 17 Notification Card Touch Spotlight
        if (rowCls != null && fRowBgNormal != null) {
            Method rowDispatchTouch = findMethod(rowCls, "dispatchTouchEvent", MotionEvent.class);
            if (rowDispatchTouch != null && rowDispatchTouch.getDeclaringClass() != View.class
                    && rowDispatchTouch.getDeclaringClass() != ViewGroup.class) {
                hooks.add(module.hook(rowDispatchTouch).intercept(chain -> {
                    try {
                        PanelSettings.LiquidGlass cfg = glassConfig;
                        if (cfg != null && cfg.enabled() && cfg.notifCardsGlass()
                                && cfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS
                                && !cfg.lowPerformanceMode()
                                && chain.getArg(0) instanceof MotionEvent ev) {
                            View bgV = readViewField(fRowBgNormal, chain.getThisObject());
                            if (bgV != null) {
                                LiquidGlassEngine.TouchSpotlight.onTouch(bgV, ev);
                            }
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
        }



        // Clear blur IMMEDIATELY when any NotificationBackgroundView hides or detaches!
        if (bgViewCls != null) {
            Method onVisAgg = findMethod(bgViewCls, "onVisibilityAggregated", boolean.class);
            if (onVisAgg != null) {
                hooks.add(module.hook(onVisAgg).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (Boolean.FALSE.equals(chain.getArg(0)) && chain.getThisObject() instanceof View v) {
                            clearNotifViewBlur(v);
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
            // Never hook View.onDetachedFromWindow globally (bootclasspath)! Hook only on NotificationBackgroundViewExtImp if declared
            if (extImpCls != null) {
                Method extVis = findMethod(extImpCls, "onVisibilityAggregated", boolean.class);
                Method mGetBg = findMethod(extImpCls, "getBgView");
                Field fExtBg = findField(extImpCls, "bgView");
                if (extVis != null) {
                    hooks.add(module.hook(extVis).intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            if (Boolean.FALSE.equals(chain.getArg(0)) && chain.getThisObject() != null) {
                                View bg = resolveExtBgView(chain.getThisObject(), mGetBg, fExtBg);
                                if (bg != null) clearNotifViewBlur(bg);
                            }
                        } catch (Throwable ignored) {}
                        return res;
                    }));
                }
            }
        }

        // Primary OOS15 Hook: NotificationBackgroundViewExtImp.draw(Canvas, Drawable)
        if (extImpCls != null) {
            Method extDraw = findMethod(extImpCls, "draw", Canvas.class, Drawable.class);
            Method mGetBgView = findMethod(extImpCls, "getBgView");
            Field fExtBgView = findField(extImpCls, "bgView");
            Field fExtClipLeft = findField(extImpCls, "clipLeft");
            Field fExtClipTop = findField(extImpCls, "clipTop");
            Field fExtClipRight = findField(extImpCls, "clipRight");
            Field fExtClipBottom = findField(extImpCls, "clipBottom");
            Field fExtTopR = findField(extImpCls, "clipTopRadius");
            Field fExtBotR = findField(extImpCls, "clipBottomRadius");
            Field fViewBlurProxy = findField(extImpCls, "viewBlurProxy");

            if (extDraw != null) {
                hooks.add(module.hook(extDraw).intercept(chain -> {
                    try {
                        PanelSettings.LiquidGlass cfg = glassConfig;
                        Object extObj = chain.getThisObject();
                        Canvas canvas = chain.getArg(0) instanceof Canvas c ? c : null;
                        if (cfg == null || !cfg.enabled() || extObj == null || canvas == null) {
                            return chain.proceed();
                        }

                        View bgView = resolveExtBgView(extObj, mGetBgView, fExtBgView);
                        if (bgView == null || !isUserUnlocked(bgView.getContext())) {
                            return chain.proceed();
                        }

                        boolean isHeadsUp = isRowHeadsUp(bgView, rowCls, mIsHeadsUp, mIsPinned);
                        boolean applyCardGlass = isHeadsUp ? cfg.headsUpGlass() : cfg.notifCardsGlass();
                        if (!applyCardGlass) {
                            clearNotifViewBlur(bgView);
                            return chain.proceed();
                        }

                        // Disable OOS15's own stock ViewBlurProxy + grey mask so there is ZERO double-blur or grey card!
                        if (fViewBlurProxy != null) {
                            disableOplusNotifStockBlur(fViewBlurProxy.get(extObj));
                        }

                        int actualW = readIntField(fActualW, bgView, bgView.getWidth());
                        int actualH = readIntField(fActualH, bgView, bgView.getHeight());
                        int cLeft = readIntField(fExtClipLeft, extObj, 0);
                        int cTop = readIntField(fExtClipTop, extObj, readIntField(fClipTop, bgView, 0));
                        int cRight = readIntField(fExtClipRight, extObj, actualW);
                        int cBottom = readIntField(fExtClipBottom, extObj, actualH - readIntField(fClipBot, bgView, 0));

                        if (cRight - cLeft <= 2) {
                            cLeft = 0;
                            cRight = actualW > 0 ? actualW : bgView.getWidth();
                        }
                        int fullH = Math.max(actualH, bgView.getHeight());
                        if (cBottom - cTop <= 2) {
                            int ct = readIntField(fClipTop, bgView, 0);
                            int cb = readIntField(fClipBot, bgView, 0);
                            cTop = ct;
                            cBottom = Math.max(cTop, fullH - cb);
                        }
                        // ONLY clamp to collapsed parent height when this bgView is an active collapsed stack parent!
                        Object stackTag = bgView.getTag(NotificationGroupStackHooker.STACK_COLLAPSED_HEIGHT_TAG);
                        if (stackTag instanceof Integer collapsedParentH && collapsedParentH > 4 && cBottom > collapsedParentH) {
                            cBottom = collapsedParentH;
                        } else if (actualH > 4 && cBottom < actualH - readIntField(fClipBot, bgView, 0)) {
                            // Never let a stale shortened clipBottom clip expanded child thumbnails or multi-line text!
                            cBottom = Math.max(cTop, actualH - readIntField(fClipBot, bgView, 0));
                        }
                        if (cRight - cLeft <= 4 || cBottom - cTop <= 4) {
                            clearNotifViewBlur(bgView);
                            return null;
                        }

                        float density = bgView.getResources().getDisplayMetrics().density;
                        float topR = readFloatField(fExtTopR, extObj, 0f);
                        float botR = readFloatField(fExtBotR, extObj, 0f);
                        float rawR = topR > 1f ? topR : (botR > 1f ? botR : readFirstCornerRadius(fRadii, bgView, 22f * density));
                        boolean isCouiNotif = cfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS;
                        float radius = (cfg.iosNotifStyle() || isCouiNotif)
                                ? Math.max(24f * density, rawR)
                                : rawR;

                        int alphaInt = readIntField(fDrawableAlpha, bgView, 255);
                        float viewAlpha = Math.max(0f, Math.min(1f, (alphaInt / 255f) * bgView.getAlpha()));
                        boolean shadeOpen = isHeadsUp || sNotifExpandFraction > 0.015f || sQsExpandFraction > 0.015f
                                || (bgView.isShown() && viewAlpha > 0.05f);
                        if (viewAlpha <= 0.02f || !shadeOpen) {
                            clearNotifViewBlur(bgView);
                            return null;
                        }

                        // Pure Liquid Glass replacement: NEVER call chain.proceed() so stock grey/white card is completely gone!
                        paintNotificationGlass(bgView, canvas, cLeft, cTop, cRight, cBottom, radius, viewAlpha, isHeadsUp, cfg);
                        return null;
                    } catch (Throwable ignored) {
                        return chain.proceed();
                    }
                }));
                any = true;
            }
        }

        // Secondary Fallback Hook: AOSP NotificationBackgroundView.draw(Canvas, Drawable)
        if (bgViewCls != null) {
            Method drawMethod = findMethod(bgViewCls, "draw", Canvas.class, Drawable.class);
            if (drawMethod != null) {
                hooks.add(module.hook(drawMethod).intercept(chain -> {
                    try {
                        PanelSettings.LiquidGlass cfg = glassConfig;
                        View bgView = chain.getThisObject() instanceof View v ? v : null;
                        Canvas canvas = chain.getArg(0) instanceof Canvas c ? c : null;
                        if (cfg == null || !cfg.enabled() || bgView == null || canvas == null
                                || !isUserUnlocked(bgView.getContext())) {
                            return chain.proceed();
                        }

                        if (extImpCls != null && fExt != null) {
                            Object ext = fExt.get(bgView);
                            if (ext != null && extImpCls.isInstance(ext)) {
                                return chain.proceed();
                            }
                        }

                        boolean isHeadsUp = isRowHeadsUp(bgView, rowCls, mIsHeadsUp, mIsPinned);
                        boolean applyCardGlass = isHeadsUp ? cfg.headsUpGlass() : cfg.notifCardsGlass();
                        if (!applyCardGlass) {
                            clearNotifViewBlur(bgView);
                            return chain.proceed();
                        }

                        int w = readIntField(fActualW, bgView, bgView.getWidth());
                        int h = readIntField(fActualH, bgView, bgView.getHeight());
                        int top = readIntField(fClipTop, bgView, 0);
                        int bottom = Math.max(top, h - readIntField(fClipBot, bgView, 0));
                        if (w <= 4 || bottom - top <= 4) {
                            clearNotifViewBlur(bgView);
                            return null;
                        }

                        float density = bgView.getResources().getDisplayMetrics().density;
                        float radius = cfg.iosNotifStyle()
                                ? 24f * density
                                : readFirstCornerRadius(fRadii, bgView, 20f * density);

                        int alphaInt = readIntField(fDrawableAlpha, bgView, 255);
                        float viewAlpha = Math.max(0f, Math.min(1f, (alphaInt / 255f) * bgView.getAlpha()));
                        boolean shadeOpen = isHeadsUp || sNotifExpandFraction > 0.015f || sQsExpandFraction > 0.015f
                                || (bgView.isShown() && viewAlpha > 0.05f);
                        if (viewAlpha <= 0.02f || !shadeOpen) {
                            clearNotifViewBlur(bgView);
                            return null;
                        }

                        paintNotificationGlass(bgView, canvas, 0, top, w, bottom, radius, viewAlpha, isHeadsUp, cfg);
                        return null;
                    } catch (Throwable ignored) {
                        return chain.proceed();
                    }
                }));
                any = true;
            }
        }

        return any;
    }

    private static View resolveExtBgView(Object extObj, Method mGetBg, Field fExtBg) {
        if (extObj == null) return null;
        try {
            if (mGetBg != null) {
                Object r = mGetBg.invoke(extObj);
                if (r instanceof View v) return v;
            }
            if (fExtBg != null) {
                Object r = fExtBg.get(extObj);
                if (r instanceof View v) return v;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void disableOplusNotifStockBlur(Object viewBlurProxy) {
        if (viewBlurProxy == null) return;
        try {
            Method setEn = viewBlurProxy.getClass().getMethod("setBlurEnabled", boolean.class);
            setEn.invoke(viewBlurProxy, false);
        } catch (Throwable ignored) {}
        try {
            Method getCfg = viewBlurProxy.getClass().getMethod("getBlurConfig");
            Object bc = getCfg.invoke(viewBlurProxy);
            if (bc != null) {
                Method setCol = bc.getClass().getMethod("setBlurColor", int.class);
                setCol.invoke(bc, Color.TRANSPARENT);
                Method getMix = bc.getClass().getMethod("getPlatformMixConfig");
                Object mix = getMix.invoke(bc);
                if (mix != null) {
                    Method setPh = mix.getClass().getMethod("setPlaceHolderColor", int.class);
                    setPh.invoke(mix, Color.TRANSPARENT);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void paintNotificationGlass(View bgView, Canvas canvas,
                                        int left, int top, int right, int bottom,
                                        float radius, float viewAlpha, boolean isHeadsUp,
                                        PanelSettings.LiquidGlass cfg) {
        NotifGlassState st;
        synchronized (notifStates) {
            st = notifStates.get(bgView);
            if (st == null) {
                st = new NotifGlassState();
                notifStates.put(bgView, st);
            }
            st.lastHeadsUp = isHeadsUp;
        }
        if (cfg.edgeLighting() && cfg.tiltReactive() && !cfg.lowPerformanceMode() && cfg.notifHighlight()) {
            LiquidGlassEngine.setSensorEnabled(bgView.getContext(), true);
            LiquidGlassEngine.registerLiveView(bgView);
        }

        float density = bgView.getResources().getDisplayMetrics().density;
        float rawExpand = Math.max(sNotifExpandFraction, sQsExpandFraction);
        float panelFrac = (isHeadsUp || rawExpand <= 0.015f) ? 1f : Math.min(1f, rawExpand * 1.65f);
        float liveBlurFrac = Math.max(0f, Math.min(1f, panelFrac * viewAlpha));

        int fullBlurPx = LiquidGlassEngine.computeBlurRadiusPx(cfg, density);
        if (fullBlurPx <= 0) {
            // Edge Lighting / COUI Glass: detach blur completely so zero live wallpaper punches through!
            zeroNotifStateBlur(st);
            st.hwBlur = null;
        } else if (liveBlurFrac > 0.02f && bgView.isAttachedToWindow() && bgView.isShown()) {
            if (st.hwBlur == null) {
                st.hwBlur = LiquidGlassEngine.createHardwareBlurDrawable(bgView);
            }
            if (st.hwBlur != null) {
                int blurPx = Math.max(1, Math.round(fullBlurPx * liveBlurFrac));
                st.hwBlur.setBounds(left, top, right, bottom);
                st.hwBlur.setVisible(true, false);
                if (st.lastBlurPx != blurPx || Math.abs(st.lastRadius - radius) > 0.5f) {
                    st.lastBlurPx = blurPx;
                    st.lastRadius = radius;
                    LiquidGlassEngine.updateHardwareBlurDrawable(st.hwBlur, blurPx, radius, Color.TRANSPARENT);
                }
                st.hwBlur.setAlpha(Math.round(255f * liveBlurFrac));
                st.hwBlur.draw(canvas);
            }
        } else {
            zeroNotifStateBlur(st);
        }

        st.rect.set(left, top, right, bottom);
        boolean dark = LiquidGlassEngine.isDarkMode(bgView.getContext());
        // Grey mask removal slider subtly tunes interior tint clarity (higher = clearer crystal glass)
        float clarityScale = 1.0f - (cfg.notifGreyMaskRemovalPercent() / 100f) * 0.25f;
        st.painter.setHostView(bgView);
        LiquidGlassEngine.TouchSpotlight.resolve(bgView, st.rect.width(), st.rect.height(), st.spotOut);
        st.painter.setSpotlight(st.spotOut[0] - st.rect.left, st.spotOut[1] - st.rect.top, st.spotOut[2], st.spotOut[3]);
        st.painter.draw(
                canvas, st.rect, radius, cfg, dark, false, 0,
                viewAlpha * clarityScale, cfg.notifHighlight(), true);
    }

    private static float readFirstCornerRadius(Field fRadii, View bgView, float fallback) {
        if (fRadii == null || bgView == null) return fallback;
        try {
            float[] radii = (float[]) fRadii.get(bgView);
            if (radii != null && radii.length > 0 && radii[0] > 1f) {
                return radii[0];
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static boolean isRowHeadsUp(View bgView, Class<?> rowCls, Method isHeadsUp, Method isPinned) {
        if (rowCls == null || (isHeadsUp == null && isPinned == null)) return false;
        ViewParent p = bgView.getParent();
        for (int depth = 0; depth < 6 && p != null; depth++, p = p.getParent()) {
            if (rowCls.isInstance(p)) {
                try {
                    if (isPinned != null && Boolean.TRUE.equals(isPinned.invoke(p))) return true;
                    if (isHeadsUp != null && Boolean.TRUE.equals(isHeadsUp.invoke(p))) return true;
                } catch (Throwable ignored) {}
                return false;
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // 3. SIDE & EXPANDED VOLUME PANEL — PURE COLOROS 17 LIQUID GLASS
    //    - Hooks COUIVerticalSeekBar.drawInactiveTrack(Canvas) to remove opaque dark grey track!
    //    - Hooks OplusVolumeSeekBar.onDraw(Canvas) with live animated mOutLineRect / mBackgroundRect!
    //    - Styles More (...), App Volume, Captions & Ringer buttons cleanly without hiding the ... icon!
    // -------------------------------------------------------------------------
    private boolean hookVolumePanel(ClassLoader loader) {
        boolean any = false;

        Class<?> seekCls = findClass(loader, "com.oplus.systemui.volume.OplusVolumeSeekBar");
        Class<?> couiVSeekCls = findClass(loader, "com.coui.appcompat.seekbar.COUIVerticalSeekBar");

        // 3a. Suppress stock opaque dark-grey inactive track on OplusVolumeSeekBar (side + expanded 4 sliders!)
        if (couiVSeekCls != null && seekCls != null) {
            Method mDrawInactive = findMethod(couiVSeekCls, "drawInactiveTrack", Canvas.class);
            if (mDrawInactive != null) {
                hooks.add(module.hook(mDrawInactive).intercept(chain -> {
                    PanelSettings.LiquidGlass cfg = glassConfig;
                    Object self = chain.getThisObject();
                    if (cfg != null && cfg.enabled() && cfg.volumePanelGlass()
                            && seekCls.isInstance(self)
                            && self instanceof View v && isUserUnlocked(v.getContext())) {
                        return null; // Skip opaque dark-grey stock track; our Liquid Glass capsule replaces it!
                    }
                    return chain.proceed();
                }));
                any = true;
            }
        }

        // 3b. Hook OplusVolumeSeekBar.onDraw(Canvas) — tracks live animated pill bounds 1:1!
        if (seekCls != null) {
            Field fOutRect = findField(seekCls, "mOutLineRect");
            Field fBgRect = couiVSeekCls != null ? findField(couiVSeekCls, "mBackgroundRect") : null;
            Field fBgPaint = couiVSeekCls != null ? findField(couiVSeekCls, "mBackgroundPaint") : null;
            Field fInactiveDr = couiVSeekCls != null ? findField(couiVSeekCls, "mInactiveTrackDrawable") : null;
            Field fOutRadius = findField(seekCls, "mOutLineRadius");
            Field fBgRadius = couiVSeekCls != null ? findField(couiVSeekCls, "mCurBackgroundRadius") : null;
            Field fCornerRadius = findField(seekCls, "mCornerRadius");
            Method onDraw = findMethod(seekCls, "onDraw", Canvas.class);
            if (onDraw != null) {
                hooks.add(module.hook(onDraw).intercept(chain -> {
                    PanelSettings.LiquidGlass cfg = glassConfig;
                    View seek = chain.getThisObject() instanceof View v ? v : null;
                    Canvas canvas = chain.getArg(0) instanceof Canvas c ? c : null;
                    if (cfg == null || !cfg.enabled() || !cfg.volumePanelGlass() || seek == null || canvas == null
                            || !isUserUnlocked(seek.getContext()) || !isValidVolumePill(seek)) {
                        return chain.proceed();
                    }

                    // Strip stock opaque background & inactive track paint/drawable cleanly
                    clearNonBlurBackground(seek);
                    if (fBgPaint != null) {
                        try {
                            Object po = fBgPaint.get(seek);
                            if (po instanceof android.graphics.Paint p && p.getAlpha() != 0) p.setAlpha(0);
                        } catch (Throwable ignored) {}
                    }
                    if (fInactiveDr != null) {
                        try {
                            Object dObj = fInactiveDr.get(seek);
                            if (dObj instanceof Drawable d && d.getAlpha() != 0) d.mutate().setAlpha(0);
                        } catch (Throwable ignored) {}
                    }

                    VolumeSeekState st;
                    synchronized (volumeSeekStates) {
                        st = volumeSeekStates.get(seek);
                        if (st == null) {
                            st = new VolumeSeekState();
                            volumeSeekStates.put(seek, st);
                        }
                    }

                    // Prefer exact live COUIVerticalSeekBar.mBackgroundRect (matches active fill bounds 1:1 even at 0% mute!)
                    Rect outR = null;
                    if (fBgRect != null) {
                        try {
                            Object rObj = fBgRect.get(seek);
                            if (rObj instanceof Rect r && r.width() > 4 && r.height() > 16) outR = r;
                        } catch (Throwable ignored) {}
                    }
                    if (outR == null && fOutRect != null) {
                        try {
                            Object rObj = fOutRect.get(seek);
                            if (rObj instanceof Rect r && r.width() > 4 && r.height() > 16) outR = r;
                        } catch (Throwable ignored) {}
                    }
                    if (outR != null) {
                        st.rect.set(outR);
                    } else {
                        st.rect.set(0f, 0f, seek.getWidth(), seek.getHeight());
                    }

                    float radius = readFloatField(fBgRadius, seek, 0f);
                    if (radius <= 1f) radius = readFloatField(fOutRadius, seek, 0f);
                    if (radius <= 1f) radius = readFloatField(fCornerRadius, seek, 0f);
                    float maxR = Math.min(st.rect.width(), st.rect.height()) * 0.5f;
                    if (radius <= 1f || radius > maxR) radius = maxR;

                    boolean dark = LiquidGlassEngine.isDarkMode(seek.getContext());
                    st.painter.setHostView(seek);

                    // 1) Draw Liquid Glass capsule body behind active volume progress fill
                    st.painter.draw(canvas, st.rect, radius, cfg, dark, false, 0,
                            0.94f, cfg.volumePanelHighlight(), false);

                    // 2) Clip stock active progress fill & icon neatly to the glass capsule so 0% muted never leaves slivers!
                    int save = canvas.save();
                    try {
                        android.graphics.Path clipPath = new android.graphics.Path();
                        clipPath.addRoundRect(st.rect, radius, radius, android.graphics.Path.Direction.CW);
                        canvas.clipPath(clipPath);
                        Object res = chain.proceed();
                        canvas.restoreToCount(save);
                        save = -1;

                        // 3) Crisp ColorOS 17 background-reactive contour glow rim on top!
                        if (cfg.volumePanelHighlight()) {
                            st.painter.drawRimOnly(canvas, st.rect, radius, cfg, dark, 0.85f);
                        }
                        return res;
                    } finally {
                        if (save != -1) canvas.restoreToCount(save);
                    }
                }));
                any = true;
            }
        }

        // 3c. Hook OplusVolumeDialogImpl to strip opaque grey outer container layers & style More/Ringer buttons cleanly
        Class<?> volDialog = findClass(loader, "com.oplus.systemui.volume.OplusVolumeDialogImpl");
        if (volDialog != null) {
            Field fLayerBg = findField(volDialog, "mVolumeBackgroundLayerDrawable");
            Field fRowMap = findField(volDialog, "mVerticalRowsLayerDrawableMap");
            Field fMoreLl = findField(volDialog, "mMoreRowStreamLl");
            Field fMoreBtn = findField(volDialog, "mMoreStreamsButton");
            Field fAppVolFl = findField(volDialog, "mAppVolumeAdjustFl");
            Field fAppVolBt = findField(volDialog, "mAppVolumeAdjustBt");
            Field fCaptionsView = findField(volDialog, "mODICaptionsView");
            Field fRinger = findField(volDialog, "mRinger");
            Field fRingerIcon = findField(volDialog, "mRingerIcon");

            String[] methodsToHook = new String[]{"addVerticalContainerBg", "showH", "updateRowsH", "doAfterShow", "setViewsAlpha"};
            for (Method m : volDialog.getDeclaredMethods()) {
                boolean match = false;
                for (String target : methodsToHook) {
                    if (target.equals(m.getName())) { match = true; break; }
                }
                if (!match) continue;
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        Object self = chain.getThisObject();
                        PanelSettings.LiquidGlass cfg = glassConfig;
                        if (self != null && cfg != null && cfg.enabled() && cfg.volumePanelGlass()) {
                            stripOpaqueVolumeLayerDrawable(readDrawableField(fLayerBg, self));
                            if (fRowMap != null && fRowMap.get(self) instanceof Map<?, ?> map) {
                                for (Object val : map.values()) {
                                    if (val instanceof Drawable dr) stripOpaqueVolumeLayerDrawable(dr);
                                }
                            }
                            styleVolumeAuxPair(readViewField(fMoreLl, self), readViewField(fMoreBtn, self), cfg);
                            styleVolumeAuxPair(readViewField(fAppVolFl, self), readViewField(fAppVolBt, self), cfg);
                            styleVolumeAuxButton(readViewField(fCaptionsView, self), cfg);
                            styleVolumeAuxPair(readViewField(fRinger, self), readViewField(fRingerIcon, self), cfg);
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
        }
        return any;
    }

    private static void clearNonBlurBackground(View v) {
        if (v == null) return;
        Drawable bg = v.getBackground();
        if (bg == null) return;
        if (bg instanceof LayerDrawable ld) {
            stripOpaqueVolumeLayerDrawable(ld);
        } else if (!bg.getClass().getName().contains("BackgroundBlurDrawable")) {
            bg.mutate().setAlpha(0);
        }
    }

    private static void stripOpaqueVolumeLayerDrawable(Drawable d) {
        if (!(d instanceof LayerDrawable ld)) return;
        for (int i = 0; i < ld.getNumberOfLayers(); i++) {
            Drawable layer = ld.getDrawable(i);
            if (layer == null) continue;
            if (!layer.getClass().getName().contains("BackgroundBlurDrawable")) {
                layer.mutate().setAlpha(0);
            }
        }
    }

    private void styleVolumeAuxPair(View container, View iconBtn, PanelSettings.LiquidGlass cfg) {
        if (container != null) {
            styleVolumeAuxButton(container, cfg);
            // Only strip inner ImageButton's background when its actual icon lives in ImageView.getDrawable()!
            if (iconBtn != null) {
                try {
                    LiquidGlassEngine.StandaloneGlassDecorator.apply(iconBtn, PanelSettings.DEFAULT_LIQUID_GLASS, 0f, false, 0f);
                } catch (Throwable ignored) {}
                if (iconBtn instanceof android.widget.ImageView iv && iv.getDrawable() != null) {
                    if (iconBtn.getBackground() != null) {
                        try { iconBtn.getBackground().mutate().setAlpha(0); } catch (Throwable ignored) {}
                    }
                    iv.getDrawable().mutate().setAlpha(255);
                }
            }
        } else if (iconBtn != null) {
            styleVolumeAuxButton(iconBtn, cfg);
        }
    }

    private void styleVolumeAuxButton(View btn, PanelSettings.LiquidGlass cfg) {
        if (btn == null || !isUserUnlocked(btn.getContext())) return;
        if (btn.getWidth() <= 0 || btn.getHeight() <= 0) {
            btn.post(() -> {
                PanelSettings.LiquidGlass latest = glassConfig;
                if (latest != null && latest.enabled() && latest.volumePanelGlass() && btn.getWidth() > 0) {
                    styleVolumeAuxButtonNow(btn, latest);
                }
            });
            return;
        }
        styleVolumeAuxButtonNow(btn, cfg);
    }

    private static void styleVolumeAuxButtonNow(View btn, PanelSettings.LiquidGlass cfg) {
        if (btn == null || !isValidVolumeAuxButton(btn)) return;
        clearNonBlurBackground(btn);
        boolean dark = LiquidGlassEngine.isDarkMode(btn.getContext());
        PanelSettings.LiquidGlass btnCfg = cfg.withBottomButtons(true);
        // ALWAYS pass visibleFraction = 1.0f (parent View alpha handles show/hide animations cleanly!)
        LiquidGlassEngine.StandaloneGlassDecorator.apply(btn, btnCfg, 0.78f, dark, 1.0f);
    }

    private static boolean isValidVolumeAuxButton(View v) {
        if (v == null) return false;
        DisplayMetrics dm = v.getResources().getDisplayMetrics();
        float d = dm.density;
        int w = v.getWidth();
        int h = v.getHeight();
        return w >= Math.round(24f * d) && h >= Math.round(24f * d)
                && w <= Math.round(96f * d) && h <= Math.round(96f * d);
    }

    private static boolean isValidVolumePill(View v) {
        if (v == null || !v.isShown() || v.getAlpha() <= 0.04f) return false;
        DisplayMetrics dm = v.getResources().getDisplayMetrics();
        float d = dm.density;
        int w = v.getWidth();
        int h = v.getHeight();
        if (w < Math.round(16f * d) || h < Math.round(24f * d)) return false;
        if (w >= Math.round(dm.widthPixels * 0.65f)) return false;
        if (h >= Math.round(dm.heightPixels * 0.70f)) return false;
        return true;
    }

    // 4. FLUID CLOUD / LIVE ALERT LIQUID GLASS (ACTUAL CapsuleView PILL ONLY!)
    // -------------------------------------------------------------------------
    private boolean hookFluidCloud(ClassLoader loader) {
        boolean any = false;

        Class<?> capsuleViewCls = findClass(loader, "com.oplus.systemui.plugins.seedling.capsule.ui.view.CapsuleView");
        if (capsuleViewCls != null && hookCapsuleViewClass(capsuleViewCls)) {
            any = true;
        }

        Class<?> containerCls = findClass(loader, "com.oplus.systemui.statusbar.seeding.CapsulePluginContainer");
        if (containerCls != null) {
            Method onLayout = findMethod(containerCls, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
            if (onLayout != null) {
                hooks.add(module.hook(onLayout).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (chain.getThisObject() instanceof ViewGroup vg && isUserUnlocked(vg.getContext())) {
                            scanForFluidCloudPills(vg, 0);
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
        }

        Class<?> ctrlCls = findClass(loader, "com.oplus.systemui.statusbar.seeding.CapsulePluginContainerController");
        if (ctrlCls != null) {
            for (Method m : ctrlCls.getDeclaredMethods()) {
                if ("onPluginAdded".equals(m.getName()) && m.getParameterCount() == 2) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object plugin = chain.getArg(0);
                            if (!capsuleViewHooked && plugin != null) {
                                Class<?> cv = findClass(plugin.getClass().getClassLoader(),
                                        "com.oplus.systemui.plugins.seedling.capsule.ui.view.CapsuleView");
                                if (cv != null) hookCapsuleViewClass(cv);
                            }
                        } catch (Throwable ignored) {}
                        return res;
                    }));
                    any = true;
                }
            }
        }

        return any;
    }

    private boolean hookCapsuleViewClass(Class<?> capsuleViewCls) {
        if (capsuleViewHooked || capsuleViewCls == null) return false;
        Method onMeasure = findMethod(capsuleViewCls, "onMeasure", int.class, int.class);
        Method onAttach = findMethod(capsuleViewCls, "onAttachedToWindow");
        boolean hooked = false;
        if (onAttach != null) {
            hooks.add(module.hook(onAttach).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    if (chain.getThisObject() instanceof View v) {
                        v.post(() -> applyFluidCloudPillSafe(v));
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            hooked = true;
        }
        if (onMeasure != null) {
            hooks.add(module.hook(onMeasure).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    if (chain.getThisObject() instanceof View v) {
                        applyFluidCloudPillSafe(v);
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            hooked = true;
        }
        if (hooked) capsuleViewHooked = true;
        return hooked;
    }

    private void scanForFluidCloudPills(ViewGroup root, int depth) {
        if (root == null || depth > 5) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child == null) continue;
            if ("CapsuleView".equals(child.getClass().getSimpleName())) {
                applyFluidCloudPillSafe(child);
            } else if (child instanceof ViewGroup vg) {
                scanForFluidCloudPills(vg, depth + 1);
            }
        }
    }

    private void applyFluidCloudPillSafe(View pill) {
        if (closed || pill == null) return;
        PanelSettings.LiquidGlass cfg = glassConfig;
        boolean enabled = cfg != null && cfg.enabled() && cfg.fluidCloudGlass() && isUserUnlocked(pill.getContext());
        if (!enabled || !isValidCapsulePill(pill)) {
            LiquidGlassEngine.LiquidGlassDrawable prev = capsuleDrawables.remove(pill);
            detachForeground(pill, prev);
            return;
        }
        LiquidGlassEngine.LiquidGlassDrawable d = capsuleDrawables.get(pill);
        if (d == null) {
            d = new LiquidGlassEngine.LiquidGlassDrawable();
            capsuleDrawables.put(pill, d);
            pill.setForeground(d);
        } else if (pill.getForeground() != d) {
            pill.setForeground(d);
        }
        boolean dark = LiquidGlassEngine.isDarkMode(pill.getContext());
        float r = pill.getHeight() * 0.5f;
        d.configure(cfg, r, dark, false, 0, true, true, 0.52f);
        pill.invalidate();
    }

    private static boolean isValidCapsulePill(View v) {
        if (v == null || !v.isShown() || v.getAlpha() <= 0.05f) return false;
        DisplayMetrics dm = v.getResources().getDisplayMetrics();
        float d = dm.density;
        int w = v.getWidth();
        int h = v.getHeight();
        if (w < Math.round(28f * d) || w > Math.round(dm.widthPixels * 0.52f)) return false;
        if (h < Math.round(16f * d) || h > Math.round(48f * d)) return false;
        return w >= h * 0.85f;
    }

    // -------------------------------------------------------------------------
    // Reflection Helpers
    // -------------------------------------------------------------------------
    private static View readViewField(Field f, Object obj) {
        if (f == null || obj == null) return null;
        try {
            Object v = f.get(obj);
            return v instanceof View view ? view : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Drawable readDrawableField(Field f, Object obj) {
        if (f == null || obj == null) return null;
        try {
            Object v = f.get(obj);
            return v instanceof Drawable d ? d : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readIntField(Field f, Object obj, int fallback) {
        if (f == null || obj == null) return fallback;
        try {
            return f.getInt(obj);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static float readFloatField(Field f, Object obj, float fallback) {
        if (f == null || obj == null) return fallback;
        try {
            return f.getFloat(obj);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static Class<?> findClass(ClassLoader loader, String name) {
        if (loader == null) return null;
        try {
            return loader.loadClass(name);
        } catch (ClassNotFoundException | LinkageError ignored) {
            return null;
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        if (cls == null) return null;
        Class<?> c = cls;
        while (c != null && c != Object.class) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Field findField(Class<?> cls, String name) {
        if (cls == null) return null;
        Class<?> c = cls;
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }
}

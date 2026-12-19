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
        Drawable hwBlur;
        int lastBlurPx = -1;
        float lastRadius = -1f;
    }

    static boolean isNotificationOrQsOpen() {
        return sNotifExpandFraction > 0.01f || sQsExpandFraction > 0.01f;
    }

    static float notificationExpandFraction() {
        return sNotifExpandFraction;
    }

    private static boolean isKeyguardLockedSafe(Context context) {
        if (context == null) return false;
        try {
            android.app.KeyguardManager km = context.getSystemService(android.app.KeyguardManager.class);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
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
            if (hooker.hookSecondaryDetailPanels(loader)) groups++;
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
        synchronized (volumeSeekStates) {
            for (VolumeSeekState vst : volumeSeekStates.values()) {
                if (vst != null && vst.hwBlur != null) {
                    LiquidGlassEngine.updateHardwareBlurDrawable(vst.hwBlur, 0, 0f, Color.TRANSPARENT);
                    vst.hwBlur.setAlpha(0);
                    vst.hwBlur.setVisible(false, false);
                }
            }
            volumeSeekStates.clear();
        }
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
                            PanelSettings.LiquidGlass gCfg = glassConfig;
                            if (isNotificationOrQsOpen() && res instanceof Float f) {
                                float mul = (cfg != null && cfg.enabled()) ? (cfg.scrimOpacityPercent() / 100f) : 1f;
                                // In Light Mode + ColorOS 17 Glass, soften OOS 15's over-white shade veil so wallpaper stays crisp!
                                if (gCfg != null && gCfg.enabled() && gCfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS
                                        && (android.content.res.Resources.getSystem().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES) {
                                    mul *= 0.68f;
                                }
                                if (Math.abs(mul - 1f) > 0.01f) {
                                    return Math.max(0f, Math.min(1f, f * mul));
                                }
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

        // Fix OOS 15 Light Mode washed-out WHITE backdrop veil & Dark Mode heavy veil on Control Centre + Notification Panel!
        // OOS 15's NotifiAndQsPlatformBlurExKt.panelMixColor(Context) returns MixColor(topLayerColor, bottomLayerColor, mode).
        try {
            Class<?> blurExCls = findClass(loader, "com.oplusos.systemui.common.util.NotifiAndQsPlatformBlurExKt");
            Class<?> mixColorCls = findClass(loader, "com.oplusos.systemui.common.blurability.MixColor");
            if (blurExCls != null && mixColorCls != null) {
                Method mPanelMix = blurExCls.getDeclaredMethod("panelMixColor", Context.class);
                mPanelMix.setAccessible(true);
                java.lang.reflect.Constructor<?> mixCtor = mixColorCls.getDeclaredConstructor(int.class, int.class, int.class);
                mixCtor.setAccessible(true);
                Method mGetMode = mixColorCls.getDeclaredMethod("getMode");
                mGetMode.setAccessible(true);
                hooks.add(module.hook(mPanelMix).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        PanelSettings.LiquidGlass gCfg = glassConfig;
                        if (gCfg != null && gCfg.enabled()
                                && gCfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS
                                && chain.getArg(0) instanceof Context ctx && res != null) {
                            boolean dark = LiquidGlassEngine.isDarkMode(ctx);
                            int mode = (int) mGetMode.invoke(res);
                            if (!dark) {
                                // Replace OOS 15's heavy opaque white veil with ColorOS 17 airy cool-translucent Material Blur!
                                return mixCtor.newInstance(0x1EFFFFFF, 0x1A18263C, mode);
                            } else {
                                // Clean luminous ColorOS 17 Dark Mode backdrop (zero murky dark grey fog!)
                                return mixCtor.newInstance(0x220E1422, 0x16080D18, mode);
                            }
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
        } catch (Throwable ignored) {}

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

        st.rect.set(left, top, right, bottom);
        boolean dark = LiquidGlassEngine.isDarkMode(bgView.getContext());
        float clarityScale = 1.0f - (cfg.notifGreyMaskRemovalPercent() / 100f) * 0.22f;
        boolean onKeyguard = (LockScreenNotificationStyleHooker.isLockScreenActive() || isKeyguardLockedSafe(bgView.getContext())) && !isHeadsUp;

        // CRITICAL FIX: On Lock Screen, NEVER use SurfaceFlinger BackgroundBlurDrawable (it punches a hole
        // through Keyguard and bleeds unlocked apps behind the lock screen!). Instead render ColorOS 17
        // frosted Material Blur directly from the blurred Lock Screen wallpaper (`FLAG_LOCK`)!
        if (onKeyguard && cfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS) {
            zeroNotifStateBlur(st);
            st.hwBlur = null;
            st.painter.setHostView(bgView);
            LiquidGlassEngine.TouchSpotlight.resolve(bgView, st.rect.width(), st.rect.height(), st.spotOut);
            st.painter.setSpotlight(st.spotOut[0] - st.rect.left, st.spotOut[1] - st.rect.top, st.spotOut[2], st.spotOut[3]);

            Bitmap lockWp = WallpaperBackdropCache.getBlurredLockWallpaper(bgView.getContext(), 52);
            boolean drewLockFrosted = false;
            if (lockWp != null && !lockWp.isRecycled()) {
                int[] loc = new int[2];
                if (WallpaperBackdropCache.resolveViewScreenOrigin(bgView, loc)) {
                    DisplayMetrics dm = bgView.getResources().getDisplayMetrics();
                    RectF crop = new RectF();
                    WallpaperBackdropCache.mapScreenRectToCrop(
                            lockWp, dm.widthPixels, dm.heightPixels,
                            loc[0] + st.rect.left, loc[1] + st.rect.top,
                            loc[0] + st.rect.right, loc[1] + st.rect.bottom,
                            crop);
                    drewLockFrosted = st.painter.drawCouiWithBackdrop(
                            canvas, st.rect, radius, lockWp, crop, cfg, dark, viewAlpha * 0.98f);
                }
            }
            // Authentic ColorOS 17 Lock Screen Material Blur + vivid wallpaper-reactive contour glow!
            // Light Mode uses airy bright frosted glass (NOT dark charcoal!) so black text & blue/orange wallpaper shine cleanly!
            android.graphics.Paint frostPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            frostPaint.setStyle(android.graphics.Paint.Style.FILL);
            int glazeAlpha = drewLockFrosted
                    ? Math.round((dark ? 82f : 56f) * viewAlpha)
                    : Math.round((dark ? 204f : 186f) * viewAlpha);
            frostPaint.setColor(dark
                    ? Color.argb(glazeAlpha, 18, 24, 36)
                    : Color.argb(glazeAlpha, 232, 242, 255));
            canvas.drawRoundRect(st.rect, radius, radius, frostPaint);
            if (!drewLockFrosted) {
                st.painter.draw(canvas, st.rect, radius, cfg, dark, false, 0,
                        viewAlpha * 0.96f, cfg.notifHighlight(), true);
            } else if (cfg.notifHighlight()) {
                PanelSettings.LiquidGlass rimCfg = cfg
                        .withStyle(PanelSettings.LiquidGlass.STYLE_COUI_GLASS)
                        .withHighlightPercent(Math.max(82, cfg.highlightPercent()))
                        .withEdgeLighting(true);
                st.painter.drawRimOnly(canvas, st.rect, radius, rimCfg, dark, viewAlpha * 0.96f);
            }
            return;
        }

        int fullBlurPx = LiquidGlassEngine.computeBlurRadiusPx(cfg, density);
        if (isHeadsUp && cfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS && fullBlurPx <= 0) {
            fullBlurPx = Math.round(32f * density);
        }
        if (fullBlurPx <= 0) {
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
    // 3. CONTROL CENTRE SLIDERS (PERMANENT GLASS LOCK) & SIDE/EXPANDED VOLUME PANEL
    //    - Permanently blocks OplusQsVerticalSeekBar stock dark-grey inactive track & stroke
    //      (Control Centre Brightness/Volume sliders + Brightness Mirror!)
    //    - Blocks COUIVerticalSeekBar stock inactive track & background paint on Volume Panel!
    //    - Single crisp ColorOS 17 contour glow pass on all Volume sliders + restored More (...) glass circle!
    // -------------------------------------------------------------------------
    private boolean hookVolumePanel(ClassLoader loader) {
        boolean any = false;

        Class<?> seekCls = findClass(loader, "com.oplus.systemui.volume.OplusVolumeSeekBar");
        Class<?> qsSeekCls = findClass(loader, "com.oplus.systemui.qs.base.seek.OplusQsVerticalSeekBar");
        Class<?> couiVSeekCls = findClass(loader, "com.coui.appcompat.seekbar.COUIVerticalSeekBar");

        // 3a. PERMANENT FIX FOR CONTROL CENTRE BRIGHTNESS & VOLUME SLIDER DEFAULT BACKGROUND!
        if (qsSeekCls != null) {
            for (String mName : new String[]{"drawBaseMixInactiveTrack", "drawMixColorInactiveTrack", "drawStroke"}) {
                for (Method m : qsSeekCls.getDeclaredMethods()) {
                    if (!mName.equals(m.getName())) continue;
                    hooks.add(module.hook(m).intercept(chain -> {
                        PanelSettings.LiquidGlass cfg = glassConfig;
                        if (cfg != null && cfg.enabled() && cfg.slidersGlass()
                                && chain.getThisObject() instanceof View v && isUserUnlocked(v.getContext())) {
                            return null;
                        }
                        return chain.proceed();
                    }));
                    any = true;
                }
            }

            // Style standalone Brightness Mirror OplusQsVerticalSeekBar (not inside our SliderWrapper)
            Method mQsOnDraw = findMethod(qsSeekCls, "onDraw", Canvas.class);
            Method mQsGetBgRect = findMethod(qsSeekCls, "getBackgroundRect");
            Method mQsGetBgRad = findMethod(qsSeekCls, "getBackgroundRadius");
            if (mQsOnDraw != null) {
                hooks.add(module.hook(mQsOnDraw).intercept(chain -> {
                    PanelSettings.LiquidGlass cfg = glassConfig;
                    View seek = chain.getThisObject() instanceof View v ? v : null;
                    Canvas canvas = chain.getArg(0) instanceof Canvas c ? c : null;
                    if (cfg == null || !cfg.enabled() || !cfg.slidersGlass() || seek == null || canvas == null
                            || !isUserUnlocked(seek.getContext()) || isInsideAstroSliderWrapper(seek)
                            || !isValidVolumePill(seek)) {
                        return chain.proceed();
                    }

                    clearNonBlurBackground(seek);
                    VolumeSeekState st = getOrCreateVolumeSeekState(seek);
                    Rect bgR = null;
                    if (mQsGetBgRect != null) {
                        try {
                            Object rObj = mQsGetBgRect.invoke(seek);
                            if (rObj instanceof Rect r && r.width() > 8 && r.height() > 16) bgR = r;
                        } catch (Throwable ignored) {}
                    }
                    if (bgR != null) st.rect.set(bgR);
                    else st.rect.set(0f, 0f, seek.getWidth(), seek.getHeight());

                    float rad = 0f;
                    if (mQsGetBgRad != null) {
                        try {
                            Object ro = mQsGetBgRad.invoke(seek);
                            if (ro instanceof Float rf) rad = rf;
                        } catch (Throwable ignored) {}
                    }
                    float maxR = Math.min(st.rect.width(), st.rect.height()) * 0.5f;
                    if (rad <= 1f || rad > maxR) rad = maxR;

                    boolean dark = LiquidGlassEngine.isDarkMode(seek.getContext());
                    st.painter.setHostView(seek);
                    st.painter.draw(canvas, st.rect, rad, cfg, dark, false, 0, 0.94f, false, false);

                    int save = canvas.save();
                    try {
                        android.graphics.Path clipPath = new android.graphics.Path();
                        clipPath.addRoundRect(st.rect, rad, rad, android.graphics.Path.Direction.CW);
                        canvas.clipPath(clipPath);
                        Object res = chain.proceed();
                        canvas.restoreToCount(save);
                        save = -1;
                        if (cfg.edgeLighting()) {
                            st.painter.drawRimOnly(canvas, st.rect, rad, cfg, dark, 0.95f);
                        }
                        return res;
                    } finally {
                        if (save != -1) canvas.restoreToCount(save);
                    }
                }));
                any = true;
            }
        }

        // 3b. Suppress stock opaque dark-grey inactive track & background paint on BOTH Volume & QS SeekBars!
        if (couiVSeekCls != null) {
            for (String mName : new String[]{"drawInactiveTrack", "drawBackgroundByPaint", "drawBackgroundByClip"}) {
                for (Method m : couiVSeekCls.getDeclaredMethods()) {
                    if (!mName.equals(m.getName())) continue;
                    hooks.add(module.hook(m).intercept(chain -> {
                        PanelSettings.LiquidGlass cfg = glassConfig;
                        Object self = chain.getThisObject();
                        if (cfg != null && cfg.enabled() && self instanceof View v && isUserUnlocked(v.getContext())) {
                            boolean isVol = seekCls != null && seekCls.isInstance(self);
                            boolean isQs = qsSeekCls != null && qsSeekCls.isInstance(self);
                            if ((isVol && cfg.volumePanelGlass()) || (isQs && cfg.slidersGlass())) {
                                return null;
                            }
                        }
                        return chain.proceed();
                    }));
                    any = true;
                }
            }
        }

        // 3c. Hook OplusVolumeSeekBar.onDraw(Canvas) — clean 1-body + 1-contour-rim glass capsule!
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

                    VolumeSeekState st = getOrCreateVolumeSeekState(seek);

                    Rect outR = null;
                    if (fBgRect != null) {
                        try {
                            Object rObj = fBgRect.get(seek);
                            if (rObj instanceof Rect r && r.width() > 6 && r.height() > 16) outR = r;
                        } catch (Throwable ignored) {}
                    }
                    if (outR == null && fOutRect != null) {
                        try {
                            Object rObj = fOutRect.get(seek);
                            if (rObj instanceof Rect r && r.width() > 6 && r.height() > 16) outR = r;
                        } catch (Throwable ignored) {}
                    }
                    if (outR != null) {
                        st.rect.set(outR);
                    } else {
                        st.rect.set(0f, 0f, seek.getWidth(), seek.getHeight());
                    }
                    st.rect.inset(0.5f, 0.5f);

                    float radius = readFloatField(fBgRadius, seek, 0f);
                    if (radius <= 1f) radius = readFloatField(fOutRadius, seek, 0f);
                    if (radius <= 1f) radius = readFloatField(fCornerRadius, seek, 0f);
                    float maxR = Math.min(st.rect.width(), st.rect.height()) * 0.5f;
                    if (radius <= 1f || radius > maxR) radius = maxR;

                    boolean dark = LiquidGlassEngine.isDarkMode(seek.getContext());
                    float density = seek.getResources().getDisplayMetrics().density;

                    // 1) REAL live SurfaceFlinger Material Blur drawn directly on Canvas!
                    //    Blurs whatever app or wallpaper is ACTUALLY behind the Volume bar right now
                    //    (ZERO stale Home Screen anime girl wallpaper over dark apps, ZERO sharp text!)
                    if (seek.isAttachedToWindow() && seek.isShown()) {
                        if (st.hwBlur == null) {
                            st.hwBlur = LiquidGlassEngine.createHardwareBlurDrawable(seek);
                        }
                        if (st.hwBlur != null) {
                            int blurPx = Math.max(Math.round(36f * density), LiquidGlassEngine.computeBlurRadiusPx(cfg, density));
                            st.hwBlur.setBounds(
                                    Math.round(st.rect.left), Math.round(st.rect.top),
                                    Math.round(st.rect.right), Math.round(st.rect.bottom));
                            st.hwBlur.setVisible(true, false);
                            if (st.lastBlurPx != blurPx || Math.abs(st.lastRadius - radius) > 0.5f) {
                                st.lastBlurPx = blurPx;
                                st.lastRadius = radius;
                                LiquidGlassEngine.updateHardwareBlurDrawable(st.hwBlur, blurPx, radius, Color.TRANSPARENT);
                            }
                            st.hwBlur.setAlpha(255);
                            st.hwBlur.draw(canvas);
                        }
                    }

                    // 2) Draw ColorOS 17 translucent glass body + contour glow BEHIND the solid white active slider!
                    //    Pass hostView ONLY when live screen blur is fresh (< 2s) so dark apps never pull blue wallpaper rim!
                    st.painter.setHostView(WallpaperBackdropCache.isLiveScreenBackdropFresh(2000L) ? seek : null);
                    st.painter.draw(canvas, st.rect, radius, cfg, dark, false, 0, 0.90f, cfg.volumePanelHighlight(), false);

                    // 2) Clip solid white active progress fill & crisp speaker icon cleanly INSIDE the glass capsule
                    int save = canvas.save();
                    try {
                        android.graphics.Path clipPath = new android.graphics.Path();
                        RectF innerClip = new RectF(st.rect);
                        innerClip.inset(1.0f, 1.0f);
                        float innerR = Math.max(1f, radius - 1.0f);
                        clipPath.addRoundRect(innerClip, innerR, innerR, android.graphics.Path.Direction.CW);
                        canvas.clipPath(clipPath);
                        return chain.proceed();
                    } finally {
                        canvas.restoreToCount(save);
                    }
                }));
                any = true;
            }
        }

        // 3d. Hook OplusVolumeDialogImpl to strip opaque grey outer container layers & style More/Ringer buttons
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
                            if (readViewField(fMoreLl, self) != null) {
                                WallpaperBackdropCache.checkWallpaperIdChanged(readViewField(fMoreLl, self).getContext());
                            }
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

    private static final int VOL_BAR_BLUR_TAG = 0x5A7B6101;

    private static void ensureVolumeBarMaterialBlur(View seek, PanelSettings.LiquidGlass cfg, float radiusPx) {
        if (seek == null || !seek.isAttachedToWindow()) return;
        float d = seek.getResources().getDisplayMetrics().density;
        int blurPx = Math.max(Math.round(28f * d), LiquidGlassEngine.computeBlurRadiusPx(cfg, d));
        Drawable bg = seek.getBackground();
        if (bg != null && bg.getClass().getName().contains("BackgroundBlurDrawable")) {
            LiquidGlassEngine.updateHardwareBlurDrawable(bg, blurPx, radiusPx, Color.TRANSPARENT);
            bg.setAlpha(255);
            return;
        }
        Object tag = seek.getTag(VOL_BAR_BLUR_TAG);
        Drawable blurDr = tag instanceof Drawable dr ? dr : null;
        if (blurDr == null) {
            blurDr = LiquidGlassEngine.createHardwareBlurDrawable(seek);
            if (blurDr != null) seek.setTag(VOL_BAR_BLUR_TAG, blurDr);
        }
        if (blurDr != null) {
            blurDr.setVisible(true, false);
            LiquidGlassEngine.updateHardwareBlurDrawable(blurDr, blurPx, radiusPx, Color.TRANSPARENT);
            blurDr.setAlpha(255);
            if (seek.getBackground() != blurDr) {
                seek.setBackground(blurDr);
            }
        }
    }

    private VolumeSeekState getOrCreateVolumeSeekState(View seek) {
        synchronized (volumeSeekStates) {
            VolumeSeekState st = volumeSeekStates.get(seek);
            if (st == null) {
                st = new VolumeSeekState();
                volumeSeekStates.put(seek, st);
            }
            return st;
        }
    }

    private static boolean isInsideAstroSliderWrapper(View v) {
        ViewParent p = v.getParent();
        int hops = 0;
        while (p != null && hops < 6) {
            if (p.getClass().getName().contains("SliderWrapper")) return true;
            p = p.getParent();
            hops++;
        }
        return false;
    }

    private static boolean isPreservedGlassOrBlurLayer(Drawable layer) {
        if (layer == null) return false;
        if (layer instanceof LiquidGlassEngine.LiquidGlassDrawable) return true;
        String n = layer.getClass().getName();
        return n.contains("BackgroundBlurDrawable") || n.contains("LiquidGlassDrawable");
    }

    private static void clearNonBlurBackground(View v) {
        if (v == null) return;
        Drawable bg = v.getBackground();
        if (bg == null || isPreservedGlassOrBlurLayer(bg)) return;
        if (bg instanceof LayerDrawable ld) {
            stripOpaqueVolumeLayerDrawable(ld);
        } else {
            bg.mutate().setAlpha(0);
        }
    }

    private static void stripOpaqueVolumeLayerDrawable(Drawable d) {
        if (!(d instanceof LayerDrawable ld)) return;
        for (int i = 0; i < ld.getNumberOfLayers(); i++) {
            Drawable layer = ld.getDrawable(i);
            if (layer == null || isPreservedGlassOrBlurLayer(layer)) continue;
            layer.mutate().setAlpha(0);
        }
    }

    private void styleVolumeAuxPair(View container, View iconBtn, PanelSettings.LiquidGlass cfg) {
        if (container != null) {
            styleVolumeAuxButton(container, cfg);
            if (iconBtn != null) {
                try {
                    LiquidGlassEngine.StandaloneGlassDecorator.apply(iconBtn, PanelSettings.DEFAULT_LIQUID_GLASS, 0f, false, 0f);
                } catch (Throwable ignored) {}
                if (iconBtn instanceof android.widget.ImageView iv && iv.getDrawable() != null) {
                    if (iconBtn.getBackground() != null && !isPreservedGlassOrBlurLayer(iconBtn.getBackground())) {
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
        PanelSettings.LiquidGlass btnCfg = cfg
                .withBottomButtons(true)
                .withTintOpacityPercent(Math.max(46, cfg.tintOpacityPercent()))
                .withEdgeLighting(cfg.volumePanelHighlight());
        LiquidGlassEngine.StandaloneGlassDecorator.apply(btn, btnCfg, 0.78f, dark, 1.0f);
        Drawable curBg = btn.getBackground();
        if (curBg instanceof LayerDrawable ld) {
            for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                Drawable layer = ld.getDrawable(i);
                if (layer instanceof LiquidGlassEngine.LiquidGlassDrawable) {
                    layer.setAlpha(255);
                }
            }
        } else if (curBg instanceof LiquidGlassEngine.LiquidGlassDrawable lgd) {
            lgd.setAlpha(255);
        }
        btn.invalidate();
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

    // 3e. SECONDARY CONTROL CENTRE DETAIL CARDS (Wi-Fi, Bluetooth, Mobile Data, Screen Record, Media)
    //     V16.6 deep fix:
    //      - Disables OOS 15 ViewBlurProxy placeholder color (`#34393C`) via `disableOplusNotifStockBlur()`
    //        (NEVER leaves stock dark grey placeholder covering our glass!).
    //      - Strips stock dark-grey backgrounds recursively (including OOS 15's opaque BackgroundBlurDrawable)
    //        on inner containers while preserving leaf buttons/switches/icons.
    //      - Finds the EXACT inner card width (`[58..388]`, ~24dp inset inside OplusQSDetail) and clips
    //        background blur, glass body, contour rim & outline strictly to that exact inner card!
    // -------------------------------------------------------------------------
    private static final int DETAIL_GLASS_TAG = 0x5A7B6301;
    private static final int DETAIL_BLUR_TAG = 0x5A7B6302;
    private static final int DETAIL_BG_TAG = 0x5A7B6303;

    private boolean hookSecondaryDetailPanels(ClassLoader loader) {
        boolean any = false;

        // 1. OplusQSDetail (Wi-Fi, Bluetooth, Mobile Data, Hotspot, Screen Record, etc.)
        Class<?> qsDetailCls = findClass(loader, "com.oplus.systemui.qs.detail.OplusQSDetail");
        if (qsDetailCls != null) {
            Field fBlurProxy = findField(qsDetailCls, "mBlurProxy");
            Field fDetailFrame = findField(qsDetailCls, "mDetailFrame");
            Field fHeader = findField(qsDetailCls, "mQsDetailHeader");
            Field fBottom = findField(qsDetailCls, "mQsDetailBottom");
            for (Method m : qsDetailCls.getDeclaredMethods()) {
                String mn = m.getName();
                if (!"showDetail".equals(mn) && !"handleShowingDetail".equals(mn)
                        && !"updateViewColor".equals(mn) && !"updateBackground".equals(mn)
                        && !"onVisibilityAggregated".equals(mn)) {
                    continue;
                }
                m.setAccessible(true);
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (!closed && chain.getThisObject() instanceof ViewGroup detailView
                                && detailView.isShown()
                                && isUserUnlocked(detailView.getContext())) {
                            applyQsDetailCardGlass(detailView, fDetailFrame, fHeader, fBottom, fBlurProxy);
                            detailView.post(() -> {
                                if (!closed && detailView.isAttachedToWindow() && detailView.isShown()) {
                                    applyQsDetailCardGlass(detailView, fDetailFrame, fHeader, fBottom, fBlurProxy);
                                }
                            });
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
        }

        // 2. OplusQsMediaDetailPanelDialog (Expanded Media Player detail card — already clean!)
        Class<?> mediaDlgCls = findClass(loader, "com.oplus.systemui.qs.media.OplusQsMediaDetailPanelDialog");
        if (mediaDlgCls != null) {
            Field fFrame = findField(mediaDlgCls, "mFrameLayout");
            Field fBlurProxy = findField(mediaDlgCls, "mViewBlurProxy");
            for (Method m : mediaDlgCls.getDeclaredMethods()) {
                String mn = m.getName();
                if (!"show".equals(mn) && !"updateBackground".equals(mn) && !"updateViewColor".equals(mn)) {
                    continue;
                }
                m.setAccessible(true);
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        Object self = chain.getThisObject();
                        if (!closed && self != null) {
                            View frame = readViewField(fFrame, self);
                            if (frame instanceof ViewGroup vg && isUserUnlocked(vg.getContext())) {
                                disableOplusDetailBlurProxy(fBlurProxy, self);
                                applyDetailCardGlassToTarget(vg, 28f);
                                vg.post(() -> {
                                    if (!closed && vg.isAttachedToWindow()) {
                                        disableOplusDetailBlurProxy(fBlurProxy, self);
                                        applyDetailCardGlassToTarget(vg, 28f);
                                    }
                                });
                            }
                            if (self instanceof android.app.Dialog dlg && dlg.getWindow() != null
                                    && glassConfig != null && glassConfig.enabled() && glassConfig.secondaryPanels()) {
                                dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                            }
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
        }

        // 3. OplusQSDetailDialogProvider + OplusThemeSystemUiDialog
        Class<?> providerCls = findClass(loader, "com.oplus.systemui.common.dialog.OplusQSDetailDialogProvider");
        if (providerCls != null) {
            Field fDetail = findField(providerCls, "mQsDetail");
            Field fDialog = findField(providerCls, "mDialog");
            Field fBlurProxy = qsDetailCls != null ? findField(qsDetailCls, "mBlurProxy") : null;
            Field fDetailFrame = qsDetailCls != null ? findField(qsDetailCls, "mDetailFrame") : null;
            Field fHeader = qsDetailCls != null ? findField(qsDetailCls, "mQsDetailHeader") : null;
            Field fBottom = qsDetailCls != null ? findField(qsDetailCls, "mQsDetailBottom") : null;
            for (Method m : providerCls.getDeclaredMethods()) {
                String mn = m.getName();
                if (!"showDetail".equals(mn) && !"showMediaOutputDialog".equals(mn)) continue;
                m.setAccessible(true);
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        Object self = chain.getThisObject();
                        if (!closed && self != null) {
                            View detailView = readViewField(fDetail, self);
                            if (detailView instanceof ViewGroup dv && isUserUnlocked(dv.getContext())) {
                                applyQsDetailCardGlass(dv, fDetailFrame, fHeader, fBottom, fBlurProxy);
                                dv.post(() -> {
                                    if (!closed && dv.isAttachedToWindow()) {
                                        applyQsDetailCardGlass(dv, fDetailFrame, fHeader, fBottom, fBlurProxy);
                                    }
                                });
                            }
                            if (fDialog != null && fDialog.get(self) instanceof android.app.Dialog dlg) {
                                styleThemeSystemUiDialogIfEnabled(dlg);
                            }
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
        }

        Class<?> themeDlgCls = findClass(loader, "com.oplus.systemui.common.dialog.OplusThemeSystemUiDialog");
        if (themeDlgCls != null) {
            Method mShow = findMethod(themeDlgCls, "show");
            if (mShow != null && mShow.getDeclaringClass() == themeDlgCls) {
                hooks.add(module.hook(mShow).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (!closed && isNotificationOrQsOpen()
                                && chain.getThisObject() instanceof android.app.Dialog dlg) {
                            styleThemeSystemUiDialogIfEnabled(dlg);
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
        }

        return any;
    }

    private void styleThemeSystemUiDialogIfEnabled(android.app.Dialog dlg) {
        PanelSettings.LiquidGlass cfg = glassConfig;
        if (dlg == null || cfg == null || !cfg.enabled() || !cfg.secondaryPanels()) return;
        if (dlg.getClass().getName().endsWith("OplusQsMediaDetailPanelDialog")) return;

        android.view.Window win = dlg.getWindow();
        if (win == null) return;
        View decor = win.getDecorView();
        if (decor == null || !isUserUnlocked(decor.getContext())) return;
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        decor.post(() -> {
            if (closed || !dlg.isShowing()) return;
            View content = decor.findViewById(android.R.id.content);
            if (!(content instanceof ViewGroup cg)) return;
            clearDialogOuterWrappers(cg, 0);
            if (containsClassNameEndsWith(cg, "OplusQSDetail", 0)) {
                return;
            }
            View card = findDialogCardContainer(cg, 0);
            if (card instanceof ViewGroup cardVg) {
                applyDetailCardGlassToTarget(cardVg, 26f);
            }
        });
    }

    private static boolean containsClassNameEndsWith(ViewGroup root, String suffix, int depth) {
        if (root == null || depth > 6) return false;
        for (int i = 0; i < root.getChildCount(); i++) {
            View ch = root.getChildAt(i);
            if (ch == null) continue;
            if (ch.getClass().getName().endsWith(suffix)) return true;
            if (ch instanceof ViewGroup vg && containsClassNameEndsWith(vg, suffix, depth + 1)) return true;
        }
        return false;
    }

    private static void clearDialogOuterWrappers(ViewGroup root, int depth) {
        if (root == null || depth > 3) return;
        if (root.getClass().getName().endsWith("OplusQSDetail")) return;
        stripDetailViewOwnBackground(root);
        for (int i = 0; i < root.getChildCount(); i++) {
            View ch = root.getChildAt(i);
            if (ch instanceof ViewGroup vg && !vg.getClass().getName().endsWith("OplusQSDetail")) {
                if (vg.getWidth() >= root.getResources().getDisplayMetrics().widthPixels - 8) {
                    clearDialogOuterWrappers(vg, depth + 1);
                }
            }
        }
    }

    private static View findDialogCardContainer(ViewGroup root, int depth) {
        if (root == null || depth > 5) return null;
        float d = root.getResources().getDisplayMetrics().density;
        int screenW = root.getResources().getDisplayMetrics().widthPixels;
        for (int i = 0; i < root.getChildCount(); i++) {
            View ch = root.getChildAt(i);
            if (ch == null || !ch.isShown()) continue;
            if (ch.getBackground() != null
                    && ch.getWidth() >= Math.round(220f * d) && ch.getWidth() < screenW - Math.round(16f * d)
                    && ch.getHeight() >= Math.round(140f * d)) {
                return ch;
            }
            if (ch instanceof ViewGroup vg) {
                View found = findDialogCardContainer(vg, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void disableOplusDetailBlurProxy(Field fBlurProxy, Object owner) {
        if (fBlurProxy == null || owner == null) return;
        try {
            Object proxy = fBlurProxy.get(owner);
            if (proxy != null) {
                // CRITICAL: Must clear BOTH blurColor AND placeHolderColor (#34393C), otherwise
                // calling setBlurEnabled(false) alone makes OOS 15 paint opaque dark grey over our glass!
                disableOplusNotifStockBlur(proxy);
            }
        } catch (Throwable ignored) {}
    }

    private static void stripDetailViewOwnBackground(View v) {
        if (v == null) return;
        Object ourBg = v.getTag(DETAIL_BG_TAG);
        Drawable bg = v.getBackground();
        if (bg == null || bg == ourBg || bg instanceof LiquidGlassEngine.LiquidGlassDrawable) return;
        // Strip EVERYTHING stock on detail containers — INCLUDING stock opaque dark-grey BackgroundBlurDrawable!
        try {
            v.setBackground(null);
        } catch (Throwable ignored) {
            try { bg.mutate().setAlpha(0); } catch (Throwable ignored2) {}
        }
    }

    private void stripStockDetailBackgroundsRecursive(ViewGroup root, View skipTarget, int depth) {
        if (root == null || depth > 4) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View ch = root.getChildAt(i);
            if (ch == null || ch == skipTarget) continue;
            // Never strip leaf interactive controls (Switch, Toggle, RadioButton, CheckBox, Button, ImageView, Divider!)
            if (ch instanceof android.widget.CompoundButton
                    || ch instanceof android.widget.Button
                    || ch instanceof android.widget.ImageView
                    || ch instanceof android.widget.ProgressBar
                    || ch instanceof android.widget.TextView) {
                continue;
            }
            if (ch.getHeight() <= 6) continue; // Keep thin horizontal separator lines!
            // Disable any ViewBlurProxy field on this inner container too
            for (String fName : new String[]{"mBlurProxy", "mViewBlurProxy", "blurProxy"}) {
                Field fb = findField(ch.getClass(), fName);
                if (fb != null) disableOplusDetailBlurProxy(fb, ch);
            }
            if (ch instanceof ViewGroup vg) {
                stripDetailViewOwnBackground(vg);
                stripStockDetailBackgroundsRecursive(vg, skipTarget, depth + 1);
            }
        }
    }

    /**
     * Finds the deepest narrower inner card container inside `OplusQSDetail` (if one exists, e.g.
     * `width = 330dp` inside a `390dp` padded `OplusQSDetail`!). Returns null if `detailView` itself
     * directly holds the card children.
     */
    private static ViewGroup findNarrowerInnerCard(ViewGroup detailView, int depth) {
        if (detailView == null || depth > 2) return null;
        int dw = detailView.getWidth();
        int dh = detailView.getHeight();
        if (dw <= 100 || dh <= 80) return null;
        float d = detailView.getResources().getDisplayMetrics().density;
        for (int i = 0; i < detailView.getChildCount(); i++) {
            View ch = detailView.getChildAt(i);
            if (!(ch instanceof ViewGroup vg) || !vg.isShown()) continue;
            int cw = vg.getWidth();
            int chh = vg.getHeight();
            if (cw >= Math.round(dw * 0.62f) && cw <= dw - Math.round(14f * d)
                    && chh >= Math.round(dh * 0.72f)) {
                ViewGroup deeper = findNarrowerInnerCard(vg, depth + 1);
                return deeper != null ? deeper : vg;
            }
            if (cw >= dw - 8 && chh >= Math.round(dh * 0.80f)) {
                ViewGroup deeper = findNarrowerInnerCard(vg, depth + 1);
                if (deeper != null) return deeper;
            }
        }
        return null;
    }

    private void applyQsDetailCardGlass(ViewGroup detailView, Field fDetailFrame, Field fHeader,
                                        Field fBottom, Field fBlurProxy) {
        if (closed || detailView == null) return;
        disableOplusDetailBlurProxy(fBlurProxy, detailView);

        // 1. Clear ALL parent wrappers above detailView so ZERO outer wings can ever appear!
        ViewParent p = detailView.getParent();
        int hops = 0;
        while (p instanceof ViewGroup pg && hops < 3) {
            Object prevFg = pg.getTag(DETAIL_GLASS_TAG);
            if (prevFg instanceof Drawable od) detachForeground(pg, od);
            pg.setTag(DETAIL_GLASS_TAG, null);
            stripDetailViewOwnBackground(pg);
            p = pg.getParent();
            hops++;
        }

        // 2. Check if there is a narrower inner card ViewGroup inside OplusQSDetail (e.g. [58..388] inside [28..418])!
        ViewGroup innerCard = findNarrowerInnerCard(detailView, 0);
        if (innerCard != null && innerCard != detailView) {
            // Completely clear the wider outer `detailView` so ONLY the exact inner card gets glass!
            Object outerFg = detailView.getTag(DETAIL_GLASS_TAG);
            if (outerFg instanceof Drawable od) detachForeground(detailView, od);
            detailView.setTag(DETAIL_GLASS_TAG, null);
            detailView.setTag(DETAIL_BG_TAG, null);
            detailView.setBackground(null);
            detailView.setClipToOutline(false);
            stripStockDetailBackgroundsRecursive(innerCard, null, 0);
            applyDetailCardGlassWithInsets(innerCard, 28f, 0, 0, 0, 0);
            return;
        }

        // 3. Otherwise `detailView` itself owns the card: measure the EXACT inset of its real card sections
        //    (`mQsDetailHeader`, `mDetailFrame`, `mQsDetailBottom`) BEFORE stripping stock backgrounds!
        int dw = detailView.getWidth();
        int dh = detailView.getHeight();
        int insetL = detailView.getPaddingLeft();
        int insetT = detailView.getPaddingTop();
        int insetR = detailView.getPaddingRight();
        int insetB = detailView.getPaddingBottom();

        // Check if stock background drawable itself had horizontal inset padding (e.g. 24dp InsetDrawable!)
        Drawable origBg = detailView.getBackground();
        if (origBg != null && origBg != detailView.getTag(DETAIL_BG_TAG)) {
            Rect bgPad = new Rect();
            if (origBg.getPadding(bgPad)) {
                insetL = Math.max(insetL, bgPad.left);
                insetR = Math.max(insetR, bgPad.right);
                insetT = Math.max(insetT, bgPad.top);
                insetB = Math.max(insetB, bgPad.bottom);
            }
        }

        // Measure actual horizontal span of mQsDetailHeader / mDetailFrame / mQsDetailBottom!
        if (dw > 100) {
            int secMinL = Integer.MAX_VALUE;
            int secMaxR = 0;
            for (View sec : new View[]{
                    readViewField(fHeader, detailView),
                    readViewField(fDetailFrame, detailView),
                    readViewField(fBottom, detailView)}) {
                if (sec != null && sec.isShown() && sec.getWidth() > 40) {
                    int[] sLoc = new int[2];
                    int[] dLoc = new int[2];
                    try {
                        sec.getLocationOnScreen(sLoc);
                        detailView.getLocationOnScreen(dLoc);
                        int relL = sLoc[0] - dLoc[0];
                        int relR = relL + sec.getWidth();
                        secMinL = Math.min(secMinL, relL);
                        secMaxR = Math.max(secMaxR, relR);
                    } catch (Throwable ignored) {}
                }
            }
            if (secMinL < secMaxR) {
                int cL = Math.max(0, secMinL);
                int cR = Math.max(0, dw - secMaxR);
                if (cL >= 10 && cR >= 10 && Math.abs(cL - cR) <= 16) {
                    insetL = Math.max(insetL, cL);
                    insetR = Math.max(insetR, cR);
                }
            }
        }

        // Strip EVERY opaque dark-grey stock background inside detailView (recursively!) so ONLY our glass shows!
        stripStockDetailBackgroundsRecursive(detailView, null, 0);
        applyDetailCardGlassWithInsets(detailView, 28f, insetL, insetT, insetR, insetB);
    }

    private void applyDetailCardGlassToTarget(ViewGroup target, float radiusDp) {
        if (target == null) return;
        stripStockDetailBackgroundsRecursive(target, null, 0);
        applyDetailCardGlassWithInsets(target, radiusDp,
                target.getPaddingLeft(), target.getPaddingTop(),
                target.getPaddingRight(), target.getPaddingBottom());
    }

    private void applyDetailCardGlassWithInsets(ViewGroup target, float radiusDp,
                                                int insetL, int insetT, int insetR, int insetB) {
        if (closed || target == null) return;
        PanelSettings.LiquidGlass cfg = glassConfig;
        boolean enabled = cfg != null && cfg.enabled() && cfg.secondaryPanels()
                && isUserUnlocked(target.getContext());

        if (!enabled) {
            Object prevObj = target.getTag(DETAIL_GLASS_TAG);
            if (prevObj instanceof Drawable prevFg) detachForeground(target, prevFg);
            target.setTag(DETAIL_GLASS_TAG, null);
            target.setTag(DETAIL_BG_TAG, null);
            return;
        }

        float d = target.getResources().getDisplayMetrics().density;
        float rad = radiusDp * d;
        boolean dark = LiquidGlassEngine.isDarkMode(target.getContext());
        final int iL = Math.max(0, insetL);
        final int iT = Math.max(0, insetT);
        final int iR = Math.max(0, insetR);
        final int iB = Math.max(0, insetB);
        boolean hasInsets = (iL > 0 || iT > 0 || iR > 0 || iB > 0);

        Drawable blurDr = target.getTag(DETAIL_BLUR_TAG) instanceof Drawable bd ? bd : null;
        if (target.isAttachedToWindow()) {
            if (blurDr == null) {
                blurDr = LiquidGlassEngine.createHardwareBlurDrawable(target);
                if (blurDr != null) target.setTag(DETAIL_BLUR_TAG, blurDr);
            }
            if (blurDr != null) {
                blurDr.setVisible(true, false);
                LiquidGlassEngine.updateHardwareBlurDrawable(blurDr, Math.round(48f * d), rad, Color.TRANSPARENT);
                blurDr.setAlpha(255);
            }
        }

        PanelSettings.LiquidGlass panelCfg = cfg
                .withStyle(PanelSettings.LiquidGlass.STYLE_COUI_GLASS)
                .withEdgeLighting(true);
        LiquidGlassEngine.LiquidGlassDrawable bodyDr = new LiquidGlassEngine.LiquidGlassDrawable();
        bodyDr.configure(panelCfg, rad, dark, false, 0, false, false, 0.92f);

        Drawable bgComposed = (blurDr != null)
                ? new LayerDrawable(new Drawable[]{blurDr, bodyDr})
                : bodyDr;
        if (hasInsets) {
            bgComposed = new android.graphics.drawable.InsetDrawable(bgComposed, iL, iT, iR, iB);
        }
        target.setTag(DETAIL_BG_TAG, bgComposed);
        target.setBackground(bgComposed);

        LiquidGlassEngine.LiquidGlassDrawable rimCore = new LiquidGlassEngine.LiquidGlassDrawable();
        rimCore.configureRimOnly(panelCfg, rad, dark, 0.92f);
        Drawable rimFg = hasInsets
                ? new android.graphics.drawable.InsetDrawable(rimCore, iL, iT, iR, iB)
                : rimCore;
        target.setTag(DETAIL_GLASS_TAG, rimFg);
        target.setForeground(rimFg);

        target.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w > iL + iR + 4 && h > iT + iB + 4) {
                    outline.setRoundRect(iL, iT, w - iR, h - iB, rad);
                }
            }
        });
        target.setClipToOutline(true);
        target.invalidateOutline();
        target.invalidate();
    }

    // 4. COLOROS 17 LIVE ALERT CARD MATERIAL BLUR & CONTOUR GLOW
    //    - Strictly targets ONLY `NotificationSeedingContainer` (declared methods ONLY — NEVER hooks
    //      ViewGroup.dispatchDraw or FrameLayout.onLayout!).
    //    - Applies real ColorOS 17 frosted Material Blur (`BackgroundBlurDrawable`) + luminous outer
    //      contour glow ONLY to expanded Live Alert cards (Timer, Music, Hotspot, Recording).
    // -------------------------------------------------------------------------
    private static final int LIVE_ALERT_BLUR_TAG = 0x5A7B6201;

    private boolean hookFluidCloud(ClassLoader loader) {
        boolean any = false;

        Class<?> seedingCls = findClass(loader, "com.oplus.systemui.statusbar.notification.stack.NotificationSeedingContainer");
        if (seedingCls != null) {
            // ONLY hook methods DECLARED directly on NotificationSeedingContainer (NEVER walk to View/ViewGroup!)
            for (Method m : seedingCls.getDeclaredMethods()) {
                String mn = m.getName();
                if (!"onVisibilityChanged".equals(mn) && !"setTranslationY".equals(mn)) continue;
                m.setAccessible(true);
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        Object self = chain.getThisObject();
                        if (!closed && seedingCls.isInstance(self)
                                && self instanceof ViewGroup container
                                && isUserUnlocked(container.getContext())) {
                            applyLiveAlertCardStyle(container);
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                any = true;
            }
        }
        return any;
    }

    private void applyLiveAlertCardStyle(ViewGroup container) {
        if (closed || container == null) return;
        PanelSettings.LiquidGlass cfg = glassConfig;
        boolean enabled = cfg != null && cfg.enabled() && cfg.fluidCloudGlass() && isUserUnlocked(container.getContext());

        // Style the concrete card child inside NotificationSeedingContainer (or the container itself if sized as card)
        float d = container.getResources().getDisplayMetrics().density;
        View target = container;
        if (container.getChildCount() == 1) {
            View ch = container.getChildAt(0);
            if (ch != null && ch.isShown() && ch.getWidth() >= Math.round(180f * d) && ch.getHeight() >= Math.round(48f * d)) {
                target = ch;
            }
        }
        int w = target.getWidth();
        int h = target.getHeight();
        boolean validCard = enabled && target.isShown()
                && w >= Math.round(180f * d) && w <= Math.round(container.getResources().getDisplayMetrics().widthPixels * 0.98f)
                && h >= Math.round(48f * d) && h <= Math.round(240f * d);

        if (!validCard) {
            LiquidGlassEngine.LiquidGlassDrawable prev = capsuleDrawables.remove(target);
            detachForeground(target, prev);
            Object blurObj = target.getTag(LIVE_ALERT_BLUR_TAG);
            if (blurObj instanceof Drawable bdr) {
                LiquidGlassEngine.updateHardwareBlurDrawable(bdr, 0, 0f, Color.TRANSPARENT);
                bdr.setAlpha(0);
                bdr.setVisible(false, false);
            }
            return;
        }

        float rad = Math.min(26f * d, h * 0.44f);
        // 1. Real ColorOS 17 frosted Material Blur behind the Live Alert card
        if (target.isAttachedToWindow()) {
            Object blurObj = target.getTag(LIVE_ALERT_BLUR_TAG);
            Drawable blurDr = blurObj instanceof Drawable bdr ? bdr : null;
            if (blurDr == null) {
                blurDr = LiquidGlassEngine.createHardwareBlurDrawable(target);
                if (blurDr != null) target.setTag(LIVE_ALERT_BLUR_TAG, blurDr);
            }
            if (blurDr != null) {
                int blurPx = Math.round(36f * d);
                blurDr.setVisible(true, false);
                LiquidGlassEngine.updateHardwareBlurDrawable(blurDr, blurPx, rad, Color.TRANSPARENT);
                blurDr.setAlpha(255);
                if (target.getBackground() == null) {
                    target.setBackground(blurDr);
                }
            }
        }

        // 2. Crisp ColorOS 17 luminous background-reactive contour glow rim on the outer card edge
        LiquidGlassEngine.LiquidGlassDrawable fg = capsuleDrawables.get(target);
        if (fg == null) {
            fg = new LiquidGlassEngine.LiquidGlassDrawable();
            capsuleDrawables.put(target, fg);
            target.setForeground(fg);
        } else if (target.getForeground() != fg) {
            target.setForeground(fg);
        }
        PanelSettings.LiquidGlass rimCfg = cfg
                .withStyle(PanelSettings.LiquidGlass.STYLE_COUI_GLASS)
                .withEdgeLighting(true);
        fg.configureRimOnly(rimCfg, rad, true, 0.90f);
        target.invalidate();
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

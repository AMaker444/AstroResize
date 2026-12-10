package immo.controlcentre;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * V11 SystemUI Liquid Glass & Synced Background Blur Hooker (exact OOS15 15.00.13 signatures).
 * Covers:
 *  - Notification Cards & Heads-Up Banners (NotificationBackgroundView + ExpandableNotificationRow)
 *  - Synced Control Centre + Notification Panel Background Blur & Scrim Opacity
 *    (OplusSeparateNotificationAndQSExImpl + ScrimControllerExImp)
 *  - Side Volume Panel Liquid Glass (VolumeBlurManager)
 *  - Fluid Cloud / Live Alert Pill Liquid Glass (CapsulePluginContainer)
 */
final class SystemUiGlassHooker {
    private static final String TAG = ControlCentreModule.TAG;
    private static volatile float sNotifExpandFraction = 0f;
    private static volatile float sQsExpandFraction = 0f;

    private final XposedModule module;
    private final SharedPreferences prefs;
    private final List<HookHandle> hooks = new ArrayList<>();
    private final WeakHashMap<View, NotifGlassState> notifStates = new WeakHashMap<>();
    private final WeakHashMap<View, LiquidGlassEngine.LiquidGlassDrawable> volumeDrawables = new WeakHashMap<>();
    private final WeakHashMap<View, LiquidGlassEngine.LiquidGlassDrawable> capsuleDrawables = new WeakHashMap<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener;

    private volatile PanelSettings.LiquidGlass glassConfig = PanelSettings.DEFAULT_LIQUID_GLASS;
    private volatile PanelSettings.BackgroundBlur bgBlurConfig = PanelSettings.DEFAULT_BG_BLUR;
    private volatile boolean closed;

    private static final class NotifGlassState {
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

    private SystemUiGlassHooker(XposedModule module, SharedPreferences prefs) {
        this.module = module;
        this.prefs = prefs;
        reloadPrefs();
        prefsListener = (p, key) -> {
            if (closed) return;
            reloadPrefs();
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
            if (hooker.hookSeparatePanelSync(loader)) groups++;
            if (hooker.hookNotificationCards(loader)) groups++;
            if (hooker.hookVolumePanel(loader)) groups++;
            if (hooker.hookFluidCloud(loader)) groups++;
            module.log(Log.INFO, TAG, "AstroResize V11 SystemUiGlassHooker active (" + groups + " groups)");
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
        notifStates.clear();
        volumeDrawables.clear();
        capsuleDrawables.clear();
    }

    // -------------------------------------------------------------------------
    // 1. SYNCED CONTROL CENTRE + NOTIFICATION PANEL BACKGROUND BLUR & OPACITY
    // -------------------------------------------------------------------------
    private boolean hookSeparatePanelSync(ClassLoader loader) {
        boolean any = false;
        try {
            Class<?> sepCls = loader.loadClass("com.oplus.systemui.separate.OplusSeparateNotificationAndQSExImpl");
            Method updateNotify = findMethod(sepCls, "updateNotifyExpandFraction", boolean.class, float.class);
            if (updateNotify != null) {
                hooks.add(module.hook(updateNotify).intercept(chain -> {
                    try {
                        sNotifExpandFraction = Math.max(0f, Math.min(1f, (float) chain.getArg(1)));
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
            Method updateQs = findMethod(sepCls, "updateQSExpandFraction", boolean.class, float.class, float.class, float.class);
            if (updateQs != null) {
                hooks.add(module.hook(updateQs).intercept(chain -> {
                    try {
                        sQsExpandFraction = Math.max(0f, Math.min(1f, (float) chain.getArg(1)));
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
        } catch (ClassNotFoundException ignored) {}

        // Hook ScrimControllerExImp so BOTH Control Centre and Notification Panel use identical scrim opacity!
        try {
            Class<?> scrimEx = loader.loadClass("com.oplus.systemui.statusbar.phone.ScrimControllerExImp");
            for (String mName : new String[]{"getBehindAlpha", "getNotificationsAlpha"}) {
                Method m = findMethod(scrimEx, mName, float.class, float.class);
                if (m != null) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        PanelSettings.BackgroundBlur cfg = bgBlurConfig;
                        if (cfg != null && cfg.enabled() && cfg.scrimOpacityPercent() != 100
                                && isNotificationOrQsOpen() && res instanceof Float f) {
                            return Math.max(0f, Math.min(1f, f * (cfg.scrimOpacityPercent() / 100f)));
                        }
                        return res;
                    }));
                    any = true;
                }
            }
            Method setNotifAlpha = findMethod(scrimEx, "setNotificationsAlpha", float.class);
            if (setNotifAlpha != null) {
                hooks.add(module.hook(setNotifAlpha).intercept(chain -> {
                    PanelSettings.BackgroundBlur cfg = bgBlurConfig;
                    if (cfg != null && cfg.enabled() && cfg.scrimOpacityPercent() != 100
                            && isNotificationOrQsOpen()) {
                        float orig = (float) chain.getArg(0);
                        float scaled = Math.max(0f, Math.min(1f, orig * (cfg.scrimOpacityPercent() / 100f)));
                        return chain.proceed(new Object[]{scaled});
                    }
                    return chain.proceed();
                }));
                any = true;
            }
        } catch (ClassNotFoundException ignored) {}

        return any;
    }

    // -------------------------------------------------------------------------
    // 2. NOTIFICATION CARDS & HEADS-UP BANNERS LIQUID GLASS
    // -------------------------------------------------------------------------
    private boolean hookNotificationCards(ClassLoader loader) {
        Class<?> bgViewCls = findClass(loader, "com.android.systemui.statusbar.notification.row.NotificationBackgroundView");
        if (bgViewCls == null) return false;

        Field fActualW = findField(bgViewCls, "mActualWidth");
        Field fActualH = findField(bgViewCls, "mActualHeight");
        Field fClipTop = findField(bgViewCls, "mClipTopAmount");
        Field fClipBot = findField(bgViewCls, "mClipBottomAmount");
        Field fRadii = findField(bgViewCls, "mCornerRadii");
        Field fDrawableAlpha = findField(bgViewCls, "mDrawableAlpha");

        Class<?> rowCls = findClass(loader, "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow");
        Method mIsHeadsUp = findMethod(rowCls, "isHeadsUpState");
        Method mIsPinned = findMethod(rowCls, "isPinned");

        Method drawMethod = findMethod(bgViewCls, "draw", Canvas.class, Drawable.class);
        if (drawMethod == null) return false;

        hooks.add(module.hook(drawMethod).intercept(chain -> {
            PanelSettings.LiquidGlass cfg = glassConfig;
            View bgView = (View) chain.getThisObject();
            Canvas canvas = (Canvas) chain.getArg(0);
            Drawable stockDrawable = (Drawable) chain.getArg(1);

            if (cfg == null || !cfg.enabled() || bgView == null || canvas == null) {
                return chain.proceed();
            }

            boolean isHeadsUp = isRowHeadsUp(bgView, rowCls, mIsHeadsUp, mIsPinned);
            boolean applyCardGlass = isHeadsUp ? cfg.headsUpGlass() : cfg.notifCardsGlass();
            if (!applyCardGlass) {
                return chain.proceed();
            }

            int w = readIntField(fActualW, bgView, bgView.getWidth());
            int h = readIntField(fActualH, bgView, bgView.getHeight());
            if (w <= 2 || h <= 2) return chain.proceed();

            int clipTop = readIntField(fClipTop, bgView, 0);
            int clipBot = readIntField(fClipBot, bgView, 0);
            int top = clipTop;
            int bottom = Math.max(top, h - clipBot);
            if (bottom - top <= 2) return chain.proceed();

            float density = bgView.getResources().getDisplayMetrics().density;
            float radius = cfg.iosNotifStyle() ? 24f * density : 20f * density;
            if (!cfg.iosNotifStyle() && fRadii != null) {
                try {
                    float[] radii = (float[]) fRadii.get(bgView);
                    if (radii != null && radii.length > 0 && radii[0] > 1f) {
                        radius = radii[0];
                    }
                } catch (Throwable ignored) {}
            }

            int alphaInt = readIntField(fDrawableAlpha, bgView, 255);
            float viewAlpha = (alphaInt / 255f) * bgView.getAlpha();

            // Respect OShin "Notification Grey Mask Removal" (0% = full stock mask, 100% = completely removed)
            float maskRem = cfg.notifGreyMaskRemovalPercent() / 100f;
            float keepStockRatio = Math.max(0f, 1f - maskRem);
            if (stockDrawable != null && keepStockRatio > 0.02f) {
                int savedA = stockDrawable.getAlpha();
                stockDrawable.setAlpha(Math.round(savedA * keepStockRatio * 0.45f));
                chain.proceed();
                stockDrawable.setAlpha(savedA);
            }

            NotifGlassState st = notifStates.get(bgView);
            if (st == null) {
                st = new NotifGlassState();
                notifStates.put(bgView, st);
            }
            if (cfg.tiltReactive() && cfg.notifHighlight()) {
                LiquidGlassEngine.setSensorEnabled(bgView.getContext(), true);
                LiquidGlassEngine.registerLiveView(bgView);
            }

            // Attach persistent lightweight hardware blur on the NotificationBackgroundView
            int blurPx = LiquidGlassEngine.computeBlurRadiusPx(cfg, density);
            if (blurPx > 0 && bgView.isAttachedToWindow()) {
                if (st.hwBlur == null) {
                    st.hwBlur = LiquidGlassEngine.createHardwareBlurDrawable(bgView);
                }
                if (st.hwBlur != null) {
                    st.hwBlur.setBounds(0, top, w, bottom);
                    if (st.lastBlurPx != blurPx || Math.abs(st.lastRadius - radius) > 0.5f) {
                        st.lastBlurPx = blurPx;
                        st.lastRadius = radius;
                        LiquidGlassEngine.updateHardwareBlurDrawable(st.hwBlur, blurPx, radius, Color.TRANSPARENT);
                    }
                    st.hwBlur.setAlpha(Math.round(255f * viewAlpha));
                    st.hwBlur.draw(canvas);
                }
            }

            st.rect.set(0f, top, w, bottom);
            boolean dark = LiquidGlassEngine.isDarkMode(bgView.getContext());
            st.painter.draw(
                    canvas, st.rect, radius, cfg, dark, false, 0,
                    viewAlpha, cfg.notifHighlight(), true);
            return null;
        }));

        return true;
    }

    private static boolean isRowHeadsUp(View bgView, Class<?> rowCls, Method isHeadsUp, Method isPinned) {
        if (rowCls == null || (isHeadsUp == null && isPinned == null)) return false;
        ViewParent p = bgView.getParent();
        for (int depth = 0; depth < 5 && p != null; depth++, p = p.getParent()) {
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
    // 3. SIDE VOLUME PANEL LIQUID GLASS (VolumeBlurManager)
    // -------------------------------------------------------------------------
    private boolean hookVolumePanel(ClassLoader loader) {
        Class<?> volBlur = findClass(loader, "com.oplus.systemui.volume.utils.VolumeBlurManager");
        if (volBlur == null) return false;
        boolean any = false;

        for (String mName : new String[]{"getVolumePanelBackground", "getVolumeBarBackground"}) {
            Method m = findMethod(volBlur, mName, View.class, int.class, float.class);
            if (m != null) {
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    PanelSettings.LiquidGlass cfg = glassConfig;
                    if (cfg == null || !cfg.enabled() || !cfg.volumePanelGlass()) return res;
                    View target = (View) chain.getArg(0);
                    float corner = (float) chain.getArg(2);
                    if (target != null) {
                        applyVolumeGlassForeground(target, cfg, corner);
                    }
                    return res;
                }));
                any = true;
            }
        }
        return any;
    }

    private void applyVolumeGlassForeground(View target, PanelSettings.LiquidGlass cfg, float cornerRadiusPx) {
        LiquidGlassEngine.LiquidGlassDrawable d = volumeDrawables.get(target);
        if (d == null) {
            d = new LiquidGlassEngine.LiquidGlassDrawable();
            volumeDrawables.put(target, d);
            target.setForeground(d);
            target.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    if (view.getWidth() <= 0 || view.getHeight() <= 0) return;
                    float r = cornerRadiusPx > 0 ? cornerRadiusPx : Math.min(view.getWidth(), view.getHeight()) * 0.5f;
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                }
            });
            target.setClipToOutline(true);
        }
        boolean dark = LiquidGlassEngine.isDarkMode(target.getContext());
        d.configure(cfg, cornerRadiusPx, dark, false, 0, cfg.volumePanelHighlight(), false, 0.90f);
        target.invalidate();
    }

    // -------------------------------------------------------------------------
    // 4. FLUID CLOUD / LIVE ALERT LIQUID GLASS (CapsulePluginContainer)
    // -------------------------------------------------------------------------
    private boolean hookFluidCloud(ClassLoader loader) {
        Class<?> capsule = findClass(loader, "com.oplus.systemui.statusbar.seeding.CapsulePluginContainer");
        if (capsule == null) return false;
        Method onAttach = findMethod(capsule, "onAttachedToWindow");
        if (onAttach == null) return false;

        hooks.add(module.hook(onAttach).intercept(chain -> {
            Object res = chain.proceed();
            PanelSettings.LiquidGlass cfg = glassConfig;
            if (cfg == null || !cfg.enabled() || !cfg.fluidCloudGlass()) return res;
            View v = (View) chain.getThisObject();
            if (v != null) {
                LiquidGlassEngine.LiquidGlassDrawable d = capsuleDrawables.get(v);
                if (d == null) {
                    d = new LiquidGlassEngine.LiquidGlassDrawable();
                    capsuleDrawables.put(v, d);
                    v.setForeground(d);
                }
                boolean dark = LiquidGlassEngine.isDarkMode(v.getContext());
                float r = v.getHeight() > 0 ? v.getHeight() * 0.5f : 22f * v.getResources().getDisplayMetrics().density;
                d.configure(cfg, r, dark, false, 0, true, false, 0.72f);
            }
            return res;
        }));
        return true;
    }

    // -------------------------------------------------------------------------
    // Reflection Helpers
    // -------------------------------------------------------------------------
    private static int readIntField(Field f, Object obj, int fallback) {
        if (f == null || obj == null) return fallback;
        try {
            return f.getInt(obj);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static Class<?> findClass(ClassLoader loader, String name) {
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

package immo.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.UserManager;
import android.os.Looper;
import android.text.InputFilter;
import android.util.Log;
import android.util.Pair;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import immo.controlcentre.LiquidGlassEngine;
import immo.controlcentre.PanelSettings;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * AstroResize V11 OOS15 System Launcher Module (com.android.launcher / OplusLauncher 15.4.24).
 *
 * V11 Fixes & Upgrades:
 *  - FIXED App Opening Disappear Bug:
 *      * Never invokes setDockerBackground() or mutates outline/background inside onDraw()/dispatchDraw().
 *      * Never overrides OplusBlurProperties.isSupportNewBlur() unless forceDockBlur is explicitly toggled on.
 *  - FIXED Folder Liquid Glass (1x1, 2x1, 2x2, FlexibleFolderIcon & Open OplusFolder):
 *      * Hooks OplusPreviewBackground.mBgView (FolderRoundImageView) + drawBackground(Canvas, ...)
 *        and OplusFolder.mContentBackground directly using exact OOS15 15.4.24 signatures!
 *  - ADDED OShin Launcher Features:
 *      * AGSL SDF Liquid Glass 2.0 on Dock, Folders, Popups, Icons & Desktop Cards (LauncherCardView / TitleCardView)
 *      * iOS vs Custom Dock Shape + Dock Width Margin + Corner Radius
 */
public final class LauncherModule {
    private static final String TAG = "AstroResize-Launcher";
    private final List<HookHandle> hooks = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<View> trackedGlassViews = Collections.newSetFromMap(new WeakHashMap<>());
    private final Set<View> trackedIconViews = Collections.newSetFromMap(new WeakHashMap<>());
    private final WeakHashMap<View, LauncherGlassOverlay> glassOverlays = new WeakHashMap<>();
    private final WeakHashMap<Object, LiquidGlassEngine.GlassShaderPainter> canvasFolderPainters = new WeakHashMap<>();
    private final WeakHashMap<Object, WeakReference<View>> pendingFolderClose = new WeakHashMap<>();

    private SharedPreferences remotePrefs;
    private SharedPreferences.OnSharedPreferenceChangeListener prefsListener;
    private volatile LauncherSettings.Config config = LauncherSettings.DEFAULT;
    private LiquidGlassEngine.TiltTracker tiltTracker;
    private List<Pair<Integer, Pair<Integer, Integer>>> cachedDesktopLayouts;
    private volatile boolean closed;
    private static volatile boolean sLauncherStopped = false;
    private static volatile boolean sRecentsActive = false;
    private static volatile WeakReference<View> sRecentsViewRef;
    private static volatile int sSurfaceEpoch = 1;
    private static volatile WeakReference<Object> sStateManagerRef;
    private volatile Context appContext;
    private BroadcastReceiver screenWakeReceiver;
    private static volatile Method sGetStateMethod;
    private static volatile Object sOverviewState;
    private static volatile Object sAllAppsState;
    private WeakReference<View> trackedHotseat;
    private Field cachedDockerBgField;
    private final Set<Object> trackedPreviewBgs = Collections.newSetFromMap(new WeakHashMap<>());
    private Field cachedFolderBgViewField;
    private Field cachedFolderBgDrawableField;
    private Field cachedFolderRadiusField;
    private Method cachedFolderGetBgRadiusMethod;
    private final Set<View> loggedFolderViews = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean syncingFolderPreview;

    public void install(XposedModule module, ClassLoader loader) {
        try {
            remotePrefs = module.getRemotePreferences(LauncherSettings.PREFERENCES);
            config = LauncherSettings.read(remotePrefs);
            prefsListener = (p, key) -> {
                if (closed) return;
                config = LauncherSettings.read(p);
                main.post(this::refreshTrackedGlassViews);
            };
            remotePrefs.registerOnSharedPreferenceChangeListener(prefsListener);
        } catch (RuntimeException error) {
            Log.w(TAG, "Unable to read remote launcher preferences", error);
        }

        int installedGroups = 0;
        if (hookDockAndGlass(module, loader)) installedGroups++;
        if (hookBlurProperties(module, loader)) installedGroups++;
        if (hookDesktopLayouts(module, loader)) installedGroups++;
        if (hookAnimationTier(module, loader)) installedGroups++;
        if (hookIconsAndBadges(module, loader)) installedGroups++;
        if (hookWidgetsAndDesktopCards(module, loader)) installedGroups++;
        if (hookFolders(module, loader)) installedGroups++;
        if (hookPopups(module, loader)) installedGroups++;
        if (hookRecents(module, loader)) installedGroups++;
        hookLauncherLifecycle(module, loader);
        hookCouiTouchSpotlight(module, loader);

        CherryPickWallpaperEngine.setOnReadyCallback(() -> {
            if (!closed) {
                for (View v : new ArrayList<>(trackedGlassViews)) {
                    if (v != null && v.isAttachedToWindow()) v.invalidate();
                }
                for (View v : new ArrayList<>(trackedIconViews)) {
                    if (v != null && v.isAttachedToWindow()) v.invalidate();
                }
            }
        });
        module.log(Log.INFO, TAG, "AstroResize V14.1 OOS15 CherryPick Liquid Glass Launcher hooks active (" + installedGroups + " groups)");
    }

    public void close() {
        closed = true;
        if (screenWakeReceiver != null && appContext != null) {
            try {
                appContext.unregisterReceiver(screenWakeReceiver);
            } catch (Throwable ignored) {}
            screenWakeReceiver = null;
        }
        if (tiltTracker != null) {
            tiltTracker.setActive(false);
            tiltTracker = null;
        }
        if (remotePrefs != null && prefsListener != null) {
            try {
                remotePrefs.unregisterOnSharedPreferenceChangeListener(prefsListener);
            } catch (RuntimeException ignored) {}
        }
        for (int i = hooks.size() - 1; i >= 0; i--) {
            try {
                hooks.get(i).unhook();
            } catch (RuntimeException ignored) {}
        }
        hooks.clear();
        CherryPickWallpaperEngine.setOnReadyCallback(null);
        trackedGlassViews.clear();
        trackedIconViews.clear();
        glassOverlays.clear();
        canvasFolderPainters.clear();
    }

    private void ensureTiltTracker(Context context) {
        if (tiltTracker != null || context == null) return;
        tiltTracker = new LiquidGlassEngine.TiltTracker(context.getApplicationContext(), angle -> {
            if (closed) return;
            if (config.glassEnabled() && config.glassTilt()) {
                refreshTrackedGlassViews();
            }
        });
    }

    private static boolean isLauncherInOverviewOrAllApps() {
        if (sRecentsActive) return true;
        try {
            WeakReference<View> rvRef = sRecentsViewRef;
            View rv = rvRef != null ? rvRef.get() : null;
            if (rv != null && rv.isShown() && rv.getVisibility() == View.VISIBLE && rv.getAlpha() > 0.02f) {
                return true;
            }
        } catch (Throwable ignored) {}
        try {
            WeakReference<Object> ref = sStateManagerRef;
            Object mgr = ref != null ? ref.get() : null;
            Method getSt = sGetStateMethod;
            if (mgr == null || getSt == null) return false;
            Object cur = getSt.invoke(mgr);
            if (cur == null) return false;
            if (sOverviewState != null && cur == sOverviewState) return true;
            if (sAllAppsState != null && cur == sAllAppsState) return true;
            String name = cur.toString().toUpperCase();
            return name.contains("OVERVIEW") || name.contains("ALL_APPS") || name.contains("RECENTS");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void ensureScreenWakeReceiver(Context context) {
        if (closed || screenWakeReceiver != null || context == null) return;
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        appContext = app;
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent intent) {
                if (closed || intent == null) return;
                String action = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    sLauncherStopped = true;
                    setAllTrackedBlurVisible(false);
                } else if (Intent.ACTION_WALLPAPER_CHANGED.equals(action)) {
                    CherryPickWallpaperEngine.invalidateAndReload(ctx);
                } else if (Intent.ACTION_SCREEN_ON.equals(action) || Intent.ACTION_USER_PRESENT.equals(action)) {
                    sLauncherStopped = false;
                    sSurfaceEpoch++;
                    CherryPickWallpaperEngine.checkWallpaperIdChanged(ctx);
                    main.post(() -> recoverAllGlassAfterWake(true));
                    main.postDelayed(() -> recoverAllGlassAfterWake(false), 180L);
                }
            }
        };
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_WALLPAPER_CHANGED);
            app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            screenWakeReceiver = receiver;
        } catch (Throwable t) {
            Log.w(TAG, "Unable to register screen wake receiver: " + t.getMessage());
        }
    }

    private void hookLauncherLifecycle(XposedModule module, ClassLoader loader) {
        // 1. Activity lifecycle: onStop suppresses blur only (NEVER hides AGSL RenderNode);
        //    onStart / onResume / onRestart force full wake recovery + fresh SurfaceEpoch!
        Class<?> launcherCls = findClass(loader, "com.android.launcher.Launcher");
        if (launcherCls != null) {
            Method onStop = findMethod(launcherCls, "onStop");
            if (onStop != null) {
                hooks.add(module.hook(onStop).intercept(chain -> {
                    sLauncherStopped = true;
                    setAllTrackedBlurVisible(false);
                    return chain.proceed();
                }));
            }
            for (String mName : new String[]{"onStart", "onResume", "onRestart"}) {
                Method m = findMethod(launcherCls, mName);
                if (m != null) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        if (chain.getThisObject() instanceof Context ctx) {
                            ensureScreenWakeReceiver(ctx);
                            CherryPickWallpaperEngine.checkWallpaperIdChanged(ctx);
                        }
                        boolean wasStopped = sLauncherStopped;
                        sLauncherStopped = false;
                        if ("onResume".equals(mName) && !isLauncherInOverviewOrAllApps()) {
                            sRecentsActive = false;
                        }
                        if (wasStopped) sSurfaceEpoch++;
                        Object res = chain.proceed();
                        main.post(() -> recoverAllGlassAfterWake(wasStopped));
                        if (wasStopped) {
                            main.postDelayed(() -> recoverAllGlassAfterWake(false), 200L);
                        }
                        return res;
                    }));
                }
            }
        }

        // 2. Capture live StateManager reference & sync hardwareBlur ONLY on OVERVIEW / ALL_APPS
        Class<?> stateMgrCls = findClass(loader, "com.android.launcher3.statemanager.StateManager");
        Class<?> launcherStateCls = findClass(loader, "com.android.launcher3.LauncherState");
        if (stateMgrCls != null && launcherStateCls != null) {
            try {
                sGetStateMethod = findMethod(stateMgrCls, "getState");
                try { sOverviewState = launcherStateCls.getField("OVERVIEW").get(null); } catch (Throwable ignored) {}
                try { sAllAppsState = launcherStateCls.getField("ALL_APPS").get(null); } catch (Throwable ignored) {}
            } catch (Throwable ignored) {}

            Object normalStateObj = null;
            try { normalStateObj = launcherStateCls.getField("NORMAL").get(null); } catch (Throwable ignored) {}
            final Object normalState = normalStateObj;

            for (Method m : stateMgrCls.getDeclaredMethods()) {
                String mn = m.getName();
                if (!("onStateTransitionStart".equals(mn)
                        || "onStateTransitionEnd".equals(mn)
                        || "onStateTransitionCanceled".equals(mn)
                        || "goToState".equals(mn)
                        || "setState".equals(mn)
                        || "setStateWithAnimation".equals(mn)
                        || "moveToRestState".equals(mn))) {
                    continue;
                }
                hooks.add(module.hook(m).intercept(chain -> {
                    Object mgr = chain.getThisObject();
                    if (mgr != null) sStateManagerRef = new WeakReference<>(mgr);
                    if (m.getParameterCount() >= 1) {
                        Object target = chain.getArg(0);
                        if (target != null) {
                            boolean isNormal = (target == normalState) || "NORMAL".equalsIgnoreCase(target.toString());
                            boolean leaving = !isNormal && (target == sOverviewState || target == sAllAppsState
                                    || target.toString().toUpperCase().contains("OVERVIEW")
                                    || target.toString().toUpperCase().contains("ALL_APPS")
                                    || target.toString().toUpperCase().contains("BACKGROUND"));
                            if (leaving) {
                                sRecentsActive = true;
                                setAllTrackedBlurVisible(false);
                            } else if (isNormal && ("onStateTransitionEnd".equals(mn) || "setState".equals(mn) || "moveToRestState".equals(mn))) {
                                sRecentsActive = false;
                            }
                        }
                    }
                    Object res = chain.proceed();
                    syncTrackedBlurForLiveState();
                    return res;
                }));
            }
        }

        // 3. Instant Frame-0 Recents Swipe-Up & RecentsView hooks (ZERO delay!)
        for (String rvName : new String[]{"com.android.quickstep.views.OplusRecentsViewImpl", "com.android.quickstep.views.RecentsView"}) {
            Class<?> rvCls = findClass(loader, rvName);
            if (rvCls == null) continue;
            for (Method m : rvCls.getDeclaredMethods()) {
                String mn = m.getName();
                if ("setContentAlpha".equals(mn) && m.getParameterCount() == 1 && m.getParameterTypes()[0] == float.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        if (chain.getThisObject() instanceof View rv) sRecentsViewRef = new WeakReference<>(rv);
                        float a = (float) chain.getArg(0);
                        boolean activeNow = a > 0.02f;
                        if (activeNow != sRecentsActive) {
                            sRecentsActive = activeNow;
                            setAllTrackedBlurVisible(!activeNow && !sLauncherStopped);
                        }
                        return chain.proceed();
                    }));
                } else if ("onGestureAnimationStart".equals(mn) || "startHome".equals(mn) || "onGestureAnimationEnd".equals(mn)) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        if (chain.getThisObject() instanceof View rv) sRecentsViewRef = new WeakReference<>(rv);
                        if ("onGestureAnimationStart".equals(mn)) {
                            sRecentsActive = true;
                            setAllTrackedBlurVisible(false);
                        } else if ("startHome".equals(mn)) {
                            sRecentsActive = false;
                            main.post(this::syncTrackedBlurForLiveState);
                        }
                        return chain.proceed();
                    }));
                }
            }
        }
        Class<?> swipeCls = findClass(loader, "com.android.quickstep.AbsSwipeUpHandler");
        if (swipeCls != null) {
            for (Method m : swipeCls.getDeclaredMethods()) {
                if ("onGestureStarted".equals(m.getName()) || "initWhenReady".equals(m.getName())) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        sRecentsActive = true;
                        setAllTrackedBlurVisible(false);
                        return chain.proceed();
                    }));
                }
            }
        }
    }

    /**
     * Self-heals Dock & all tracked Folders after Screen OFF -> ON, Unlock, or Wallpaper refresh:
     *  - Re-verifies OOS15 didn't overwrite view.getBackground() with stock drawable
     *  - Rebuilds stale BackgroundBlurDrawable bound to a destroyed SurfaceControl
     *  - Forces a clean redraw so RenderNode is guaranteed up-to-date
     */
    private void recoverAllGlassAfterWake(boolean forceBlurRebuild) {
        if (closed || sLauncherStopped) return;
        View hs = trackedHotseat != null ? trackedHotseat.get() : null;
        if (hs != null && hs.isAttachedToWindow()) {
            syncDockAppearance(hs, config, cachedDockerBgField);
        }
        for (Object pb : new ArrayList<>(trackedPreviewBgs)) {
            if (pb != null) {
                syncFolderPreviewBgView(pb, cachedFolderBgViewField, cachedFolderBgDrawableField,
                        cachedFolderRadiusField, cachedFolderGetBgRadiusMethod);
            }
        }
        boolean allowBlur = !sLauncherStopped && !isLauncherInOverviewOrAllApps();
        for (View v : new ArrayList<>(trackedGlassViews)) {
            if (v == null || !v.isAttachedToWindow()) continue;
            LauncherGlassOverlay ov = glassOverlays.get(v);
            if (ov != null) {
                ov.recoverAfterSurfaceWake(v, config, allowBlur, forceBlurRebuild);
            }
        }
    }

    private void syncTrackedBlurForLiveState() {
        if (closed) return;
        boolean allowBlur = !sLauncherStopped && !isLauncherInOverviewOrAllApps();
        setAllTrackedBlurVisible(allowBlur);
    }

    private void setAllTrackedBlurVisible(boolean visible) {
        if (closed) return;
        for (View v : new ArrayList<>(trackedGlassViews)) {
            if (v == null) continue;
            LauncherGlassOverlay ov = glassOverlays.get(v);
            if (ov != null) {
                ov.setBlurActiveForTransition(v, visible);
            }
        }
    }

    private void refreshTrackedGlassViews() {
        if (closed) return;
        boolean wantTilt = config.glassEnabled() && config.glassTilt() && !trackedGlassViews.isEmpty();
        if (tiltTracker != null) tiltTracker.setActive(wantTilt);
        View hs = trackedHotseat != null ? trackedHotseat.get() : null;
        if (hs != null && hs.isAttachedToWindow()) {
            syncDockAppearance(hs, config, cachedDockerBgField);
        }
        for (Object pb : new ArrayList<>(trackedPreviewBgs)) {
            if (pb != null) {
                syncFolderPreviewBgView(pb, cachedFolderBgViewField, cachedFolderBgDrawableField,
                        cachedFolderRadiusField, cachedFolderGetBgRadiusMethod);
            }
        }
        for (View v : new ArrayList<>(trackedGlassViews)) {
            if (v == null || !v.isAttachedToWindow()) continue;
            LauncherGlassOverlay ov = glassOverlays.get(v);
            if (ov != null) {
                ov.update(v, config);
                if (!config.glassEnabled()) {
                    glassOverlays.remove(v);
                    trackedGlassViews.remove(v);
                }
                v.invalidate();
            }
        }
        for (View v : new ArrayList<>(trackedIconViews)) {
            if (v != null && v.isAttachedToWindow()) {
                v.invalidate();
            }
        }
    }

    // -------------------------------------------------------------------------
    // 0b. COLOROS 17 TOUCH SPOTLIGHT FOR DOCK & FOLDERS (via Launcher DragLayer)
    // -------------------------------------------------------------------------
    private final int[] spotlightHitLoc = new int[2];
    private final Set<View> spotlightPressedViews = Collections.newSetFromMap(new WeakHashMap<>());

    private void hookCouiTouchSpotlight(XposedModule module, ClassLoader loader) {
        String[] dragLayerNames = {
                "com.android.launcher3.dragndrop.OplusDragLayer",
                "com.android.launcher3.dragndrop.DragLayer"
        };
        for (String name : dragLayerNames) {
            Class<?> cls = findClass(loader, name);
            if (cls == null) continue;
            Method dt = findDeclaredMethod(cls, "dispatchTouchEvent", MotionEvent.class);
            if (dt == null) continue;
            hooks.add(module.hook(dt).intercept(chain -> {
                try {
                    LauncherSettings.Config c = config;
                    if (c.glassEnabled() && c.glassStyle() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS
                            && chain.getArg(0) instanceof MotionEvent ev) {
                        int action = ev.getActionMasked();
                        float rawX = ev.getRawX();
                        float rawY = ev.getRawY();
                        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                            for (View v : new ArrayList<>(trackedGlassViews)) {
                                if (v == null || !v.isAttachedToWindow() || !v.isShown()) continue;
                                v.getLocationOnScreen(spotlightHitLoc);
                                float lx = rawX - spotlightHitLoc[0];
                                float ly = rawY - spotlightHitLoc[1];
                                if (lx >= 0f && ly >= 0f && lx <= v.getWidth() && ly <= v.getHeight()) {
                                    spotlightPressedViews.add(v);
                                    LiquidGlassEngine.TouchSpotlight.onLocalTouch(v, action, lx, ly);
                                } else if (spotlightPressedViews.remove(v)) {
                                    LiquidGlassEngine.TouchSpotlight.onLocalTouch(v, MotionEvent.ACTION_UP, lx, ly);
                                }
                            }
                        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                            for (View v : new ArrayList<>(spotlightPressedViews)) {
                                if (v != null) {
                                    LiquidGlassEngine.TouchSpotlight.onLocalTouch(v, action, 0f, 0f);
                                }
                            }
                            spotlightPressedViews.clear();
                        }
                    }
                } catch (Throwable ignored) {}
                return chain.proceed();
            }));
            break;
        }
    }

    // -------------------------------------------------------------------------
    // 1. DOCK (OplusHotseat) — SAFE ON LAYOUT (ZERO APP-LAUNCH GLITCHES!)
    // -------------------------------------------------------------------------
    private boolean hookDockAndGlass(XposedModule module, ClassLoader loader) {
        Class<?> hotseat = findClass(loader, "com.android.launcher3.OplusHotseat");
        if (hotseat == null) return false;
        boolean any = false;

        Field dockerBgDrawableField = findField(hotseat, "mDockerBackgroundDrawable");

        // Hook onLayout (NOT onDraw!) so we NEVER cause relayout loops during app open animations
        Method onLayout = findMethod(hotseat, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
        if (onLayout != null) {
            hooks.add(module.hook(onLayout).intercept(chain -> {
                Object res = chain.proceed();
                if (chain.getThisObject() instanceof View v) {
                    syncDockAppearance(v, config, dockerBgDrawableField);
                }
                return res;
            }));
            any = true;
        }

        Method setDockerBg = findMethod(hotseat, "setDockerBackground");
        if (setDockerBg != null) {
            hooks.add(module.hook(setDockerBg).intercept(chain -> {
                Object res = chain.proceed();
                if (chain.getThisObject() instanceof View v) {
                    syncDockAppearance(v, config, dockerBgDrawableField);
                }
                return res;
            }));
            any = true;
        }

        for (String extraName : new String[]{"updateDockerBgIfNecessary", "onWallpaperBrightnessChanged"}) {
            Method extraM = findDeclaredMethod(hotseat, extraName);
            if (extraM != null) {
                hooks.add(module.hook(extraM).intercept(chain -> {
                    Object res = chain.proceed();
                    if (chain.getThisObject() instanceof View v) {
                        syncDockAppearance(v, config, dockerBgDrawableField);
                    }
                    return res;
                }));
                any = true;
            }
        }

        return any;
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

    /** Exact ONextBox 17 LauncherDockCorners.iconCornerFraction(Settings.System key_ux_icon_config). */
    private static float readIconCornerFraction(Context ctx) {
        if (ctx == null) return -1f;
        try {
            long cfg = android.provider.Settings.System.getLong(ctx.getContentResolver(), "key_ux_icon_config", -1L);
            if (cfg < 0L) return -1f;
            int theme = (int) ((cfg >>> 4) & 15L);
            long shape = (cfg >>> 12) & 15L;
            if (shape != 0L || (theme != 2 && theme != 3 && (theme < 6 || theme > 9))) return -1f;
            int radius = (int) ((cfg >>> 48) & 4095L);
            if (radius >= 0 && radius <= 75) return radius / 150f;
            if ((radius & 0xf00) == 0x100) return 0.31f; // ColorOS oval preset
        } catch (Throwable ignored) {}
        return -1f;
    }

    /** Shared Dock corner radius so Folder default corner matches Dock corner 1:1! */
    private static float computeDockCornerPx(Context ctx, LauncherSettings.Config c, float pillH, float density) {
        boolean isCouiStyle = c.glassStyle() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS;
        if (c.dockCornerMode() == LauncherSettings.CORNER_MODE_CUSTOM) {
            return Math.min(pillH * 0.5f, Math.max(0f, c.dockCornerDp()) * density);
        } else if (c.dockCornerMode() == LauncherSettings.CORNER_MODE_ICON) {
            float iconFrac = readIconCornerFraction(ctx);
            return iconFrac > 0f ? Math.min(pillH * 0.5f, iconFrac * pillH) : Math.min(pillH * 0.34f, 28f * density);
        } else if (!c.dockShapeIos() && c.dockCornerDp() >= 0) {
            return Math.min(pillH * 0.5f, c.dockCornerDp() * density);
        } else if (isCouiStyle) {
            return Math.min(pillH * 0.34f, 30f * density);
        } else {
            return Math.min(pillH * 0.42f, 34f * density);
        }
    }

    private void syncDockAppearance(View hotseat, LauncherSettings.Config c, Field dockerBgField) {
        if (hotseat == null || hotseat.getWidth() <= 0 || hotseat.getHeight() <= 0) return;
        trackedHotseat = new WeakReference<>(hotseat);
        if (dockerBgField != null) cachedDockerBgField = dockerBgField;
        if (!isUserUnlocked(hotseat.getContext())) return;
        float density = hotseat.getResources().getDisplayMetrics().density;

        if (dockerBgField != null) {
            try {
                Object d = dockerBgField.get(hotseat);
                if (d instanceof Drawable dr) {
                    if (c.glassEnabled() && c.glassDock()) {
                        dr.mutate().setAlpha(0);
                    } else if (c.dockOpacityPercent() != 100) {
                        dr.mutate().setAlpha(Math.round(255f * (c.dockOpacityPercent() / 100f)));
                    }
                    if (c.dockCornerDp() >= 0 && dr instanceof GradientDrawable gd) {
                        ((GradientDrawable) gd.mutate()).setCornerRadius(c.dockCornerDp() * density);
                    }
                }
            } catch (Throwable ignored) {}
        }

        // Clear any legacy overlay on child 0 if present
        if (hotseat instanceof ViewGroup vg && vg.getChildCount() > 0) {
            clearViewGlass(vg.getChildAt(0));
        }

        if (c.glassEnabled() && c.glassDock()) {
            int hw = hotseat.getWidth();
            int hh = hotseat.getHeight();

            // Measure exact bounding box of visible dock icons inside OplusHotseat
            int iconMinLeft = hw, iconMaxRight = 0, iconMinTop = hh, iconMaxBottom = 0;
            boolean foundIcons = false;
            if (hotseat instanceof ViewGroup vg) {
                ViewGroup iconContainer = vg;
                if (vg.getChildCount() > 0 && vg.getChildAt(0) instanceof ViewGroup inner) {
                    iconContainer = inner;
                }
                int offX = (iconContainer == vg) ? 0 : iconContainer.getLeft();
                int offY = (iconContainer == vg) ? 0 : iconContainer.getTop();
                for (int i = 0; i < iconContainer.getChildCount(); i++) {
                    View child = iconContainer.getChildAt(i);
                    if (child == null || child.getVisibility() != View.VISIBLE) continue;
                    if (child.getWidth() <= 0 || child.getHeight() <= 0) continue;
                    int l = offX + child.getLeft();
                    int t = offY + child.getTop();
                    int r = offX + child.getRight();
                    int b = offY + child.getBottom();
                    if (l < iconMinLeft) iconMinLeft = l;
                    if (t < iconMinTop) iconMinTop = t;
                    if (r > iconMaxRight) iconMaxRight = r;
                    if (b > iconMaxBottom) iconMaxBottom = b;
                    foundIcons = true;
                }
            }

            // ONextBox 17 A17 Dock Geometry: Full width/margin, height, vertical offset, horizontal padding & 3 corner modes!
            boolean isCouiStyle = c.glassStyle() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS;
            // Direct Left/Right Margin control (0..48dp) + Horizontal Icon Padding!
            float sideMarginPx = Math.max(0f, c.dockWidthMarginDp() * density);
            float padHPx = Math.max(0f, c.dockHorizontalPaddingDp() * density);
            float targetH = Math.max(48f * density, Math.min(hh - 4f * density, c.dockHeightDp() * density));
            float vOffPx = c.dockVerticalOffsetDp() * density;

            // Clamp safely so left < right - 80dp even on small screens
            float maxSide = Math.max(0f, (hw - 80f * density) * 0.5f);
            float effMargin = Math.min(maxSide, sideMarginPx);
            float left = effMargin;
            float right = hw - effMargin;
            // If user sets margin=0, wrap neatly around icons with padHPx
            if (c.dockWidthMarginDp() == 0 && foundIcons && iconMaxRight > iconMinLeft) {
                float iconMargin = Math.max(4f * density, Math.min(iconMinLeft - padHPx, (hw - iconMaxRight) - padHPx));
                left = Math.min(maxSide, iconMargin);
                right = hw - left;
            }
            float top;
            float bottom;

            if (foundIcons && iconMaxRight > iconMinLeft && iconMaxBottom > iconMinTop) {

                float cy = (iconMinTop + iconMaxBottom) * 0.5f + vOffPx;
                top = cy - targetH * 0.5f;
                bottom = cy + targetH * 0.5f;
                if (top < 2f * density) {
                    top = 2f * density;
                    bottom = Math.min(hh - 2f * density, top + targetH);
                }
                if (bottom > hh - 2f * density) {
                    bottom = hh - 2f * density;
                    top = Math.max(2f * density, bottom - targetH);
                }
            } else {
                float cy = hh * 0.5f + vOffPx;
                top = Math.max(2f * density, cy - targetH * 0.5f);
                bottom = Math.min(hh - 2f * density, top + targetH);
            }

            float pillH = Math.max(4f, bottom - top);
            float cornerPx = computeDockCornerPx(hotseat.getContext(), c, pillH, density);

            attachGlassToViewWithBounds(hotseat, c, cornerPx, left, top, right, bottom, LauncherGlassOverlay.Role.DOCK);
        } else {
            clearViewGlass(hotseat);
        }
    }

    // -------------------------------------------------------------------------
    // 2. OplusBlurProperties & ScreenUtils (STRICTLY OPT-IN — FIXES DISAPPEAR BUG!)
    // -------------------------------------------------------------------------
    private boolean hookBlurProperties(XposedModule module, ClassLoader loader) {
        boolean any = false;
        Class<?> blurProps = findClass(loader, "com.android.launcher3.uioverrides.states.blurdrawable.OplusBlurProperties");
        if (blurProps != null) {
            for (Method m : blurProps.getDeclaredMethods()) {
                if ("isSupportNewBlur".equals(m.getName()) && m.getReturnType() == boolean.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        // V11 FIX: ONLY override when user explicitly enables forceDockBlur!
                        // Forcing OEM new-blur unconditionally breaks app-launch transitions on ported ROMs.
                        if (config.forceDockBlur()) return true;
                        return chain.proceed();
                    }));
                    any = true;
                } else if ("setBlurCornerRadius".equals(m.getName())
                        && m.getParameterCount() >= 1 && m.getParameterTypes()[0] == float.class) {
                    Field ctxField = findField(blurProps, "mContext");
                    hooks.add(module.hook(m).intercept(chain -> {
                        int customDp = config.folderBlurCornerDp();
                        if (customDp >= 0) {
                            float density = 3f;
                            if (ctxField != null && chain.getThisObject() != null) {
                                try {
                                    Object ctxObj = ctxField.get(chain.getThisObject());
                                    if (ctxObj instanceof Context ctx) {
                                        density = ctx.getResources().getDisplayMetrics().density;
                                    }
                                } catch (Throwable ignored) {}
                            }
                            Object[] args = chain.getArgs().toArray();
                            args[0] = customDp * density;
                            return chain.proceed(args);
                        }
                        return chain.proceed();
                    }));
                    any = true;
                }
            }
        }

        Class<?> screenUtils = findClass(loader, "com.android.common.util.ScreenUtils");
        if (screenUtils != null) {
            Method hasLarge = findMethod(screenUtils, "hasLargeDisplayFeatures");
            if (hasLarge != null && hasLarge.getReturnType() == boolean.class) {
                hooks.add(module.hook(hasLarge).intercept(chain -> {
                    if (config.forceDockBlur()) return true;
                    return chain.proceed();
                }));
                any = true;
            }
            Method supportDockExpand = findMethod(screenUtils, "isSupportDockerExpandScreen");
            if (supportDockExpand != null && supportDockExpand.getReturnType() == boolean.class) {
                hooks.add(module.hook(supportDockExpand).intercept(chain -> {
                    if (config.forceDockBg()) return true;
                    return chain.proceed();
                }));
                any = true;
            }
        }
        return any;
    }

    // -------------------------------------------------------------------------
    // 3. UNLOCK MORE DESKTOP LAYOUTS (2x2 .. 20x20)
    // -------------------------------------------------------------------------
    private boolean hookDesktopLayouts(XposedModule module, ClassLoader loader) {
        Class<?> uiConfig = findClass(loader, "com.android.launcher.UiConfig");
        if (uiConfig == null) return false;
        Method getLayoutNormal = findMethod(uiConfig, "getLayoutNormal");
        if (getLayoutNormal == null) return false;
        hooks.add(module.hook(getLayoutNormal).intercept(chain -> {
            if (!config.moreDesktopLayouts()) return chain.proceed();
            if (cachedDesktopLayouts == null) {
                List<Pair<Integer, Pair<Integer, Integer>>> list = new ArrayList<>();
                for (int cols = 2; cols <= 20; cols++) {
                    for (int rows = 2; rows <= 20; rows++) {
                        list.add(new Pair<>(cols, new Pair<>(rows, rows)));
                    }
                }
                cachedDesktopLayouts = list;
            }
            return cachedDesktopLayouts;
        }));
        return true;
    }

    // -------------------------------------------------------------------------
    // 4. FORCE ANIMATION LEVEL (0..4) — SAFE GUARDED
    // -------------------------------------------------------------------------
    private boolean hookAnimationTier(XposedModule module, ClassLoader loader) {
        boolean any = false;
        Class<?> platformUtils = findClass(loader, "com.android.common.util.PlatformLevelUtils");
        if (platformUtils != null) {
            for (Method m : platformUtils.getDeclaredMethods()) {
                String n = m.getName();
                if ((n.equals("getAnimationLevel") || n.equals("getAnimationLevelOS14"))
                        && (m.getReturnType() == int.class || m.getReturnType() == Integer.class)) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        int lvl = config.animLevel();
                        // Guard strictly: only override valid OOS15 tier (0..4) when explicitly selected!
                        return lvl >= 0 ? Integer.valueOf(lvl) : chain.proceed();
                    }));
                    any = true;
                }
            }
        }
        return any;
    }

    // -------------------------------------------------------------------------
    // 5. DESKTOP ICONS: Hide Labels, Update Dot, Badges + OShin Glass Icons
    // -------------------------------------------------------------------------
    private boolean hookIconsAndBadges(XposedModule module, ClassLoader loader) {
        boolean any = false;
        Class<?> bubble = findClass(loader, "com.android.launcher3.BubbleTextView");
        if (bubble != null) {
            Method showGreenDot = findMethod(bubble, "isShouldShowGreenDot", boolean.class, boolean.class);
            if (showGreenDot != null) {
                hooks.add(module.hook(showGreenDot).intercept(chain -> {
                    if (config.hideUpdateDot()) return false;
                    return chain.proceed();
                }));
                any = true;
            }
            Method drawDot = findMethod(bubble, "drawNewUpdateDotIfNecessary", Canvas.class, boolean.class);
            if (drawDot != null) {
                hooks.add(module.hook(drawDot).intercept(chain -> {
                    if (config.hideUpdateDot()) return null;
                    return chain.proceed();
                }));
                any = true;
            }

            Method setTextVisibility = findMethod(bubble, "setTextVisibility", boolean.class);
            if (setTextVisibility != null) {
                hooks.add(module.hook(setTextVisibility).intercept(chain -> {
                    if (config.hideIconLabels()) return chain.proceed(new Object[]{false});
                    return chain.proceed();
                }));
                any = true;
            }
            Method applyLabel = findMethod(bubble, "applyLabel", findClass(loader, "com.android.launcher3.model.data.ItemInfoWithIcon"));
            if (applyLabel != null) {
                hooks.add(module.hook(applyLabel).intercept(chain -> {
                    Object res = chain.proceed();
                    if (config.hideIconLabels() && chain.getThisObject() instanceof TextView tv) {
                        tv.setText("");
                    }
                    return res;
                }));
                any = true;
            }

            // CherryPick OOS15 Liquid Glass Icons: real plate-separated wallpaper-refracting glass icons!
            Method applyIcon = findMethod(bubble, "applyCompoundDrawables", Drawable.class);
            if (applyIcon != null) {
                hooks.add(module.hook(applyIcon).intercept(chain -> {
                    LauncherSettings.Config c = config;
                    if (c.glassEnabled() && c.glassIcons() && chain.getArg(0) instanceof Drawable icon
                            && !(icon instanceof GlassIconDrawable)
                            && chain.getThisObject() instanceof View v) {
                        ensureScreenWakeReceiver(v.getContext());
                        trackedIconViews.add(v);
                        Drawable wrapped = new GlassIconDrawable(icon, v, () -> config, LiquidGlassEngine.isDarkMode(v.getContext()));
                        return chain.proceed(new Object[]{wrapped});
                    }
                    return chain.proceed();
                }));
                any = true;
            }

            for (Method m : bubble.getDeclaredMethods()) {
                String n = m.getName();
                if ((n.contains("Badge") || n.contains("CloneIcon") || n.contains("WorkIcon"))
                        && m.getReturnType() == boolean.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        if (config.hideAppBadges()) return false;
                        return chain.proceed();
                    }));
                    any = true;
                }
            }
        }
        return any;
    }

    // -------------------------------------------------------------------------
    // 6. DESKTOP CARDS & WIDGETS (OShin Glass Desktop Cards + Hide Widget Labels)
    // -------------------------------------------------------------------------
    private boolean hookWidgetsAndDesktopCards(XposedModule module, ClassLoader loader) {
        boolean any = false;
        String[] cardClasses = {
                "com.android.launcher3.card.LauncherCardView",
                "com.android.launcher3.card.TitleCardView",
                "com.android.launcher3.widget.LauncherAppWidgetHostView"
        };
        for (String name : cardClasses) {
            Class<?> cls = findClass(loader, name);
            if (cls == null) continue;
            Method onLayout = findMethod(cls, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
            if (onLayout != null) {
                hooks.add(module.hook(onLayout).intercept(chain -> {
                    Object res = chain.proceed();
                    if (chain.getThisObject() instanceof ViewGroup vg) {
                        LauncherSettings.Config c = config;
                        if (c.hideWidgetLabels()) hideWidgetTitleViews(vg);
                        if (c.glassEnabled() && c.glassDesktopCards()) {
                            float density = vg.getResources().getDisplayMetrics().density;
                            attachGlassToView(vg, c, 24f * density, 0, LauncherGlassOverlay.Role.CARD);
                        } else {
                            clearViewGlass(vg);
                        }
                    }
                    return res;
                }));
                any = true;
            }
        }
        return any;
    }

    private static void hideWidgetTitleViews(ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof TextView tv) {
                String idName = "";
                if (tv.getId() != View.NO_ID) {
                    try { idName = tv.getResources().getResourceEntryName(tv.getId()); } catch (RuntimeException ignored) {}
                }
                if (idName.contains("title") || idName.contains("label") || idName.contains("name")) {
                    if (tv.getVisibility() != View.GONE) tv.setVisibility(View.GONE);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 7. FOLDERS (FIXED FOR OOS15 15.4.24 — 1x1, 2x1, 2x2, Flexible & Open Folders!)
    // -------------------------------------------------------------------------
    private boolean hookFolders(XposedModule module, ClassLoader loader) {
        boolean any = false;

        // 7a. OplusPreviewBackground — exact OOS15 background owner for ALL closed folders (1x1, 2x1, 2x2, Enlarged)
        Class<?> previewBg = findClass(loader, "com.android.launcher3.folder.OplusPreviewBackground");
        if (previewBg != null) {
            Field fBgView = findField(previewBg, "mBgView");
            Field fBgDrawable = findField(previewBg, "mBgDrawable");
            Field fRadius = findField(previewBg, "mRadius");
            Method mGetBgRect = findMethod(previewBg, "getBackgroundRect");
            Method mGetBgRadius = findMethod(previewBg, "getBackgroundRadius");
            cachedFolderBgViewField = fBgView;
            cachedFolderBgDrawableField = fBgDrawable;
            cachedFolderRadiusField = fRadius;
            cachedFolderGetBgRadiusMethod = mGetBgRadius;

            // Attach Glass directly to mBgView (FolderRoundImageView) on init, resize, layout, or radius updates!
            for (String mName : new String[]{"initBgViewIfNeed", "initBgDrawable", "updateBgBounds", "setBackground", "updateParamsBeforeSetup"}) {
                for (Method m : previewBg.getDeclaredMethods()) {
                    if (!mName.equals(m.getName())) continue;
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        syncFolderPreviewBgView(chain.getThisObject(), fBgView, fBgDrawable, fRadius, mGetBgRadius);
                        return res;
                    }));
                    any = true;
                }
            }

            // Hook FolderIcon & FlexibleFolderIcon onLayout so folder resize IMMEDIATELY re-syncs glass & radius!
            for (String iconName : new String[]{"com.android.launcher3.folder.FolderIcon", "com.android.launcher3.folder.FlexibleFolderIcon"}) {
                Class<?> fiCls = findClass(loader, iconName);
                if (fiCls == null) continue;
                Method mGetPreview = findMethod(fiCls, "getPreviewBackground");
                Method fiLayout = findDeclaredMethod(fiCls, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
                if (fiLayout != null && mGetPreview != null) {
                    hooks.add(module.hook(fiLayout).intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object pb = mGetPreview.invoke(chain.getThisObject());
                            if (pb != null && previewBg.isInstance(pb)) {
                                syncFolderPreviewBgView(pb, fBgView, fBgDrawable, fRadius, mGetBgRadius);
                            }
                        } catch (Throwable ignored) {}
                        return res;
                    }));
                    any = true;
                }
            }

            // CRITICAL FIX FOR 4-CORNER RIM LIGHTING:
            // Hook FolderRoundImageView's OWN declared draw/onDraw/setImageDrawable/onLayout/onSizeChanged!
            // Bypassing FolderRoundImageView.draw(Canvas) prevents its internal mClipPath from slicing off the 4 corner rims!
            Class<?> folderRoundIvCls = findClass(loader, "com.android.launcher3.folder.FolderRoundImageView");
            if (folderRoundIvCls != null) {
                Method ivDraw = findDeclaredMethod(folderRoundIvCls, "draw", Canvas.class);
                if (ivDraw != null) {
                    hooks.add(module.hook(ivDraw).intercept(chain -> {
                        try {
                            if (config.glassEnabled() && config.glassFolders() && !config.hideFolderBg()
                                    && chain.getThisObject() instanceof View v
                                    && chain.getArg(0) instanceof Canvas canvas) {
                                LauncherGlassOverlay ov = glassOverlays.get(v);
                                if (ov != null) {
                                    ov.drawDirectForView(v, canvas);
                                    return null;
                                }
                            }
                        } catch (Throwable ignored) {}
                        return chain.proceed();
                    }));
                    any = true;
                }
                Method ivOnDraw = findDeclaredMethod(folderRoundIvCls, "onDraw", Canvas.class);
                if (ivOnDraw != null) {
                    hooks.add(module.hook(ivOnDraw).intercept(chain -> {
                        try {
                            if (config.glassEnabled() && config.glassFolders() && !config.hideFolderBg()
                                    && chain.getThisObject() instanceof View v && glassOverlays.containsKey(v)) {
                                return null;
                            }
                        } catch (Throwable ignored) {}
                        return chain.proceed();
                    }));
                    any = true;
                }
                Method ivOnSize = findDeclaredMethod(folderRoundIvCls, "onSizeChanged", int.class, int.class, int.class, int.class);
                if (ivOnSize != null) {
                    hooks.add(module.hook(ivOnSize).intercept(chain -> {
                        Object res = chain.proceed();
                        if (chain.getThisObject() instanceof View v && glassOverlays.containsKey(v)) {
                            main.post(() -> {
                                for (Object pb : new ArrayList<>(trackedPreviewBgs)) {
                                    if (pb != null) {
                                        syncFolderPreviewBgView(pb, fBgView, fBgDrawable, fRadius, mGetBgRadius);
                                    }
                                }
                            });
                        }
                        return res;
                    }));
                    any = true;
                }
            }

            // Also intercept canvas-drawn OplusPreviewBackground.drawBackground(Canvas, View / ConvertBgParams)
            for (Method m : previewBg.getDeclaredMethods()) {
                if (!"drawBackground".equals(m.getName()) || m.getParameterCount() < 1
                        || m.getParameterTypes()[0] != Canvas.class) continue;
                hooks.add(module.hook(m).intercept(chain -> {
                    LauncherSettings.Config c = config;
                    if (c.hideFolderBg()) return null;
                    if (!c.glassEnabled() || !c.glassFolders()) return chain.proceed();

                    Object self = chain.getThisObject();
                    Canvas canvas = (Canvas) chain.getArg(0);
                    // If mBgView exists and handles rendering, skip stock canvas draw cleanly
                    try {
                        if (fBgView != null && fBgView.get(self) instanceof View bgv && bgv.getVisibility() == View.VISIBLE) {
                            syncFolderPreviewBgView(self, fBgView, fBgDrawable, fRadius, mGetBgRadius);
                            return null;
                        }
                    } catch (Throwable ignored) {}

                    // Otherwise draw AGSL SDF Liquid Glass 2.0 directly in getBackgroundRect()!
                    try {
                        Rect r = mGetBgRect != null ? (Rect) mGetBgRect.invoke(self) : null;
                        if (r != null && !r.isEmpty() && canvas != null) {
                            float density = (chain.getArg(1) instanceof View v)
                                    ? v.getResources().getDisplayMetrics().density : 3f;
                            Context ctxArg = (chain.getArg(1) instanceof View v) ? v.getContext() : null;
                            float minS = Math.max(1f, Math.min(r.width(), r.height()));
                            float rad = computeFolderCornerPx(ctxArg, c, minS, r.width(), r.height(), density);
                            boolean dark = (chain.getArg(1) instanceof View v)
                                    ? LiquidGlassEngine.isDarkMode(v.getContext()) : true;
                            LiquidGlassEngine.GlassShaderPainter painter = canvasFolderPainters.get(self);
                            if (painter == null) {
                                painter = new LiquidGlassEngine.GlassShaderPainter();
                                canvasFolderPainters.put(self, painter);
                            }
                            if (chain.getArg(1) instanceof View cv) painter.setHostView(cv);
                            painter.draw(canvas, new RectF(r), rad, c.toFolderLiquidGlass(), dark, false, 0, 1f, true, false);
                            return null;
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                }));
                any = true;
            }
        }

        // 7b. Open Folder (OplusFolder): attach glass cleanly to mContentBackground (NOT root dispatchDraw!)
        Class<?> oplusFolder = findClass(loader, "com.android.launcher3.folder.OplusFolder");
        Class<?> baseFolder = findClass(loader, "com.android.launcher3.folder.Folder");
        Class<?> targetFolder = oplusFolder != null ? oplusFolder : baseFolder;
        if (targetFolder != null) {
            Field fContentBg = findField(targetFolder, "mContentBackground");
            Field fContentAnimBg = findField(targetFolder, "mContentAnimationBackground");
            Field fIndicator = findField(targetFolder, "mIndicator");
            Field fFolderName = findField(targetFolder, "mFolderName");

            for (String mName : new String[]{"animateOpen", "onFolderOpenAnimationEnd", "onLayout"}) {
                for (Method m : targetFolder.getDeclaredMethods()) {
                    if (!mName.equals(m.getName())) continue;
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        if (chain.getThisObject() instanceof View folderView) {
                            syncOpenFolder(folderView, fContentBg, fContentAnimBg, fIndicator, fFolderName);
                        }
                        return res;
                    }));
                    any = true;
                }
            }
        }

        // 7c. Auto-close folder after launching app inside it
        Class<?> launcherCls = findClass(loader, "com.android.launcher.Launcher");
        Class<?> itemInfoCls = findClass(loader, "com.android.launcher3.model.data.ItemInfo");
        Class<?> actCtxCls = findClass(loader, "com.android.launcher3.views.ActivityContext");
        if (launcherCls != null && baseFolder != null && itemInfoCls != null && actCtxCls != null) {
            Method getOpen = findMethod(baseFolder, "getOpen", actCtxCls);
            Field mInfo = findField(baseFolder, "mInfo");
            Field fId = findField(itemInfoCls, "id");
            Field fContainer = findField(itemInfoCls, "container");
            Method startSafely = findMethod(launcherCls, "startActivitySafely", View.class, Intent.class, itemInfoCls);
            Method closeOpenFolder = findMethod(launcherCls, "closeOpenFolder", boolean.class);
            if (getOpen != null && mInfo != null && fId != null && fContainer != null
                    && startSafely != null && closeOpenFolder != null) {
                hooks.add(module.hook(startSafely).intercept(chain -> {
                    if (!config.folderReturnHome()) return chain.proceed();
                    Object activity = chain.getThisObject();
                    Object opened = null;
                    boolean fromFolder = false;
                    try {
                        opened = getOpen.invoke(null, activity);
                        Object app = chain.getArg(2);
                        Object owner = opened != null ? mInfo.get(opened) : null;
                        if (owner != null && app != null) {
                            fromFolder = fId.getInt(owner) == fContainer.getInt(app);
                        }
                    } catch (Throwable ignored) {}
                    Object res = chain.proceed();
                    if (Boolean.TRUE.equals(res) && fromFolder && opened instanceof View ov) {
                        pendingFolderClose.put(activity, new WeakReference<>(ov));
                    }
                    return res;
                }));
                for (String lc : new String[]{"onStop", "onResume"}) {
                    Method m = findMethod(launcherCls, lc);
                    if (m != null) {
                        hooks.add(module.hook(m).intercept(chain -> {
                            Object activity = chain.getThisObject();
                            WeakReference<View> ref = pendingFolderClose.remove(activity);
                            View origin = ref != null ? ref.get() : null;
                            if (origin != null && config.folderReturnHome()) {
                                try {
                                    if (getOpen.invoke(null, activity) == origin) {
                                        closeOpenFolder.invoke(activity, false);
                                    }
                                } catch (Throwable ignored) {}
                            }
                            return chain.proceed();
                        }));
                    }
                }
                any = true;
            }
        }

        // 7d. Free Folder Resize
        Class<?> resizeFrame = findClass(loader, "com.android.launcher.layout.ItemResizeFrame");
        if (resizeFrame != null) {
            for (Method m : resizeFrame.getDeclaredMethods()) {
                if (("isResizeSupport".equals(m.getName()) || "canResizeFolder".equals(m.getName()))
                        && m.getReturnType() == boolean.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        if (config.freeFolderResize()) return true;
                        return chain.proceed();
                    }));
                    any = true;
                }
            }
        }

        return any;
    }

    private static float readNativeViewRadius(View v) {
        if (v == null) return 0f;
        try {
            Method m = findMethod(v.getClass(), "getRadius");
            if (m != null && m.getReturnType() == float.class) {
                float r = (float) m.invoke(v);
                if (r > 1f) return r;
            }
            for (String fn : new String[]{"mRadius", "mCornerRadius", "radius"}) {
                Field f = findField(v.getClass(), fn);
                if (f != null && f.getType() == float.class) {
                    float r = f.getFloat(v);
                    if (r > 1f) return r;
                }
            }
        } catch (Throwable ignored) {}
        return 0f;
    }

    private static void syncNativeViewRadius(View v, float targetR) {
        if (v == null || targetR <= 0f) return;
        try {
            Method m = findMethod(v.getClass(), "setRadius", float.class);
            if (m != null) {
                m.invoke(v, targetR);
                return;
            }
            for (String fn : new String[]{"mRadius", "mCornerRadius"}) {
                Field f = findField(v.getClass(), fn);
                if (f != null && f.getType() == float.class) {
                    f.setFloat(v, targetR);
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Computes folder corner radius:
     *  - Adjustable custom dp (0..64 dp) when folderBlurCornerDp >= 0
     *  - Match Home Screen Icons when folderFollowIconCorners is enabled
     *  - Default (-1): EXACT SAME corner radius as the Dock (clamped to minSide * 0.5)!
     */
    private static float computeFolderCornerPx(Context ctx, LauncherSettings.Config c,
                                               float minSide, float bw, float bh, float density) {
        if (c.folderBlurCornerDp() >= 0) {
            return Math.min(minSide * 0.5f, Math.max(0f, c.folderBlurCornerDp()) * density);
        }
        if (c.folderFollowIconCorners()) {
            float aspect = Math.max(bw, bh) / Math.max(1f, minSide);
            if (aspect >= 1.35f) return minSide * 0.5f;
            float iconFrac = readIconCornerFraction(ctx);
            if (iconFrac > 0f) return Math.min(minSide * 0.5f, iconFrac * minSide);
        }
        float dockCorner = computeDockCornerPx(ctx, c, c.dockHeightDp() * density, density);
        return Math.min(minSide * 0.5f, Math.max(1f, dockCorner));
    }

    private void syncFolderPreviewBgView(Object previewBgObj, Field fBgView, Field fBgDrawable, Field fRadius, Method mGetBgRadius) {
        if (previewBgObj == null || syncingFolderPreview) return;
        syncingFolderPreview = true;
        trackedPreviewBgs.add(previewBgObj);
        LauncherSettings.Config c = config;
        try {
            View bgv = fBgView != null ? (View) fBgView.get(previewBgObj) : null;
            if (bgv == null) return;
            if (c.hideFolderBg()) {
                clearViewGlass(bgv);
                bgv.setAlpha(0f);
                return;
            }
            bgv.setAlpha(1f);
            if (c.glassEnabled() && c.glassFolders()) {
                // NEVER call iv.setImageDrawable(null)! OOS15 long-press reads mBgView.getDrawable() and NPEs if null.
                // Just hide stock drawable alpha cleanly while keeping the Drawable object intact.
                if (bgv instanceof ImageView iv && iv.getDrawable() != null) {
                    try { iv.getDrawable().mutate().setAlpha(0); } catch (Throwable ignored) {}
                }
                if (fBgDrawable != null && fBgDrawable.get(previewBgObj) instanceof Drawable d) {
                    d.mutate().setAlpha(0);
                }
                int vw = bgv.getWidth();
                int vh = bgv.getHeight();
                if (vw <= 0 || vh <= 0) {
                    // Defer once until laid out (prevents invisible folder right after creation or resize!)
                    bgv.post(() -> syncFolderPreviewBgView(previewBgObj, fBgView, fBgDrawable, fRadius, mGetBgRadius));
                    return;
                }
                float density = bgv.getResources().getDisplayMetrics().density;
                float minSide = Math.max(1f, Math.min(vw, vh));
                float r = computeFolderCornerPx(bgv.getContext(), c, minSide, vw, vh, density);

                syncNativeViewRadius(bgv, r);
                if (bgv.getClipToOutline()) bgv.setClipToOutline(false);
                try {
                    Method setBgBlur = bgv.getClass().getMethod("setBackgroundBlurRadius", int.class);
                    setBgBlur.invoke(bgv, 0);
                } catch (Throwable ignored) {}

                if (loggedFolderViews.add(bgv)) {
                    boolean hasDraw = findDeclaredMethod(bgv.getClass(), "draw", Canvas.class) != null;
                    boolean hasOnDraw = findDeclaredMethod(bgv.getClass(), "onDraw", Canvas.class) != null;
                    Log.i(TAG, "Folder glass attached: view=" + bgv.getClass().getSimpleName()
                            + " size=" + vw + "x" + vh + " r=" + Math.round(r) + "px"
                            + " declaredDraw=" + hasDraw + " declaredOnDraw=" + hasOnDraw);
                }

                int fPad = Math.round(c.folderPaddingDp() * density);
                float fVOff = c.folderVerticalOffsetDp() * density;
                if (fPad != 0 || Math.abs(fVOff) > 0.5f) {
                    float fl = Math.max(0f, fPad);
                    float ft = Math.max(0f, fPad + fVOff);
                    float fr = Math.max(fl + 8f, vw - fPad);
                    float fb = Math.max(ft + 8f, vh - fPad + fVOff);
                    attachGlassToViewWithBounds(bgv, c, r, fl, ft, fr, fb, LauncherGlassOverlay.Role.FOLDER_CLOSED);
                } else {
                    attachGlassToView(bgv, c, r, 0, LauncherGlassOverlay.Role.FOLDER_CLOSED);
                }
            } else {
                clearViewGlass(bgv);
            }
        } catch (Throwable ignored) {
        } finally {
            syncingFolderPreview = false;
        }
    }

    private void syncOpenFolder(View folderView, Field fContentBg, Field fContentAnimBg, Field fIndicator, Field fFolderName) {
        LauncherSettings.Config c = config;
        try {
            if (fIndicator != null && fIndicator.get(folderView) instanceof View iv) {
                if (c.hideFolderIndicator()) {
                    if (iv.getVisibility() == View.VISIBLE) iv.setVisibility(View.INVISIBLE);
                    if (c.blockFolderIndicatorTouch()) {
                        iv.setClickable(false);
                        iv.setEnabled(false);
                    }
                }
            }
            if (fFolderName != null && c.unlimitedFolderName() && fFolderName.get(folderView) instanceof EditText et) {
                if (et.getFilters() != null && et.getFilters().length > 0) {
                    et.setFilters(new InputFilter[0]);
                }
            }
            View bgTarget = fContentBg != null ? (View) fContentBg.get(folderView) : null;
            View animBg = fContentAnimBg != null ? (View) fContentAnimBg.get(folderView) : null;
            if (c.hideFolderBg()) {
                if (bgTarget != null) { clearViewGlass(bgTarget); bgTarget.setAlpha(0f); }
                if (animBg != null) animBg.setAlpha(0f);
                return;
            }
            if (bgTarget != null) {
                bgTarget.setAlpha(1f);
                if (c.glassEnabled() && c.glassFolders()) {
                    if (bgTarget instanceof ImageView iv && iv.getDrawable() != null) { try { iv.getDrawable().mutate().setAlpha(0); } catch (Throwable ignored) {} }
                    float density = bgTarget.getResources().getDisplayMetrics().density;
                    float minS = Math.max(1f, Math.min(bgTarget.getWidth(), bgTarget.getHeight()));
                    float r = computeFolderCornerPx(bgTarget.getContext(), c, minS, bgTarget.getWidth(), bgTarget.getHeight(), density);
                    attachGlassToView(bgTarget, c, r, 0, LauncherGlassOverlay.Role.FOLDER_OPEN);
                } else {
                    clearViewGlass(bgTarget);
                }
            }
        } catch (Throwable ignored) {}
    }

    // -------------------------------------------------------------------------
    // 8. LONG-PRESS APP POPUP LIQUID GLASS
    // -------------------------------------------------------------------------
    private boolean hookPopups(XposedModule module, ClassLoader loader) {
        boolean any = false;
        String[] popupNames = {
                "com.android.launcher3.popup.PopupBlurView",
                "com.android.launcher3.popup.OplusPopupContainerWithArrow"
        };
        for (String name : popupNames) {
            Class<?> cls = findClass(loader, name);
            if (cls == null) continue;
            Method onLayout = findMethod(cls, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
            if (onLayout != null) {
                hooks.add(module.hook(onLayout).intercept(chain -> {
                    Object res = chain.proceed();
                    if (chain.getThisObject() instanceof View v) {
                        LauncherSettings.Config c = config;
                        if (c.glassEnabled() && c.glassPopups()) {
                            float density = v.getResources().getDisplayMetrics().density;
                            attachGlassToView(v, c, 22f * density, 0, LauncherGlassOverlay.Role.POPUP);
                        } else {
                            clearViewGlass(v);
                        }
                    }
                    return res;
                }));
                any = true;
            }
        }
        return any;
    }

    // -------------------------------------------------------------------------
    // 9. RECENTS: Force RAM Info, Hide Clear All, Disable Auto-Focus
    // -------------------------------------------------------------------------
    private boolean hookRecents(XposedModule module, ClassLoader loader) {
        boolean any = false;
        Class<?> memMgr = findClass(loader, "com.oplus.quickstep.memory.MemoryInfoManager");
        if (memMgr != null) {
            for (String mName : new String[]{"isAllowMemoryInfoDisplay", "needMemoryDetail"}) {
                Method m = findMethod(memMgr, mName);
                if (m != null && m.getReturnType() == boolean.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        if (config.forceDisplayMemory()) return true;
                        return chain.proceed();
                    }));
                    any = true;
                }
            }
        }

        String[] clearClasses = {
                "com.android.quickstep.views.ClearAllButton",
                "com.oplus.quickstep.views.OplusClearAllButton",
                "com.oplus.quickstep.views.TaskClearAllView"
        };
        for (String name : clearClasses) {
            Class<?> cls = findClass(loader, name);
            if (cls == null) continue;
            Method setVis = findMethod(cls, "setVisibility", int.class);
            if (setVis != null) {
                hooks.add(module.hook(setVis).intercept(chain -> {
                    if (config.hideClearButton()) return chain.proceed(new Object[]{View.GONE});
                    return chain.proceed();
                }));
                any = true;
            }
        }

        String[] recentsClasses = {
                "com.android.quickstep.views.RecentsView",
                "com.android.quickstep.views.OplusRecentsViewImpl"
        };
        for (String name : recentsClasses) {
            Class<?> cls = findClass(loader, name);
            if (cls == null) continue;
            for (Method m : cls.getDeclaredMethods()) {
                String n = m.getName();
                if ((n.contains("AutoFocus") || n.contains("ScrollToPreviousTask") || n.contains("isSupportScrollToNext"))
                        && m.getReturnType() == boolean.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        if (config.disablePrevTaskAutoFocus()) return false;
                        return chain.proceed();
                    }));
                    any = true;
                }
            }
        }
        return any;
    }

    // -------------------------------------------------------------------------
    // Shared AGSL SDF Liquid Glass 2.0 + Persistent Hardware Blur Overlay
    // -------------------------------------------------------------------------
    private void attachGlassToView(View target, LauncherSettings.Config cfg, float cornerPx, int insetX, LauncherGlassOverlay.Role role) {
        if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return;
        if (!isUserUnlocked(target.getContext())) return;
        ensureScreenWakeReceiver(target.getContext());
        ensureTiltTracker(target.getContext());
        if (tiltTracker != null && cfg.glassTilt()) tiltTracker.setActive(true);

        LauncherGlassOverlay overlay = glassOverlays.get(target);
        if (overlay == null) {
            overlay = new LauncherGlassOverlay(target, role);
            glassOverlays.put(target, overlay);
            trackedGlassViews.add(target);
        }
        overlay.clearCustomBounds();
        overlay.setGeometry(cornerPx, insetX);
        overlay.update(target, cfg);
    }

    private void attachGlassToViewWithBounds(View target, LauncherSettings.Config cfg, float cornerPx,
                                             float left, float top, float right, float bottom,
                                             LauncherGlassOverlay.Role role) {
        if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return;
        if (!isUserUnlocked(target.getContext())) return;
        ensureScreenWakeReceiver(target.getContext());
        ensureTiltTracker(target.getContext());
        if (tiltTracker != null && cfg.glassTilt()) tiltTracker.setActive(true);

        LauncherGlassOverlay overlay = glassOverlays.get(target);
        if (overlay == null) {
            overlay = new LauncherGlassOverlay(target, role);
            glassOverlays.put(target, overlay);
            trackedGlassViews.add(target);
        }
        overlay.setCustomBounds(left, top, right, bottom);
        overlay.setGeometry(cornerPx, 0);
        overlay.update(target, cfg);
    }

    private void clearViewGlass(View target) {
        if (target == null) return;
        LauncherGlassOverlay overlay = glassOverlays.remove(target);
        if (overlay != null) {
            overlay.detach(target);
            trackedGlassViews.remove(target);
        }
    }

    private static final class GlassIconDrawable extends Drawable {
        private final Drawable wrapped;
        private final WeakReference<View> hostRef;
        private final java.util.function.Supplier<LauncherSettings.Config> configSupplier;
        private final boolean dark;
        private final CherryPickLiquidGlass cherryLens = new CherryPickLiquidGlass();
        private final LiquidGlassEngine.GlassShaderPainter fallbackPainter = new LiquidGlassEngine.GlassShaderPainter();
        private final RectF rect = new RectF();
        private final RectF crop = new RectF();
        private final int[] screenLoc = new int[2];
        private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint glyphShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private Bitmap extractedSource;
        private boolean extractionAttempted;

        GlassIconDrawable(Drawable wrapped, View host,
                          java.util.function.Supplier<LauncherSettings.Config> configSupplier, boolean dark) {
            this.wrapped = wrapped;
            this.hostRef = new WeakReference<>(host);
            this.configSupplier = configSupplier;
            this.dark = dark;
            this.glyphShadowPaint.setColorFilter(new PorterDuffColorFilter(0x42000000, PorterDuff.Mode.SRC_IN));
            setBounds(wrapped.getBounds());
        }

        @Override public void setBounds(int left, int top, int right, int bottom) {
            super.setBounds(left, top, right, bottom);
            wrapped.setBounds(left, top, right, bottom);
        }

        private CherryPickIconProcessor.ProcessedIcon resolveProcessed() {
            Bitmap src = CherryPickIconProcessor.extractBitmap(wrapped);
            if (src == null && !extractionAttempted) {
                extractionAttempted = true;
                extractedSource = CherryPickIconProcessor.rasterizeFallback(wrapped, 160);
            }
            Bitmap target = src != null ? src : extractedSource;
            return target != null ? CherryPickIconProcessor.process(target) : null;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) {
                wrapped.draw(canvas);
                return;
            }
            LauncherSettings.Config liveCfg = configSupplier.get();
            if (liveCfg == null || !liveCfg.glassEnabled() || !liveCfg.glassIcons()) {
                wrapped.draw(canvas);
                return;
            }
            PanelSettings.LiquidGlass glass = liveCfg.toLiquidGlass();
            rect.set(b);
            float r = Math.min(rect.width(), rect.height()) * 0.25f;

            // Software Canvas (DragView capture on long press): keep crisp original icon + soft rim
            if (!canvas.isHardwareAccelerated()) {
                wrapped.draw(canvas);
                fallbackPainter.drawRimOnly(canvas, rect, r, glass, dark, 0.65f);
                return;
            }

            View host = hostRef.get();
            Bitmap wallpaper = (host != null)
                    ? CherryPickWallpaperEngine.getBlurredWallpaper(host.getContext(), Math.max(18, glass.blurPercent()))
                    : null;
            CherryPickIconProcessor.ProcessedIcon parts = resolveProcessed();

            if (wallpaper != null && !wallpaper.isRecycled() && parts != null
                    && !parts.isArtwork && parts.glyphBitmap != null && !parts.glyphBitmap.isRecycled()
                    && parts.plateMaskBitmap != null && !parts.plateMaskBitmap.isRecycled()
                    && host != null && CherryPickWallpaperEngine.resolveViewScreenOrigin(host, screenLoc)) {
                android.util.DisplayMetrics dm = host.getResources().getDisplayMetrics();
                // Compound icon sits horizontally centered near the top of BubbleTextView
                float iconOffsetX = (host.getWidth() - rect.width()) * 0.5f;
                float iconOffsetY = host.getPaddingTop();
                float sx = screenLoc[0] + Math.max(0f, iconOffsetX);
                float sy = screenLoc[1] + Math.max(0f, iconOffsetY);
                CherryPickWallpaperEngine.mapScreenRectToCrop(
                        wallpaper, dm.widthPixels, dm.heightPixels,
                        sx, sy, sx + rect.width(), sy + rect.height(), crop);

                if (cherryLens.draw(canvas, rect, r, wallpaper, crop, parts.plateMaskBitmap, glass, dark, 1.0f, true)) {
                    // Subtle ambient glyph shadow for 3D glass depth, then razor-sharp foreground logo!
                    int save = canvas.save();
                    try {
                        canvas.translate(0f, Math.max(1f, rect.height() * 0.014f));
                        canvas.drawBitmap(parts.glyphBitmap, null, rect, glyphShadowPaint);
                    } finally {
                        canvas.restoreToCount(save);
                    }
                    canvas.drawBitmap(parts.glyphBitmap, null, rect, glyphPaint);
                    return;
                }
            }

            // Artwork icons or before wallpaper finishes first load: crisp icon + optical glass rim
            wrapped.draw(canvas);
            fallbackPainter.drawRimOnly(canvas, rect, r, glass, dark, 0.72f);
        }

        @Override public int getIntrinsicWidth() { return wrapped.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return wrapped.getIntrinsicHeight(); }
        @Override public void setAlpha(int alpha) { wrapped.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter colorFilter) { wrapped.setColorFilter(colorFilter); }
        @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class LauncherGlassOverlay extends Drawable {
        enum Role { DOCK, FOLDER_CLOSED, FOLDER_OPEN, POPUP, CARD }

        private final Role role;
        private final WeakReference<View> hostRef;
        private final CherryPickLiquidGlass cherryLens = new CherryPickLiquidGlass();
        private final LiquidGlassEngine.GlassShaderPainter painter = new LiquidGlassEngine.GlassShaderPainter();
        private final RectF wallpaperCrop = new RectF();
        private final int[] screenLoc = new int[2];
        private final float[] spotOut = new float[4];
        private final RectF rect = new RectF();
        private final Drawable savedBackground;
        private final Drawable savedForeground;
        private final ViewOutlineProvider savedOutline;
        private final boolean savedClip;
        private final View.OnAttachStateChangeListener attachListener;
        private Drawable hardwareBlur;
        private int blurEpoch = -1;
        private float cornerRadius;
        private int insetX;
        private boolean hasCustomBounds;
        private final RectF customBounds = new RectF();
        private boolean darkSurface = true;
        private PanelSettings.LiquidGlass glass = PanelSettings.defaultLiquidGlass();
        private int lastBlurPx = -1;
        private float lastBlurCorner = -1f;

        private boolean usesUnifiedBackgroundPipeline() {
            return role == Role.DOCK || role == Role.FOLDER_CLOSED || role == Role.FOLDER_OPEN;
        }

        LauncherGlassOverlay(View view, Role role) {
            this.role = role;
            this.hostRef = new WeakReference<>(view);
            this.savedBackground = view.getBackground();
            this.savedForeground = view.getForeground();
            this.savedOutline = view.getOutlineProvider();
            this.savedClip = view.getClipToOutline();

            this.attachListener = new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {
                    // Window re-attached (or recreated after screen-off/on): force fresh BackgroundBlurDrawable!
                    blurEpoch = -1;
                    boolean allowBlur = !sLauncherStopped && !isLauncherInOverviewOrAllApps();
                    ensureSurfaceBindings(v, allowBlur, true);
                    invalidateSelf();
                    v.invalidate();
                }

                @Override public void onViewDetachedFromWindow(View v) {
                    disposeHardwareBlur(v);
                }
            };
            view.addOnAttachStateChangeListener(this.attachListener);

            if (usesUnifiedBackgroundPipeline()) {
                view.setClipToOutline(false);
                view.setBackground(this);
                if (view.getForeground() == this) view.setForeground(savedForeground);
            } else {
                view.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View v, Outline outline) {
                        if (v.getWidth() <= 0 || v.getHeight() <= 0) return;
                        float r = Math.min(cornerRadius, Math.min(v.getWidth(), v.getHeight()) * 0.5f);
                        outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
                    }
                });
                view.setClipToOutline(true);
                view.setForeground(this);
            }
        }

        void setGeometry(float r, int inset) {
            this.cornerRadius = Math.max(0f, r);
            this.insetX = Math.max(0, inset);
        }

        void setCustomBounds(float l, float t, float r, float b) {
            this.customBounds.set(l, t, r, b);
            this.hasCustomBounds = true;
        }

        void clearCustomBounds() {
            this.hasCustomBounds = false;
        }

        void update(View view, LauncherSettings.Config cfg) {
            darkSurface = LiquidGlassEngine.isDarkMode(view.getContext());
            PanelSettings.LiquidGlass next = switch (role) {
                case DOCK -> cfg.toDockLiquidGlass();
                case FOLDER_CLOSED, FOLDER_OPEN -> cfg.toFolderLiquidGlass();
                default -> cfg.toLiquidGlass();
            };
            boolean active = next.enabled() && switch (role) {
                case DOCK -> cfg.glassDock();
                case FOLDER_CLOSED, FOLDER_OPEN -> cfg.glassFolders() && !cfg.hideFolderBg();
                case POPUP -> cfg.glassPopups();
                case CARD -> cfg.glassDesktopCards();
            };
            if (!active) {
                detach(view);
                return;
            }
            this.glass = next;

            boolean allowBlur = !sLauncherStopped && !isLauncherInOverviewOrAllApps();
            boolean staleEpoch = blurEpoch != sSurfaceEpoch;
            ensureSurfaceBindings(view, allowBlur, staleEpoch);
            invalidateSelf();
            view.invalidate();
        }

        void recoverAfterSurfaceWake(View view, LauncherSettings.Config cfg, boolean allowBlur, boolean forceBlurRebuild) {
            if (view == null || !view.isAttachedToWindow()) return;
            darkSurface = LiquidGlassEngine.isDarkMode(view.getContext());
            PanelSettings.LiquidGlass next = switch (role) {
                case DOCK -> cfg.toDockLiquidGlass();
                case FOLDER_CLOSED, FOLDER_OPEN -> cfg.toFolderLiquidGlass();
                default -> cfg.toLiquidGlass();
            };
            if (!next.enabled()) return;
            this.glass = next;
            boolean needRebuild = forceBlurRebuild || blurEpoch != sSurfaceEpoch;
            ensureSurfaceBindings(view, allowBlur, needRebuild);
            invalidateSelf();
            view.invalidate();
        }

        private void ensureSurfaceBindings(View view, boolean allowBlur, boolean forceBlurRebuild) {
            if (view == null) return;
            float density = view.getResources().getDisplayMetrics().density;
            int blurPx = LiquidGlassEngine.computeLauncherBlurRadiusPx(glass, density);
            int w = view.getWidth();
            int h = view.getHeight();
            float bw = hasCustomBounds ? Math.max(1f, customBounds.width()) : Math.max(1f, w - 2f * insetX);
            float bh = hasCustomBounds ? Math.max(1f, customBounds.height()) : Math.max(1f, h);
            float clampedR = Math.min(cornerRadius, Math.min(bw, bh) * 0.5f);

            if (usesUnifiedBackgroundPipeline()) {
                if (view.getClipToOutline()) view.setClipToOutline(false);
                if (view.getBackground() != this) view.setBackground(this);
                if (view.getForeground() == this) view.setForeground(savedForeground);
            } else {
                view.invalidateOutline();
                if (view.getForeground() != this) view.setForeground(this);
            }

            if (usesUnifiedBackgroundPipeline()) {
                CherryPickWallpaperEngine.getBlurredWallpaper(view.getContext(), Math.max(32, glass.blurPercent()));
                if (hardwareBlur != null) {
                    disposeHardwareBlur(view);
                }
                return;
            }
            boolean wantHwBlur = allowBlur && blurPx > 0
                    && role != Role.CARD && role != Role.POPUP && view.isAttachedToWindow();
            if (wantHwBlur) {
                if (forceBlurRebuild && hardwareBlur != null) {
                    disposeHardwareBlur(view);
                }
                if (hardwareBlur == null) {
                    hardwareBlur = LiquidGlassEngine.createHardwareBlurDrawable(view);
                    blurEpoch = sSurfaceEpoch;
                    if (hardwareBlur != null && !usesUnifiedBackgroundPipeline()) {
                        view.setBackground(hardwareBlur);
                    }
                    lastBlurPx = -1;
                }
                if (hardwareBlur != null && (blurPx != lastBlurPx || Math.abs(clampedR - lastBlurCorner) > 0.5f)) {
                    lastBlurPx = blurPx;
                    lastBlurCorner = clampedR;
                    hardwareBlur.setVisible(true, false);
                    LiquidGlassEngine.updateHardwareBlurDrawable(hardwareBlur, blurPx, clampedR, Color.TRANSPARENT);
                    hardwareBlur.setAlpha(255);
                }
            } else if (hardwareBlur != null) {
                zeroHardwareBlur();
                if (!usesUnifiedBackgroundPipeline() && view.getBackground() == hardwareBlur) {
                    view.setBackground(savedBackground);
                }
            }
        }

        private void zeroHardwareBlur() {
            if (hardwareBlur != null) {
                LiquidGlassEngine.updateHardwareBlurDrawable(hardwareBlur, 0, 0f, Color.TRANSPARENT);
                hardwareBlur.setAlpha(0);
                hardwareBlur.setVisible(false, false);
                lastBlurPx = 0;
            }
        }

        private void disposeHardwareBlur(View view) {
            if (hardwareBlur != null) {
                zeroHardwareBlur();
                if (view != null && !usesUnifiedBackgroundPipeline() && view.getBackground() == hardwareBlur) {
                    view.setBackground(savedBackground);
                }
                hardwareBlur = null;
                lastBlurPx = -1;
            }
        }

        void setBlurActiveForTransition(View view, boolean active) {
            if (view == null) {
                if (!active) zeroHardwareBlur();
                return;
            }
            if (!active) {
                zeroHardwareBlur();
            } else if (glass.enabled() && view.isAttachedToWindow() && role != Role.CARD) {
                ensureSurfaceBindings(view, true, blurEpoch != sSurfaceEpoch);
            }
            invalidateSelf();
            view.invalidate();
        }

        void detach(View view) {
            try { view.removeOnAttachStateChangeListener(attachListener); } catch (Throwable ignored) {}
            disposeHardwareBlur(view);
            if (view.getForeground() == this) view.setForeground(savedForeground);
            if (view.getBackground() == this || !usesUnifiedBackgroundPipeline()) {
                view.setBackground(savedBackground);
            }
            view.setOutlineProvider(savedOutline != null ? savedOutline : ViewOutlineProvider.BACKGROUND);
            view.setClipToOutline(savedClip);
            view.invalidate();
        }

        /** Called directly from hooked FolderRoundImageView.draw(Canvas) — bypasses OOS15's mClipPath! */
        void drawDirectForView(View view, Canvas canvas) {
            if (view == null || canvas == null) return;
            setBounds(0, 0, view.getWidth(), view.getHeight());
            draw(canvas);
        }

        @Override public void draw(Canvas canvas) {
            try {
                drawSafe(canvas);
            } catch (Throwable ignored) {}
        }

        private void drawSafe(Canvas canvas) {
            if (canvas == null) return;
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 2 || h <= 2 || !glass.enabled()) return;
            View host = hostRef.get();
            if (host != null && usesUnifiedBackgroundPipeline() && host.getClipToOutline()) {
                host.setClipToOutline(false);
            }

            if (hasCustomBounds && customBounds.width() > 2f && customBounds.height() > 2f) {
                rect.set(customBounds);
            } else {
                float left = b.left + insetX;
                float right = Math.max(left + 2f, b.right - insetX);
                rect.set(left, b.top, right, b.bottom);
            }

            float drawR = Math.min(cornerRadius, Math.min(rect.width(), rect.height()) * 0.5f);

            // CRITICAL FIX: NEVER skip painter.draw() on low alpha or sLauncherStopped!
            // Android's GPU RenderThread composites parent alpha automatically; skipping painter.draw()
            // records an EMPTY RenderNode display list, causing Dock & Folders to stay invisible after unlock!
            // Only BackgroundBlurDrawable (SurfaceFlinger window blur) is gated by live Launcher state.
            boolean hostTransforming = false;
            if (host != null && usesUnifiedBackgroundPipeline()) {
                if (host.getScaleX() < 0.985f || host.getAlpha() < 0.94f) hostTransforming = true;
                android.view.ViewParent p = host.getParent();
                int hops = 0;
                while (!hostTransforming && p instanceof View pv && hops < 4) {
                    if (pv.getScaleX() < 0.985f || pv.getAlpha() < 0.94f) hostTransforming = true;
                    p = pv.getParent();
                    hops++;
                }
            }
            boolean allowHwBlur = canvas.isHardwareAccelerated() && !sLauncherStopped && !isLauncherInOverviewOrAllApps() && !hostTransforming;
            if (usesUnifiedBackgroundPipeline()) {
                // 1. PRIMARY ENGINE (CherryPick-Icons 0.3.4 Port for OOS15):
                //    True Wallpaper-Refracting Kyant AGSL Liquid Glass with RGB dispersion, bloom & 4-corner rim!
                //    Zero SurfaceFlinger ghost blur in Recents, zero screen-off/on flicker, works at ANY corner radius!
                boolean isCouiStyle = glass.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS;
                boolean cherryDrawn = false;
                if (host != null && canvas.isHardwareAccelerated()) {
                    int blurPct = isCouiStyle ? Math.max(38, glass.blurPercent()) : glass.blurPercent();
                    Bitmap wp = CherryPickWallpaperEngine.getBlurredWallpaper(host.getContext(), blurPct);
                    if (wp != null && !wp.isRecycled() && CherryPickWallpaperEngine.resolveViewScreenOrigin(host, screenLoc)) {
                        android.util.DisplayMetrics dm = host.getResources().getDisplayMetrics();
                        float sx = screenLoc[0] + rect.left;
                        float sy = screenLoc[1] + rect.top;
                        CherryPickWallpaperEngine.mapScreenRectToCrop(
                                wp, dm.widthPixels, dm.heightPixels,
                                sx, sy, sx + rect.width(), sy + rect.height(), wallpaperCrop);
                        if (isCouiStyle) {
                            LiquidGlassEngine.TouchSpotlight.resolve(host, rect.width(), rect.height(), spotOut);
                            painter.setSpotlight(spotOut[0] - rect.left, spotOut[1] - rect.top, spotOut[2], spotOut[3]);
                            cherryDrawn = painter.drawCouiWithBackdrop(canvas, rect, drawR, wp, wallpaperCrop, glass, darkSurface, 0.99f);
                        } else {
                            cherryDrawn = cherryLens.draw(canvas, rect, drawR, wp, wallpaperCrop, null, glass, darkSurface, 0.99f, false);
                        }
                        if (cherryDrawn && hardwareBlur != null && lastBlurPx > 0) {
                            zeroHardwareBlur();
                        }
                    }
                }

                if (!cherryDrawn) {
                    if (hardwareBlur != null) disposeHardwareBlur(host);
                    if (host != null) painter.setHostView(host);
                    if (host != null && glass.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS) {
                        LiquidGlassEngine.TouchSpotlight.resolve(host, rect.width(), rect.height(), spotOut);
                        painter.setSpotlight(spotOut[0] - rect.left, spotOut[1] - rect.top, spotOut[2], spotOut[3]);
                    } else {
                        painter.setSpotlight(0f, 0f, 0f, 0f);
                    }
                    painter.draw(canvas, rect, drawR, glass, darkSurface, false, 0, 0.96f, true, false);
                }
            } else if (role == Role.CARD) {
                if (host != null) painter.setHostView(host);
                painter.drawRimOnly(canvas, rect, drawR, glass, darkSurface, 0.86f);
            } else {
                if (host != null) painter.setHostView(host);
                if (host != null && glass.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS) {
                    LiquidGlassEngine.TouchSpotlight.resolve(host, rect.width(), rect.height(), spotOut);
                    painter.setSpotlight(spotOut[0] - rect.left, spotOut[1] - rect.top, spotOut[2], spotOut[3]);
                } else {
                    painter.setSpotlight(0f, 0f, 0f, 0f);
                }
                painter.draw(canvas, rect, drawR, glass, darkSurface, false, 0, 0.92f, true, false);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // -------------------------------------------------------------------------
    // Reflection Helpers
    // -------------------------------------------------------------------------
    private static Class<?> findClass(ClassLoader loader, String name) {
        try { return loader.loadClass(name); } catch (ClassNotFoundException | LinkageError ignored) { return null; }
    }

    private static Method findDeclaredMethod(Class<?> cls, String name, Class<?>... params) {
        if (cls == null) return null;
        for (Class<?> p : params) if (p == null) return null;
        try {
            Method m = cls.getDeclaredMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        if (cls == null) return null;
        for (Class<?> p : params) if (p == null) return null;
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

package immo.controlcentre;

import android.app.KeyguardManager;
import android.os.UserManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.text.format.DateFormat;
import android.util.Log;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

final class Oos15UnifiedGrid {
    private static final String TAG = ControlCentreModule.TAG;
    private final XposedModule module;
    private final Api api;
    private final SharedPreferences remoteSettings;
    private final List<HookHandle> hooks = new ArrayList<>();
    private final WeakHashMap<FrameLayout, Session> sessions = new WeakHashMap<>();
    private volatile boolean retiring;
    private volatile boolean anyUserUnlocked;
    private volatile boolean slidersGlassActive;
    private volatile PanelSettings.BackgroundBlur bgBlurConfig = PanelSettings.DEFAULT_BG_BLUR;

    private Oos15UnifiedGrid(XposedModule module, Api api, SharedPreferences remoteSettings) {
        this.module = module;
        this.api = api;
        this.remoteSettings = remoteSettings;
    }

    static Oos15UnifiedGrid install(XposedModule module, ClassLoader loader) {
        try {
            Api api = new Api(loader);
            SharedPreferences remote = module.getRemotePreferences(PanelSettings.PREFERENCES);
            Oos15UnifiedGrid engine = new Oos15UnifiedGrid(module, api, remote);
            engine.installHooks(loader);
            module.log(Log.INFO, TAG, "AstroResize OOS15 unified grid v10 hooks installed");
            return engine;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            module.log(Log.WARN, TAG, "AstroResize OOS15 unified grid unavailable: " + error);
            Log.w(TAG, "AstroResize OOS15 unified grid unavailable", error);
            return null;
        }
    }

    void attachControllerIfNeeded(Object controller) {
        if (controller != null && !retiring) {
            ensureSession(controller);
        }
    }

    void close() {
        retiring = true;
        for (Session session : sessions.values()) {
            session.close();
        }
        sessions.clear();
        for (int i = hooks.size() - 1; i >= 0; i--) {
            try {
                hooks.get(i).unhook();
            } catch (RuntimeException ignored) {
            }
        }
        hooks.clear();
    }

    private void installHooks(ClassLoader loader) throws ReflectiveOperationException {
        Method attach = api.rootController.getDeclaredMethod("onViewAttached");
        Method detach = api.rootController.getDeclaredMethod("onViewDetached");
        Method expand = api.rootController.getDeclaredMethod("updatePanelExpanded", boolean.class);

        hooks.add(module.hook(attach).intercept(chain -> {
            Object result = chain.proceed();
            ensureSession(chain.getThisObject());
            return result;
        }));

        hooks.add(module.hook(expand).intercept(chain -> {
            Object result = chain.proceed();
            ensureSession(chain.getThisObject());
            try {
                FrameLayout root = (FrameLayout) api.fRootView.get(chain.getThisObject());
                Session session = sessions.get(root);
                if (session != null) {
                    if ((boolean) chain.getArg(0)) {
                        session.onExpandingStarted();
                    } else {
                        session.onCollapsed();
                        session.resetPageWhenCollapsed();
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
            return result;
        }));

        hooks.add(module.hook(detach).intercept(chain -> {
            try {
                FrameLayout root = (FrameLayout) api.fRootView.get(chain.getThisObject());
                Session session = sessions.remove(root);
                if (session != null) session.close();
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
            return chain.proceed();
        }));

        // Stop OplusLargeTileContainerView from re-measuring/re-laying out reparented sliders/media while active
        if (api.ltcMeasureView != null) {
            hooks.add(module.hook(api.ltcMeasureView).intercept(chain -> {
                if (ownsLargeContainer(chain.getThisObject())) return null;
                return chain.proceed();
            }));
        }
        if (api.ltcLayoutView != null) {
            hooks.add(module.hook(api.ltcLayoutView).intercept(chain -> {
                if (ownsLargeContainer(chain.getThisObject())) return null;
                return chain.proceed();
            }));
        }

        // Capture live per-row spring translationY & open/close fade/scale directly from OOS15's QSPanelAnimatorManager.
        if (api.ltcSetCusTranslationY != null) {
            hooks.add(module.hook(api.ltcSetCusTranslationY).intercept(chain -> {
                Object target = chain.getThisObject();
                int subIndex = (int) chain.getArg(1);
                float transY = (float) chain.getArg(2);
                Session owner = sessionForLargeContainer(target);
                if (owner != null) {
                    owner.onLargeRowTranslation(subIndex, transY);
                    if (owner.isActive() && subIndex == 1) {
                        owner.syncStockMediaPlaceholderTransY(transY);
                        return null;
                    }
                }
                return chain.proceed();
            }));
        }
        if (api.ltcUpdateViewState != null) {
            hooks.add(module.hook(api.ltcUpdateViewState).intercept(chain -> {
                Object target = chain.getThisObject();
                float alpha = (float) chain.getArg(0);
                float scale = (float) chain.getArg(1);
                int subIndex = (int) chain.getArg(2);
                Session owner = sessionForLargeContainer(target);
                if (owner != null) {
                    owner.onLargeRowState(subIndex, alpha, scale);
                    if (owner.isActive() && subIndex == 1) {
                        owner.syncStockMediaPlaceholderState(alpha, scale);
                        return null;
                    }
                }
                return chain.proceed();
            }));
        }
        if (api.stcSetCusTranslationY != null) {
            hooks.add(module.hook(api.stcSetCusTranslationY).intercept(chain -> {
                Object result = chain.proceed();
                Object target = chain.getThisObject();
                int subIndex = (int) chain.getArg(1);
                float transY = (float) chain.getArg(2);
                Session owner = sessionForDescendant(target);
                if (owner != null) owner.onSmallRowTranslation(subIndex, transY);
                return result;
            }));
        }
        if (api.stcUpdateViewState != null) {
            hooks.add(module.hook(api.stcUpdateViewState).intercept(chain -> {
                Object result = chain.proceed();
                Object target = chain.getThisObject();
                float alpha = (float) chain.getArg(0);
                float scale = (float) chain.getArg(1);
                int subIndex = (int) chain.getArg(2);
                Session owner = sessionForDescendant(target);
                if (owner != null) owner.onSmallRowState(subIndex, alpha, scale);
                return result;
            }));
        }
        if (api.amReleaseAllSpring != null) {
            hooks.add(module.hook(api.amReleaseAllSpring).intercept(chain -> {
                Object result = chain.proceed();
                for (Session session : sessions.values()) {
                    session.onSpringsReleased();
                }
                return result;
            }));
        }

        // Prevent OplusQSRootView, its TouchHandler, and OplusPanelViewPager from stealing
        // Brightness/Volume/Media drags, grid page swipes, or Edit Mode gestures
        for (String name : new String[]{
                "com.oplus.systemui.plugins.qs.OplusQSRootView",
                "com.oplus.systemui.separate.OplusPanelViewPager"}) {
            try {
                Method intercept = loader.loadClass(name).getDeclaredMethod("onInterceptTouchEvent", MotionEvent.class);
                hooks.add(module.hook(intercept).intercept(chain -> {
                    MotionEvent event = (MotionEvent) chain.getArg(0);
                    for (Session session : sessions.values()) {
                        if (session.shouldBlockParentIntercept(chain.getThisObject(), event)) return false;
                    }
                    return chain.proceed();
                }));
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            }
        }
        for (String handlerName : new String[]{
                "com.oplus.systemui.plugins.qs.OplusQSRootViewController$TouchHandler",
                "com.oplus.systemui.separate.OplusPanelViewPagerController$TouchHandler"}) {
            try {
                Method intercept = loader.loadClass(handlerName).getDeclaredMethod("onInterceptTouchEvent", MotionEvent.class);
                hooks.add(module.hook(intercept).intercept(chain -> {
                    MotionEvent event = (MotionEvent) chain.getArg(0);
                    for (Session session : sessions.values()) {
                        if (session.shouldBlockTouchHandler(event)) return false;
                    }
                    return chain.proceed();
                }));
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            }
        }

        // Let stock handleAddRemoveTile run FIRST so mTileAdapterBottom & mTileAdapterTop stay in sync
        // for OplusSeparateQSCustomizerController.save() on Done, then immediately mirror into qsHost + TileGrid!
        if (api.custHandleAddRemove != null) {
            hooks.add(module.hook(api.custHandleAddRemove).intercept(chain -> {
                Object result = chain.proceed();
                Object customizer = chain.getThisObject();
                Object tileInfo = chain.getArg(0);
                Object editType = chain.getArg(1);
                for (Session session : sessions.values()) {
                    if (session.ownsCustomizer(customizer)) {
                        session.onBottomDrawerTileTapped(tileInfo, editType);
                        break;
                    }
                }
                return result;
            }));
        }


        // Keep OplusQsMediaPanelView stock background transparent whenever SystemUI refreshes media card colors
        try {
            Class<?> mediaCls = loader.loadClass("com.oplus.systemui.qs.media.OplusQsMediaPanelView");
            Method refreshBg = mediaCls.getDeclaredMethod("refreshViewBackground");
            hooks.add(module.hook(refreshBg).intercept(chain -> {
                Object result = chain.proceed();
                Object self = chain.getThisObject();
                for (Session session : sessions.values()) {
                    session.onMediaBackgroundRefreshed(self);
                }
                return result;
            }));
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {
        }

        // Drop non-brightness tile blur regions cleanly while OOS15 brightness mirror dims the panel
        try {
            Class<?> mirrorCls = loader.loadClass("com.oplus.systemui.statusbar.policy.OplusQsBrightnessSliderMirrorController");
            for (Method m : mirrorCls.getDeclaredMethods()) {
                if ("showMirror".equals(m.getName())) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        for (Session session : sessions.values()) session.setBrightnessMirror(true);
                        return chain.proceed();
                    }));
                } else if ("hideMirror".equals(m.getName())) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        for (Session session : sessions.values()) session.setBrightnessMirror(false);
                        return res;
                    }));
                }
            }
        } catch (ClassNotFoundException ignored) {
        }

        // Remove OOS15 OplusQsVerticalSeekBar dark charcoal inactive track when Liquid Glass is active
        installSliderTrackHooks(loader);

        // Control Centre Background Blur & Scrim Dim Override (OOS15)
        installBackgroundBlurHooks(loader);

        if (api.pageSetTilesCollection != null) {
            hooks.add(module.hook(api.pageSetTilesCollection).intercept(chain -> {
                Object result = chain.proceed();
                for (Session session : sessions.values()) {
                    session.markTilesDirty();
                }
                return result;
            }));
        }
    }

    private void installSliderTrackHooks(ClassLoader loader) {
        try {
            Class<?> seekCls = loader.loadClass("com.oplus.systemui.qs.base.seek.OplusQsVerticalSeekBar");
            for (Method m : seekCls.getDeclaredMethods()) {
                String n = m.getName();
                if ("drawBaseMixInactiveTrack".equals(n)
                        || "drawMixColorInactiveTrack".equals(n)
                        || "drawStroke".equals(n)) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        if (slidersGlassActive) return null;
                        return chain.proceed();
                    }));
                }
            }
        } catch (ClassNotFoundException | RuntimeException ignored) {}
    }

    private void installBackgroundBlurHooks(ClassLoader loader) {
        try {
            bgBlurConfig = PanelSettings.readBackgroundBlur(remoteSettings);
        } catch (RuntimeException ignored) {
        }
        // 1. Android SystemUI BlurUtils.applyBlur(ViewRootImpl, int radius, boolean opaque) & blurRadiusOfRatio(float)
        try {
            Class<?> blurUtils = loader.loadClass("com.android.systemui.statusbar.BlurUtils");
            for (Method m : blurUtils.getDeclaredMethods()) {
                if ("applyBlur".equals(m.getName()) && m.getParameterCount() >= 2 && m.getParameterTypes()[1] == int.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        try {
                            PanelSettings.BackgroundBlur cfg = bgBlurConfig;
                            if (cfg != null && cfg.enabled() && isAnySessionRelevant() && chain.getArg(1) instanceof Integer orig) {
                                int scaled = Math.max(0, Math.round(orig * (cfg.blurPercent() / 100f)));
                                Object[] args = chain.getArgs().toArray();
                                args[1] = scaled;
                                return chain.proceed(args);
                            }
                        } catch (Throwable ignored) {}
                        return chain.proceed();
                    }));
                } else if ("blurRadiusOfRatio".equals(m.getName()) && m.getParameterCount() == 1 && m.getParameterTypes()[0] == float.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        PanelSettings.BackgroundBlur cfg = bgBlurConfig;
                        if (cfg != null && cfg.enabled() && isAnySessionRelevant() && res instanceof Float f) {
                            return Math.max(0f, f * (cfg.blurPercent() / 100f));
                        }
                        return res;
                    }));
                }
            }
        } catch (ClassNotFoundException | RuntimeException ignored) {
        }

        // 2. Bootclasspath OplusBlurManager hook intentionally omitted for 100% reboot stability

        // 3. OOS15 ViewBlurProxy.setBlurAmount(float) for full-screen Control Centre blur layers
        try {
            Class<?> vbp = loader.loadClass("com.oplusos.systemui.common.blurability.ViewBlurProxy");
            Field fConfig = vbp.getDeclaredField("blurConfig");
            fConfig.setAccessible(true);
            Method isFullScreen = fConfig.getType().getMethod("isFullScreen");
            Method setAmt = vbp.getDeclaredMethod("setBlurAmount", float.class);
            hooks.add(module.hook(setAmt).intercept(chain -> {
                PanelSettings.BackgroundBlur cfg = bgBlurConfig;
                if (cfg != null && cfg.enabled() && isAnySessionRelevant()) {
                    try {
                        Object bc = fConfig.get(chain.getThisObject());
                        if (bc != null && Boolean.TRUE.equals(isFullScreen.invoke(bc))) {
                            float orig = (float) chain.getArg(0);
                            float scaled = Math.max(0f, Math.min(2f, orig * (cfg.blurPercent() / 100f)));
                            return chain.proceed(new Object[]{scaled});
                        }
                    } catch (Throwable ignored) {
                    }
                }
                return chain.proceed();
            }));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }

        // 4. ScrimController.updateScrimColor(View scrim, float alpha, int tint) for CC dim opacity
        try {
            Class<?> sc = loader.loadClass("com.android.systemui.statusbar.phone.ScrimController");
            Method updateScrim = sc.getDeclaredMethod("updateScrimColor", View.class, float.class, int.class);
            hooks.add(module.hook(updateScrim).intercept(chain -> {
                try {
                    if (isAnySessionRelevant() && chain.getArg(1) instanceof Float orig) {
                        PanelSettings.BackgroundBlur cfg = bgBlurConfig;
                        float scaled = orig;
                        int tintArg = chain.getArg(2) instanceof Integer ti ? ti : 0;
                        boolean modified = false;
                        // Fix Light Mode over-white wash on Control Centre & Notification Shade!
                        View scrimView = chain.getArg(0) instanceof View sv ? sv : null;
                        boolean isLightMode = scrimView != null && !LiquidGlassEngine.isDarkMode(scrimView.getContext());
                        if (isLightMode && orig > 0.20f) {
                            int rC = Color.red(tintArg), gC = Color.green(tintArg), bC = Color.blue(tintArg);
                            boolean isLightTint = (rC + gC + bC) > 460;
                            if (isLightTint) {
                                // Replace washed-out white scrim with gentle neutral cool-grey veil so wallpaper & tiles stay crisp!
                                scaled = Math.min(orig * 0.38f, 0.28f);
                                tintArg = Color.rgb(32, 38, 52);
                                modified = true;
                            }
                        }
                        if (cfg != null && cfg.enabled() && cfg.scrimOpacityPercent() != 100) {
                            scaled = Math.max(0f, Math.min(1f, scaled * (cfg.scrimOpacityPercent() / 100f)));
                            modified = true;
                        }
                        if (modified) {
                            return chain.proceed(new Object[]{chain.getArg(0), scaled, tintArg});
                        }
                    }
                } catch (Throwable ignored) {}
                return chain.proceed();
            }));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private boolean isAnySessionRelevant() {
        if (!anyUserUnlocked) return false;
        if (SystemUiGlassHooker.isNotificationOrQsOpen()) return true;
        for (Session s : sessions.values()) {
            if (s.isActive() && (s.isExpandedOrOpening())) return true;
        }
        return false;
    }

    private boolean isAnySessionExpanded() {
        if (!anyUserUnlocked) return false;
        if (SystemUiGlassHooker.isNotificationOrQsOpen()) return true;
        for (Session s : sessions.values()) {
            if (s.isActive() && s.isExpandedOrOpening()) return true;
        }
        return false;
    }

    void updateBgBlurConfig(PanelSettings.BackgroundBlur cfg) {
        bgBlurConfig = cfg != null ? cfg : PanelSettings.DEFAULT_BG_BLUR;
    }

    private boolean ownsLargeContainer(Object candidate) {
        Session s = sessionForLargeContainer(candidate);
        return s != null && s.isActive();
    }

    private Session sessionForLargeContainer(Object candidate) {
        if (candidate == null) return null;
        for (Session s : sessions.values()) {
            if (s.matchesLargeContainer(candidate)) return s;
        }
        return null;
    }

    private Session sessionForDescendant(Object candidate) {
        if (!(candidate instanceof View view)) return null;
        View rootView = view.getRootView();
        for (Session s : sessions.values()) {
            if (s.matchesRootWindow(rootView)) return s;
        }
        return null;
    }

    private void ensureSession(Object controller) {
        if (retiring) return;
        try {
            FrameLayout root = (FrameLayout) api.fRootView.get(controller);
            if (root != null && root.isAttachedToWindow() && !sessions.containsKey(root)) {
                sessions.put(root, new Session(this, api, controller, root, remoteSettings));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            Log.w(TAG, "OOS15 unable to attach unified grid session", error);
        }
    }

    private static final class Session implements ViewTreeObserver.OnPreDrawListener {
        private static final int OOS15_PORTRAIT_ROWS = 6;
        private final Oos15UnifiedGrid ownerGrid;
        private final Api api;
        private final Object controller;
        private final FrameLayout root;
        private final ViewGroup containerArea;
        private final ViewGroup largeContainer;
        private final View viewPager;
        private final View pageIndicatorParent;
        private final View bottomArea;
        private final View editBtn;
        private final View moreBtn;
        private final View settingsBtn;
        private final TextView headerClockView;
        private final View statusBarContainer;
        private final LiquidGlassEngine.TiltTracker tiltTracker;
        private PanelSettings.LiquidGlass liquidGlass = PanelSettings.DEFAULT_LIQUID_GLASS;
        private PanelSettings.Extras extras = PanelSettings.DEFAULT_EXTRAS;
        private boolean clockTickerRunning;
        private boolean wasSettingsHidden, wasEditHidden, wasMoreHidden;
        private final Runnable clockTick = new Runnable() {
            @Override public void run() {
                if (closed || !clockTickerRunning || headerClockView == null || !extras.clockSeconds()) {
                    clockTickerRunning = false;
                    return;
                }
                updateClockSecondsText();
                long now = System.currentTimeMillis();
                long delay = Math.max(80L, 1000L - (now % 1000L) + 16L);
                headerClockView.postDelayed(this, delay);
            }
        };
        private final View customizerView;
        private final Object qsHost;
        private final Object stub;
        private final View stockBrightnessLayout;
        private final View stockVolumeLayout;
        private final ViewGroup stockMediaContainer;

        private final GridPreferences gridPreferences;
        private final TileGrid.Pager scroll;
        private final TileGrid grid;
        private final SharedPreferences settings;
        private final KeyguardManager keyguard;
        private final UserManager userManager;
        private final ViewTreeObserver observer;
        private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener;
        private final Runnable applySettings = this::loadSetting;
        private final FrameLayout.LayoutParams mountParams;
        private final int[] screenLoc = new int[2];

        private final Map<String, Oos15TileAdapter> tileSources = new LinkedHashMap<>();
        private Oos15MediaBridge mediaSource;
        private StockSliderSource brightnessSource;
        private StockSliderSource volumeSource;

        // Live per-row animation state mirrored from OOS15's QSPanelAnimatorManager
        private final float[] rowAlpha = new float[OOS15_PORTRAIT_ROWS];
        private final float[] rowScale = new float[OOS15_PORTRAIT_ROWS];
        private final float[] rowTransY = new float[OOS15_PORTRAIT_ROWS];
        private final boolean[] rowStateSeen = new boolean[OOS15_PORTRAIT_ROWS];
        private final List<PanelAnimation.RowPose> nativeRows = new ArrayList<>(OOS15_PORTRAIT_ROWS);
        private float openingCascade = 1f;

        private boolean active;
        private boolean closed;
        private boolean landscape;
        private boolean enabled = true;
        private boolean tilesDirty = true;
        private boolean lastEditingState;
        private boolean scrollBroughtToFront;
        private int lastTileHash;
        private int normalTop;
        private String lastGridStatus;

        private int origLargeAcc, origPagerAcc;
        private boolean origRootClipChildren, origRootClipPadding;

        Session(Oos15UnifiedGrid ownerGrid, Api api, Object controller, FrameLayout root, SharedPreferences settings)
                throws ReflectiveOperationException {
            this.ownerGrid = ownerGrid;
            this.api = api;
            this.controller = controller;
            this.root = root;
            this.settings = settings;

            Arrays.fill(rowAlpha, 1f);
            Arrays.fill(rowScale, 1f);
            Arrays.fill(rowTransY, 0f);

            ViewGroup ca = (ViewGroup) readField(api.fContainerArea, controller);
            containerArea = ca != null ? ca : root;
            largeContainer = (ViewGroup) readField(api.fLargeTileContainerView, controller);
            viewPager = (View) readField(api.fViewPager, controller);
            pageIndicatorParent = (View) readField(api.fPageIndicatorParent, controller);
            bottomArea = (View) readField(api.fBottomArea, controller);
            editBtn = (View) readField(api.fEditBtn, controller);
            moreBtn = (View) readField(api.fMoreBtn, controller);
            Object qeCtrl = readField(api.fQuickEntranceCtrl, controller);
            settingsBtn = qeCtrl != null ? (View) readField(api.fQeSettingsBtn, qeCtrl) : null;
            Object cv = qeCtrl != null ? readField(api.fQeClockView, qeCtrl) : null;
            headerClockView = cv instanceof TextView tv ? tv : null;
            statusBarContainer = (View) readField(api.fStatusBarContainer, controller);
            customizerView = (View) readField(api.fSeparateQSCustomizer, controller);
            stub = readField(api.fStub, controller);

            Object pageController = readField(api.fQsPageViewController, controller);
            qsHost = pageController != null ? readField(api.fPageQsHost, pageController) : null;

            stockBrightnessLayout = largeContainer != null ? (View) readField(api.fBrightnessContainer, largeContainer) : null;
            stockVolumeLayout = largeContainer != null ? (View) readField(api.fVolumeContainer, largeContainer) : null;
            stockMediaContainer = largeContainer != null ? (ViewGroup) readField(api.fMediaPanelContainer, largeContainer) : null;

            Context context = root.getContext();
            keyguard = context.getSystemService(KeyguardManager.class);
            userManager = context.getSystemService(UserManager.class);
            Context storage = context.createDeviceProtectedStorageContext();
            gridPreferences = new GridPreferences((storage != null ? storage : context)
                    .getSharedPreferences("astroresize.oos15.grid.v3", Context.MODE_PRIVATE));

            grid = new TileGrid(
                    context,
                    gridPreferences,
                    this::removeTileFromGrid,
                    api.resizeSpring,
                    null,
                    null,
                    this::isLockScreenShowing,
                    this::requestUnlock,
                    api.rootController.getClassLoader(),
                    root);
            grid.setProfile(new TileLayout(TileLayout.COLUMNS, OOS15_PORTRAIT_ROWS));

            scroll = new TileGrid.Pager(context);
            scroll.setId(View.generateViewId());
            scroll.addView(grid, new FrameLayout.LayoutParams(-1, -2));

            tiltTracker = new LiquidGlassEngine.TiltTracker(context, angle -> {
                if (!closed && active) {
                    grid.setGlassTiltAngle(angle);
                    syncBottomButtonsGlass();
                }
            });

            mountParams = new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.CENTER_HORIZONTAL);

            settingsListener = (prefs, key) -> {
                if (key == null || PanelSettings.ENABLED.equals(key) || PanelSettings.CASCADE.equals(key)
                        || PanelSettings.APPEARANCE.equals(key) || PanelSettings.WIDE_FOLDERS.equals(key)
                        || PanelSettings.LIQUID_GLASS.equals(key)
                        || PanelSettings.EXTRAS.equals(key)
                        || PanelSettings.BG_BLUR.equals(key)) {
                    root.post(applySettings);
                }
            };
            settings.registerOnSharedPreferenceChangeListener(settingsListener);

            observer = root.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
            loadSetting();
        }

        private static Object readField(Field f, Object target) {
            if (f == null || target == null) return null;
            try {
                return f.get(target);
            } catch (IllegalAccessException ignored) {
                return null;
            }
        }

        private float readExpandedFraction() {
            if (api.fExpandedFraction == null) return 1f;
            try {
                return api.fExpandedFraction.getFloat(controller);
            } catch (IllegalAccessException ignored) {
                return 1f;
            }
        }

        private boolean readIsTracking() {
            if (api.fIsTracking == null) return false;
            try {
                return api.fIsTracking.getBoolean(controller);
            } catch (IllegalAccessException ignored) {
                return false;
            }
        }

        void onMediaBackgroundRefreshed(Object mediaView) {
            if (active && liquidGlass.enabled() && mediaSource != null && mediaSource.wrapsMediaView(mediaView)) {
                mediaSource.reapplyGlassBackground();
            }
        }

        void setBrightnessMirror(boolean showing) {
            grid.setBrightnessMirrorActive(showing);
        }

        void onExpandingStarted() {
            if (!active) return;
            if (scroll.getVisibility() != View.VISIBLE) scroll.setVisibility(View.VISIBLE);
            if (root != null) WallpaperBackdropCache.checkWallpaperIdChanged(root.getContext());
            grid.setGlassBlurFraction(1f);
            syncBottomButtonsGlass();
        }

        void onCollapsed() {
            CouiFlashlightDetailOverlay.dismissActive();
            grid.setBrightnessMirrorActive(false);
            grid.setGlassBlurFraction(0f);
            scroll.setAlpha(0f);
            if (scroll.getVisibility() != View.INVISIBLE) scroll.setVisibility(View.INVISIBLE);
            syncBottomButtonsGlass();
        }

        boolean isExpandedOrOpening() {
            return root.isShown() && (readExpandedFraction() > 0.01f || isActuallyEditing());
        }

        boolean isActive() {
            return active;
        }

        boolean matchesLargeContainer(Object candidate) {
            return largeContainer == candidate;
        }

        boolean matchesRootWindow(View rootView) {
            return rootView != null && root.getRootView() == rootView;
        }

        void syncStockMediaPlaceholderState(float alpha, float scale) {
            if (stockMediaContainer == null) return;
            stockMediaContainer.setTransitionAlpha(alpha);
            stockMediaContainer.setScaleX(scale);
            stockMediaContainer.setScaleY(scale);
        }

        void syncStockMediaPlaceholderTransY(float transY) {
            if (stockMediaContainer == null || largeContainer == null) return;
            stockMediaContainer.setTranslationY(transY - largeContainer.getTranslationY());
        }

        void onSpringsReleased() {
            Arrays.fill(rowTransY, 0f);
            if (active && !isActuallyEditing()) {
                scroll.setTranslationY(containerArea.getTranslationY());
                applyLiveRowPoses();
            }
        }

        void onLargeRowState(int subIndex, float alpha, float scale) {
            float a = clamp(alpha, 0f, 1f);
            float s = clamp(scale, 0.05f, 1.5f);
            if (subIndex == 0) {
                rowAlpha[0] = a;
                rowScale[0] = s;
                rowStateSeen[0] = true;
            } else if (subIndex == 1) {
                rowAlpha[1] = rowAlpha[2] = a;
                rowScale[1] = rowScale[2] = s;
                rowStateSeen[1] = rowStateSeen[2] = true;
            }
            if (active && !isActuallyEditing()) applyLiveRowPoses();
        }

        void onLargeRowTranslation(int subIndex, float transY) {
            if (subIndex == 0) {
                rowTransY[0] = transY;
            } else if (subIndex == 1) {
                rowTransY[1] = rowTransY[2] = transY;
            }
            if (active && !isActuallyEditing()) applyLiveRowPoses();
        }

        void onSmallRowState(int subIndex, float alpha, float scale) {
            int r = 3 + subIndex;
            if (r >= 3 && r < OOS15_PORTRAIT_ROWS) {
                rowAlpha[r] = clamp(alpha, 0f, 1f);
                rowScale[r] = clamp(scale, 0.05f, 1.5f);
                rowStateSeen[r] = true;
                if (active && !isActuallyEditing()) applyLiveRowPoses();
            }
        }

        void onSmallRowTranslation(int subIndex, float transY) {
            int r = 3 + subIndex;
            if (r >= 3 && r < OOS15_PORTRAIT_ROWS) {
                rowTransY[r] = transY;
                if (active && !isActuallyEditing()) applyLiveRowPoses();
            }
        }

        private void applyLiveRowPoses() {
            float expFrac = clamp(readExpandedFraction(), 0f, 1f);
            boolean rootShown = root.isShown();
            float rootAlpha = root.getAlpha();
            boolean tracking = readIsTracking();
            float cAlpha = containerArea.getVisibility() == View.VISIBLE ? containerArea.getAlpha() : 0f;
            boolean openingNow = rootShown && isUserUnlocked()
                    && (expFrac > 0.0001f || tracking || cAlpha > 0.001f)
                    && rootAlpha > 0.001f;

            if (!openingNow) {
                grid.setGlassBlurFraction(0f);
                scroll.setAlpha(0f);
                scroll.setTranslationY(0f);
                if (scroll.getVisibility() != View.INVISIBLE) scroll.setVisibility(View.INVISIBLE);
                Arrays.fill(rowTransY, 0f);
                grid.settleVerticalRows();
                return;
            }

            if (scroll.getVisibility() != View.VISIBLE) scroll.setVisibility(View.VISIBLE);

            float liveBaseTrans = largeContainer != null ? largeContainer.getTranslationY() : rowTransY[0];
            float statusTrans = statusBarContainer != null ? statusBarContainer.getTranslationY() : liveBaseTrans;
            float containerTrans = containerArea.getTranslationY();

            // Mirror horizontal swipe (Control Centre <-> Notification Panel) 1:1 with native containerArea!
            float containerTransX = containerArea.getTranslationX();
            float rootTransX = root.getTranslationX();
            scroll.setTranslationX(containerTransX);
            float screenW = Math.max(1f, root.getWidth());
            float hVisibility = clamp(1f - Math.abs(containerTransX + rootTransX) / (screenW * 0.75f), 0f, 1f);

            float boostedExp = clamp(expFrac * 1.45f, 0f, 1f);
            float baseAlpha = expFrac >= 0.96f ? Math.max(cAlpha, hVisibility * 0.95f) : Math.max(cAlpha, boostedExp);
            float smoothAlpha = clamp(baseAlpha * rootAlpha * hVisibility, 0f, 1f);
            // FRAME-0 PERMANENT LIQUID GLASS: instant 1.0f from the very first pixel of swipe!
            float glassFrac = hVisibility > 0.02f ? 1.0f : 0f;
            scroll.setAlpha(smoothAlpha);
            scroll.setScaleX(containerArea.getScaleX());
            scroll.setScaleY(containerArea.getScaleY());
            grid.setGlassBlurFraction(glassFrac);

            boolean springsAtRest = Math.abs(liveBaseTrans) < 0.5f && Math.abs(statusTrans) < 0.5f;
            boolean resting = !tracking
                    && expFrac >= 0.995f
                    && springsAtRest
                    && Math.abs(containerTrans) < 0.5f;

            if (resting) {
                Arrays.fill(rowTransY, 0f);
                scroll.setTranslationY(0f);
                grid.settleVerticalRows();
                scroll.onVerticalPoseChanged();
                return;
            }

            nativeRows.clear();
            if (expFrac < 0.995f) {
                // Unified smooth open/close cascade: eliminates the bottom-row lower offset & snap jump!
                float inv = 1f - expFrac;
                float smoothInv = inv * inv * (3f - 2f * inv);
                float baseOffset = -dp(26) * smoothInv + containerTrans;
                scroll.setTranslationY(baseOffset);
                float cascadeScale = 0.88f + 0.12f * (1f - smoothInv);
                float stepLag = dp(10) * smoothInv * openingCascade;
                for (int r = 0; r < OOS15_PORTRAIT_ROWS; r++) {
                    float rowA = clamp(Math.max(expFrac * 0.72f, (expFrac - r * 0.008f) / Math.max(0.20f, 1f - r * 0.008f)), 0f, 1f);
                    float rowS = clamp(cascadeScale - r * 0.008f * smoothInv * openingCascade, 0.78f, 1f);
                    float rowOff = r * stepLag;
                    nativeRows.add(new PanelAnimation.RowPose(rowA, rowS, rowOff, 0.5f));
                }
            } else {
                // Fully expanded overscroll bounce: follow native OOS15 spring chain smoothly
                rowTransY[0] = liveBaseTrans;
                scroll.setTranslationY(liveBaseTrans + containerTrans);
                for (int r = 0; r < OOS15_PORTRAIT_ROWS; r++) {
                    float rawOffset = rowTransY[r] - liveBaseTrans;
                    if (liveBaseTrans > 0.5f && rawOffset < 0f) rawOffset = 0f;
                    if (Math.abs(liveBaseTrans) < 0.5f) rawOffset = 0f;
                    nativeRows.add(new PanelAnimation.RowPose(1f, 1f, rawOffset, 0.5f));
                }
            }
            grid.mirrorVerticalRows(nativeRows, 1f);
            scroll.onVerticalPoseChanged();
        }

        private boolean allRowsAlphaAndScaleRest() {
            for (int r = 0; r < OOS15_PORTRAIT_ROWS; r++) {
                if (!rowStateSeen[r]) continue;
                if (rowAlpha[r] < 0.99f || Math.abs(rowScale[r] - 1f) > 0.01f) {
                    return false;
                }
            }
            return true;
        }

        private static float clamp(float val, float min, float max) {
            return Math.max(min, Math.min(max, val));
        }

        private void loadSetting() {
            if (closed) return;
            boolean prevEnabled = enabled;
            try {
                enabled = !settings.contains(PanelSettings.ENABLED)
                        || settings.getBoolean(PanelSettings.ENABLED, true);
                openingCascade = Math.max(0, Math.min(200, settings.getInt(PanelSettings.CASCADE, 100))) / 100f;
                grid.setAppearance(PanelSettings.readAppearance(settings));
                grid.setWideFolders(settings.getBoolean(PanelSettings.WIDE_FOLDERS, false));
                liquidGlass = PanelSettings.readLiquidGlass(settings);
                extras = PanelSettings.readExtras(settings);
                ownerGrid.slidersGlassActive = enabled && liquidGlass.enabled() && liquidGlass.slidersGlass();
                ownerGrid.updateBgBlurConfig(PanelSettings.readBackgroundBlur(settings));
                grid.setLiquidGlass(liquidGlass);
                if (brightnessSource != null) brightnessSource.setShowPercentage(extras.sliderPercentage());
                if (volumeSource != null) volumeSource.setShowPercentage(extras.sliderPercentage());
                syncBottomButtonsGlass();
                syncChromeExtras(root.isShown() && readExpandedFraction() > 0.05f);
            } catch (RuntimeException error) {
                Log.w(TAG, "Unable to read AstroResize settings", error);
            }
            if (!enabled) {
                deactivate();
            } else if (!prevEnabled) {
                tilesDirty = true;
                lastTileHash = 0;
            }
            root.invalidate();
        }

        void markTilesDirty() {
            tilesDirty = true;
            root.invalidate();
        }

        boolean ownsCustomizer(Object customizer) {
            return customizer != null && customizer == customizerView;
        }

        private boolean isActuallyEditing() {
            if (customizerView == null) return false;
            try {
                boolean shown = api.fCustIsShown != null && api.fCustIsShown.getBoolean(customizerView);
                boolean closing = api.fCustClosing != null && api.fCustClosing.getBoolean(customizerView);
                if (closing) return false;
                if (shown) return true;
                return api.rvcIsCustomizing != null && (boolean) api.rvcIsCustomizing.invoke(controller);
            } catch (Throwable ignored) {
                return false;
            }
        }

        private boolean isUserUnlocked() {
            try {
                boolean unlocked = userManager == null || userManager.isUserUnlocked();
                if (unlocked) ownerGrid.anyUserUnlocked = true;
                return unlocked;
            } catch (Throwable ignored) {
                return false;
            }
        }

        @Override public boolean onPreDraw() {
            if (closed) return true;
            try {
                if (!isUserUnlocked()) {
                    deactivate();
                    return true;
                }
                boolean disabled = api.fQsDisabled != null && api.fQsDisabled.getBoolean(controller);
                if (!enabled || disabled || largeContainer == null || viewPager == null || qsHost == null) {
                    deactivate();
                    return true;
                }

                boolean landscapeNow = root.getResources().getConfiguration().orientation
                        == Configuration.ORIENTATION_LANDSCAPE;
                if (landscape != landscapeNow) {
                    deactivate();
                    normalTop = 0;
                    landscape = landscapeNow;
                    grid.setProfile(landscape
                            ? new TileLayout(6, 4)
                            : new TileLayout(TileLayout.COLUMNS, OOS15_PORTRAIT_ROWS));
                    scroll.resetPosition();
                }

                syncSources();
                if (!grid.hasTiles()) {
                    deactivate();
                    return true;
                }

                boolean editing = isActuallyEditing();
                boolean locked = isLockScreenShowing();

                int top;
                int bottom;
                if (editing && customizerView != null) {
                    View headerArea = (View) readField(api.fCustHeaderArea, customizerView);
                    View bottomBg = (View) readField(api.fCustBottomBg, customizerView);
                    View rvBottom = (View) readField(api.fCustRvBottom, customizerView);

                    int headerBottom = (headerArea != null && headerArea.getHeight() > 0)
                            ? layoutBottomWithinRoot(headerArea) : dp(84);

                    // Measure strictly above the bottom drawer sheet (mBottomBg / mRecyclerViewBottom)
                    // so our grid NEVER overlaps or intercepts touches on the bottom new-tiles drawer!
                    int drawerTop = root.getHeight() - dp(260);
                    int bgTop = (bottomBg != null && bottomBg.getHeight() > 0)
                            ? layoutTopWithinRoot(bottomBg) : -1;
                    int rvTop = (rvBottom != null && rvBottom.getHeight() > 0)
                            ? layoutTopWithinRoot(rvBottom) : -1;
                    if (bgTop > headerBottom && rvTop > headerBottom) {
                        drawerTop = Math.min(bgTop, rvTop);
                    } else if (bgTop > headerBottom) {
                        drawerTop = bgTop;
                    } else if (rvTop > headerBottom) {
                        drawerTop = rvTop;
                    }

                    top = headerBottom + dp(4);
                    bottom = Math.max(top + dp(140), drawerTop - dp(8));
                } else {
                    int measuredTop = layoutTopWithinRoot(largeContainer);
                    if (measuredTop > 0 && largeContainer.getHeight() > 0) {
                        normalTop = measuredTop;
                    }
                    top = normalTop > 0 ? normalTop : dp(96);
                    int bottomAreaTop = (bottomArea != null && bottomArea.getHeight() > 0)
                            ? layoutTopWithinRoot(bottomArea) : (root.getHeight() - dp(80));
                    bottom = Math.min(root.getHeight() - dp(24), bottomAreaTop - dp(8));
                }

                if (bottom - top < dp(120)) {
                    return true;
                }

                int padH = Math.max(dp(4), largeContainer.getPaddingLeft() - dp(8));
                int width = Math.max(1, root.getWidth() - 2 * padH);
                int viewportHeight = bottom - top;

                scroll.setViewportHeight(viewportHeight);

                if (mountParams.topMargin != top || mountParams.height != viewportHeight || mountParams.width != width) {
                    mountParams.topMargin = top;
                    mountParams.height = viewportHeight;
                    mountParams.width = width;
                    if (active) scroll.setLayoutParams(mountParams);
                }

                grid.setLocked(locked);
                grid.setTileNames(!extras.hideTileLabels());
                grid.setEditing(editing && !landscape && !locked);
                activate();
                syncEditModeChrome(editing);
                syncScrollZOrder(editing);

                if (editing) {
                    scroll.setVisibility(View.VISIBLE);
                    grid.setBrightnessMirrorActive(false);
                    grid.setGlassBlurFraction(1f);
                    grid.settleVerticalRows();
                    scroll.setAlpha(1f);
                    scroll.setTranslationY(0f);
                    scroll.setScaleX(1f);
                    scroll.setScaleY(1f);
                } else {
                    applyLiveRowPoses();
                }

                boolean visible = root.isShown() && (editing || (containerArea.isShown() && readExpandedFraction() > 0.005f));
                grid.setListening(visible);
                tiltTracker.setActive(visible && !editing && liquidGlass.enabled() && liquidGlass.edgeLighting() && liquidGlass.tiltReactive() && !liquidGlass.lowPerformanceMode());
                syncBottomButtonsGlass();
                syncChromeExtras(visible && !editing);
                reportStatus(editing ? "editing" : "active");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Log.w(TAG, "OOS15 unified grid switching back to stock", error);
                close();
            }
            return true;
        }

        private void syncScrollZOrder(boolean editing) {
            if (!active || scroll.getParent() != root) return;
            if (editing) {
                if (!scrollBroughtToFront) {
                    scroll.bringToFront();
                    scrollBroughtToFront = true;
                }
            } else if (scrollBroughtToFront) {
                int targetIdx = normalScrollIndex();
                if (root.indexOfChild(scroll) != targetIdx) {
                    root.removeView(scroll);
                    root.addView(scroll, Math.min(targetIdx, root.getChildCount()), mountParams);
                }
                scrollBroughtToFront = false;
            }
        }

        private int normalScrollIndex() {
            int caIdx = root.indexOfChild(containerArea);
            if (caIdx >= 0) return caIdx + 1;
            int baIdx = bottomArea != null ? root.indexOfChild(bottomArea) : -1;
            if (baIdx >= 0) return baIdx;
            int custIdx = customizerView != null ? root.indexOfChild(customizerView) : -1;
            if (custIdx >= 0) return custIdx;
            return root.getChildCount();
        }

        private void syncSources() throws ReflectiveOperationException {
            @SuppressWarnings("unchecked")
            Collection<Object> rawTiles = (Collection<Object>) api.hostGetTiles.invoke(qsHost);
            if (rawTiles == null) return;

            int hash = rawTiles.size();
            for (Object t : rawTiles) {
                if (t != null) hash = 31 * hash + System.identityHashCode(t);
            }
            if (!tilesDirty && hash == lastTileHash && mediaSource != null && grid.hasTiles()) {
                return;
            }
            tilesDirty = false;
            lastTileHash = hash;

            Context ctx = containerArea.getContext();
            if (mediaSource == null) {
                mediaSource = Oos15MediaBridge.create(api.rootController.getClassLoader(), ctx, stockMediaContainer);
            }
            if (brightnessSource == null && stockBrightnessLayout != null) {
                brightnessSource = new StockSliderSource(ctx, stockBrightnessLayout, true, this::setBrightnessMirror);
                brightnessSource.setShowPercentage(extras.sliderPercentage());
            }
            if (volumeSource == null && stockVolumeLayout != null) {
                volumeSource = new StockSliderSource(ctx, stockVolumeLayout, false, null);
                volumeSource.setShowPercentage(extras.sliderPercentage());
            }

            Map<String, Oos15TileAdapter> nextMap = new LinkedHashMap<>();
            List<TileSource> ordered = new ArrayList<>();

            List<Object> tileList = new ArrayList<>();
            for (Object t : rawTiles) {
                if (t != null) tileList.add(t);
            }

            for (int i = 0; i < Math.min(2, tileList.size()); i++) {
                TileSource ts = wrapTile(tileList.get(i), ctx, nextMap, true);
                if (ts != null) ordered.add(ts);
            }
            if (mediaSource != null) ordered.add(mediaSource);
            if (brightnessSource != null) ordered.add(brightnessSource);
            if (volumeSource != null) ordered.add(volumeSource);
            for (int i = 2; i < tileList.size(); i++) {
                TileSource ts = wrapTile(tileList.get(i), ctx, nextMap, false);
                if (ts != null) ordered.add(ts);
            }

            tileSources.clear();
            tileSources.putAll(nextMap);
            grid.submit(ordered);
        }

        private TileSource wrapTile(Object qsTile, Context ctx, Map<String, Oos15TileAdapter> out, boolean defaultWide)
                throws ReflectiveOperationException {
            Object specObj = api.qsTileGetTileSpec.invoke(qsTile);
            if (specObj == null) return null;
            String spec = specObj.toString();
            Oos15TileAdapter existing = tileSources.get(spec);
            Oos15TileAdapter adapter = (existing != null && existing.wraps(qsTile))
                    ? existing
                    : new Oos15TileAdapter(api.tileApi, spec, ctx, qsTile, defaultWide);
            out.put(spec, adapter);
            return adapter;
        }

        private void syncEditModeChrome(boolean editing) {
            if (customizerView == null) return;
            try {
                View rvHighlight = (View) readField(api.fCustRvHighlight, customizerView);
                View rvTop = (View) readField(api.fCustRvTop, customizerView);
                View indTop = (View) readField(api.fCustIndicatorTop, customizerView);
                View dragTip = (View) readField(api.fCustDragTip, customizerView);
                View countTip = (View) readField(api.fCustTileCountTip, customizerView);

                if (editing || active) {
                    if (rvHighlight != null) rvHighlight.setVisibility(View.INVISIBLE);
                    if (rvTop != null) rvTop.setVisibility(View.INVISIBLE);
                    if (indTop != null) indTop.setVisibility(View.INVISIBLE);
                    if (dragTip != null) dragTip.setVisibility(View.INVISIBLE);
                    if (countTip != null) countTip.setVisibility(View.INVISIBLE);
                } else if (lastEditingState) {
                    if (rvHighlight != null) rvHighlight.setVisibility(View.VISIBLE);
                    if (rvTop != null) rvTop.setVisibility(View.VISIBLE);
                    if (indTop != null) indTop.setVisibility(View.VISIBLE);
                    if (dragTip != null) dragTip.setVisibility(View.VISIBLE);
                    if (countTip != null) countTip.setVisibility(View.VISIBLE);
                }
                lastEditingState = editing;
            } catch (RuntimeException ignored) {
            }
        }

        void onBottomDrawerTileTapped(Object tileInfo, Object editType) {
            if (!active || editType == null || !"BOTTOM".equals(editType.toString()) || tileInfo == null) {
                return;
            }
            try {
                String spec = resolveTileInfoSpec(tileInfo);
                if (spec == null || spec.isEmpty()) return;
                @SuppressWarnings("unchecked")
                Collection<Object> current = (Collection<Object>) api.hostGetTiles.invoke(qsHost);
                List<String> before = new ArrayList<>();
                List<String> after = new ArrayList<>();
                for (Object t : current) {
                    if (t == null) continue;
                    String s = api.qsTileGetTileSpec.invoke(t).toString();
                    before.add(s);
                    after.add(s);
                }
                if (!after.contains(spec)) {
                    after.add(spec);
                    api.hostChangeTilesByUser.invoke(qsHost, before, after);
                    tilesDirty = true;
                    lastTileHash = 0;
                    root.post(() -> {
                        if (!closed && active) {
                            try {
                                syncSources();
                                root.invalidate();
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                }
            } catch (Throwable error) {
                Log.w(TAG, "OOS15 onBottomDrawerTileTapped failed", error);
            }
        }

        private void removeTileFromGrid(String spec) {
            if (!active || spec == null || isLockScreenShowing()) return;
            try {
                @SuppressWarnings("unchecked")
                Collection<Object> current = (Collection<Object>) api.hostGetTiles.invoke(qsHost);
                List<String> before = new ArrayList<>();
                List<String> after = new ArrayList<>();
                for (Object t : current) {
                    if (t == null) continue;
                    String s = api.qsTileGetTileSpec.invoke(t).toString();
                    before.add(s);
                    if (!s.equals(spec)) after.add(s);
                }
                if (after.size() < before.size()) {
                    api.hostChangeTilesByUser.invoke(qsHost, before, after);
                    syncRemovedTileWithCustomizer(spec);
                    tilesDirty = true;
                    lastTileHash = 0;
                    root.invalidate();
                }
            } catch (Throwable error) {
                Log.w(TAG, "OOS15 removeTileFromGrid failed", error);
            }
        }

        private void syncRemovedTileWithCustomizer(String spec) {
            if (customizerView == null) return;
            try {
                Object hlAdapter = readField(api.fCustAdapterHighlight, customizerView);
                Object topAdapter = readField(api.fCustAdapterTop, customizerView);
                Object botAdapter = readField(api.fCustAdapterBottom, customizerView);
                Object removedInfo = removeSpecFromAdapter(topAdapter, spec);
                if (removedInfo == null) removedInfo = removeSpecFromAdapter(hlAdapter, spec);
                if (removedInfo != null && botAdapter != null) {
                    Method addTile = botAdapter.getClass().getMethod("addTile",
                            removedInfo.getClass(), int.class);
                    addTile.invoke(botAdapter, removedInfo, 0);
                }
            } catch (Throwable ignored) {
            }
        }

        private Object removeSpecFromAdapter(Object adapter, String spec) {
            if (adapter == null) return null;
            try {
                Method getTiles = adapter.getClass().getMethod("getTiles");
                @SuppressWarnings("unchecked")
                List<Object> list = (List<Object>) getTiles.invoke(adapter);
                if (list == null) return null;
                for (int i = 0; i < list.size(); i++) {
                    Object info = list.get(i);
                    if (info != null && spec.equals(resolveTileInfoSpec(info))) {
                        Method removeTile = adapter.getClass().getMethod("removeTile", int.class);
                        removeTile.invoke(adapter, i);
                        return info;
                    }
                }
            } catch (Throwable ignored) {
            }
            return null;
        }

        private String resolveTileInfoSpec(Object tileInfo) {
            if (tileInfo == null) return null;
            try {
                Method getSpec = tileInfo.getClass().getMethod("getSpec");
                Object val = getSpec.invoke(tileInfo);
                if (val != null && !val.toString().isEmpty()) return val.toString();
            } catch (Throwable ignored) {
            }
            try {
                Method getState = tileInfo.getClass().getMethod("getState");
                Object state = getState.invoke(tileInfo);
                if (state != null) {
                    Field f = state.getClass().getField("spec");
                    Object val = f.get(state);
                    if (val != null && !val.toString().isEmpty()) return val.toString();
                }
            } catch (Throwable ignored) {
            }
            return null;
        }

        private void activate() {
            if (!active) {
                origLargeAcc = largeContainer.getImportantForAccessibility();
                origPagerAcc = viewPager.getImportantForAccessibility();
                origRootClipChildren = root.getClipChildren();
                origRootClipPadding = root.getClipToPadding();
                root.setClipChildren(false);
                root.setClipToPadding(false);
                if (scroll.getParent() instanceof ViewGroup oldParent) {
                    oldParent.removeView(scroll);
                }
                int idx = Math.min(normalScrollIndex(), root.getChildCount());
                root.addView(scroll, idx, mountParams);
                scrollBroughtToFront = false;

                largeContainer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                viewPager.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                active = true;
                Log.i(TAG, "AstroResize OOS15 unified TileGrid v10 mounted on root");
            }
            // Keep stock containers View.VISIBLE with alpha=0f so QSPanelAnimatorManager.initSpringListener()
            // NEVER skips largeContainer or viewPager during overscroll spring rebound!
            if (largeContainer.getVisibility() == View.INVISIBLE) largeContainer.setVisibility(View.VISIBLE);
            if (viewPager.getVisibility() == View.INVISIBLE) viewPager.setVisibility(View.VISIBLE);
            if (largeContainer.getAlpha() != 0f) largeContainer.setAlpha(0f);
            if (viewPager.getAlpha() != 0f) viewPager.setAlpha(0f);
            if (pageIndicatorParent != null) {
                if (pageIndicatorParent.getVisibility() == View.INVISIBLE) pageIndicatorParent.setVisibility(View.VISIBLE);
                if (pageIndicatorParent.getAlpha() != 0f) pageIndicatorParent.setAlpha(0f);
            }
        }

        private void syncBottomButtonsGlass() {
            boolean dark = (root.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            PanelSettings.LiquidGlass effective = active ? liquidGlass : PanelSettings.DEFAULT_LIQUID_GLASS;
            PanelSettings.LiquidGlass editGlass = extras.hideEditBtn() ? PanelSettings.DEFAULT_LIQUID_GLASS : effective;
            PanelSettings.LiquidGlass moreGlass = extras.hideMoreBtn() ? PanelSettings.DEFAULT_LIQUID_GLASS : effective;
            PanelSettings.LiquidGlass settingsGlass = extras.hideSettingsBtn() ? PanelSettings.DEFAULT_LIQUID_GLASS : effective;
            float btnFrac = (active && root.isShown() && (readExpandedFraction() > 0.0001f || readIsTracking() || root.getAlpha() > 0.002f)) ? 1f : 0f;
            LiquidGlassEngine.StandaloneGlassDecorator.apply(editBtn, editGlass, tiltTracker.currentAngle(), dark, btnFrac);
            LiquidGlassEngine.StandaloneGlassDecorator.apply(moreBtn, moreGlass, tiltTracker.currentAngle(), dark, btnFrac);
            LiquidGlassEngine.StandaloneGlassDecorator.apply(settingsBtn, settingsGlass, tiltTracker.currentAngle(), dark, btnFrac);

            boolean forceBlack = active && liquidGlass.enabled() && liquidGlass.blackIconsAndFont();
            applyChromeInk(editBtn, forceBlack);
            applyChromeInk(moreBtn, forceBlack);
            applyChromeInk(settingsBtn, forceBlack);
            if (headerClockView != null) {
                if (forceBlack) headerClockView.setTextColor(0xFF121418);
                else headerClockView.setTextColor(dark ? Color.WHITE : 0xFF121418);
            }
        }

        private static void applyChromeInk(View view, boolean forceBlack) {
            if (view == null) return;
            if (view instanceof android.widget.ImageView iv) {
                if (forceBlack) iv.setColorFilter(0xFF121418, android.graphics.PorterDuff.Mode.SRC_IN);
                else iv.clearColorFilter();
            } else if (view instanceof TextView tv) {
                if (forceBlack) tv.setTextColor(0xFF121418);
            }
            if (view instanceof ViewGroup vg) {
                for (int i = 0; i < vg.getChildCount(); i++) {
                    applyChromeInk(vg.getChildAt(i), forceBlack);
                }
            }
        }

        private void syncChromeExtras(boolean visiblePanel) {
            if (settingsBtn != null) {
                if (active && extras.hideSettingsBtn()) {
                    if (settingsBtn.getVisibility() != View.GONE) settingsBtn.setVisibility(View.GONE);
                    wasSettingsHidden = true;
                } else if (wasSettingsHidden) {
                    settingsBtn.setVisibility(View.VISIBLE);
                    wasSettingsHidden = false;
                }
            }
            if (editBtn != null) {
                if (active && extras.hideEditBtn()) {
                    if (editBtn.getVisibility() != View.INVISIBLE) editBtn.setVisibility(View.INVISIBLE);
                    wasEditHidden = true;
                } else if (wasEditHidden) {
                    editBtn.setVisibility(View.VISIBLE);
                    wasEditHidden = false;
                }
            }
            if (moreBtn != null) {
                if (active && extras.hideMoreBtn()) {
                    if (moreBtn.getVisibility() != View.INVISIBLE) moreBtn.setVisibility(View.INVISIBLE);
                    wasMoreHidden = true;
                } else if (wasMoreHidden) {
                    moreBtn.setVisibility(View.VISIBLE);
                    wasMoreHidden = false;
                }
            }
            if (headerClockView != null) {
                boolean wantSeconds = active && visiblePanel && extras.clockSeconds();
                if (wantSeconds) {
                    if (!clockTickerRunning) {
                        clockTickerRunning = true;
                        headerClockView.removeCallbacks(clockTick);
                        updateClockSecondsText();
                        headerClockView.post(clockTick);
                    }
                } else if (clockTickerRunning) {
                    clockTickerRunning = false;
                    headerClockView.removeCallbacks(clockTick);
                    restoreClockWithoutSeconds();
                }
            }
        }

        private void updateClockSecondsText() {
            if (headerClockView == null) return;
            boolean is24 = DateFormat.is24HourFormat(headerClockView.getContext());
            SimpleDateFormat fmt = new SimpleDateFormat(is24 ? "HH:mm:ss" : "h:mm:ss", Locale.getDefault());
            String text = fmt.format(new Date());
            if (!text.equals(headerClockView.getText().toString())) {
                headerClockView.setText(text);
            }
        }

        private void restoreClockWithoutSeconds() {
            if (headerClockView == null) return;
            boolean is24 = DateFormat.is24HourFormat(headerClockView.getContext());
            SimpleDateFormat fmt = new SimpleDateFormat(is24 ? "HH:mm" : "h:mm", Locale.getDefault());
            headerClockView.setText(fmt.format(new Date()));
        }

        private void deactivate() {
            LiquidGlassEngine.setEditModePaused(false);
            tiltTracker.setActive(false);
            ownerGrid.slidersGlassActive = false;
            if (!active) return;
            active = false;
            syncBottomButtonsGlass();
            syncChromeExtras(false);
            scrollBroughtToFront = false;
            syncEditModeChrome(false);
            grid.setEditing(false);
            grid.setListening(false);
            grid.settleVerticalRows();

            grid.submit(List.of());
            if (mediaSource != null) mediaSource.restoreToStock();
            if (brightnessSource != null) brightnessSource.restoreToStock();
            if (volumeSource != null) volumeSource.restoreToStock();
            tileSources.clear();
            mediaSource = null;
            brightnessSource = null;
            volumeSource = null;
            lastTileHash = 0;
            tilesDirty = true;

            if (scroll.getParent() == root) root.removeView(scroll);
            root.setClipChildren(origRootClipChildren);
            root.setClipToPadding(origRootClipPadding);

            largeContainer.setImportantForAccessibility(origLargeAcc);
            viewPager.setImportantForAccessibility(origPagerAcc);
            largeContainer.setAlpha(1f);
            viewPager.setAlpha(1f);
            if (pageIndicatorParent != null) pageIndicatorParent.setAlpha(1f);

            resetStockSliderAndMediaState();
            largeContainer.forceLayout();
            largeContainer.requestLayout();
            containerArea.requestLayout();
            root.requestLayout();
            largeContainer.post(() -> {
                if (!active && !closed) {
                    resetStockSliderAndMediaState();
                    largeContainer.forceLayout();
                    largeContainer.requestLayout();
                    largeContainer.invalidate();
                }
            });
            reportStatus("stock");
        }

        private void resetStockSliderAndMediaState() {
            for (View v : new View[]{stockBrightnessLayout, stockVolumeLayout, stockMediaContainer}) {
                if (v == null) continue;
                v.setTranslationX(0f);
                v.setTranslationY(0f);
                v.setRotation(0f);
                v.setScaleX(1f);
                v.setScaleY(1f);
                v.setAlpha(1f);
                v.setTransitionAlpha(1f);
                v.setVisibility(View.VISIBLE);
                v.resetPivot();
                v.forceLayout();
                v.requestLayout();
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
            settings.unregisterOnSharedPreferenceChangeListener(settingsListener);
            root.removeCallbacks(applySettings);
            deactivate();
            scroll.resetPosition();
            grid.dispose();
        }

        void resetPageWhenCollapsed() {
            if (active && !root.isShown()) {
                scroll.resetPosition();
            }
        }

        private boolean isTouchInsideInteractiveControl(MotionEvent event) {
            if (event == null) return false;
            float rx = event.getRawX();
            float ry = event.getRawY();
            if (isPointInsideView(stockBrightnessLayout, rx, ry)) return true;
            if (isPointInsideView(stockVolumeLayout, rx, ry)) return true;
            return false;
        }

        private boolean isPointInsideView(View v, float rawX, float rawY) {
            if (v == null || !v.isShown() || v.getWidth() <= 0 || v.getHeight() <= 0) return false;
            v.getLocationOnScreen(screenLoc);
            return rawX >= screenLoc[0] && rawX <= screenLoc[0] + v.getWidth()
                    && rawY >= screenLoc[1] && rawY <= screenLoc[1] + v.getHeight();
        }

        boolean shouldBlockParentIntercept(Object owner, MotionEvent event) {
            if (!active || !root.isShown()) return false;
            if (owner == root || (owner instanceof ViewGroup parent && isUnder(parent))) {
                return shouldBlockTouchHandler(event);
            }
            return false;
        }

        boolean shouldBlockTouchHandler(MotionEvent event) {
            if (!active || !root.isShown()) return false;
            if (isActuallyEditing()) return true;
            if (isTouchInsideInteractiveControl(event)) return true;
            return grid.hasFolderTouch(event) || scroll.wantsPageSwipe(event);
        }

        private boolean isUnder(ViewGroup ancestor) {
            for (var parent = root.getParent(); parent != null; parent = parent.getParent()) {
                if (parent == ancestor) return true;
            }
            return false;
        }

        private boolean isLockScreenShowing() {
            return keyguard != null && (keyguard.isKeyguardLocked() || keyguard.isDeviceLocked());
        }

        private void requestUnlock() {
            if (!active || closed || !isLockScreenShowing() || api.stubUnlock == null || stub == null) return;
            try {
                api.stubUnlock.invoke(stub, (Runnable) () -> {});
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }

        private int layoutTopWithinRoot(View view) {
            int top = 0;
            View cur = view;
            while (cur != null && cur != root) {
                top += cur.getTop();
                if (cur.getParent() instanceof View parent) {
                    cur = parent;
                } else {
                    break;
                }
            }
            return top;
        }

        private int layoutBottomWithinRoot(View view) {
            return layoutTopWithinRoot(view) + view.getHeight();
        }

        private int dp(int value) {
            return Math.round(root.getResources().getDisplayMetrics().density * value);
        }

        private void reportStatus(String status) {
            if (status.equals(lastGridStatus)) return;
            lastGridStatus = status;
            Log.i(TAG, "AstroResize OOS15 grid status: " + status);
        }
    }

    static final class StockSliderSource implements TileSource {
        private final Context context;
        private final View stockSlider;
        private final boolean brightness;
        private final Consumer<Boolean> dragStateListener;
        private ViewGroup originalParent;
        private ViewGroup.LayoutParams originalParams;
        private int originalIndex;
        private boolean showPercentage;
        private SliderWrapper activeWrapper;

        StockSliderSource(Context context, View stockSlider, boolean brightness, Consumer<Boolean> dragStateListener) {
            this.context = context;
            this.stockSlider = stockSlider;
            this.brightness = brightness;
            this.dragStateListener = dragStateListener;
        }

        void setShowPercentage(boolean show) {
            showPercentage = show;
            if (activeWrapper != null) activeWrapper.setShowPercentage(show);
        }

        @Override public String id() { return SystemControls.SLIDER_SPEC + (brightness ? "/brightness" : "/volume"); }
        @Override public TileLayout.Span defaultSize() { return TileLayout.Span.TALL; }
        @Override public TileLayout.Span allowedSize(TileLayout.Span proposed) {
            if (proposed.columns() < 2) return TileLayout.Span.TALL;
            return proposed.rows() == 1 ? TileLayout.Span.WIDE : TileLayout.Span.LARGE;
        }
        @Override public List<TileLayout.Span> resizeSizes() {
            return List.of(TileLayout.Span.TALL, TileLayout.Span.LARGE, TileLayout.Span.WIDE);
        }
        @Override public boolean removable() { return false; }
        @Override public boolean nativeTouch(TileLayout.Span span) { return true; }
        @Override public boolean nativeTouchOnKeyguard() { return brightness; }
        @Override public boolean reuseViewOnResize() { return true; }

        @Override public View createView(TileLayout.Span span) {
            if (stockSlider == null) return null;
            if (stockSlider.getParent() instanceof ViewGroup parent && !(parent instanceof SliderWrapper)) {
                originalParent = parent;
                originalParams = stockSlider.getLayoutParams();
                originalIndex = parent.indexOfChild(stockSlider);
                parent.removeView(stockSlider);
            } else if (stockSlider.getParent() instanceof SliderWrapper old) {
                old.setGlassMode(false, null, false);
                old.removeView(stockSlider);
            }
            resetSliderState(stockSlider);
            SliderWrapper w = new SliderWrapper(context, stockSlider, span, dragStateListener);
            w.setShowPercentage(showPercentage);
            activeWrapper = w;
            return w;
        }

        @Override public void resizeView(View view, TileLayout.Span span) {
            if (view instanceof SliderWrapper wrapper) wrapper.setHorizontal(span.equals(TileLayout.Span.WIDE));
        }

        @Override public void releaseView(View view) {
            if (view instanceof SliderWrapper wrapper) {
                wrapper.setGlassMode(false, null, false);
                wrapper.removeView(stockSlider);
                if (activeWrapper == wrapper) activeWrapper = null;
            }
            restoreToStock();
        }

        static void applyLiquidGlass(View view, PanelSettings.LiquidGlass cfg, View glassBackdrop) {
            if (view instanceof SliderWrapper wrapper) {
                boolean on = cfg != null && cfg.enabled() && cfg.slidersGlass();
                boolean forceBlack = cfg != null && cfg.enabled() && cfg.blackIconsAndFont();
                wrapper.setGlassMode(on, glassBackdrop, forceBlack);
            }
        }

        void restoreToStock() {
            if (stockSlider == null) return;
            if (stockSlider.getParent() instanceof SliderWrapper wrapper) {
                wrapper.setGlassMode(false, null, false);
                wrapper.removeView(stockSlider);
            }
            activeWrapper = null;
            resetSliderState(stockSlider);
            if (stockSlider.getParent() == null && originalParent != null) {
                int idx = Math.min(Math.max(0, originalIndex), originalParent.getChildCount());
                if (originalParams != null) {
                    originalParent.addView(stockSlider, idx, originalParams);
                } else {
                    originalParent.addView(stockSlider, idx);
                }
                stockSlider.forceLayout();
                originalParent.requestLayout();
            }
        }

        private static void resetSliderState(View v) {
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            v.setRotation(0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setAlpha(1f);
            v.setTransitionAlpha(1f);
            v.setVisibility(View.VISIBLE);
            v.resetPivot();
        }

        @Override public void start(Consumer<State> observer) {
            observer.accept(new State(
                    brightness ? "Brightness" : "Volume",
                    "",
                    null,
                    brightness ? "☀︎" : "◖))",
                    0xff434b55,
                    1,
                    false,
                    false));
        }

        @Override public void stop() {}
    }

    private static final class SliderWrapper extends ViewGroup {
        private final View slider;
        private final ProgressBar seekBar;
        private final Consumer<Boolean> dragStateListener;
        private final Matrix touchTransform = new Matrix();
        private final Paint pctPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean horizontal;
        private boolean glassMode;
        private boolean forceBlackInk;
        private boolean showPercentage;
        private View linkedGlass;
        private boolean transformSyncAttached;

        private final ViewTreeObserver.OnPreDrawListener transformSync = () -> {
            syncGlassTransformNow();
            return true;
        };

        SliderWrapper(Context context, View slider, TileLayout.Span span, Consumer<Boolean> dragStateListener) {
            super(context);
            this.slider = slider;
            this.dragStateListener = dragStateListener;
            this.seekBar = findProgressBar(slider);
            setClipChildren(false);
            setClipToPadding(false);
            pctPaint.setTextAlign(Paint.Align.CENTER);
            pctPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            addView(slider, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            setHorizontal(span.equals(TileLayout.Span.WIDE));
        }

        private static ProgressBar findProgressBar(View root) {
            if (root instanceof ProgressBar pb) return pb;
            if (root instanceof ViewGroup vg) {
                for (int i = 0; i < vg.getChildCount(); i++) {
                    ProgressBar found = findProgressBar(vg.getChildAt(i));
                    if (found != null) return found;
                }
            }
            return null;
        }

        void setHorizontal(boolean horizontal) {
            if (this.horizontal == horizontal) return;
            this.horizontal = horizontal;
            requestLayout();
            invalidate();
        }

        void setShowPercentage(boolean show) {
            if (this.showPercentage == show) return;
            this.showPercentage = show;
            invalidate();
        }

        void setGlassMode(boolean enabled, View glassBackdrop, boolean blackInk) {
            this.linkedGlass = enabled ? glassBackdrop : null;
            this.forceBlackInk = blackInk;
            boolean changed = this.glassMode != enabled;
            this.glassMode = enabled;
            if (changed || enabled) {
                applySliderTrackTransparency(enabled);
                if (enabled) slider.setAlpha(1f);
            }
            updateTransformSyncListener();
            if (!enabled && glassBackdrop != null) {
                glassBackdrop.setScaleX(1f);
                glassBackdrop.setScaleY(1f);
                glassBackdrop.setTranslationX(0f);
                glassBackdrop.setTranslationY(0f);
            }
            invalidate();
        }

        private int savedInactivePaintAlpha = -1;
        private boolean savedStrokeFlag;
        private boolean seekBarReflectInitialized;
        private final List<Field> cachedSliderBgDrawableFields = new ArrayList<>();
        private final List<Field> cachedSeekBarBgPaintFields = new ArrayList<>();
        private final List<Field> cachedSeekBarBgDrawableFields = new ArrayList<>();
        private final List<Field> cachedSeekBarBgColorFields = new ArrayList<>();
        private Field fBaseMixColorDrawable;
        private Field fInactiveTrackPaint;
        private Field fShowBackgroundStroke;

        private void initSeekBarReflection() {
            if (seekBarReflectInitialized) return;
            seekBarReflectInitialized = true;

            // Scan slider container (e.g. OplusToggleSliderView.mToggleBackground, ViewBlurProxy)
            Class<?> sCls = slider.getClass();
            while (sCls != null && sCls != View.class && sCls != Object.class) {
                for (Field f : sCls.getDeclaredFields()) {
                    String fn = f.getName().toLowerCase();
                    if (Drawable.class.isAssignableFrom(f.getType())
                            && (fn.contains("background") || fn.contains("bg") || fn.contains("mask"))) {
                        f.setAccessible(true);
                        cachedSliderBgDrawableFields.add(f);
                    }
                }
                sCls = sCls.getSuperclass();
            }

            if (seekBar == null) return;
            Class<?> cls = seekBar.getClass();
            while (cls != null && cls != View.class && cls != Object.class) {
                for (Field f : cls.getDeclaredFields()) {
                    String exact = f.getName();
                    String fn = exact.toLowerCase();
                    if ("baseMixColorDrawable".equals(exact) && fBaseMixColorDrawable == null) {
                        f.setAccessible(true);
                        fBaseMixColorDrawable = f;
                    } else if ("inactiveTrackPaint".equals(exact) && fInactiveTrackPaint == null) {
                        f.setAccessible(true);
                        fInactiveTrackPaint = f;
                    } else if ("showBackgroundStroke".equals(exact) && fShowBackgroundStroke == null) {
                        f.setAccessible(true);
                        fShowBackgroundStroke = f;
                    }
                    if (fn.contains("background") || fn.contains("inactive")) {
                        if (Paint.class.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            cachedSeekBarBgPaintFields.add(f);
                        } else if (Drawable.class.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            cachedSeekBarBgDrawableFields.add(f);
                        } else if (f.getType() == int.class && fn.contains("color")) {
                            f.setAccessible(true);
                            cachedSeekBarBgColorFields.add(f);
                        }
                    }
                }
                cls = cls.getSuperclass();
            }
        }

        private void stripIntermediateChildBackgrounds(View root, int alpha) {
            if (root == null) return;
            Drawable bg = root.getBackground();
            if (bg != null && bg.getAlpha() != alpha) {
                bg.mutate().setAlpha(alpha);
            }
            if (root instanceof ViewGroup vg) {
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View ch = vg.getChildAt(i);
                    if (ch != null && !(ch instanceof android.widget.ImageView)) {
                        stripIntermediateChildBackgrounds(ch, alpha);
                    }
                }
            }
        }

        /**
         * Fast, zero-allocation guard called before every dispatchDraw when glassMode is ON:
         * permanently prevents OOS 15 from restoring its dark opaque slider track after theme,
         * night/day, AOD, or blur-state updates!
         */
        private void enforceSliderGlassNow() {
            if (!glassMode) return;
            initSeekBarReflection();
            stripIntermediateChildBackgrounds(slider, 0);
            try {
                for (int i = 0; i < cachedSliderBgDrawableFields.size(); i++) {
                    Object d = cachedSliderBgDrawableFields.get(i).get(slider);
                    if (d instanceof Drawable dr && dr.getAlpha() != 0) dr.mutate().setAlpha(0);
                }
            } catch (Throwable ignored) {}

            if (seekBar == null) return;
            Drawable pd = seekBar.getProgressDrawable();
            if (pd instanceof LayerDrawable ld) {
                Drawable trackLayer = ld.findDrawableByLayerId(android.R.id.background);
                if (trackLayer != null && trackLayer.getAlpha() != 0) trackLayer.mutate().setAlpha(0);
                else if (trackLayer == null && ld.getNumberOfLayers() > 1) {
                    Drawable d0 = ld.getDrawable(0);
                    if (d0 != null && d0.getAlpha() != 0) d0.mutate().setAlpha(0);
                }
            }
            try {
                if (fBaseMixColorDrawable != null) {
                    Object bmd = fBaseMixColorDrawable.get(seekBar);
                    if (bmd instanceof Drawable d && d.getAlpha() != 0) d.setAlpha(0);
                }
                if (fInactiveTrackPaint != null) {
                    Object p = fInactiveTrackPaint.get(seekBar);
                    if (p instanceof Paint paint && paint.getAlpha() != 0) paint.setAlpha(0);
                }
                if (fShowBackgroundStroke != null && fShowBackgroundStroke.getBoolean(seekBar)) {
                    fShowBackgroundStroke.setBoolean(seekBar, false);
                }
                for (int i = 0; i < cachedSeekBarBgPaintFields.size(); i++) {
                    Object po = cachedSeekBarBgPaintFields.get(i).get(seekBar);
                    if (po instanceof Paint p && p.getAlpha() != 0) p.setAlpha(0);
                }
                for (int i = 0; i < cachedSeekBarBgDrawableFields.size(); i++) {
                    Object dro = cachedSeekBarBgDrawableFields.get(i).get(seekBar);
                    if (dro instanceof Drawable dr && dr.getAlpha() != 0) dr.mutate().setAlpha(0);
                }
                for (int i = 0; i < cachedSeekBarBgColorFields.size(); i++) {
                    Field cf = cachedSeekBarBgColorFields.get(i);
                    if (cf.getInt(seekBar) != Color.TRANSPARENT) cf.setInt(seekBar, Color.TRANSPARENT);
                }
            } catch (Throwable ignored) {}
        }

        private void applySliderTrackTransparency(boolean glassOn) {
            int alpha = glassOn ? 0 : 255;
            initSeekBarReflection();
            stripIntermediateChildBackgrounds(slider, alpha);
            try {
                for (int i = 0; i < cachedSliderBgDrawableFields.size(); i++) {
                    Object d = cachedSliderBgDrawableFields.get(i).get(slider);
                    if (d instanceof Drawable dr) dr.mutate().setAlpha(alpha);
                }
            } catch (Throwable ignored) {}

            if (seekBar != null) {
                Drawable pd = seekBar.getProgressDrawable();
                if (pd instanceof LayerDrawable ld) {
                    Drawable trackLayer = ld.findDrawableByLayerId(android.R.id.background);
                    if (trackLayer != null) trackLayer.mutate().setAlpha(alpha);
                    else if (ld.getNumberOfLayers() > 1) ld.getDrawable(0).mutate().setAlpha(alpha);
                }
                try {
                    if (fBaseMixColorDrawable != null) {
                        Object bmd = fBaseMixColorDrawable.get(seekBar);
                        if (bmd instanceof Drawable d) d.setAlpha(alpha);
                    }
                    if (fInactiveTrackPaint != null) {
                        Object p = fInactiveTrackPaint.get(seekBar);
                        if (p instanceof Paint paint) {
                            if (glassOn) {
                                if (savedInactivePaintAlpha < 0) savedInactivePaintAlpha = paint.getAlpha();
                                paint.setAlpha(0);
                            } else if (savedInactivePaintAlpha >= 0) {
                                paint.setAlpha(savedInactivePaintAlpha);
                                savedInactivePaintAlpha = -1;
                            }
                        }
                    }
                    if (fShowBackgroundStroke != null) {
                        if (glassOn) {
                            savedStrokeFlag = fShowBackgroundStroke.getBoolean(seekBar);
                            fShowBackgroundStroke.setBoolean(seekBar, false);
                        } else {
                            fShowBackgroundStroke.setBoolean(seekBar, savedStrokeFlag);
                        }
                    }
                    for (int i = 0; i < cachedSeekBarBgPaintFields.size(); i++) {
                        Object po = cachedSeekBarBgPaintFields.get(i).get(seekBar);
                        if (po instanceof Paint p) p.setAlpha(alpha);
                    }
                    for (int i = 0; i < cachedSeekBarBgDrawableFields.size(); i++) {
                        Object dro = cachedSeekBarBgDrawableFields.get(i).get(seekBar);
                        if (dro instanceof Drawable dr) dr.mutate().setAlpha(alpha);
                    }
                    if (glassOn) {
                        for (int i = 0; i < cachedSeekBarBgColorFields.size(); i++) {
                            cachedSeekBarBgColorFields.get(i).setInt(seekBar, Color.TRANSPARENT);
                        }
                    }
                } catch (IllegalAccessException | RuntimeException ignored) {}
                seekBar.invalidate();
            }
        }

        private void updateTransformSyncListener() {
            boolean want = glassMode && linkedGlass != null && isAttachedToWindow();
            if (want && !transformSyncAttached) {
                getViewTreeObserver().addOnPreDrawListener(transformSync);
                transformSyncAttached = true;
            } else if (!want && transformSyncAttached) {
                if (getViewTreeObserver().isAlive()) {
                    getViewTreeObserver().removeOnPreDrawListener(transformSync);
                }
                transformSyncAttached = false;
            }
        }

        /**
         * Keeps Liquid Glass 1:1 locked to OOS15's live slider stretch animation!
         */
        private boolean deformReflectionInit;
        private java.lang.reflect.Method mSliderGetBgRect;
        private java.lang.reflect.Method mSeekBarGetBgRect;
        private Field fSeekBarDeformTrans;
        private Field fSeekBarScaleH;
        private Field fSeekBarScaleW;

        private void initDeformReflection() {
            if (deformReflectionInit) return;
            deformReflectionInit = true;
            try { mSliderGetBgRect = slider.getClass().getMethod("getBackgroundRect"); } catch (Throwable ignored) {}
            if (seekBar != null) {
                try { mSeekBarGetBgRect = seekBar.getClass().getMethod("getBackgroundRect"); } catch (Throwable ignored) {}
                Class<?> c = seekBar.getClass();
                while (c != null && c != View.class && c != Object.class) {
                    for (Field f : c.getDeclaredFields()) {
                        String n = f.getName();
                        if (f.getType() == float.class) {
                            if (fSeekBarDeformTrans == null && (n.contains("DeformedTrans") || n.contains("deformTrans") || n.equals("mDeformedTranslation") || n.equals("mOverScrollOffset"))) {
                                f.setAccessible(true);
                                fSeekBarDeformTrans = f;
                            } else if (fSeekBarScaleH == null && (n.equals("mScaleHeight") || n.equals("mHeightDeformedScale") || n.equals("mScaleY"))) {
                                f.setAccessible(true);
                                fSeekBarScaleH = f;
                            } else if (fSeekBarScaleW == null && (n.equals("mScaleWidth") || n.equals("mWidthDeformedScale") || n.equals("mScaleX"))) {
                                f.setAccessible(true);
                                fSeekBarScaleW = f;
                            }
                        }
                    }
                    c = c.getSuperclass();
                }
            }
        }

        private void syncGlassTransformNow() {
            View g = linkedGlass;
            if (!glassMode || g == null) return;
            initDeformReflection();

            float sx = slider.getScaleX();
            float sy = slider.getScaleY();
            float tx = slider.getTranslationX();
            float ty = slider.getTranslationY();

            if (seekBar != null) {
                View cur = seekBar;
                while (cur != null && cur != slider && cur != this) {
                    sx *= cur.getScaleX();
                    sy *= cur.getScaleY();
                    tx += cur.getTranslationX();
                    ty += cur.getTranslationY();
                    ViewParent vp = cur.getParent();
                    cur = (vp instanceof View v) ? v : null;
                }
            }

            boolean appliedRectDeform = false;
            try {
                Object rObj = (mSliderGetBgRect != null) ? mSliderGetBgRect.invoke(slider)
                        : ((mSeekBarGetBgRect != null && seekBar != null) ? mSeekBarGetBgRect.invoke(seekBar) : null);
                if (rObj instanceof Rect r && r.width() > 4 && r.height() > 4) {
                    int baseW = slider.getWidth();
                    int baseH = slider.getHeight();
                    if (baseW > 4 && baseH > 4) {
                        float rSx = r.width() / (float) baseW;
                        float rSy = r.height() / (float) baseH;
                        float rTx = (r.left + r.right) * 0.5f - baseW * 0.5f;
                        float rTy = (r.top + r.bottom) * 0.5f - baseH * 0.5f;
                        if (rSx > 0.5f && rSx < 1.5f && rSy > 0.5f && rSy < 1.5f) {
                            sx *= rSx;
                            sy *= rSy;
                            tx += rTx;
                            ty += rTy;
                            appliedRectDeform = true;
                        }
                    }
                }
            } catch (Throwable ignored) {}

            if (!appliedRectDeform && seekBar != null) {
                try {
                    if (fSeekBarDeformTrans != null) {
                        float dt = fSeekBarDeformTrans.getFloat(seekBar);
                        if (Math.abs(dt) > 0.05f && Math.abs(dt) < 120f) ty += dt;
                    }
                    if (fSeekBarScaleH != null) {
                        float sh = fSeekBarScaleH.getFloat(seekBar);
                        if (sh > 0.6f && sh < 1.4f) sy *= sh;
                    }
                    if (fSeekBarScaleW != null) {
                        float sw = fSeekBarScaleW.getFloat(seekBar);
                        if (sw > 0.6f && sw < 1.4f) sx *= sw;
                    }
                } catch (Throwable ignored) {}
            }

            if (horizontal) {
                float tmpS = sx; sx = sy; sy = tmpS;
                float tmpT = tx; tx = -ty; ty = tmpT;
            }
            g.setPivotX(g.getWidth() * 0.5f);
            g.setPivotY(g.getHeight() * 0.5f);
            if (Math.abs(g.getScaleX() - sx) > 0.001f) g.setScaleX(sx);
            if (Math.abs(g.getScaleY() - sy) > 0.001f) g.setScaleY(sy);
            if (Math.abs(g.getTranslationX() - tx) > 0.1f) g.setTranslationX(tx);
            if (Math.abs(g.getTranslationY() - ty) > 0.1f) g.setTranslationY(ty);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            updateTransformSyncListener();
        }

        @Override protected void onDetachedFromWindow() {
            if (transformSyncAttached && getViewTreeObserver().isAlive()) {
                getViewTreeObserver().removeOnPreDrawListener(transformSync);
            }
            transformSyncAttached = false;
            super.onDetachedFromWindow();
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            if (glassMode) applySliderTrackTransparency(true);
            int w = MeasureSpec.getSize(widthSpec);
            int h = MeasureSpec.getSize(heightSpec);
            setMeasuredDimension(w, h);
            slider.measure(
                    MeasureSpec.makeMeasureSpec(horizontal ? h : w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(horizontal ? w : h, MeasureSpec.EXACTLY));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int w = slider.getMeasuredWidth();
            int h = slider.getMeasuredHeight();
            int x = (getWidth() - w) / 2;
            int y = (getHeight() - h) / 2;
            slider.layout(x, y, x + w, y + h);
            if (horizontal) {
                slider.setPivotX(w / 2f);
                slider.setPivotY(h / 2f);
                slider.setRotation(90f);
                touchTransform.setRotate(-90f);
                touchTransform.postTranslate(0, getWidth());
            } else {
                slider.setRotation(0f);
            }
        }

        @Override protected void onConfigurationChanged(android.content.res.Configuration newConfig) {
            super.onConfigurationChanged(newConfig);
            if (glassMode) {
                enforceSliderGlassNow();
                post(this::enforceSliderGlassNow);
            }
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            if (glassMode) enforceSliderGlassNow();
            syncGlassTransformNow();
            super.dispatchDraw(canvas);
            if (showPercentage && seekBar != null && getWidth() > 0 && getHeight() > 0) {
                int min = seekBar.getMin();
                int max = Math.max(min + 1, seekBar.getMax());
                float frac = Math.max(0f, Math.min(1f, (seekBar.getProgress() - min) / (float) (max - min)));
                int pct = Math.round(frac * 100f);
                String label = pct + "%";
                float density = getResources().getDisplayMetrics().density;
                pctPaint.setTextSize(12.5f * density);
                boolean overBrightFill = forceBlackInk || (horizontal ? (frac > 0.72f) : (frac > 0.80f));
                pctPaint.setColor(overBrightFill ? 0xE6121418 : 0xF2FFFFFF);
                pctPaint.setShadowLayer(overBrightFill ? 0f : 3f * density, 0f, 1f * density, 0x55000000);
                float cx = horizontal ? (getWidth() - 26f * density) : (getWidth() * 0.5f);
                float cy = horizontal
                        ? (getHeight() * 0.5f - (pctPaint.ascent() + pctPaint.descent()) * 0.5f)
                        : (22f * density - (pctPaint.ascent() + pctPaint.descent()) * 0.5f);
                canvas.drawText(label, cx, cy, pctPaint);
            }
        }

        @Override public void onDescendantInvalidated(View child, View target) {
            super.onDescendantInvalidated(child, target);
            if (showPercentage) invalidate();
            if (glassMode) syncGlassTransformNow();
        }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (getParent() != null) {
                if (action == MotionEvent.ACTION_DOWN) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    if (dragStateListener != null) dragStateListener.accept(true);
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                    if (dragStateListener != null) dragStateListener.accept(false);
                }
            }
            if (!horizontal) {
                boolean h = super.dispatchTouchEvent(event);
                if (showPercentage) invalidate();
                if (glassMode) syncGlassTransformNow();
                return h;
            }
            MotionEvent mapped = MotionEvent.obtain(event);
            boolean handled;
            try {
                mapped.transform(touchTransform);
                handled = slider.dispatchTouchEvent(mapped);
            } finally {
                mapped.recycle();
            }
            if (showPercentage) invalidate();
            if (glassMode) syncGlassTransformNow();
            return handled;
        }
    }

    static final class Api {
        final Class<?> rootController;
        final Field fRootView, fContainerArea, fLargeTileContainerView, fViewPager;
        final Field fPageIndicatorParent, fBottomArea, fEditBtn, fMoreBtn, fStatusBarContainer, fQsDisabled;
        final Field fQuickEntranceCtrl, fQeClockView, fQeSettingsBtn;
        final Field fExpandedFraction, fIsTracking;
        final Field fSeparateQSCustomizer, fQsPageViewController, fStub;
        final Field fPageQsHost;
        final Field fBrightnessContainer, fVolumeContainer, fMediaPanelContainer;

        final Method rvcIsCustomizing, stubUnlock;
        final Method hostGetTiles, hostChangeTilesByUser, qsTileGetTileSpec;
        final Method ltcMeasureView, ltcLayoutView, ltcSetCusTranslationY, ltcUpdateViewState;
        final Method stcSetCusTranslationY, stcUpdateViewState;
        final Method amReleaseAllSpring;

        final Oos15TileAdapter.Api tileApi;
        final ResizeSpring.Api resizeSpring;

        Method pageSetTilesCollection;
        Method custHandleAddRemove;
        Field fCustRvHighlight, fCustRvTop, fCustIndicatorTop, fCustDragTip, fCustTileCountTip;
        Field fCustHeaderArea, fCustBottomBg, fCustRvBottom, fCustIsShown, fCustClosing;
        Field fCustAdapterHighlight, fCustAdapterTop, fCustAdapterBottom;

        Api(ClassLoader loader) throws ReflectiveOperationException {
            rootController = loader.loadClass("com.oplus.systemui.plugins.qs.OplusQSRootViewController");
            Class<?> vcClass = loader.loadClass("com.oplus.systemui.qs.base.util.ViewController");
            Class<?> largeContainer = loader.loadClass("com.oplus.systemui.plugins.qs.tile.OplusLargeTileContainerView");
            Class<?> smallContainer = loader.loadClass("com.oplus.systemui.plugins.qs.tile.OplusSmallTileContainerView");
            Class<?> pageController = loader.loadClass("com.oplus.systemui.plugins.qs.page.OplusQSPageViewController");
            Class<?> qsHostClass = loader.loadClass("com.android.systemui.plugins.qs.QSHostWrapper");
            Class<?> qsTileClass = loader.loadClass("com.android.systemui.plugins.qs.QSTile");

            fRootView = optionalField(vcClass, "mView");
            fContainerArea = optionalField(rootController, "containerArea");
            fLargeTileContainerView = optionalField(rootController, "largeTileContainerView");
            fViewPager = optionalField(rootController, "viewPager");
            fPageIndicatorParent = optionalField(rootController, "pageIndicatorParent");
            fBottomArea = optionalField(rootController, "bottomArea");
            fEditBtn = optionalField(rootController, "editBtn");
            fMoreBtn = optionalField(rootController, "moreBtn");
            fQuickEntranceCtrl = optionalField(rootController, "quickEntranceContainerViewController");
            Field qeClock = null, qeSettings = null;
            if (fQuickEntranceCtrl != null) {
                Class<?> qeType = fQuickEntranceCtrl.getType();
                qeClock = optionalField(qeType, "clockView");
                qeSettings = optionalField(qeType, "settingsButton");
            }
            fQeClockView = qeClock;
            fQeSettingsBtn = qeSettings;
            fStatusBarContainer = optionalField(rootController, "statusBarContainer");
            fQsDisabled = optionalField(rootController, "mQsDisabled");
            fExpandedFraction = optionalField(rootController, "expandedFraction");
            fIsTracking = optionalField(rootController, "isTracking");
            fSeparateQSCustomizer = optionalField(rootController, "separateQSCustomizer");
            fQsPageViewController = optionalField(rootController, "qsPageViewController");
            fStub = optionalField(rootController, "stub");

            fPageQsHost = optionalField(pageController, "qsHost");
            fBrightnessContainer = optionalField(largeContainer, "mBrightnessTileContainer");
            fVolumeContainer = optionalField(largeContainer, "mVolumeTileContainer");
            fMediaPanelContainer = optionalField(largeContainer, "mMediaPanelContainer");

            ltcMeasureView = optionalDeclaredMethod(largeContainer, "measureView");
            ltcLayoutView = optionalDeclaredMethod(largeContainer, "layoutView", boolean.class);
            ltcSetCusTranslationY = optionalMethod(largeContainer, "setCusTranslationY", int.class, int.class, float.class);
            ltcUpdateViewState = optionalMethod(largeContainer, "updateViewState", float.class, float.class, int.class);

            stcSetCusTranslationY = optionalMethod(smallContainer, "setCusTranslationY", int.class, int.class, float.class);
            stcUpdateViewState = optionalMethod(smallContainer, "updateViewState", float.class, float.class, int.class);

            Method releaseAll = null;
            try {
                Class<?> amClass = loader.loadClass("com.oplus.systemui.plugins.qs.animator.QSPanelAnimatorManager");
                releaseAll = optionalMethod(amClass, "releaseAllSpring");
            } catch (ClassNotFoundException ignored) {
            }
            amReleaseAllSpring = releaseAll;

            rvcIsCustomizing = optionalMethod(rootController, "isCustomizing");
            stubUnlock = fStub != null ? optionalMethod(fStub.getType(), "postQSRunnableDismissingKeyguard", Runnable.class) : null;

            hostGetTiles = qsHostClass.getMethod("getTiles");
            hostChangeTilesByUser = qsHostClass.getMethod("changeTilesByUser", List.class, List.class);
            qsTileGetTileSpec = qsTileClass.getMethod("getTileSpec");

            tileApi = new Oos15TileAdapter.Api(loader);
            resizeSpring = ResizeSpring.Api.resolve(loader);

            pageSetTilesCollection = optionalDeclaredMethod(pageController, "setTiles", Collection.class);

            try {
                Class<?> custClass = loader.loadClass("com.oplus.systemui.plugins.qs.customize.OplusSeparateQSCustomizer");
                Class<?> tileInfo = loader.loadClass("com.android.systemui.plugins.qs.QSTileQueryHelper$OplusTileInfo");
                Class<?> editType = loader.loadClass("com.oplus.systemui.qs.base.customizer.IQSCustomizer$EditType");
                custHandleAddRemove = optionalMethod(custClass, "handleAddRemoveTile", tileInfo, editType);
                fCustRvHighlight = optionalField(custClass, "mRecyclerViewHighlight");
                fCustRvTop = optionalField(custClass, "mRecyclerViewTop");
                fCustIndicatorTop = optionalField(custClass, "flIndicatorTop");
                fCustDragTip = optionalField(custClass, "mDragTip");
                fCustTileCountTip = optionalField(custClass, "mTileCountTip");
                fCustHeaderArea = optionalField(custClass, "mHeaderArea");
                fCustBottomBg = optionalField(custClass, "mBottomBg");
                fCustRvBottom = optionalField(custClass, "mRecyclerViewBottom");
                fCustIsShown = optionalField(custClass, "mIsShown");
                fCustClosing = optionalField(custClass, "mClosing");
                fCustAdapterHighlight = optionalField(custClass, "mTileAdapterHighlight");
                fCustAdapterTop = optionalField(custClass, "mTileAdapterTop");
                fCustAdapterBottom = optionalField(custClass, "mTileAdapterBottom");
            } catch (ClassNotFoundException ignored) {
            }
        }

        private static Field optionalField(Class<?> owner, String name) {
            try {
                Field f = owner.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                return null;
            }
        }

        private static Method optionalMethod(Class<?> owner, String name, Class<?>... params) {
            try {
                Method m = owner.getMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                return null;
            }
        }

        private static Method optionalDeclaredMethod(Class<?> owner, String name, Class<?>... params) {
            try {
                Method m = owner.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                return null;
            }
        }
    }
}

package immo.controlcentre;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ColorOS 17 Flagship Resizable Lock Screen Clock Engine for OxygenOS 15 (V15.5).
 *
 * Grounded in ColorOS 16/17 `PersonalityClocks` (`TextFontHeightUtil`, `COUISpringDragHelper`,
 * `HandleView`, `CenterHorizontalClockAnimController`, `StartClockAnimController$Scene$KeyguardSmall`)
 * + OOS 15 `com.oplus.keyguard.clock.base`, `com.oplus.wallpapers`, and `com.android.systemui`:
 *  1) Refined Proportions Across All 3 Styles:
 *     - Center Horizontal: bold wide `0.86x -> 1.02x`, full `HGHT 1000`.
 *     - Left Horizontal: crisp `0.82x -> 0.94x`, `HGHT 940`.
 *     - Side Stacked Vertical (`01 / 38`): balanced `0.84x -> 0.94x`, `HGHT 520` (~64% screen —
 *       stops cleanly above "Pinch to crop" & bottom shortcuts!).
 *  2) Depth-Aware Editor Overlay: mounts above `BaseLivecycleViewHolder.b` (Depth foreground cutout)
 *     at `translationZ = 96dp` so tall clock digits sit naturally BEHIND Depth foreground subjects
 *     while the outline & curved handle remain 100% visible & grabbable!
 *  3) Glitch-Free Layout & Immutable Baseline State: `SavedTextViewState` is captured once per
 *     TextView (never nulled -> zero compounding `0.86x` shrinking!), `visibleBox` measures real
 *     live glyph ink bounds (never stuck huge!), and `forceLayout()` cleanly snaps back to stock.
 *  4) True ColorOS 17 Lock Screen Notification Auto-Adjust (`KeyguardBig <-> KeyguardSmall`):
 *     When notifications appear on Lock Screen, ALL 3 clock styles smoothly spring-compact to
 *     ColorOS 17's `TextFontHeightUtil.c` heights (staying in stylish `OPPOBigClock06.ttf`, NEVER
 *     snapping back to tiny stock font!) and report live compacted height to `KeyguardStyleClockControllerImpl`
 *     so notifications sit snugly right beneath the clock with zero empty gap & zero overlap!
 */
public final class NativeLockClockResizeHooker {
    private static final String TAG = ControlCentreModule.TAG;
    private static final String MODULE_PKG = "astro.resize";
    private static final String BIG_CLOCK_FONT = "fonts/OPPOBigClock06.ttf";

    public static final String ACTION_SYNC = "astro.resize.ACTION_LOCK_CLOCK_RESIZE";
    public static final String KEY_TALL = "astro_lock_clock_tall";
    public static final String KEY_WEIGHT = "astro_lock_clock_weight";
    public static final String KEY_GLOW = "astro_lock_clock_glow";
    private static final int GLOW_APPLIED_TAG = 0x5A7B5809;
    private static final String PREFS_LOCAL = "astro_lock_clock_prefs";

    private static final int SAVED_STATE_TAG = 0x5A7B5801;
    private static final int SAVED_LP_H_TAG = 0x5A7B5802;
    private static final int SAVED_TIMEVIEW_MARGIN_T_TAG = 0x5A7B5803;
    private static final int SAVED_ROW_MARGIN_T_TAG = 0x5A7B5804;
    private static final int MODIFIED_TAG = 0x5A7B5805;
    private static final int DATE_MOVED_TAG = 0x5A7B580A;

    private static final int STYLE_CENTER_H = 0;
    private static final int STYLE_START_H = 1;
    private static final int STYLE_STACKED_V = 2;

    private static final float MIN_TALL = 0.0f;
    private static final float MAX_TALL = 1.0f;
    private static final int DEFAULT_WEIGHT = 620;

    // Exact ColorOS 17 width & max HGHT calibration per clock style:
    private static final float CENTER_WIDTH_BASE = 0.86f;
    private static final float CENTER_WIDTH_BOOST = 0.16f;   // 0.86x -> 1.02x
    private static final float START_H_WIDTH_BASE = 0.76f;
    private static final float START_H_WIDTH_BOOST = 0.08f;  // 0.76x -> 0.84x (zero right clip at bold weight!)
    private static final float STACKED_WIDTH_BASE = 0.88f;
    private static final float STACKED_WIDTH_BOOST = 0.12f;  // 0.88x -> 1.00x (clean ColorOS 17 1000203912.jpg proportion!)

    private static final int CENTER_MAX_HGHT = 1000;
    private static final int START_H_MAX_HGHT = 960;
    private static final int STACKED_MAX_HGHT = 720;         // Exact ColorOS 17 1000203912_2.jpg span (date shifts to top-right!)

    // ColorOS 17 `TextFontHeightUtil.c` Lock Screen Notification compact caps (`KeyguardSmall`):
    // Keeps stylish OPPOBigClock06.ttf (NEVER drops to stock font unless userTall == 0!) while leaving crisp room for cards!
    private static final float NOTIF_CAP_CENTER_H = 0.34f;   // HGHT <= 340
    private static final float NOTIF_CAP_START_H = 0.24f;    // HGHT <= 225
    private static final float NOTIF_CAP_STACKED_V = 0.44f;  // HGHT <= 229 per row

    private static final Pattern WEIGHT_JSON_PATTERN = Pattern.compile("\"timeFontWeight\"\\s*:\\s*(\\d+)");

    private static final class SavedTextViewState {
        Typeface typeface;
        final float textSizePx;
        final int padL, padT, padR, padB;
        final int gravity;
        final boolean includeFontPadding;
        final int lpWidth;
        final int lpHeight;
        final int topMargin;
        final Boolean noSpaceH;

        SavedTextViewState(TextView tv, Boolean noSpaceH) {
            this.typeface = tv.getTypeface();
            this.textSizePx = tv.getTextSize();
            this.padL = tv.getPaddingLeft();
            this.padT = tv.getPaddingTop();
            this.padR = tv.getPaddingRight();
            this.padB = tv.getPaddingBottom();
            this.gravity = tv.getGravity();
            this.includeFontPadding = tv.getIncludeFontPadding();
            ViewGroup.LayoutParams lp = tv.getLayoutParams();
            this.lpWidth = lp != null ? lp.width : ViewGroup.LayoutParams.WRAP_CONTENT;
            this.lpHeight = lp != null ? lp.height : ViewGroup.LayoutParams.WRAP_CONTENT;
            this.topMargin = (lp instanceof ViewGroup.MarginLayoutParams mlp) ? mlp.topMargin : 0;
            this.noSpaceH = noSpaceH;
        }
    }

    private final XposedModule module;
    private final boolean isWallpapersEditor;
    private final List<HookHandle> hooks = new ArrayList<>();
    private final Set<ClassLoader> hookedPluginLoaders = Collections.newSetFromMap(new WeakHashMap<>());
    private final Set<View> trackedClocks = Collections.newSetFromMap(new WeakHashMap<>());
    private final WeakHashMap<View, WeakReference<View>> clockToNativeBox = new WeakHashMap<>();
    private final WeakHashMap<View, WeakReference<ViewGroup>> clockToOverlayHost = new WeakHashMap<>();
    private final WeakHashMap<View, EditorHandleOverlay> clockToOverlay = new WeakHashMap<>();
    private EditorHandleOverlay activeDragOverlay;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ContentObserver observer;
    private BroadcastReceiver syncReceiver;
    private Context registeredContext;

    // SystemUI live controller reference for instant clockHeight sync during notification transitions
    private WeakReference<Object> sysUiClockControllerRef;
    private Field fCtrlClockHeight;
    private Field fCtrlClockView;

    // Critically-damped ColorOS 17 spring state (`COUISpringDragHelper` model)
    private volatile float userTall = 0.0f;
    private volatile float renderedTall = 0.0f;
    private volatile float springTargetTall = 0.0f;
    private volatile float springVelocity = 0.0f;
    private volatile boolean springRunning = false;
    private long lastSpringFrameNs = 0L;
    private WeakReference<View> springFocusClockRef;

    private volatile int userWeight = DEFAULT_WEIGHT;
    private volatile boolean clockContourGlow = false;
    private SharedPreferences remotePrefs;
    private SharedPreferences.OnSharedPreferenceChangeListener remotePrefsListener;
    private volatile int lastStyleMode = STYLE_CENTER_H;
    private volatile boolean lockNotificationsShowing = false;
    private static volatile NativeLockClockResizeHooker sSysUiInstance;
    private static volatile boolean sExtNotifOverrideActive = false;
    private static volatile boolean sExtNotifCompactClock = false;

    public static void setExternalLockNotifOverride(boolean active, boolean compactClock) {
        boolean changed = (sExtNotifOverrideActive != active) || (sExtNotifCompactClock != compactClock);
        sExtNotifOverrideActive = active;
        sExtNotifCompactClock = compactClock;
        NativeLockClockResizeHooker inst = sSysUiInstance;
        if (changed && inst != null && !inst.closed) {
            inst.main.post(() -> {
                if (!inst.closed) {
                    inst.driveSpringTo(inst.targetEffectiveTall(), 0f, null);
                }
            });
        }
    }

    public static float getLiveLockClockBottomScreenY() {
        NativeLockClockResizeHooker inst = sSysUiInstance;
        if (inst == null || inst.closed) return 0f;
        int[] loc = new int[2];
        float bestBottom = 0f;
        for (View v : new ArrayList<>(inst.trackedClocks)) {
            if (v == null || !v.isAttachedToWindow() || !v.isShown() || !(v instanceof ViewGroup vg)) continue;
            View single = findByClassNameContains(vg, "SingleClockView", 0);
            View scan = single != null ? single : vg;
            List<TextView> texts = new ArrayList<>();
            collectAllVisibleTextViewsStatic(scan, texts);
            for (TextView tv : texts) {
                if (tv.getWidth() <= 2 || tv.getHeight() <= 2) continue;
                try {
                    tv.getLocationOnScreen(loc);
                    float b = loc[1] + computeTextViewInkBottomLocal(tv);
                    if (b > bestBottom) bestBottom = b;
                } catch (Throwable ignored) {}
            }
        }
        return bestBottom;
    }
    private volatile boolean applyingFontInternally = false;
    private volatile boolean closed;

    private final LruCache<Long, Typeface> fontCache = new LruCache<>(56);
    private final Rect tmpBounds = new Rect();
    private final Paint.FontMetricsInt tmpFm = new Paint.FontMetricsInt();

    private final Choreographer.FrameCallback springFrameCallback = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            if (closed || !springRunning) return;
            float dt = (lastSpringFrameNs == 0L)
                    ? 0.016f
                    : clamp((frameTimeNanos - lastSpringFrameNs) / 1_000_000_000f, 0.004f, 0.033f);
            lastSpringFrameNs = frameTimeNanos;

            float stiffness = (activeDragOverlay != null) ? 480f : 260f;
            float damping = (activeDragOverlay != null) ? 40f : 29f;
            float disp = renderedTall - springTargetTall;
            float accel = -stiffness * disp - damping * springVelocity;
            springVelocity += accel * dt;
            float next = clamp(renderedTall + springVelocity * dt, 0.0f, 1.04f);
            renderedTall = next;

            View focus = springFocusClockRef != null ? springFocusClockRef.get() : null;
            if (focus != null && focus.isAttachedToWindow()) {
                applyColorOs17TallFont(focus);
            } else {
                refreshTrackedClocks();
            }

            boolean settled = Math.abs(renderedTall - springTargetTall) < 0.0025f
                    && Math.abs(springVelocity) < 0.012f;
            if (settled && activeDragOverlay == null) {
                renderedTall = clamp(springTargetTall, MIN_TALL, MAX_TALL);
                springVelocity = 0f;
                springRunning = false;
                if (focus != null && focus.isAttachedToWindow()) {
                    applyColorOs17TallFont(focus);
                } else {
                    refreshTrackedClocks();
                }
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }
    };

    private NativeLockClockResizeHooker(XposedModule module, boolean isWallpapersEditor) {
        this.module = module;
        this.isWallpapersEditor = isWallpapersEditor;
        try {
            remotePrefs = module.getRemotePreferences(PanelSettings.PREFERENCES);
            if (remotePrefs != null) {
                clockContourGlow = PanelSettings.readNotifStack(remotePrefs).clockContourGlow();
                remotePrefsListener = (sp, key) -> {
                    if (PanelSettings.NOTIF_STACK.equals(key)) {
                        try {
                            clockContourGlow = PanelSettings.readNotifStack(remotePrefs).clockContourGlow();
                            main.post(this::refreshTrackedClocks);
                        } catch (Throwable ignored) {}
                    }
                };
                remotePrefs.registerOnSharedPreferenceChangeListener(remotePrefsListener);
            }
        } catch (Throwable ignored) {}
    }

    public static NativeLockClockResizeHooker install(XposedModule module, ClassLoader loader, boolean isWallpapersEditor) {
        try {
            NativeLockClockResizeHooker hooker = new NativeLockClockResizeHooker(module, isWallpapersEditor);
            int count = hooker.installHooks(loader);
            if (!isWallpapersEditor) sSysUiInstance = hooker;
            module.log(Log.INFO, TAG, "AstroResize V16.4 NativeLockClockResizeHooker ("
                    + (isWallpapersEditor ? "WallpapersEditor" : "SystemUI") + ") active (" + count + " hooks)");
            return hooker;
        } catch (Throwable t) {
            module.log(Log.WARN, TAG, "NativeLockClockResizeHooker unavailable: " + t.getMessage());
            return null;
        }
    }

    public void close() {
        closed = true;
        if (sSysUiInstance == this) sSysUiInstance = null;
        activeDragOverlay = null;
        stopSpring();
        if (registeredContext != null && syncReceiver != null) {
            try { registeredContext.unregisterReceiver(syncReceiver); } catch (Throwable ignored) {}
        }
        if (remotePrefs != null && remotePrefsListener != null) {
            try { remotePrefs.unregisterOnSharedPreferenceChangeListener(remotePrefsListener); } catch (Throwable ignored) {}
        }
        syncReceiver = null;
        registeredContext = null;
        for (int i = hooks.size() - 1; i >= 0; i--) {
            try { hooks.get(i).unhook(); } catch (RuntimeException ignored) {}
        }
        hooks.clear();
        hookedPluginLoaders.clear();
        trackedClocks.clear();
        clockToNativeBox.clear();
        clockToOverlayHost.clear();
        clockToOverlay.clear();
    }

    private void stopSpring() {
        springRunning = false;
        springVelocity = 0f;
        lastSpringFrameNs = 0L;
        try { Choreographer.getInstance().removeFrameCallback(springFrameCallback); } catch (Throwable ignored) {}
    }

    private void driveSpringTo(float target, float initialVel, View focusClock) {
        springTargetTall = clamp(target, 0.0f, 1.04f);
        if (!Float.isNaN(initialVel)) {
            springVelocity = clamp(initialVel, -4.5f, 4.5f);
        }
        springFocusClockRef = focusClock != null ? new WeakReference<>(focusClock) : null;
        if (!springRunning) {
            springRunning = true;
            lastSpringFrameNs = 0L;
            Choreographer.getInstance().postFrameCallback(springFrameCallback);
        }
    }

    /**
     * Exact ColorOS 17 `TextFontHeightUtil.c` Lock Screen notification height adjustment:
     *  - No notifications (`KeyguardBig`): full `userTall`
     *  - Notifications visible (`KeyguardSmall`): smoothly compacts to style-specific ColorOS 17 cap
     *    so the clock stays stylishly tall (NEVER snaps to stock font!) while notifications fit right below!
     */
    private float targetEffectiveTallForStyle(int styleMode) {
        if (userTall <= 0.03f) return 0f;
        boolean shouldCompact = !isWallpapersEditor
                && (sExtNotifOverrideActive ? sExtNotifCompactClock : lockNotificationsShowing);
        if (shouldCompact) {
            float cap = switch (styleMode) {
                case STYLE_STACKED_V -> NOTIF_CAP_STACKED_V;
                case STYLE_START_H -> NOTIF_CAP_START_H;
                default -> NOTIF_CAP_CENTER_H;
            };
            return Math.min(userTall, cap);
        }
        return userTall;
    }

    private float targetEffectiveTall() {
        return targetEffectiveTallForStyle(lastStyleMode);
    }

    private void ensureSyncRegistered(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        readState(app);

        if (observer == null) {
            try {
                ContentResolver cr = app.getContentResolver();
                observer = new ContentObserver(main) {
                    @Override public void onChange(boolean selfChange) {
                        readState(app);
                        if (!springRunning && activeDragOverlay == null) {
                            renderedTall = targetEffectiveTall();
                            springTargetTall = renderedTall;
                            refreshTrackedClocks();
                        }
                    }
                };
                cr.registerContentObserver(Settings.System.getUriFor(KEY_TALL), false, observer);
                cr.registerContentObserver(Settings.System.getUriFor(KEY_WEIGHT), false, observer);
            } catch (Throwable ignored) {}
        }

        if (!isWallpapersEditor && syncReceiver == null) {
            try {
                BroadcastReceiver rx = new BroadcastReceiver() {
                    @Override public void onReceive(Context ctx, Intent intent) {
                        if (closed || intent == null || !ACTION_SYNC.equals(intent.getAction())) return;
                        userTall = clamp(intent.getFloatExtra("tall", 0f), MIN_TALL, MAX_TALL);
                        int w = intent.getIntExtra("weight", userWeight);
                        userWeight = clampInt(w, 100, 1000);
                        persistLocal(ctx, userTall, userWeight);
                        try {
                            Settings.System.putFloat(ctx.getContentResolver(), KEY_TALL, userTall);
                            Settings.System.putInt(ctx.getContentResolver(), KEY_WEIGHT, userWeight);
                        } catch (Throwable ignored) {}
                        main.post(() -> {
                            stopSpring();
                            renderedTall = targetEffectiveTall();
                            springTargetTall = renderedTall;
                            refreshTrackedClocks();
                        });
                    }
                };
                app.registerReceiver(rx, new IntentFilter(ACTION_SYNC), Context.RECEIVER_EXPORTED);
                syncReceiver = rx;
                registeredContext = app;
            } catch (Throwable ignored) {}
        }
    }

    private void persistLocal(Context context, float tall, int weight) {
        try {
            Context store = context.createDeviceProtectedStorageContext();
            SharedPreferences sp = (store != null ? store : context).getSharedPreferences(PREFS_LOCAL, Context.MODE_PRIVATE);
            sp.edit().putFloat(KEY_TALL, tall).putInt(KEY_WEIGHT, weight).apply();
        } catch (Throwable ignored) {}
    }

    private void readState(Context context) {
        float t = 0f;
        int w = DEFAULT_WEIGHT;
        boolean found = false;
        try {
            ContentResolver cr = context.getContentResolver();
            float st = Settings.System.getFloat(cr, KEY_TALL, Float.NaN);
            if (!Float.isNaN(st)) {
                t = st;
                w = Settings.System.getInt(cr, KEY_WEIGHT, DEFAULT_WEIGHT);
                found = true;
            }
        } catch (Throwable ignored) {}
        if (!found) {
            try {
                Context store = context.createDeviceProtectedStorageContext();
                SharedPreferences sp = (store != null ? store : context).getSharedPreferences(PREFS_LOCAL, Context.MODE_PRIVATE);
                t = sp.getFloat(KEY_TALL, 0f);
                w = sp.getInt(KEY_WEIGHT, DEFAULT_WEIGHT);
            } catch (Throwable ignored) {}
        }
        userTall = clamp(t, MIN_TALL, MAX_TALL);
        userWeight = clampInt(w, 100, 1000);
        if (!springRunning && activeDragOverlay == null) {
            renderedTall = targetEffectiveTall();
            springTargetTall = renderedTall;
        }
    }

    private void saveAndBroadcast(Context context, float tall, int weight, boolean sendBroadcast) {
        userTall = clamp(tall, MIN_TALL, MAX_TALL);
        userWeight = clampInt(weight, 100, 1000);
        persistLocal(context, userTall, userWeight);
        try {
            ContentResolver cr = context.getContentResolver();
            Settings.System.putFloat(cr, KEY_TALL, userTall);
            Settings.System.putInt(cr, KEY_WEIGHT, userWeight);
        } catch (Throwable ignored) {}
        if (sendBroadcast) {
            try {
                Intent i = new Intent(ACTION_SYNC);
                i.setPackage("com.android.systemui");
                i.putExtra("tall", userTall);
                i.putExtra("weight", userWeight);
                context.sendBroadcast(i);
            } catch (Throwable ignored) {}
        }
    }

    private static int mapOosWeightToBigClock06(int rawWeight) {
        if (rawWeight <= 0) return DEFAULT_WEIGHT;
        if (rawWeight <= 700) {
            float norm = clamp((rawWeight - 100f) / 600f, 0f, 1f);
            return 100 + Math.round(norm * 900f);
        }
        return clampInt(rawWeight, 100, 1000);
    }

    private boolean extractWeightFromStyleData(View clockView, String styleJson) {
        if (styleJson == null || styleJson.isEmpty()) {
            try {
                Method mGet = clockView.getClass().getMethod("getStyleData");
                Object res = mGet.invoke(clockView);
                if (res instanceof String s) styleJson = s;
            } catch (Throwable ignored) {}
        }
        if (styleJson == null || styleJson.isEmpty()) return false;
        Matcher m = WEIGHT_JSON_PATTERN.matcher(styleJson);
        if (!m.find()) return false;
        try {
            int raw = Integer.parseInt(m.group(1));
            if (raw <= 0) return false;
            int mapped = mapOosWeightToBigClock06(raw);
            if (Math.abs(mapped - userWeight) >= 10) {
                userWeight = mapped;
                if (isWallpapersEditor) {
                    saveAndBroadcast(clockView.getContext(), userTall, userWeight, true);
                }
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private Typeface loadColorOs16BigClock06(Context hostContext, int targetHght, int targetWeight) {
        int hBucket = Math.max(1, Math.min(1000, ((targetHght + 5) / 10) * 10));
        if (hBucket < 1) hBucket = 1;
        int wBucket = Math.max(100, Math.min(1000, ((targetWeight + 8) / 16) * 16));
        long cacheKey = ((long) wBucket << 16) | (hBucket & 0xFFFFL);

        Typeface cached = fontCache.get(cacheKey);
        if (cached != null) return cached;

        try {
            Context modCtx = hostContext.createPackageContext(MODULE_PKG, Context.CONTEXT_IGNORE_SECURITY);
            AssetManager am = modCtx.getAssets();
            String axes = "'wght' " + wBucket + ", 'HGHT' " + hBucket;
            Typeface tf = new Typeface.Builder(am, BIG_CLOCK_FONT)
                    .setWeight(wBucket)
                    .setItalic(false)
                    .setFontVariationSettings(axes)
                    .build();
            if (tf != null) {
                fontCache.put(cacheKey, tf);
                return tf;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Unable to load OPPOBigClock06.ttf: " + t.getMessage());
        }
        return null;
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

    private void ensurePluginClockHooks(View clockRoot) {
        if (closed || !(clockRoot instanceof ViewGroup vg)) return;
        View singleClock = findByClassNameContains(vg, "SingleClockView", 0);
        if (singleClock == null) return;
        ClassLoader pluginLoader = singleClock.getClass().getClassLoader();
        if (pluginLoader == null || !hookedPluginLoaders.add(pluginLoader)) return;

        // 1. Hook SingleClockView.f(Typeface, int) — live bottom Font Weight slider + font picker!
        try {
            Method mFont = singleClock.getClass().getDeclaredMethod("f", Typeface.class, int.class);
            mFont.setAccessible(true);
            hooks.add(module.hook(mFont).intercept(chain -> {
                Object res = chain.proceed();
                if (closed || applyingFontInternally) return res;
                try {
                    if (chain.getThisObject() instanceof View scView) {
                        Typeface incomingTf = chain.getArg(0) instanceof Typeface t ? t : null;
                        int incomingW = chain.getArg(1) instanceof Integer wi ? wi : 0;
                        int rawW = incomingW > 0 ? incomingW : (incomingTf != null ? incomingTf.getWeight() : 0);
                        if (rawW > 0) {
                            int mapped = mapOosWeightToBigClock06(rawW);
                            if (mapped != userWeight) {
                                userWeight = mapped;
                                if (isWallpapersEditor) {
                                    saveAndBroadcast(scView.getContext(), userTall, userWeight, true);
                                }
                            }
                        }
                        if (incomingTf != null) {
                            List<TextView> dvs = new ArrayList<>();
                            collectDigitTextViews(scView, dvs);
                            for (TextView tv : dvs) {
                                if (tv.getTag(SAVED_STATE_TAG) instanceof SavedTextViewState saved) {
                                    saved.typeface = incomingTf;
                                }
                            }
                        }
                        View ownerRoot = findOwnerStyleClock(scView);
                        if (ownerRoot != null && renderedTall > 0.025f) {
                            applyColorOs17TallFont(ownerRoot);
                        }
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
        } catch (Throwable ignored) {}

        // 2. Hook CustomizedTextView.b(Typeface, int) for direct per-digit updates
        try {
            Class<?> ctvCls = findClass(pluginLoader, "com.oplus.keyguard.clock.base.widget.CustomizedTextView");
            if (ctvCls != null) {
                Method mB = ctvCls.getDeclaredMethod("b", Typeface.class, int.class);
                mB.setAccessible(true);
                hooks.add(module.hook(mB).intercept(chain -> {
                    Object res = chain.proceed();
                    if (closed || applyingFontInternally) return res;
                    try {
                        if (chain.getThisObject() instanceof TextView tv && renderedTall > 0.025f) {
                            Typeface incomingTf = chain.getArg(0) instanceof Typeface t ? t : null;
                            int incomingW = chain.getArg(1) instanceof Integer wi ? wi : 0;
                            int rawW = incomingW > 0 ? incomingW : (incomingTf != null ? incomingTf.getWeight() : 0);
                            if (rawW > 0) {
                                int mapped = mapOosWeightToBigClock06(rawW);
                                if (Math.abs(mapped - userWeight) >= 8) {
                                    userWeight = mapped;
                                    if (isWallpapersEditor) {
                                        saveAndBroadcast(tv.getContext(), userTall, userWeight, true);
                                    }
                                }
                            }
                            if (incomingTf != null && tv.getTag(SAVED_STATE_TAG) instanceof SavedTextViewState saved) {
                                saved.typeface = incomingTf;
                            }
                            View ownerRoot = findOwnerStyleClock(tv);
                            if (ownerRoot != null) {
                                // Post safely if newly inflated TextView isn't laid out yet (prevents vanishing on font switch!)
                                if (tv.getWidth() <= 0 || tv.getTextSize() <= 4f) {
                                    ownerRoot.post(() -> {
                                        if (!closed && ownerRoot.isAttachedToWindow()) applyColorOs17TallFont(ownerRoot);
                                    });
                                } else {
                                    applyColorOs17TallFont(ownerRoot);
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));

                // 3. Hook CustomizedTextView.onDraw(Canvas) -> Authentic ColorOS 17 Translucent Glass Fill +
                //    Crisp Luminous Edge Lighting Stroke around every clock glyph!
                Method mOnDraw = null;
                try { mOnDraw = ctvCls.getDeclaredMethod("onDraw", Canvas.class); } catch (NoSuchMethodException ignored) {}
                if (mOnDraw == null) {
                    try {
                        Class<?> nsCls = findClass(pluginLoader, "com.oplus.keyguard.clock.base.widget.NoSpaceTextView");
                        if (nsCls != null) mOnDraw = nsCls.getDeclaredMethod("onDraw", Canvas.class);
                    } catch (NoSuchMethodException ignored) {}
                }
                if (mOnDraw != null) {
                    mOnDraw.setAccessible(true);
                    hooks.add(module.hook(mOnDraw).intercept(chain -> {
                        if (closed || !clockContourGlow || !(chain.getThisObject() instanceof TextView tv)) {
                            return chain.proceed();
                        }
                        if (!Boolean.TRUE.equals(tv.getTag(GLOW_APPLIED_TAG))) {
                            return chain.proceed();
                        }
                        try {
                            android.text.TextPaint tp = tv.getPaint();
                            Paint.Style origStyle = tp.getStyle();
                            float origStrokeW = tp.getStrokeWidth();
                            Shader origShader = tp.getShader();
                            int origColor = tv.getCurrentTextColor();
                            float d = tv.getResources().getDisplayMetrics().density;

                            // Pass 1: Translucent frosted glass interior (background subtly visible through digits!)
                            Object res = chain.proceed();

                            // Pass 2: Crisp ColorOS 17 luminous edge-lighting contour stroke around the glyph outline!
                            if (!hasRedOneForegroundSpan(tv)) {
                                tp.setStyle(Paint.Style.STROKE);
                                tp.setStrokeJoin(Paint.Join.ROUND);
                                tp.setStrokeWidth(1.55f * d);
                                int h = Math.max(Math.round(80f * d), tv.getHeight());
                                tp.setShader(new LinearGradient(0f, 0f, 0f, h,
                                        new int[]{0xF5FFFFFF, 0xA8D8F0FF, 0xECFFFFFF},
                                        new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
                                chain.proceed();
                                tp.setStyle(origStyle);
                                tp.setStrokeWidth(origStrokeW);
                                tp.setShader(origShader);
                            }
                            return res;
                        } catch (Throwable ignored) {
                            return chain.proceed();
                        }
                    }));
                }
            }
        } catch (Throwable ignored) {}
    }

    private View findOwnerStyleClock(View child) {
        View cur = child;
        int hops = 0;
        while (cur != null && hops < 12) {
            if (cur.getClass().getName().endsWith("OplusKeyguardStyleClock")) return cur;
            ViewParent p = cur.getParent();
            cur = (p instanceof View pv) ? pv : null;
            hops++;
        }
        return null;
    }

    private int installHooks(ClassLoader loader) {
        int count = 0;

        if (isWallpapersEditor) {
            Class<?> editActCls = findClass(loader, "com.oplus.wallpapers.themes.edit.ThemeEditActivity");
            if (editActCls != null) {
                try {
                    Method mDispatch = editActCls.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
                    mDispatch.setAccessible(true);
                    hooks.add(module.hook(mDispatch).intercept(chain -> {
                        try {
                            if (!closed && chain.getArg(0) instanceof MotionEvent ev) {
                                int action = ev.getActionMasked();
                                if (action == MotionEvent.ACTION_DOWN) {
                                    activeDragOverlay = null;
                                    for (EditorHandleOverlay ov : new ArrayList<>(clockToOverlay.values())) {
                                        if (ov != null && ov.tryStartRawDrag(ev)) {
                                            activeDragOverlay = ov;
                                            return Boolean.TRUE;
                                        }
                                    }
                                } else if (activeDragOverlay != null) {
                                    activeDragOverlay.onRawDragEvent(ev);
                                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                                        activeDragOverlay = null;
                                    }
                                    return Boolean.TRUE;
                                }
                            }
                        } catch (Throwable ignored) {}
                        return chain.proceed();
                    }));
                    count++;
                } catch (Throwable ignored) {}
            }

            // Capture BOTH clock (`c`), Depth foreground (`b`), native outline (`B`), AND card root (`itemView`)!
            Class<?> lockVhCls = findClass(loader, "com.oplus.wallpapers.themes.edit.LockViewHolder");
            Class<?> baseVhCls = findClass(loader, "com.oplus.wallpapers.themes.edit.BaseLivecycleViewHolder");
            if (lockVhCls != null && baseVhCls != null) {
                Field fClock = findField(baseVhCls, "c");
                Field fDepthFg = findField(baseVhCls, "b");
                Field fBox = findField(lockVhCls, "B");
                Field fItemView = findField(lockVhCls, "itemView");
                for (Constructor<?> ctor : lockVhCls.getDeclaredConstructors()) {
                    hooks.add(module.hook(ctor).intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            Object holder = chain.getThisObject();
                            if (!closed && holder != null && fClock != null) {
                                Object clockObj = fClock.get(holder);
                                Object boxObj = fBox != null ? fBox.get(holder) : null;
                                Object depthObj = fDepthFg != null ? fDepthFg.get(holder) : null;
                                Object itemObj = fItemView != null ? fItemView.get(holder) : null;
                                if (clockObj instanceof View clockView) {
                                    if (boxObj instanceof View bv) {
                                        clockToNativeBox.put(clockView, new WeakReference<>(bv));
                                    }
                                    // Choose the container ABOVE Depth foreground (`b`) so our handle NEVER hides behind hair!
                                    ViewGroup host = resolveAboveDepthHost(clockView,
                                            depthObj instanceof View dv ? dv : null,
                                            boxObj instanceof View bv2 ? bv2 : null,
                                            itemObj instanceof View iv ? iv : null);
                                    if (host != null) {
                                        clockToOverlayHost.put(clockView, new WeakReference<>(host));
                                    }
                                    main.post(() -> onClockViewReady(clockView, null));
                                    main.postDelayed(() -> onClockViewReady(clockView, null), 360L);
                                }
                            }
                        } catch (Throwable ignored) {}
                        return res;
                    }));
                    count++;
                }
            }
        }

        Class<?> styleClockCls = findClass(loader, "com.oplus.keyguard.OplusKeyguardStyleClock");
        if (styleClockCls != null) {
            String[] targetMethods = isWallpapersEditor
                    ? new String[]{"setStyleData", "v", "e", "r", "t", "setTime", "d"}
                    : new String[]{"render", "onPluginLoad", "setStyleData", "onUiStateChanged", "onClockSizeChanged", "setTime", "setBlurWallpaperBitmap", "setWallpaperBitmap"};
            for (Method m : styleClockCls.getDeclaredMethods()) {
                String mn = m.getName();
                boolean match = false;
                for (String t : targetMethods) {
                    if (t.equals(mn)) { match = true; break; }
                }
                if (!match) continue;
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (!closed && chain.getThisObject() instanceof View clockView) {
                            String styleArg = ("setStyleData".equals(mn) && m.getParameterCount() >= 1
                                    && chain.getArg(0) instanceof String s) ? s : null;
                            if (("setBlurWallpaperBitmap".equals(mn) || "setWallpaperBitmap".equals(mn))
                                    && m.getParameterCount() >= 1 && chain.getArg(0) instanceof Bitmap wpBmp) {
                                WallpaperBackdropCache.onLockWallpaperBitmap(
                                        clockView.getContext(), wpBmp, "setBlurWallpaperBitmap".equals(mn));
                                return res;
                            }
                            if ("onClockSizeChanged".equals(mn) && m.getParameterCount() >= 1
                                    && chain.getArg(0) instanceof Integer szState) {
                                boolean smallNow = (szState == 1);
                                if (smallNow != lockNotificationsShowing) {
                                    lockNotificationsShowing = smallNow;
                                    stopSpring();
                                    renderedTall = targetEffectiveTall();
                                    springTargetTall = renderedTall;
                                }
                            }
                            if (!isWallpapersEditor && ("onPluginLoad".equals(mn) || "render".equals(mn) || "setStyleData".equals(mn))) {
                                readState(clockView.getContext());
                                renderedTall = targetEffectiveTall();
                                springTargetTall = renderedTall;
                            }
                            onClockViewReady(clockView, styleArg);
                            if ("setStyleData".equals(mn) || "onPluginLoad".equals(mn) || "render".equals(mn)) {
                                main.postDelayed(() -> onClockViewReady(clockView, styleArg), 120L);
                                main.postDelayed(() -> onClockViewReady(clockView, styleArg), 420L);
                                if (!isWallpapersEditor) {
                                    main.postDelayed(() -> {
                                        if (!closed && clockView.isAttachedToWindow()) {
                                            readState(clockView.getContext());
                                            renderedTall = targetEffectiveTall();
                                            springTargetTall = renderedTall;
                                            onClockViewReady(clockView, styleArg);
                                        }
                                    }, 950L);
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                count++;
            }
        }

        if (isWallpapersEditor && styleClockCls != null) {
            try {
                Method mVisRect = styleClockCls.getDeclaredMethod("getClockVisibleRect");
                mVisRect.setAccessible(true);
                hooks.add(module.hook(mVisRect).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (!closed && renderedTall > 0.03f && res instanceof Rect r
                                && chain.getThisObject() instanceof View cv && cv.getHeight() > 100) {
                            // Keep Depth toggle ALWAYS enabled when clock is stretched tall!
                            int maxDepthBottom = r.top + Math.round(cv.getHeight() * 0.28f);
                            if (r.bottom > maxDepthBottom) {
                                return new Rect(r.left, r.top, r.right, maxDepthBottom);
                            }
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                count++;
            } catch (Throwable ignored) {}
        }

        if (!isWallpapersEditor) {
            Class<?> ctrlCls = findClass(loader, "com.oplus.systemui.keyguard.clockstyle.KeyguardStyleClockControllerImpl");
            if (ctrlCls != null) {
                fCtrlClockView = findField(ctrlCls, "keyguardStyleClock");
                fCtrlClockHeight = findField(ctrlCls, "clockHeight");
                for (Method m : ctrlCls.getDeclaredMethods()) {
                    String mn = m.getName();
                    if ("setClockSize".equals(mn) && m.getParameterCount() == 1 && m.getParameterTypes()[0] == int.class) {
                        hooks.add(module.hook(m).intercept(chain -> {
                            sysUiClockControllerRef = new WeakReference<>(chain.getThisObject());
                            Object res = chain.proceed();
                            try {
                                if (!closed && chain.getArg(0) instanceof Integer szState) {
                                    boolean smallNow = (szState == 1);
                                    if (smallNow != lockNotificationsShowing) {
                                        lockNotificationsShowing = smallNow;
                                        stopSpring();
                                        renderedTall = targetEffectiveTall();
                                        springTargetTall = renderedTall;
                                        View cv = (fCtrlClockView != null && fCtrlClockView.get(chain.getThisObject()) instanceof View v) ? v : null;
                                        if (cv != null) applyColorOs17TallFont(cv);
                                    }
                                }
                            } catch (Throwable ignored) {}
                            return res;
                        }));
                        count++;
                    } else if (("getKeyguardStyleClockHeight".equals(mn) || "getActualClockViewHeight".equals(mn))
                            && m.getParameterCount() == 0) {
                        hooks.add(module.hook(m).intercept(chain -> {
                            sysUiClockControllerRef = new WeakReference<>(chain.getThisObject());
                            Object res = chain.proceed();
                            try {
                                if (!closed && renderedTall > 0.025f && res instanceof Integer origH
                                        && fCtrlClockView != null && fCtrlClockView.get(chain.getThisObject()) instanceof ViewGroup rootVg) {
                                    int liveH = computeLiveLockClockHeightPx(rootVg);
                                    if (liveH > 0) {
                                        // Return EXACT live height (both when tall AND when compacted for notifications!)
                                        // so OOS15's KeyguardClockPositionAlgorithm places notifications snugly right below!
                                        return liveH;
                                    }
                                }
                            } catch (Throwable ignored) {}
                            return res;
                        }));
                        count++;
                    }
                }
            }
        }

        return count;
    }

    private static ViewGroup resolveAboveDepthHost(View clockView, View depthFg, View nativeBox, View itemView) {
        if (nativeBox != null && nativeBox.getParent() instanceof ViewGroup np) return np;
        if (depthFg != null && depthFg.getParent() instanceof ViewGroup dp) return dp;
        if (itemView instanceof ViewGroup ivg) return ivg;
        if (clockView != null && clockView.getParent() instanceof ViewGroup cp) return cp;
        return null;
    }

    /**
     * Measures exact live visual height of `SingleClockView` (including our `OPPOBigClock06.ttf`
     * live glyph ink bottom + clean 10dp spacing) for OOS 15 SystemUI notification alignment!
     */
    private int computeLiveLockClockHeightPx(ViewGroup rootVg) {
        if (rootVg == null) return 0;
        View single = findByClassNameContains(rootVg, "SingleClockView", 0);
        View scanRoot = single != null ? single : rootVg;
        int[] rootLoc = new int[2];
        int[] tvLoc = new int[2];
        try {
            scanRoot.getLocationInWindow(rootLoc);
        } catch (Throwable ignored) {
            return single != null ? single.getHeight() : 0;
        }
        List<TextView> texts = new ArrayList<>();
        collectAllVisibleTextViewsStatic(scanRoot, texts);
        float maxBottom = 0f;
        for (TextView tv : texts) {
            if (tv.getWidth() <= 2 || tv.getHeight() <= 2) continue;
            try { tv.getLocationInWindow(tvLoc); } catch (Throwable ignored) { continue; }
            float inkBottom = computeTextViewInkBottomLocal(tv);
            float relBottom = (tvLoc[1] - rootLoc[1]) + inkBottom;
            if (relBottom > maxBottom) maxBottom = relBottom;
        }
        if (maxBottom <= 20f) return single != null ? single.getHeight() : 0;
        float d = rootVg.getResources().getDisplayMetrics().density;
        return Math.round(maxBottom + 10f * d);
    }

    private void syncSystemUiClockHeightField(ViewGroup rootVg) {
        if (isWallpapersEditor || fCtrlClockHeight == null) return;
        Object ctrl = sysUiClockControllerRef != null ? sysUiClockControllerRef.get() : null;
        if (ctrl == null) return;
        try {
            int liveH = computeLiveLockClockHeightPx(rootVg);
            if (liveH > 0) {
                fCtrlClockHeight.setInt(ctrl, liveH);
            }
        } catch (Throwable ignored) {}
    }

    private void onClockViewReady(View clockView, String styleJson) {
        if (closed || clockView == null) return;
        Context ctx = clockView.getContext();
        if (!isUserUnlocked(ctx)) return;
        ensureSyncRegistered(ctx);
        ensurePluginClockHooks(clockView);
        extractWeightFromStyleData(clockView, styleJson);
        trackedClocks.add(clockView);
        applyColorOs17TallFont(clockView);
        if (isWallpapersEditor) {
            clockView.post(() -> attachEditorDragOverlay(clockView));
        }
    }

    private void refreshTrackedClocks() {
        for (View v : new ArrayList<>(trackedClocks)) {
            if (v != null && v.isAttachedToWindow()) {
                applyColorOs17TallFont(v);
                v.requestLayout();
                v.invalidate();
            }
        }
    }

    private void syncNativeEditBoxSuppression(View styleClockRoot, boolean suppressNative) {
        if (!isWallpapersEditor || !(styleClockRoot instanceof ViewGroup rootVg)) return;
        int targetAlpha = suppressNative ? 0 : 255;

        WeakReference<View> nativeBoxRef = clockToNativeBox.get(styleClockRoot);
        View nativeBox = nativeBoxRef != null ? nativeBoxRef.get() : null;
        if (nativeBox != null) {
            float a = suppressNative ? 0f : 1f;
            if (Math.abs(nativeBox.getAlpha() - a) > 0.04f) nativeBox.setAlpha(a);
        }

        for (String tok : new String[]{"SingleClockView", "ClockContainer", "ClockViewRoot"}) {
            View v = findByClassNameContains(rootVg, tok, 0);
            if (v != null && v.getBackground() != null) {
                Drawable bg = v.getBackground();
                if (bg.getAlpha() != targetAlpha) {
                    try { bg.mutate().setAlpha(targetAlpha); } catch (Throwable ignored) {}
                }
            }
        }
    }

    /**
     * Authentic ColorOS 17 Lock Screen Clock Contour Glow (`1000203929.jpg` & `1000203912.jpg`):
     * Applies translucent glass digit luminosity + crisp glowing contour halo around every digit
     * without affecting OnePlus red-1 spans or date text!
     */
    private static boolean hasRedOneForegroundSpan(TextView tv) {
        if (tv == null) return false;
        CharSequence txt = tv.getText();
        if (txt instanceof Spanned sp) {
            ForegroundColorSpan[] spans = sp.getSpans(0, sp.length(), ForegroundColorSpan.class);
            if (spans != null && spans.length > 0) return true;
        }
        // Also check CustomizedTextView's `f` (isHourText red-one flag) or red currentTextColor!
        int c = tv.getCurrentTextColor();
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        if (r > 180 && g < 90 && b < 90) return true;
        if (txt != null && txt.toString().indexOf('1') >= 0) {
            try {
                Field fHour = findField(tv.getClass(), "f");
                if (fHour != null && fHour.getType() == boolean.class && fHour.getBoolean(tv)) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private void applyClockContourGlowToDigits(ViewGroup rootVg, boolean enableGlow) {
        if (rootVg == null) return;
        View timeView = findByClassNameContains(rootVg, "ClockTimeView", 0);
        if (timeView == null) return;
        List<TextView> digits = new ArrayList<>();
        collectDigitTextViews(timeView, digits);
        float d = rootVg.getResources().getDisplayMetrics().density;

        for (TextView tv : digits) {
            boolean wasGlow = Boolean.TRUE.equals(tv.getTag(GLOW_APPLIED_TAG));
            if (!enableGlow && !wasGlow) continue;
            tv.setTag(GLOW_APPLIED_TAG, enableGlow);
            if (enableGlow) {
                boolean hasRedOne = hasRedOneForegroundSpan(tv);
                int curColor = tv.getCurrentTextColor();
                int r = Color.red(curColor), g = Color.green(curColor), b = Color.blue(curColor);
                if (hasRedOne) {
                    // CRITICAL: NEVER set Paint.setShader() on a TextView with OnePlus Red '1' ForegroundColorSpan
                    // (Skia Paint shaders override ForegroundColorSpan and turn the Red '1' white!).
                    tv.getPaint().setShader(null);
                    tv.setAlpha(0.90f);
                    tv.setShadowLayer(7.0f * d, 0f, 0f, Color.argb(150, 255, 195, 200));
                } else {
                    // Authentic ColorOS 17 translucent frosted glass fill + crisp edge lighting glow!
                    int h = Math.max(Math.round(80f * d), tv.getHeight());
                    int topCol = Color.argb(206, Math.min(255, r + 24), Math.min(255, g + 28), Math.min(255, b + 34));
                    int midCol = Color.argb(138, Math.min(255, r + 8), Math.min(255, g + 14), Math.min(255, b + 24));
                    int botCol = Color.argb(202, Math.min(255, r + 22), Math.min(255, g + 26), Math.min(255, b + 36));
                    Shader grad = new LinearGradient(0f, 0f, 0f, h,
                            new int[]{topCol, midCol, botCol}, new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
                    tv.getPaint().setShader(grad);
                    tv.setAlpha(1.0f);
                    tv.setShadowLayer(3.8f * d, 0f, 0f, Color.argb(135, 225, 244, 255));
                }
                tv.invalidate();
            } else {
                tv.getPaint().setShader(null);
                tv.setAlpha(1.0f);
                tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
                tv.invalidate();
            }
        }
    }

    private void applyColorOs17TallFont(View styleClockRoot) {
        if (!(styleClockRoot instanceof ViewGroup rootVg)) return;
        float effTall = clamp(renderedTall, 0f, 1.04f);
        boolean active = effTall > 0.025f;
        boolean wasModified = Boolean.TRUE.equals(rootVg.getTag(MODIFIED_TAG));
        applyClockContourGlowToDigits(rootVg, clockContourGlow);
        if (!active && !wasModified) return;
        rootVg.setTag(MODIFIED_TAG, active);

        applyingFontInternally = true;
        try {
            disableClippingUpTo(rootVg, 5);

            View timeView = findByClassNameContains(rootVg, "ClockTimeView", 0);
            if (timeView == null) timeView = findByClassNameContains(rootVg, "ClockContainer", 0);
            if (timeView == null) return;

            timeView.setScaleX(1.0f);
            timeView.setScaleY(1.0f);

            View singleClock = findByClassNameContains(rootVg, "SingleClockView", 0);
            ensureWrapHeight(timeView, active);
            if (singleClock != null) ensureWrapHeight(singleClock, active);
            // When resetting to stock (!active), ALWAYS clear top-right date offset cleanly!
            if (!active) {
                positionSideStackedDateAndClock(rootVg, singleClock, timeView, false,
                        styleClockRoot.getResources().getDisplayMetrics().density);
            }

            float density = styleClockRoot.getResources().getDisplayMetrics().density;
            applyCleanClockTimeTopMargin(timeView, singleClock, active, density);

            List<TextView> digitViews = new ArrayList<>();
            collectDigitTextViews(timeView, digitViews);
            if (digitViews.isEmpty()) return;

            String clockStyleName = resolveClockStyleName(rootVg);
            TextView exactMinuteTv = resolveMinuteTextView(timeView);
            boolean stackedTwoLine = (clockStyleName != null && clockStyleName.contains("VERTICAL"))
                    || isStackedTwoLineClock(timeView, digitViews, exactMinuteTv);
            boolean isCenterHoriz = !stackedTwoLine
                    && (clockStyleName != null ? clockStyleName.contains("CENTER_HORIZONTAL")
                    : isCenterAlignedHorizontalClock(timeView, rootVg));

            int styleMode = stackedTwoLine ? STYLE_STACKED_V
                    : (isCenterHoriz ? STYLE_CENTER_H : STYLE_START_H);
            lastStyleMode = styleMode;
            positionSideStackedDateAndClock(rootVg, singleClock, timeView, active && stackedTwoLine && effTall > 0.18f, density);

            // Clamp effective tallness to ColorOS 17 `KeyguardSmall` cap when Lock Screen notifications show!
            float styleTall = effTall;
            boolean shouldCompactNow = !isWallpapersEditor
                    && (sExtNotifOverrideActive ? sExtNotifCompactClock : lockNotificationsShowing);
            if (shouldCompactNow && active) {
                float cap = switch (styleMode) {
                    case STYLE_STACKED_V -> NOTIF_CAP_STACKED_V;
                    case STYLE_START_H -> NOTIF_CAP_START_H;
                    default -> NOTIF_CAP_CENTER_H;
                };
                if (styleTall > cap) styleTall = cap;
            }

            int maxHght = switch (styleMode) {
                case STYLE_STACKED_V -> STACKED_MAX_HGHT;
                case STYLE_START_H -> START_H_MAX_HGHT;
                default -> CENTER_MAX_HGHT;
            };
            int targetHght = Math.max(1, Math.min(1000, Math.round(styleTall * maxHght)));
            float normT = clamp(styleTall, 0f, 1f);
            float widthRatio = switch (styleMode) {
                case STYLE_STACKED_V -> STACKED_WIDTH_BASE + normT * STACKED_WIDTH_BOOST;
                case STYLE_START_H -> START_H_WIDTH_BASE + normT * START_H_WIDTH_BOOST;
                default -> CENTER_WIDTH_BASE + normT * CENTER_WIDTH_BOOST;
            };
            Typeface bigTf = active ? loadColorOs16BigClock06(styleClockRoot.getContext(), targetHght, userWeight) : null;

            View minuteRowTarget = null;
            if (stackedTwoLine && exactMinuteTv != null) {
                ViewParent mp = exactMinuteTv.getParent();
                if (mp instanceof View mpv && mpv != timeView && mpv.getParent() == timeView) {
                    minuteRowTarget = mpv;
                } else {
                    minuteRowTarget = exactMinuteTv;
                }
            }
            if (minuteRowTarget != null) {
                applyStackedRowGap(minuteRowTarget, active, density);
            }

            for (TextView tv : digitViews) {
                SavedTextViewState saved = tv.getTag(SAVED_STATE_TAG) instanceof SavedTextViewState s ? s : null;
                if (saved == null) {
                    if (tv.getTextSize() <= 4f) continue;
                    saved = new SavedTextViewState(tv, readNoSpaceBoolean(tv, "h"));
                    tv.setTag(SAVED_STATE_TAG, saved);
                }

                if (active && bigTf != null) {
                    writeNoSpaceBoolean(tv, "h", false);
                    writeNoSpaceBoolean(tv, "g", false);

                    int horizGrav = saved.gravity & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK;
                    if (horizGrav == 0) horizGrav = Gravity.CENTER_HORIZONTAL;
                    tv.setGravity(horizGrav | Gravity.TOP);

                    tv.setIncludeFontPadding(false);
                    tv.setTypeface(bigTf);
                    float matchedPx = saved.textSizePx * widthRatio;
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, matchedPx);

                    Paint paint = tv.getPaint();
                    paint.getFontMetricsInt(tmpFm);
                    paint.getTextBounds("08", 0, 2, tmpBounds);

                    boolean isBottomStacked = stackedTwoLine && isBottomRowTextView(tv, exactMinuteTv, digitViews);
                    int topHeadroom = isBottomStacked
                            ? Math.round(2f * density)
                            : Math.max(Math.round(4f * density), Math.round(saved.textSizePx * 0.14f));
                    int ascentMag = Math.max(Math.round(matchedPx * 0.68f), -tmpFm.ascent);
                    int boundsTop = tmpBounds.top < 0 ? tmpBounds.top : -Math.round(matchedPx * 0.68f);
                    // Analytical FreeType floor for OPPOBigClock06.ttf (bounds.bottom = 0.08..3.54 * textSize across HGHT 1..1000)
                    // guarantees digits NEVER get horizontally chopped or vanish during drag or style switches!
                    int analyticalBottom = Math.round(matchedPx * (0.09f + 3.46f * (targetHght / 1000f)));
                    int inkBottomFromBaseline = Math.max(tmpBounds.bottom, analyticalBottom);

                    int padTop = Math.max(0, (-ascentMag - boundsTop) + topHeadroom);
                    // ZERO negative paddingBottom EVER! Use exact height = baseline + inkBottom + breathing pad!
                    tv.setPadding(saved.padL, padTop, saved.padR, 0);
                    int exactHeightPx = padTop + ascentMag + inkBottomFromBaseline + Math.round(6f * density);

                    ViewGroup.LayoutParams lp = tv.getLayoutParams();
                    if (lp != null) {
                        boolean lpChanged = false;
                        if (lp.width > 0) {
                            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                            lpChanged = true;
                        }
                        if (lp.height != exactHeightPx) {
                            lp.height = exactHeightPx;
                            lpChanged = true;
                        }
                        if (isBottomStacked && tv == minuteRowTarget && lp instanceof ViewGroup.MarginLayoutParams mlp) {
                            int wantM = Math.round(6f * density);
                            if (mlp.topMargin != wantM) {
                                mlp.topMargin = wantM;
                                lpChanged = true;
                            }
                        }
                        if (lpChanged) tv.setLayoutParams(lp);
                    }
                    tv.requestLayout();
                    tv.invalidate();
                } else if (!active) {
                    tv.setGravity(saved.gravity);
                    tv.setTypeface(saved.typeface);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, saved.textSizePx);
                    tv.setIncludeFontPadding(saved.includeFontPadding);
                    tv.setPadding(saved.padL, saved.padT, saved.padR, saved.padB);
                    if (saved.noSpaceH != null) {
                        writeNoSpaceBoolean(tv, "h", saved.noSpaceH);
                        writeNoSpaceBoolean(tv, "g", false);
                    }
                    ViewGroup.LayoutParams lp = tv.getLayoutParams();
                    if (lp != null) {
                        boolean lpChanged = false;
                        if (lp.width != saved.lpWidth) {
                            lp.width = saved.lpWidth;
                            lpChanged = true;
                        }
                        if (lp.height != saved.lpHeight) {
                            lp.height = saved.lpHeight;
                            lpChanged = true;
                        }
                        if (lp instanceof ViewGroup.MarginLayoutParams mlp && mlp.topMargin != saved.topMargin) {
                            mlp.topMargin = saved.topMargin;
                            lpChanged = true;
                        }
                        if (lpChanged) tv.setLayoutParams(lp);
                    }
                    tv.forceLayout();
                    tv.requestLayout();
                    tv.invalidate();
                }
            }

            View clockContainer = findByClassNameContains(rootVg, "ClockContainer", 0);
            if (!active) {
                // Force fresh WRAP_CONTENT measurement on ClockTimeView & its hour/minute rows so `02 / 30` NEVER leaves a gap!
                if (timeView instanceof ViewGroup tvVg) {
                    for (int ci = 0; ci < tvVg.getChildCount(); ci++) {
                        View rc = tvVg.getChildAt(ci);
                        if (rc != null) { rc.forceLayout(); rc.requestLayout(); }
                    }
                }
                timeView.forceLayout();
                if (singleClock != null) singleClock.forceLayout();
                if (clockContainer != null) clockContainer.forceLayout();
                rootVg.forceLayout();
            }
            timeView.requestLayout();
            if (singleClock != null) singleClock.requestLayout();
            if (clockContainer != null) clockContainer.requestLayout();
            rootVg.requestLayout();

            if (!isWallpapersEditor) {
                rootVg.post(() -> {
                    syncSystemUiClockHeightField(rootVg);
                    ViewParent p = rootVg.getParent();
                    if (p != null) p.requestLayout();
                });
            } else {
                EditorHandleOverlay ov = clockToOverlay.get(styleClockRoot);
                if (ov != null) {
                    ov.post(ov::syncHandleBounds);
                    if (!active) {
                        final View scFinal = singleClock;
                        final View ccFinal = clockContainer;
                        main.postDelayed(() -> {
                            if (!closed && rootVg.isAttachedToWindow()) {
                                if (scFinal != null) { scFinal.forceLayout(); scFinal.requestLayout(); }
                                if (ccFinal != null) { ccFinal.forceLayout(); ccFinal.requestLayout(); }
                                rootVg.forceLayout();
                                rootVg.requestLayout();
                                ov.syncHandleBounds();
                            }
                        }, 60L);
                    }
                }
            }
        } finally {
            applyingFontInternally = false;
        }
    }

    /**
     * Computes actual ink top & bottom inside a TextView in local pixels using Paint.getTextBounds,
     * immune to OPPOBigClock06.ttf's fixed `fm.descent` or stale WrapGridLayout heights!
     */
    private static float computeTextViewInkTopLocal(TextView tv) {
        if (tv == null) return 0f;
        int baseline = tv.getBaseline();
        if (baseline <= 0) return tv.getPaddingTop();
        CharSequence t = tv.getText();
        if (t == null || t.length() == 0) return tv.getPaddingTop();
        String sample = isTimeDigitsText(t) ? "08" : t.toString();
        Rect b = new Rect();
        tv.getPaint().getTextBounds(sample, 0, Math.min(sample.length(), 12), b);
        return clamp(baseline + b.top, 0f, Math.max(0f, tv.getHeight()));
    }

    private static float computeTextViewInkBottomLocal(TextView tv) {
        if (tv == null) return 0f;
        int baseline = tv.getBaseline();
        if (baseline <= 0) return tv.getHeight();
        CharSequence t = tv.getText();
        if (t == null || t.length() == 0) return tv.getHeight();
        String sample = isTimeDigitsText(t) ? "08" : t.toString();
        Rect b = new Rect();
        tv.getPaint().getTextBounds(sample, 0, Math.min(sample.length(), 12), b);
        float inkB = baseline + b.bottom;
        return inkB > 4f ? inkB : tv.getHeight();
    }

    private static TextView resolveMinuteTextView(View timeView) {
        if (timeView == null) return null;
        try {
            Method m = timeView.getClass().getMethod("getTimeMinuteTextView");
            Object res = m.invoke(timeView);
            if (res instanceof TextView tv) return tv;
        } catch (Throwable ignored) {}
        return null;
    }

    private static String resolveClockStyleName(ViewGroup rootVg) {
        if (rootVg == null) return null;
        View container = findByClassNameContains(rootVg, "ClockContainer", 0);
        if (container != null) {
            try {
                Method m = container.getClass().getMethod("getClockStyle");
                Object style = m.invoke(container);
                if (style != null) return style.toString();
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean isCenterAlignedHorizontalClock(View timeView, ViewGroup rootVg) {
        if (timeView == null || rootVg == null || rootVg.getWidth() <= 0 || timeView.getWidth() <= 0) {
            return true;
        }
        int[] rLoc = new int[2];
        int[] tLoc = new int[2];
        try {
            rootVg.getLocationInWindow(rLoc);
            timeView.getLocationInWindow(tLoc);
            float rootCenter = rLoc[0] + rootVg.getWidth() * 0.5f;
            float timeCenter = tLoc[0] + timeView.getWidth() * 0.5f;
            return Math.abs(rootCenter - timeCenter) < rootVg.getWidth() * 0.12f;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static boolean isBottomRowTextView(TextView tv, TextView exactMinuteTv, List<TextView> allDigits) {
        if (exactMinuteTv != null) return tv == exactMinuteTv;
        int[] loc = new int[2];
        int minY = Integer.MAX_VALUE;
        int myY = 0;
        for (TextView other : allDigits) {
            if (other.getVisibility() != View.VISIBLE) continue;
            try {
                other.getLocationInWindow(loc);
                minY = Math.min(minY, loc[1]);
                if (other == tv) myY = loc[1];
            } catch (Throwable ignored) {}
        }
        return minY < Integer.MAX_VALUE && (myY - minY) > 18;
    }

    private static void applyStackedRowGap(View rowView, boolean active, float density) {
        ViewGroup.LayoutParams lp = rowView.getLayoutParams();
        if (!(lp instanceof ViewGroup.MarginLayoutParams mlp)) return;
        if (active) {
            if (rowView.getTag(SAVED_ROW_MARGIN_T_TAG) == null) {
                rowView.setTag(SAVED_ROW_MARGIN_T_TAG, mlp.topMargin);
            }
            int wantM = Math.round(6f * density);
            if (mlp.topMargin != wantM) {
                mlp.topMargin = wantM;
                rowView.setLayoutParams(mlp);
            }
        } else if (rowView.getTag(SAVED_ROW_MARGIN_T_TAG) instanceof Integer origM) {
            if (mlp.topMargin != origM) {
                mlp.topMargin = origM;
                rowView.setLayoutParams(mlp);
            }
            rowView.setTag(SAVED_ROW_MARGIN_T_TAG, null);
        }
    }

    private void applyCleanClockTimeTopMargin(View timeView, View singleClock, boolean active, float density) {
        ViewGroup.LayoutParams lp = timeView.getLayoutParams();
        if (!(lp instanceof ViewGroup.MarginLayoutParams mlp)) return;
        if (active) {
            if (timeView.getTag(SAVED_TIMEVIEW_MARGIN_T_TAG) == null) {
                timeView.setTag(SAVED_TIMEVIEW_MARGIN_T_TAG, mlp.topMargin);
            }
            int origM = timeView.getTag(SAVED_TIMEVIEW_MARGIN_T_TAG) instanceof Integer i ? i : 0;
            int extraPx = (lastStyleMode == STYLE_STACKED_V)
                    ? 0
                    : (isWallpapersEditor ? Math.round(4f * density) : Math.round(14f * density));
            int targetM = Math.max(origM, 0) + extraPx;
            if (mlp.topMargin != targetM) {
                mlp.topMargin = targetM;
                timeView.setLayoutParams(mlp);
            }
        } else if (timeView.getTag(SAVED_TIMEVIEW_MARGIN_T_TAG) instanceof Integer origM) {
            if (mlp.topMargin != origM) {
                mlp.topMargin = origM;
                timeView.setLayoutParams(mlp);
            }
            timeView.setTag(SAVED_TIMEVIEW_MARGIN_T_TAG, null);
        }
    }

    private void positionSideStackedDateAndClock(ViewGroup rootVg, View singleClock, View timeView,
                                                 boolean sideTopRightMode, float density) {
        if (!(singleClock instanceof ViewGroup scVg) || timeView == null) return;
        if (!sideTopRightMode) {
            // ALWAYS reset EVERY non-ClockTimeView child & timeView so date NEVER sticks at top-right on Center/Left styles!
            for (int i = 0; i < scVg.getChildCount(); i++) {
                View ch = scVg.getChildAt(i);
                if (ch == null || ch == timeView) continue;
                if (ch.getTranslationX() != 0f) ch.setTranslationX(0f);
                if (ch.getTranslationY() != 0f) ch.setTranslationY(0f);
                ch.setTag(DATE_MOVED_TAG, Boolean.FALSE);
            }
            if (timeView.getTranslationY() != 0f) timeView.setTranslationY(0f);
            return;
        }

        View dateView = null;
        for (int i = 0; i < scVg.getChildCount(); i++) {
            View ch = scVg.getChildAt(i);
            if (ch == null || ch == timeView || ch.getVisibility() != View.VISIBLE) continue;
            if (ch.getHeight() > 0 && ch.getTop() <= timeView.getTop() + Math.round(32f * density)) {
                dateView = ch;
                break;
            }
        }
        if (dateView == null) return;
        dateView.setTag(DATE_MOVED_TAG, Boolean.TRUE);

        int containerW = scVg.getWidth() > 0 ? scVg.getWidth() : rootVg.getWidth();
        int dateW = dateView.getWidth();
        int rightMargin = Math.max(Math.round(34f * density), Math.round(containerW * 0.09f));
        float targetTx = (containerW > dateW + rightMargin && dateW > 10)
                ? Math.max(0f, (containerW - rightMargin - dateW) - dateView.getLeft())
                : 0f;
        dateView.setTranslationX(targetTx);
        dateView.setTranslationY(Math.round(8f * density));

        float liftY = -Math.max(0, dateView.getHeight() - Math.round(6f * density));
        timeView.setTranslationY(liftY);
    }

    private static void ensureWrapHeight(View v, boolean active) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp == null) return;
        if (active) {
            if (v.getTag(SAVED_LP_H_TAG) == null) {
                v.setTag(SAVED_LP_H_TAG, lp.height);
            }
            if (lp.height > 0) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                v.setLayoutParams(lp);
            }
        } else if (v.getTag(SAVED_LP_H_TAG) instanceof Integer origH) {
            if (lp.height != origH) {
                lp.height = origH;
                v.setLayoutParams(lp);
            }
            v.setTag(SAVED_LP_H_TAG, null);
        }
    }

    private static boolean isStackedTwoLineClock(View timeView, List<TextView> digitViews, TextView exactMinuteTv) {
        if (timeView instanceof LinearLayout ll && ll.getOrientation() == LinearLayout.VERTICAL) {
            return true;
        }
        boolean hasVisibleColon = false;
        int visibleNumericCount = 0;
        int minTop = Integer.MAX_VALUE;
        int maxTop = Integer.MIN_VALUE;
        for (TextView tv : digitViews) {
            if (tv.getVisibility() != View.VISIBLE) continue;
            CharSequence t = tv.getText();
            if (t == null || t.length() == 0) continue;
            if (":".contentEquals(t)) {
                hasVisibleColon = true;
                continue;
            }
            visibleNumericCount++;
            int[] loc = new int[2];
            try {
                tv.getLocationInWindow(loc);
                minTop = Math.min(minTop, loc[1]);
                maxTop = Math.max(maxTop, loc[1]);
            } catch (Throwable ignored) {}
        }
        if (visibleNumericCount >= 2 && !hasVisibleColon) return true;
        if (exactMinuteTv != null && minTop < Integer.MAX_VALUE && (maxTop - minTop) > 18) return true;
        return minTop < Integer.MAX_VALUE && (maxTop - minTop) > 22;
    }

    private static Boolean readNoSpaceBoolean(TextView tv, String fieldName) {
        if (!tv.getClass().getName().contains("NoSpaceTextView")) return null;
        try {
            Field f = findField(tv.getClass(), fieldName);
            if (f != null && f.getType() == boolean.class) return f.getBoolean(tv);
        } catch (Throwable ignored) {}
        return null;
    }

    private static void writeNoSpaceBoolean(TextView tv, String fieldName, boolean value) {
        if (!tv.getClass().getName().contains("NoSpaceTextView")) return;
        try {
            Field f = findField(tv.getClass(), fieldName);
            if (f != null && f.getType() == boolean.class) f.setBoolean(tv, value);
        } catch (Throwable ignored) {}
    }

    private static void disableClippingUpTo(ViewGroup vg, int levels) {
        if (vg == null || levels < 0) return;
        vg.setClipChildren(false);
        vg.setClipToPadding(false);
        for (int i = 0; i < vg.getChildCount(); i++) {
            if (vg.getChildAt(i) instanceof ViewGroup child) {
                disableClippingUpTo(child, levels - 1);
            }
        }
    }

    private static void collectDigitTextViews(View v, List<TextView> out) {
        if (v instanceof TextView tv) {
            CharSequence txt = tv.getText();
            if ((txt != null && txt.length() > 0 && txt.length() <= 6 && isTimeDigitsText(txt))
                    || tv.getTag(SAVED_STATE_TAG) != null) {
                out.add(tv);
            }
        }
        if (v instanceof ViewGroup vg) {
            vg.setClipChildren(false);
            vg.setClipToPadding(false);
            for (int i = 0; i < vg.getChildCount(); i++) {
                collectDigitTextViews(vg.getChildAt(i), out);
            }
        }
    }

    private static void collectAllVisibleTextViewsStatic(View v, List<TextView> out) {
        if (v == null || v.getVisibility() != View.VISIBLE || v.getAlpha() <= 0.05f) return;
        if (v instanceof TextView tv) {
            CharSequence txt = tv.getText();
            if (txt != null && txt.length() > 0) out.add(tv);
        } else if (v instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                collectAllVisibleTextViewsStatic(vg.getChildAt(i), out);
            }
        }
    }

    private static View findByClassNameContains(ViewGroup vg, String token, int depth) {
        if (vg == null || depth > 6) return null;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View ch = vg.getChildAt(i);
            if (ch == null) continue;
            if (ch.getClass().getName().contains(token)) return ch;
            if (ch instanceof ViewGroup childVg) {
                View nested = findByClassNameContains(childVg, token, depth + 1);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    private static boolean isTimeDigitsText(CharSequence cs) {
        boolean hasDigitOrColon = false;
        for (int i = 0; i < cs.length(); i++) {
            char c = cs.charAt(i);
            if ((c >= '0' && c <= '9') || c == ':') hasDigitOrColon = true;
            else if (c != ' ' && c != '\n') return false;
        }
        return hasDigitOrColon;
    }

    private static float computeCumulativeScaleX(View v) {
        float s = 1f;
        View cur = v;
        int hops = 0;
        while (cur != null && hops < 12) {
            s *= cur.getScaleX();
            ViewParent p = cur.getParent();
            cur = (p instanceof View pv) ? pv : null;
            hops++;
        }
        return Math.max(0.1f, Math.abs(s));
    }

    private static float computeCumulativeScaleY(View v) {
        float s = 1f;
        View cur = v;
        int hops = 0;
        while (cur != null && hops < 12) {
            s *= cur.getScaleY();
            ViewParent p = cur.getParent();
            cur = (p instanceof View pv) ? pv : null;
            hops++;
        }
        return Math.max(0.1f, Math.abs(s));
    }

    // =========================================================================
    // ColorOS 17 Depth-Safe HandleView Overlay (Mounted ABOVE Depth Foreground!)
    // =========================================================================
    private void attachEditorDragOverlay(View clockView) {
        if (closed || clockView == null || !clockView.isAttachedToWindow()) return;
        float density = clockView.getResources().getDisplayMetrics().density;
        if (clockView.getWidth() < Math.round(120f * density)) return;

        WeakReference<ViewGroup> preferredRef = clockToOverlayHost.get(clockView);
        ViewGroup hostGroup = preferredRef != null ? preferredRef.get() : null;
        if (hostGroup == null || !hostGroup.isAttachedToWindow()) {
            ViewParent parent = clockView.getParent();
            if (!(parent instanceof ViewGroup pg)) return;
            hostGroup = pg;
        }

        EditorHandleOverlay existing = clockToOverlay.get(clockView);
        if (existing != null) {
            if (existing.getParent() != hostGroup) {
                if (existing.getParent() instanceof ViewGroup oldP) oldP.removeView(existing);
                hostGroup.addView(existing, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            existing.setTranslationZ(96f * density);
            existing.bringToFront();
            existing.syncHandleBounds();
            return;
        }

        EditorHandleOverlay overlay = new EditorHandleOverlay(clockView);
        clockToOverlay.put(clockView, overlay);
        hostGroup.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.setTranslationZ(96f * density);
        overlay.bringToFront();
        overlay.syncHandleBounds();
    }

    private final class EditorHandleOverlay extends View {
        private final WeakReference<View> clockRef;
        private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handleShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path handlePath = new Path();
        private final RectF visibleBox = new RectF();
        private final RectF arcRect = new RectF();
        private final Rect globalRect = new Rect();
        private final int[] myLoc = new int[2];
        private final int[] childLoc = new int[2];
        private final ViewTreeObserver.OnPreDrawListener preDrawListener;
        private VelocityTracker velocityTracker;
        private boolean dragging;
        private float startRawY;
        private float startTall;
        private float handlePressScale = 1.0f;
        private long lastTapMs = 0L;

        EditorHandleOverlay(View clockView) {
            super(clockView.getContext());
            this.clockRef = new WeakReference<>(clockView);
            float d = getResources().getDisplayMetrics().density;

            boxPaint.setStyle(Paint.Style.STROKE);
            boxPaint.setStrokeWidth(1.45f * d);
            boxPaint.setColor(0x99FFFFFF);

            handlePaint.setStyle(Paint.Style.STROKE);
            handlePaint.setStrokeCap(Paint.Cap.ROUND);
            handlePaint.setStrokeWidth(4.5f * d);
            handlePaint.setColor(Color.WHITE);

            handleShadow.setStyle(Paint.Style.STROKE);
            handleShadow.setStrokeCap(Paint.Cap.ROUND);
            handleShadow.setStrokeWidth(7.2f * d);
            handleShadow.setColor(0x5A000000);

            preDrawListener = () -> {
                syncHandleBounds();
                return true;
            };
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            try { getViewTreeObserver().addOnPreDrawListener(preDrawListener); } catch (Throwable ignored) {}
            syncHandleBounds();
        }

        @Override protected void onDetachedFromWindow() {
            try { getViewTreeObserver().removeOnPreDrawListener(preDrawListener); } catch (Throwable ignored) {}
            recycleVelocityTracker();
            super.onDetachedFromWindow();
        }

        private void recycleVelocityTracker() {
            if (velocityTracker != null) {
                try { velocityTracker.recycle(); } catch (Throwable ignored) {}
                velocityTracker = null;
            }
        }

        private boolean isEditorCardActive(View clock) {
            if (clock == null || !clock.isAttachedToWindow() || !clock.isShown() || !isShown()) return false;
            int screenW = getResources().getDisplayMetrics().widthPixels;
            if (screenW <= 0) return false;

            float onScreenW = getWidth() * computeCumulativeScaleX(this);
            if (onScreenW >= screenW * 0.88f) return false;

            if (getGlobalVisibleRect(globalRect)) {
                if (globalRect.width() >= screenW * 0.88f) return false;
            }
            return true;
        }

        void syncHandleBounds() {
            View clock = clockRef.get();
            if (!isEditorCardActive(clock) || getWidth() <= 20 || getHeight() <= 20) {
                syncNativeEditBoxSuppression(clock, true);
                if (!visibleBox.isEmpty()) {
                    visibleBox.setEmpty();
                    invalidate();
                }
                return;
            }

            // Keep overlay strictly above Depth foreground cutout even if OOS15 reorders children!
            if (getParent() instanceof ViewGroup pg && pg.indexOfChild(this) != pg.getChildCount() - 1) {
                bringToFront();
            }
            syncNativeEditBoxSuppression(clock, true);

            ViewGroup vg = (clock instanceof ViewGroup g) ? g : null;
            if (vg == null) return;
            View singleClock = findByClassNameContains(vg, "SingleClockView", 0);
            View timeView = findByClassNameContains(vg, "ClockTimeView", 0);
            if (renderedTall > 0.025f && lastStyleMode == STYLE_STACKED_V && timeView != null) {
                TextView minTv = resolveMinuteTextView(timeView);
                if (minTv != null) {
                    ViewParent mp = minTv.getParent();
                    View rowT = (mp instanceof View mpv && mpv != timeView && mpv.getParent() == timeView) ? mpv : minTv;
                    applyStackedRowGap(rowT, true, getResources().getDisplayMetrics().density);
                }
            }

            try {
                getLocationOnScreen(myLoc);
            } catch (Throwable ignored) {
                return;
            }
            float myScaleX = computeCumulativeScaleX(this);
            float myScaleY = computeCumulativeScaleY(this);

            // Compute TIGHT glyph-ink union bounds (NEVER trusts stale tv.getHeight()!)
            float uL = Float.MAX_VALUE, uT = Float.MAX_VALUE;
            float uR = -Float.MAX_VALUE, uB = -Float.MAX_VALUE;

            View scanRoot = (lastStyleMode == STYLE_STACKED_V && renderedTall > 0.18f && timeView != null) ? timeView : (singleClock != null ? singleClock : (timeView != null ? timeView : vg));
            List<TextView> allClockTexts = new ArrayList<>();
            collectAllVisibleTextViewsStatic(scanRoot, allClockTexts);

            for (TextView tv : allClockTexts) {
                if (tv.getWidth() <= 2 || tv.getHeight() <= 2) continue;
                try {
                    tv.getLocationOnScreen(childLoc);
                } catch (Throwable ignored) {
                    continue;
                }
                float csx = computeCumulativeScaleX(tv);
                float csy = computeCumulativeScaleY(tv);
                float inkT = computeTextViewInkTopLocal(tv);
                float inkB = computeTextViewInkBottomLocal(tv);
                float l = (childLoc[0] - myLoc[0]) / myScaleX;
                float t = (childLoc[1] - myLoc[1] + inkT * csy) / myScaleY;
                float r = l + (tv.getWidth() * csx) / myScaleX;
                float b = (childLoc[1] - myLoc[1] + inkB * csy) / myScaleY;
                if (b <= t + 2f) {
                    t = (childLoc[1] - myLoc[1]) / myScaleY;
                    b = t + (tv.getHeight() * csy) / myScaleY;
                }
                uL = Math.min(uL, l);
                uT = Math.min(uT, t);
                uR = Math.max(uR, r);
                uB = Math.max(uB, b);
            }

            if (uL >= uR || uT >= uB) return;

            float padH = dp(12f);
            float padTop = dp(10f);
            float padBot = dp(12f);
            float nl = clamp(uL - padH, dp(8f), Math.max(dp(8f), getWidth() - dp(80f)));
            float nt = clamp(uT - padTop, dp(10f), Math.max(dp(10f), getHeight() - dp(64f)));
            float nr = clamp(uR + padH, nl + dp(76f), getWidth() - dp(8f));
            float nb = clamp(uB + padBot, nt + dp(56f), getHeight() - dp(10f));

            if (Math.abs(visibleBox.left - nl) > 0.5f || Math.abs(visibleBox.top - nt) > 0.5f
                    || Math.abs(visibleBox.right - nr) > 0.5f || Math.abs(visibleBox.bottom - nb) > 0.5f) {
                visibleBox.set(nl, nt, nr, nb);
                invalidate();
            }
        }

        boolean tryStartRawDrag(MotionEvent event) {
            View clock = clockRef.get();
            if (!isEditorCardActive(clock)) return false;
            syncHandleBounds();
            if (visibleBox.isEmpty()) return false;
            try {
                getLocationOnScreen(myLoc);
            } catch (Throwable ignored) {
                return false;
            }
            float myScaleX = computeCumulativeScaleX(this);
            float myScaleY = computeCumulativeScaleY(this);
            float lx = (event.getRawX() - myLoc[0]) / myScaleX;
            float ly = (event.getRawY() - myLoc[1]) / myScaleY;

            float hit = dp(52f);
            if (lx >= visibleBox.right - hit && lx <= visibleBox.right + dp(26f)
                    && ly >= visibleBox.bottom - hit && ly <= visibleBox.bottom + dp(26f)) {
                long now = SystemClock.uptimeMillis();
                if (now - lastTapMs < 300L) {
                    lastTapMs = 0L;
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    saveAndBroadcast(getContext(), 0f, userWeight, true);
                    driveSpringTo(0f, -0.8f, clock);
                    return true;
                }
                lastTapMs = now;
                dragging = true;
                handlePressScale = 1.15f;
                startRawY = event.getRawY();
                startTall = clamp(renderedTall, 0f, 1f);
                recycleVelocityTracker();
                velocityTracker = VelocityTracker.obtain();
                velocityTracker.addMovement(event);
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                invalidate();
                return true;
            }
            return false;
        }

        void onRawDragEvent(MotionEvent event) {
            View clock = clockRef.get();
            if (clock == null || !dragging) return;
            if (velocityTracker != null) velocityTracker.addMovement(event);

            int action = event.getActionMasked();
            float dragRange = (lastStyleMode == STYLE_STACKED_V)
                    ? Math.max(dp(220f), getHeight() * 0.52f)
                    : Math.max(dp(170f), getHeight() * 0.42f);
            if (action == MotionEvent.ACTION_MOVE) {
                float dy = event.getRawY() - startRawY;
                float rawTall = startTall + (dy / dragRange);

                float rubberTarget;
                if (rawTall < 0f) {
                    rubberTarget = 0f;
                } else if (rawTall > 1f) {
                    float over = rawTall - 1f;
                    rubberTarget = 1f + (over / (1f + over * 5.0f)) * 0.14f;
                } else {
                    rubberTarget = rawTall;
                }

                if (rawTall <= 0.02f && userTall > 0.02f) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else if (rawTall >= 0.98f && userTall < 0.98f) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                userTall = clamp(rawTall, MIN_TALL, MAX_TALL);
                driveSpringTo(rubberTarget, Float.NaN, clock);
                invalidate();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                handlePressScale = 1.0f;
                float velTallPerSec = 0f;
                if (velocityTracker != null) {
                    velocityTracker.computeCurrentVelocity(1000);
                    velTallPerSec = clamp(velocityTracker.getYVelocity() / dragRange, -3.5f, 3.5f);
                    recycleVelocityTracker();
                }
                float projected = clamp(userTall + velTallPerSec * 0.055f, MIN_TALL, MAX_TALL);
                float snapTarget = projected < 0.07f ? 0f : (projected > 0.93f ? 1f : projected);
                saveAndBroadcast(getContext(), snapTarget, userWeight, true);
                driveSpringTo(snapTarget, velTallPerSec * 0.55f, clock);
                invalidate();
            }
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) return tryStartRawDrag(event);
            if (dragging) {
                onRawDragEvent(event);
                return true;
            }
            return false;
        }

        @Override protected void onDraw(Canvas canvas) {
            View clock = clockRef.get();
            if (!isEditorCardActive(clock) || visibleBox.isEmpty()) return;

            float corner = dp(18f);
            boxPaint.setColor(dragging ? 0xEBFFFFFF : 0x80FFFFFF);
            canvas.drawRoundRect(visibleBox, corner, corner, boxPaint);

            float arcDia = corner * 2.0f;
            arcRect.set(
                    visibleBox.right - arcDia,
                    visibleBox.bottom - arcDia,
                    visibleBox.right,
                    visibleBox.bottom);
            handlePath.reset();
            handlePath.addArc(arcRect, 0f, 90f);

            int save = canvas.save();
            try {
                if (handlePressScale != 1.0f) {
                    canvas.scale(handlePressScale, handlePressScale, visibleBox.right - corner * 0.35f, visibleBox.bottom - corner * 0.35f);
                }
                canvas.drawPath(handlePath, handleShadow);
                canvas.drawPath(handlePath, handlePaint);
            } finally {
                canvas.restoreToCount(save);
            }
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static Class<?> findClass(ClassLoader loader, String name) {
        try { return loader.loadClass(name); } catch (ClassNotFoundException | LinkageError ignored) { return null; }
    }

    private static Field findField(Class<?> cls, String name) {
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

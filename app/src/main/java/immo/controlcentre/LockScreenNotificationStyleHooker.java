package immo.controlcentre;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.Log;
import android.util.LruCache;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.TextView;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Authentic ColorOS 17 Lock Screen Notification & Media Capsule Engine for OxygenOS 15 (V16.5).
 *
 * Key V16.5 upgrades:
 *  - Mounts a dedicated `CapsuleOverlayView` DIRECTLY inside `KeyguardBottomAreaView` (the exact
 *    parent of the Flashlight & Camera circular buttons!) so the Capsule matches `1000204034.jpg`
 *    pixel-for-pixel: exact Torch/Camera diameter height (~57dp), exact vertical centerY (0px drift!),
 *    exact ~49% width (~176dp, 3.06:1 aspect ratio), pure semicircular ends (`height / 2`), and
 *    100% automatic hiding of ALL middle children (`"Swipe up to unlock"` AND `^` chevron arrow!).
 *  - Single swipeable ColorOS 17 Capsule: horizontal swipe left/right smoothly switches between
 *    Media Capsule & Notification Capsule; tap or swipe UP fans out all cards cleanly below the clock!
 *  - Fixed ColorOS 17 Lock Screen Stack Cards: bottom-center pivot + matched height clamping prevents
 *    taller back cards from poking above Card #0, while guaranteeing solid frosted Material Blur cards!
 */
public final class LockScreenNotificationStyleHooker {
    private static final String TAG = ControlCentreModule.TAG;
    private static final int STATE_KEYGUARD = 1;
    private static final int SIDE_BTN_GLASS_TAG = 0x5A7B6401;
    private static final int SIDE_BTN_ORIG_BG_TAG = 0x5A7B6402;

    private static volatile boolean sLockScreenActive = false;
    private static volatile boolean sCollapsedLockStackActive = false;

    public static boolean isLockScreenActive() {
        return sLockScreenActive;
    }

    public static boolean isCollapsedLockStackActive() {
        return sLockScreenActive && sCollapsedLockStackActive;
    }

    private final XposedModule module;
    private final SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener;
    private final List<HookHandle> hooks = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    private volatile PanelSettings.NotifStack stackCfg = PanelSettings.DEFAULT_NOTIF_STACK;
    private volatile PanelSettings.LiquidGlass glassCfg = PanelSettings.DEFAULT_LIQUID_GLASS;
    private volatile boolean closed;

    private WeakReference<ViewGroup> nsslRef;
    private WeakReference<ViewGroup> bottomAreaRef;
    private WeakReference<CapsuleOverlayView> capsuleOverlayRef;
    private WeakReference<View> startShortcutBtnRef;
    private WeakReference<View> endShortcutBtnRef;

    private volatile boolean isKeyguardState = false;
    private volatile boolean isDozing = false;
    private volatile float lastKgFactor = 0f;
    private volatile boolean userExpanded = false;
    private volatile float expandProgress = 0f;
    private volatile float expandTarget = 0f;
    private volatile float expandVelocity = 0f;
    private volatile boolean springRunning = false;
    private long lastSpringNs = 0L;

    private volatile int lastVisibleNotifCount = 0;
    private final List<String> lastNotifPackages = new ArrayList<>(4);
    private final LruCache<String, Drawable> appIconCache = new LruCache<>(24);

    // Live Lock Screen Media Player snapshot
    private WeakReference<View> mediaContainerRef;
    private WeakReference<View> mediaPlayBtnRef;
    private Drawable mediaCoverDrawable;
    private String mediaTitle = "";
    private String mediaArtist = "";
    private boolean mediaHasActiveCard = false;

    // ColorOS 17 single swipeable capsule pager (0 = Media, 1 = Notifications)
    private volatile int activeCapsulePage = 0;
    private volatile float capsuleDragOffsetX = 0f;

    // Stack hit area in NSSL local coords
    private final RectF stackHitRect = new RectF();
    private final int[] nsslScreenLoc = new int[2];
    private boolean nsslTrackingStack = false;
    private float nsslDownX, nsslDownY;

    // Reflection caches
    private Class<?> rowCls;
    private Class<?> mediaContainerCls;
    private Method mAmbIsOnKeyguard;
    private Method mAmbGetFractionToShade;
    private Method mAmbGetDozeAmount;
    private Method mRowGetEntry;
    private Method mEntryGetSbn;
    private Method mGetViewState;
    private Method mRequestChildrenUpdate;
    private Field fRowPrivateLayout;
    private Field fAlgoVisibleChildren;
    private Field fStateYTrans;
    private Field fStateZTrans;
    private Field fStateAlpha;
    private Field fStateScaleX;
    private Field fStateScaleY;
    private Field fStateHeight;
    private Field fStateClipTop;
    private Field fStateClipBottom;
    private Field fStateHidden;
    private Field fStateGone;
    private Field fNsslAmbient;

    private final Choreographer.FrameCallback springCb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            if (closed || !springRunning) return;
            float dt = (lastSpringNs == 0L)
                    ? 0.016f
                    : clamp((frameTimeNanos - lastSpringNs) / 1_000_000_000f, 0.004f, 0.033f);
            lastSpringNs = frameTimeNanos;

            float disp = expandProgress - expandTarget;
            float accel = -320f * disp - 33f * expandVelocity;
            expandVelocity += accel * dt;
            expandProgress = clamp(expandProgress + expandVelocity * dt, 0f, 1f);

            requestUiRefresh();

            if (Math.abs(expandProgress - expandTarget) < 0.003f && Math.abs(expandVelocity) < 0.015f) {
                expandProgress = expandTarget;
                expandVelocity = 0f;
                springRunning = false;
                requestUiRefresh();
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }
    };

    private LockScreenNotificationStyleHooker(XposedModule module, SharedPreferences prefs) {
        this.module = module;
        this.prefs = prefs;
        reloadPrefs();
        prefsListener = (sp, key) -> {
            if (PanelSettings.NOTIF_STACK.equals(key) || PanelSettings.LIQUID_GLASS.equals(key)) {
                reloadPrefs();
                main.post(this::onStyleConfigChanged);
            }
        };
        if (prefs != null) prefs.registerOnSharedPreferenceChangeListener(prefsListener);
    }

    private void reloadPrefs() {
        if (prefs == null) return;
        try {
            stackCfg = PanelSettings.readNotifStack(prefs);
            glassCfg = PanelSettings.readLiquidGlass(prefs);
        } catch (Throwable ignored) {}
    }

    private void onStyleConfigChanged() {
        userExpanded = false;
        expandProgress = 0f;
        expandTarget = 0f;
        expandVelocity = 0f;
        stopSpring();
        restoreAllRowContentAlpha();
        syncClockNotificationHarmony();
        requestUiRefresh();
    }

    public static LockScreenNotificationStyleHooker install(XposedModule module, ClassLoader loader) {
        try {
            SharedPreferences remote = module.getRemotePreferences(PanelSettings.PREFERENCES);
            LockScreenNotificationStyleHooker hooker = new LockScreenNotificationStyleHooker(module, remote);
            int count = hooker.installHooks(loader);
            module.log(Log.INFO, TAG, "AstroResize V16.8 LockScreenNotificationStyleHooker active (" + count + " hooks)");
            return hooker;
        } catch (Throwable t) {
            module.log(Log.WARN, TAG, "LockScreenNotificationStyleHooker unavailable: " + t.getMessage());
            return null;
        }
    }

    public void close() {
        closed = true;
        sLockScreenActive = false;
        sCollapsedLockStackActive = false;
        stopSpring();
        restoreAllRowContentAlpha();
        restoreMiddleBottomAreaChildren();
        CapsuleOverlayView ov = capsuleOverlayRef != null ? capsuleOverlayRef.get() : null;
        if (ov != null && ov.getParent() instanceof ViewGroup pg) {
            try { pg.removeView(ov); } catch (Throwable ignored) {}
        }
        NativeLockClockResizeHooker.setExternalLockNotifOverride(false, false);
        if (prefs != null && prefsListener != null) {
            try { prefs.unregisterOnSharedPreferenceChangeListener(prefsListener); } catch (Throwable ignored) {}
        }
        for (int i = hooks.size() - 1; i >= 0; i--) {
            try { hooks.get(i).unhook(); } catch (RuntimeException ignored) {}
        }
        hooks.clear();
    }

    private void stopSpring() {
        springRunning = false;
        expandVelocity = 0f;
        lastSpringNs = 0L;
        try { Choreographer.getInstance().removeFrameCallback(springCb); } catch (Throwable ignored) {}
    }

    private void animateExpandTo(boolean expand, float initVel) {
        userExpanded = expand;
        expandTarget = expand ? 1f : 0f;
        expandVelocity = clamp(initVel, -3.5f, 3.5f);
        syncClockNotificationHarmony();
        if (!springRunning) {
            springRunning = true;
            lastSpringNs = 0L;
            Choreographer.getInstance().postFrameCallback(springCb);
        }
    }

    private void syncClockNotificationHarmony() {
        int style = stackCfg != null ? stackCfg.lockScreenStyle() : PanelSettings.NotifStack.LOCK_STYLE_NORMAL;
        if (style == PanelSettings.NotifStack.LOCK_STYLE_NORMAL || !isKeyguardState) {
            NativeLockClockResizeHooker.setExternalLockNotifOverride(false, false);
        } else {
            boolean hasAnyItem = lastVisibleNotifCount > 0 || mediaHasActiveCard;
            boolean showCompactClock = userExpanded && hasAnyItem;
            NativeLockClockResizeHooker.setExternalLockNotifOverride(true, showCompactClock);
        }
    }

    private void requestUiRefresh() {
        ViewGroup nssl = nsslRef != null ? nsslRef.get() : null;
        if (nssl != null && nssl.isAttachedToWindow()) {
            try {
                if (mRequestChildrenUpdate != null) mRequestChildrenUpdate.invoke(nssl);
            } catch (Throwable ignored) {}
            nssl.invalidate();
        }
        CapsuleOverlayView ov = capsuleOverlayRef != null ? capsuleOverlayRef.get() : null;
        if (ov != null && ov.isAttachedToWindow()) {
            ov.invalidate();
        }
    }

    private void restoreAllRowContentAlpha() {
        ViewGroup nssl = nsslRef != null ? nsslRef.get() : null;
        if (nssl == null || rowCls == null) return;
        for (int i = 0; i < nssl.getChildCount(); i++) {
            View ch = nssl.getChildAt(i);
            if (ch != null && rowCls.isInstance(ch)) {
                setRowInnerContentAlpha(ch, 1.0f);
                ch.resetPivot();
                if (ch.getTranslationZ() != 0f) ch.setTranslationZ(0f);
            }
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

    private int installHooks(ClassLoader loader) {
        int count = 0;

        rowCls = findClass(loader, "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow");
        mediaContainerCls = findClass(loader, "com.android.systemui.statusbar.notification.stack.MediaContainerView");
        Class<?> expViewCls = findClass(loader, "com.android.systemui.statusbar.notification.row.ExpandableView");
        Class<?> algoCls = findClass(loader, "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm");
        Class<?> algoStateCls = findClass(loader, "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm$StackScrollAlgorithmState");
        Class<?> ambCls = findClass(loader, "com.android.systemui.statusbar.notification.stack.AmbientState");
        Class<?> viewStateCls = findClass(loader, "com.android.systemui.statusbar.notification.stack.ViewState");
        Class<?> expStateCls = findClass(loader, "com.android.systemui.statusbar.notification.stack.ExpandableViewState");
        Class<?> nsslCls = findClass(loader, "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout");
        Class<?> entryCls = findClass(loader, "com.android.systemui.statusbar.notification.collection.NotificationEntry");

        if (algoCls == null || ambCls == null || nsslCls == null || rowCls == null) return 0;

        mAmbIsOnKeyguard = findMethod(ambCls, "isOnKeyguard");
        mAmbGetFractionToShade = findMethod(ambCls, "getFractionToShade");
        mAmbGetDozeAmount = findMethod(ambCls, "getDozeAmount");
        mRowGetEntry = findMethod(rowCls, "getEntry");
        fRowPrivateLayout = findField(rowCls, "mPrivateLayout");
        mEntryGetSbn = entryCls != null ? findMethod(entryCls, "getSbn") : null;
        mGetViewState = expViewCls != null ? findMethod(expViewCls, "getViewState") : null;
        mRequestChildrenUpdate = findMethod(nsslCls, "requestChildrenUpdate");

        fAlgoVisibleChildren = algoStateCls != null ? findField(algoStateCls, "visibleChildren") : null;
        fStateYTrans = viewStateCls != null ? findField(viewStateCls, "mYTranslation") : null;
        fStateZTrans = viewStateCls != null ? findField(viewStateCls, "mZTranslation") : null;
        fStateAlpha = viewStateCls != null ? findField(viewStateCls, "mAlpha") : null;
        fStateScaleX = viewStateCls != null ? findField(viewStateCls, "mScaleX") : null;
        fStateScaleY = viewStateCls != null ? findField(viewStateCls, "mScaleY") : null;
        fStateHidden = viewStateCls != null ? findField(viewStateCls, "hidden") : null;
        fStateGone = viewStateCls != null ? findField(viewStateCls, "gone") : null;
        fStateHeight = expStateCls != null ? findField(expStateCls, "height") : null;
        fStateClipTop = expStateCls != null ? findField(expStateCls, "clipTopAmount") : null;
        fStateClipBottom = expStateCls != null ? findField(expStateCls, "clipBottomAmount") : null;
        fNsslAmbient = findField(nsslCls, "mAmbientState");

        Field fTempAlgoState = findField(algoCls, "mTempAlgorithmState");
        Method mResetStates = findMethod(algoCls, "resetViewStates", ambCls, int.class);
        if (mResetStates != null && fTempAlgoState != null && fAlgoVisibleChildren != null) {
            hooks.add(module.hook(mResetStates).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    if (!closed) {
                        applyAlgorithmTransform(chain.getThisObject(), chain.getArg(0), fTempAlgoState);
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        Method mSetSbState = findMethod(nsslCls, "setStatusBarState", int.class);
        if (mSetSbState != null) {
            hooks.add(module.hook(mSetSbState).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    if (!closed && chain.getThisObject() instanceof ViewGroup nssl
                            && chain.getArg(0) instanceof Integer st) {
                        nsslRef = new WeakReference<>(nssl);
                        boolean kgNow = (st == STATE_KEYGUARD);
                        if (kgNow != isKeyguardState) {
                            isKeyguardState = kgNow;
                            sLockScreenActive = kgNow;
                            userExpanded = false;
                            expandProgress = 0f;
                            expandTarget = 0f;
                            stopSpring();
                            if (!kgNow) {
                                restoreAllRowContentAlpha();
                                restoreMiddleBottomAreaChildren();
                            }
                            syncClockNotificationHarmony();
                            requestUiRefresh();
                        }
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        Method mSetDozing = findMethod(nsslCls, "setDozing", boolean.class);
        if (mSetDozing != null) {
            hooks.add(module.hook(mSetDozing).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    if (!closed && chain.getArg(0) instanceof Boolean doz) {
                        isDozing = doz;
                        if (doz) {
                            userExpanded = false;
                            expandProgress = 0f;
                            expandTarget = 0f;
                            stopSpring();
                            syncClockNotificationHarmony();
                            requestUiRefresh();
                        }
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        // Handle tap & swipe-up on the collapsed Stack deck inside NSSL
        Method mDispatchTouch = findMethod(nsslCls, "dispatchTouchEvent", MotionEvent.class);
        if (mDispatchTouch != null) {
            hooks.add(module.hook(mDispatchTouch).intercept(chain -> {
                try {
                    if (!closed && chain.getThisObject() instanceof ViewGroup nssl
                            && chain.getArg(0) instanceof MotionEvent ev) {
                        nsslRef = new WeakReference<>(nssl);
                        if (handleNsslStackTouch(nssl, ev)) {
                            return Boolean.TRUE;
                        }
                    }
                } catch (Throwable ignored) {}
                return chain.proceed();
            }));
            count++;
        }

        // Hook KeyguardBottomAreaView.onLayout & OplusKeyguardBottomAreaController.bindKeyguardBottomAreaView
        // to mount our native `CapsuleOverlayView` DIRECTLY inside KeyguardBottomAreaView!
        Class<?> botCtrlCls = findClass(loader, "com.oplus.systemui.keyguard.OplusKeyguardBottomAreaController");
        if (botCtrlCls != null) {
            Field fStartBtn = findField(botCtrlCls, "startButton");
            Field fEndBtn = findField(botCtrlCls, "endButton");
            Field fBotView = findField(botCtrlCls, "mKeyguardBottomView");
            for (Method m : botCtrlCls.getDeclaredMethods()) {
                if (!"bindKeyguardBottomAreaView".equals(m.getName())) continue;
                m.setAccessible(true);
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        Object self = chain.getThisObject();
                        if (!closed && self != null) {
                            Object sb = fStartBtn != null ? fStartBtn.get(self) : null;
                            Object eb = fEndBtn != null ? fEndBtn.get(self) : null;
                            Object bv = fBotView != null ? fBotView.get(self) : null;
                            if (sb instanceof View v) startShortcutBtnRef = new WeakReference<>(v);
                            if (eb instanceof View v) endShortcutBtnRef = new WeakReference<>(v);
                            if (bv instanceof ViewGroup bvg) {
                                bvg.post(() -> attachCapsuleOverlay(bvg));
                            }
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                count++;
            }
        }

        Class<?> botAreaCls = findClass(loader, "com.android.systemui.statusbar.phone.KeyguardBottomAreaView");
        if (botAreaCls != null) {
            Method mOnLayout = findMethod(botAreaCls, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
            if (mOnLayout != null && mOnLayout.getDeclaringClass() == botAreaCls) {
                hooks.add(module.hook(mOnLayout).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (!closed && chain.getThisObject() instanceof ViewGroup bav) {
                            attachCapsuleOverlay(bav);
                        }
                    } catch (Throwable ignored) {}
                    return res;
                }));
                count++;
            }
        }

        return count;
    }

    private void attachCapsuleOverlay(ViewGroup bottomArea) {
        if (closed || bottomArea == null || !bottomArea.isAttachedToWindow()) return;
        bottomAreaRef = new WeakReference<>(bottomArea);
        bottomArea.setClipChildren(false);
        bottomArea.setClipToPadding(false);

        // Resolve Flashlight & Camera shortcut button references & apply ColorOS 17 frosted contour glow!
        resolveShortcutButtonsInBottomArea(bottomArea);
        styleSideShortcutButtons(bottomArea);

        CapsuleOverlayView existing = capsuleOverlayRef != null ? capsuleOverlayRef.get() : null;
        if (existing != null && existing.getParent() == bottomArea) {
            if (bottomArea.indexOfChild(existing) != bottomArea.getChildCount() - 1) {
                existing.bringToFront();
            }
            existing.invalidate();
            return;
        }
        if (existing != null && existing.getParent() instanceof ViewGroup oldP) {
            try { oldP.removeView(existing); } catch (Throwable ignored) {}
        }

        CapsuleOverlayView overlay = new CapsuleOverlayView(bottomArea.getContext());
        capsuleOverlayRef = new WeakReference<>(overlay);
        float d = bottomArea.getResources().getDisplayMetrics().density;
        overlay.setTranslationZ(24f * d);
        bottomArea.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.bringToFront();
    }

    private void resolveShortcutButtonsInBottomArea(ViewGroup bottomArea) {
        if (bottomArea == null) return;
        View sb = startShortcutBtnRef != null ? startShortcutBtnRef.get() : null;
        View eb = endShortcutBtnRef != null ? endShortcutBtnRef.get() : null;
        if (sb != null && sb.isAttachedToWindow() && eb != null && eb.isAttachedToWindow()) return;

        android.util.DisplayMetrics dm = bottomArea.getResources().getDisplayMetrics();
        float d = dm.density;
        int screenW = Math.max(bottomArea.getWidth(), dm.widthPixels);
        int screenH = dm.heightPixels;
        if (screenW <= 100) return;

        // 1. Try direct known OOS 15 / AOSP Keyguard shortcut IDs on the full RootView!
        View root = bottomArea.getRootView();
        if (root instanceof ViewGroup rootVg) {
            String pkg = root.getContext().getPackageName();
            android.content.res.Resources res = root.getResources();
            if (sb == null || !sb.isAttachedToWindow()) {
                for (String nm : new String[]{"start_button", "left_button", "keyguard_start_button", "oplus_start_button"}) {
                    int id = res.getIdentifier(nm, "id", pkg);
                    if (id != 0) {
                        View v = rootVg.findViewById(id);
                        if (v != null && v.getWidth() > 24 && v.getHeight() > 24) {
                            startShortcutBtnRef = new WeakReference<>(v);
                            sb = v;
                            break;
                        }
                    }
                }
            }
            if (eb == null || !eb.isAttachedToWindow()) {
                for (String nm : new String[]{"end_button", "camera_button", "right_button", "keyguard_end_button", "oplus_end_button"}) {
                    int id = res.getIdentifier(nm, "id", pkg);
                    if (id != 0) {
                        View v = rootVg.findViewById(id);
                        if (v != null && v.getWidth() > 24 && v.getHeight() > 24) {
                            endShortcutBtnRef = new WeakReference<>(v);
                            eb = v;
                            break;
                        }
                    }
                }
            }
        }
        if (sb != null && sb.isAttachedToWindow() && eb != null && eb.isAttachedToWindow()) return;

        // 2. Geometric scan of bottomArea AND RootView bottom 16% for circular shortcut buttons!
        List<View> candidates = new ArrayList<>();
        findBottomCircleButtons(bottomArea, candidates, d, 0);
        if (candidates.size() < 2 && root instanceof ViewGroup rootVg && rootVg != bottomArea) {
            findBottomCircleButtons(rootVg, candidates, d, 0);
        }
        int[] loc = new int[2];
        for (View c : candidates) {
            try {
                c.getLocationOnScreen(loc);
                float cy = loc[1] + c.getHeight() * 0.5f;
                if (cy < screenH * 0.84f) continue;
                float cx = loc[0] + c.getWidth() * 0.5f;
                if (cx < screenW * 0.28f) startShortcutBtnRef = new WeakReference<>(c);
                else if (cx > screenW * 0.72f) endShortcutBtnRef = new WeakReference<>(c);
            } catch (Throwable ignored) {}
        }
    }

    private void findBottomCircleButtons(ViewGroup vg, List<View> out, float d, int depth) {
        if (vg == null || depth > 8) return;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View ch = vg.getChildAt(i);
            if (ch == null || ch instanceof CapsuleOverlayView || ch.getVisibility() != View.VISIBLE) continue;
            int cw = ch.getWidth(), chh = ch.getHeight();
            if (cw >= Math.round(36f * d) && cw <= Math.round(78f * d)
                    && chh >= Math.round(36f * d) && chh <= Math.round(78f * d)
                    && Math.abs(cw - chh) <= Math.round(10f * d)
                    && (ch instanceof ImageView || ch.isClickable())) {
                out.add(ch);
            } else if (ch instanceof ViewGroup childVg) {
                findBottomCircleButtons(childVg, out, d, depth + 1);
            }
        }
    }

    /**
     * Safely fades ONLY leaf views strictly inside the center strip (`28% .. 72%` of width:
     * `"Swipe up to unlock"` TextView & tiny `^` up-arrow chevron). NEVER fades any full-width
     * container or left/right shortcut button — permanently fixing disappearing side buttons!
     */
    private void syncMiddleBottomAreaChildren(boolean hideMiddle) {
        ViewGroup ba = bottomAreaRef != null ? bottomAreaRef.get() : null;
        if (ba == null) return;
        int baW = ba.getWidth();
        if (baW <= 100) return;

        View sb = startShortcutBtnRef != null ? startShortcutBtnRef.get() : null;
        View eb = endShortcutBtnRef != null ? endShortcutBtnRef.get() : null;
        int[] baLoc = new int[2];
        try {
            ba.getLocationOnScreen(baLoc);
        } catch (Throwable ignored) {
            return;
        }
        // Guarantee any container holding side buttons stays at full alpha 1.0f!
        ensureButtonAndAncestorsVisible(sb, ba);
        ensureButtonAndAncestorsVisible(eb, ba);

        float targetA = hideMiddle ? 0f : 1f;
        syncMiddleLeavesRecursive(ba, baLoc[0], baW, sb, eb, targetA, 0);
    }

    private void ensureButtonAndAncestorsVisible(View btn, ViewGroup stopAt) {
        if (btn == null) return;
        View cur = btn;
        int hops = 0;
        while (cur != null && cur != stopAt && hops < 8) {
            if (cur.getAlpha() < 0.05f) cur.setAlpha(1.0f);
            ViewParent p = cur.getParent();
            cur = (p instanceof View v) ? v : null;
            hops++;
        }
    }

    private void syncMiddleLeavesRecursive(ViewGroup vg, int baLeftScreen, int baW,
                                           View sb, View eb, float targetA, int depth) {
        if (vg == null || depth > 5) return;
        int[] loc = new int[2];
        for (int i = 0; i < vg.getChildCount(); i++) {
            View ch = vg.getChildAt(i);
            if (ch == null || ch instanceof CapsuleOverlayView) continue;
            if (ch == sb || ch == eb) continue;
            if (ch instanceof ViewGroup childVg) {
                // NEVER change alpha of a ViewGroup that could contain side buttons — recurse instead!
                if (isAncestorOf(childVg, sb) || isAncestorOf(childVg, eb)) {
                    syncMiddleLeavesRecursive(childVg, baLeftScreen, baW, sb, eb, targetA, depth + 1);
                    continue;
                }
                // Only fade a compact self-contained middle group (e.g. indication_area) strictly in center strip
                try {
                    childVg.getLocationOnScreen(loc);
                    float relL = loc[0] - baLeftScreen;
                    float relR = relL + childVg.getWidth();
                    if (childVg.getWidth() > 0 && relL >= baW * 0.27f && relR <= baW * 0.73f) {
                        if (Math.abs(childVg.getAlpha() - targetA) > 0.02f) childVg.setAlpha(targetA);
                    } else {
                        syncMiddleLeavesRecursive(childVg, baLeftScreen, baW, sb, eb, targetA, depth + 1);
                    }
                } catch (Throwable ignored) {}
            } else {
                // Leaf view (TextView "Swipe up to unlock" or ImageView `^` chevron arrow):
                // ONLY touch if strictly centered in [27% .. 73%] of bottomArea width!
                try {
                    ch.getLocationOnScreen(loc);
                    float relL = loc[0] - baLeftScreen;
                    float relR = relL + ch.getWidth();
                    if (ch.getWidth() > 0 && relL >= baW * 0.27f && relR <= baW * 0.73f) {
                        if (Math.abs(ch.getAlpha() - targetA) > 0.02f) ch.setAlpha(targetA);
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    /**
     * Applies authentic ColorOS 17 frosted Material Blur + luminous contour glow & edge lighting
     * to BOTH circular Lock Screen side shortcut buttons (`startButton` & `endButton`), matching
     * the Lock Screen Capsule!
     */
    private void styleSideShortcutButtons(ViewGroup bottomArea) {
        if (closed || bottomArea == null || !isUserUnlocked(bottomArea.getContext())) return;
        resolveShortcutButtonsInBottomArea(bottomArea);
        PanelSettings.LiquidGlass cfg = glassCfg;
        boolean enableGlow = (cfg == null || cfg.enabled());
        styleOneSideShortcutButton(startShortcutBtnRef != null ? startShortcutBtnRef.get() : null, enableGlow);
        styleOneSideShortcutButton(endShortcutBtnRef != null ? endShortcutBtnRef.get() : null, enableGlow);
    }

    private void styleOneSideShortcutButton(View btn, boolean enable) {
        if (btn == null || !btn.isAttachedToWindow() || btn.getWidth() <= 16 || btn.getHeight() <= 16) return;
        Object existingObj = btn.getTag(SIDE_BTN_GLASS_TAG);
        LockShortcutCircleGlassDrawable existing = existingObj instanceof LockShortcutCircleGlassDrawable d ? d : null;

        if (!enable) {
            if (existing != null) {
                Object origBg = btn.getTag(SIDE_BTN_ORIG_BG_TAG);
                if (origBg instanceof Drawable ob) btn.setBackground(ob);
                if (btn.getForeground() == existing) btn.setForeground(null);
                btn.setTag(SIDE_BTN_GLASS_TAG, null);
                btn.invalidate();
            }
            return;
        }

        if (existing == null) {
            Drawable origBg = btn.getBackground();
            if (origBg != null && !(origBg instanceof LockShortcutCircleGlassDrawable)) {
                btn.setTag(SIDE_BTN_ORIG_BG_TAG, origBg);
            }
            existing = new LockShortcutCircleGlassDrawable(btn);
            btn.setTag(SIDE_BTN_GLASS_TAG, existing);
        }

        // Attach ColorOS 17 rim-only contour glow + edge lighting on `setForeground` (NEVER overwritten by OOS 15!)
        // AND keep a crisp frosted glass circle on `setBackground` when icon lives in ImageView.getDrawable()!
        boolean hasIconSrc = (btn instanceof ImageView iv && iv.getDrawable() != null);
        if (hasIconSrc && btn.getBackground() != existing.bgDrawable) {
            btn.setBackground(existing.bgDrawable);
        }
        if (btn.getForeground() != existing) {
            btn.setForeground(existing);
        }
        existing.bgDrawable.invalidateSelf();
        existing.invalidateSelf();
        btn.invalidate();
    }

    /**
     * Renders the EXACT ColorOS 17 Lock Screen circular shortcut button (`1000203984.jpg`):
     * Frosted blurred Lock Screen wallpaper (`FLAG_LOCK`) + subtle smoky translucent glass +
     * crisp luminous ColorOS 17 contour glow & edge lighting around the circular rim!
     */
    private static final class LockShortcutCircleGlassDrawable extends Drawable {
        private final WeakReference<View> hostRef;
        private final LiquidGlassEngine.GlassShaderPainter rimPainter = new LiquidGlassEngine.GlassShaderPainter();
        final Drawable bgDrawable;
        private final RectF circleRect = new RectF();
        private int alphaInt = 255;

        LockShortcutCircleGlassDrawable(View host) {
            this.hostRef = new WeakReference<>(host);
            this.bgDrawable = new Drawable() {
                private final LiquidGlassEngine.GlassShaderPainter bgPainter = new LiquidGlassEngine.GlassShaderPainter();
                private final Paint veilPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                private final RectF bRect = new RectF();
                private final RectF wpCrop = new RectF();
                private final int[] hLoc = new int[2];
                { veilPaint.setStyle(Paint.Style.FILL); }

                @Override public void draw(Canvas canvas) {
                    View h = hostRef.get();
                    if (h == null || !h.isAttachedToWindow() || alphaInt <= 2) return;
                    Rect b = getBounds();
                    if (b.isEmpty()) return;
                    float d = h.getResources().getDisplayMetrics().density;
                    float size = Math.min(b.width(), b.height());
                    if (size <= 8f) return;
                    float dia = Math.min(size, dp(48f, d));
                    float cx = b.exactCenterX(), cy = b.exactCenterY(), r = dia * 0.5f;
                    bRect.set(cx - r, cy - r, cx + r, cy + r);
                    float alpha = alphaInt / 255f;
                    boolean dark = LiquidGlassEngine.isDarkMode(h.getContext());
                    PanelSettings.LiquidGlass circleCfg = PanelSettings.LiquidGlass
                            .preset(PanelSettings.LiquidGlass.STYLE_COUI_GLASS, true, false, false, false)
                            .withHighlightPercent(82)
                            .withTintOpacityPercent(42)
                            .withRimWidthPercent(96)
                            .withEdgeLighting(true);

                    bgPainter.setHostView(h);
                    Bitmap lockWp = WallpaperBackdropCache.getBlurredLockWallpaper(h.getContext(), 48);
                    boolean drewBg = false;
                    if (lockWp != null && !lockWp.isRecycled() && WallpaperBackdropCache.resolveViewScreenOrigin(h, hLoc)) {
                        android.util.DisplayMetrics dm = h.getResources().getDisplayMetrics();
                        WallpaperBackdropCache.mapScreenRectToCrop(
                                lockWp, dm.widthPixels, dm.heightPixels,
                                hLoc[0] + bRect.left, hLoc[1] + bRect.top,
                                hLoc[0] + bRect.right, hLoc[1] + bRect.bottom,
                                wpCrop);
                        drewBg = bgPainter.drawCouiWithBackdrop(canvas, bRect, r, lockWp, wpCrop, circleCfg, dark, alpha);
                    }
                    if (!drewBg) {
                        bgPainter.draw(canvas, bRect, r, circleCfg, dark, false, 0, alpha, false, false);
                    }
                    veilPaint.setColor(dark
                            ? Color.argb(Math.round(52f * alpha), 18, 22, 34)
                            : Color.argb(Math.round(34f * alpha), 20, 32, 48));
                    canvas.drawCircle(cx, cy, r, veilPaint);
                }
                @Override public void setAlpha(int a) {}
                @Override public void setColorFilter(ColorFilter cf) {}
                @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.TRANSLUCENT; }
            };
        }

        // Foreground pass: crisp wallpaper-reactive ColorOS 17 contour glow & edge lighting around the circular rim!
        @Override public void draw(Canvas canvas) {
            View host = hostRef.get();
            if (host == null || !host.isAttachedToWindow() || alphaInt <= 2) return;
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float d = host.getResources().getDisplayMetrics().density;
            float size = Math.min(b.width(), b.height());
            if (size <= 8f) return;
            float dia = Math.min(size, dp(48f, d));
            float cx = b.exactCenterX(), cy = b.exactCenterY(), r = dia * 0.5f;
            circleRect.set(cx - r, cy - r, cx + r, cy + r);
            float alpha = alphaInt / 255f;
            boolean dark = LiquidGlassEngine.isDarkMode(host.getContext());
            PanelSettings.LiquidGlass rimCfg = PanelSettings.LiquidGlass
                    .preset(PanelSettings.LiquidGlass.STYLE_COUI_GLASS, true, false, false, false)
                    .withHighlightPercent(84)
                    .withRimWidthPercent(96)
                    .withEdgeLighting(true);
            rimPainter.setHostView(host);
            rimPainter.drawRimOnly(canvas, circleRect, r, rimCfg, dark, alpha * 0.96f);
        }

        @Override public void setAlpha(int alpha) {
            if (alphaInt != alpha) {
                alphaInt = Math.max(0, Math.min(255, alpha));
                invalidateSelf();
            }
        }

        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private void restoreMiddleBottomAreaChildren() {
        syncMiddleBottomAreaChildren(false);
    }

    private static boolean isAncestorOf(View candidate, View target) {
        if (candidate == null || target == null) return false;
        if (candidate == target) return true;
        ViewParent p = target.getParent();
        int hops = 0;
        while (p != null && hops < 8) {
            if (p == candidate) return true;
            p = p.getParent();
            hops++;
        }
        return false;
    }

    private float readShadeFadeFactor(Object ambientState) {
        if (ambientState == null || isDozing) return 0f;
        try {
            boolean onKg = mAmbIsOnKeyguard != null && Boolean.TRUE.equals(mAmbIsOnKeyguard.invoke(ambientState));
            sLockScreenActive = onKg;
            if (!onKg) return 0f;
            float doze = mAmbGetDozeAmount != null ? ((Float) mAmbGetDozeAmount.invoke(ambientState)) : 0f;
            if (doze > 0.04f) return 0f;
            float toShade = mAmbGetFractionToShade != null ? ((Float) mAmbGetFractionToShade.invoke(ambientState)) : 0f;
            return clamp(1f - toShade * 2.6f, 0f, 1f);
        } catch (Throwable ignored) {
            return 0f;
        }
    }

    private void applyAlgorithmTransform(Object algoObj, Object ambientState, Field fTempAlgoState) {
        int style = stackCfg != null ? stackCfg.lockScreenStyle() : PanelSettings.NotifStack.LOCK_STYLE_NORMAL;
        float kgFactor = readShadeFadeFactor(ambientState);
        lastKgFactor = kgFactor;

        sCollapsedLockStackActive = (style == PanelSettings.NotifStack.LOCK_STYLE_STACK)
                && kgFactor > 0.10f && expandProgress < 0.85f;
        if (style == PanelSettings.NotifStack.LOCK_STYLE_NORMAL || kgFactor <= 0.01f) {
            if (kgFactor <= 0.01f) {
                restoreAllRowContentAlpha();
                restoreMiddleBottomAreaChildren();
            }
            if (style == PanelSettings.NotifStack.LOCK_STYLE_NORMAL) {
                lastVisibleNotifCount = 0;
                mediaHasActiveCard = false;
                restoreMiddleBottomAreaChildren();
            }
            invalidateCapsuleOverlay();
            return;
        }

        Object algoState;
        try { algoState = fTempAlgoState.get(algoObj); } catch (Throwable ignored) { return; }
        if (algoState == null) return;

        Object visObj;
        try { visObj = fAlgoVisibleChildren.get(algoState); } catch (Throwable ignored) { return; }
        if (!(visObj instanceof List<?> visList)) return;

        List<View> rows = new ArrayList<>();
        View mediaView = null;
        lastNotifPackages.clear();

        for (Object item : visList) {
            if (item == null) continue;
            if (mediaContainerCls != null && mediaContainerCls.isInstance(item)) {
                View mv = (View) item;
                Object mst = invokeSafe(mGetViewState, mv);
                if (mst != null && !readBool(fStateGone, mst, false) && readInt(fStateHeight, mst, mv.getHeight()) > 24) {
                    mediaView = mv;
                }
                continue;
            }
            if (!rowCls.isInstance(item)) continue;
            View rowView = (View) item;
            Object st = invokeSafe(mGetViewState, rowView);
            if (st == null || readBool(fStateGone, st, false)) continue;
            rows.add(rowView);
            if (lastNotifPackages.size() < 4) {
                String pkg = resolveRowPackageName(rowView);
                if (pkg != null && !lastNotifPackages.contains(pkg)) {
                    lastNotifPackages.add(pkg);
                }
            }
        }

        if (mediaView != null) {
            mediaHasActiveCard = true;
            mediaContainerRef = new WeakReference<>(mediaView);
            extractMediaCapsuleInfo(mediaView);
        } else {
            mediaHasActiveCard = false;
            mediaContainerRef = null;
            mediaPlayBtnRef = null;
        }

        int count = rows.size();
        lastVisibleNotifCount = count;
        if (count == 0 && !mediaHasActiveCard) {
            if (userExpanded) {
                userExpanded = false;
                expandProgress = 0f;
                expandTarget = 0f;
            }
            syncClockNotificationHarmony();
            restoreMiddleBottomAreaChildren();
            invalidateCapsuleOverlay();
            return;
        }
        syncClockNotificationHarmony();

        for (int i = 0; i < count; i++) {
            setRowInnerContentAlpha(rows.get(i), 1.0f);
        }

        ViewGroup nssl = nsslRef != null ? nsslRef.get() : null;
        float d = (nssl != null ? nssl.getResources().getDisplayMetrics().density : 3.0f);
        int viewH = (nssl != null && nssl.getHeight() > 100) ? nssl.getHeight() : Math.round(800f * d);
        int viewW = (nssl != null && nssl.getWidth() > 100) ? nssl.getWidth() : Math.round(360f * d);

        // Compute dynamic expanded-list start Y so expanded cards sit cleanly +14dp below the compacted clock
        float expandShiftY = 0f;
        if (expandProgress > 0.01f && nssl != null) {
            float clockBottomScreenY = NativeLockClockResizeHooker.getLiveLockClockBottomScreenY();
            View topExpanded = mediaView != null ? mediaView : (count > 0 ? rows.get(0) : null);
            if (clockBottomScreenY > 40f && topExpanded != null) {
                try {
                    nssl.getLocationOnScreen(nsslScreenLoc);
                    float desiredFirstLocalY = (clockBottomScreenY - nsslScreenLoc[1]) + dp(14f, d);
                    Object firstSt = invokeSafe(mGetViewState, topExpanded);
                    float origFirstY = readFloat(fStateYTrans, firstSt, desiredFirstLocalY);
                    if (desiredFirstLocalY > origFirstY) {
                        expandShiftY = (desiredFirstLocalY - origFirstY) * expandProgress;
                    }
                } catch (Throwable ignored) {}
            }
        }

        float collapseWeight = clamp((1f - expandProgress) * kgFactor, 0f, 1f);
        if (collapseWeight <= 0.004f) {
            if (expandShiftY > 0.5f) {
                if (mediaView != null) {
                    Object mst = invokeSafe(mGetViewState, mediaView);
                    if (mst != null) writeFloat(fStateYTrans, mst, readFloat(fStateYTrans, mst, 0f) + expandShiftY);
                }
                for (int i = 0; i < count; i++) {
                    View r = rows.get(i);
                    r.resetPivot();
                    Object sti = invokeSafe(mGetViewState, r);
                    if (sti != null) writeFloat(fStateYTrans, sti, readFloat(fStateYTrans, sti, 0f) + expandShiftY);
                }
            }
            invalidateCapsuleOverlay();
            return;
        }

        if (style == PanelSettings.NotifStack.LOCK_STYLE_STACK) {
            if (count == 0) {
                stackHitRect.setEmpty();
                invalidateCapsuleOverlay();
                return;
            }
            View firstRow = rows.get(0);
            Object firstState = invokeSafe(mGetViewState, firstRow);
            int firstH = Math.max(Math.round(dp(68f, d)), readInt(fStateHeight, firstState, Math.round(dp(82f, d))));
            // Anchor the 3D Stack deck cleanly above the bottom shortcut bar (~120dp from NSSL bottom!)
            float stackAnchorY = clamp(viewH - dp(122f, d) - firstH,
                    viewH * 0.44f, Math.max(viewH * 0.44f, viewH - dp(104f, d) - firstH));

            if (mediaView != null) {
                Object mst = invokeSafe(mGetViewState, mediaView);
                if (mst != null) {
                    float mH = Math.max(dp(96f, d), readInt(fStateHeight, mst, Math.round(118f * d)));
                    float origMY = readFloat(fStateYTrans, mst, stackAnchorY - mH - dp(12f, d)) + expandShiftY;
                    float targetMY = Math.max(dp(116f, d), stackAnchorY - mH - dp(12f, d));
                    writeFloat(fStateYTrans, mst, lerp(origMY, targetMY, collapseWeight));
                    writeFloat(fStateScaleX, mst, 1.0f);
                    writeFloat(fStateScaleY, mst, 1.0f);
                    writeFloat(fStateAlpha, mst, 1.0f);
                }
            }

            stackHitRect.set(dp(12f, d), stackAnchorY - dp(8f, d), viewW - dp(12f, d), stackAnchorY + firstH + dp(28f, d));

            for (int i = 0; i < count; i++) {
                View r = rows.get(i);
                Object st = invokeSafe(mGetViewState, r);
                if (st == null) continue;
                int origH = Math.max(Math.round(dp(56f, d)), readInt(fStateHeight, st, firstH));
                float origY = readFloat(fStateYTrans, st, stackAnchorY) + expandShiftY;
                float origAlpha = readFloat(fStateAlpha, st, 1f);
                float origSx = readFloat(fStateScaleX, st, 1f);
                float origSy = readFloat(fStateScaleY, st, 1f);
                float origZ = readFloat(fStateZTrans, st, 0f);

                // Bottom-center pivot ensures scaled back cards shrink inward cleanly and NEVER poke out the top!
                if (r.getWidth() > 0) {
                    r.setPivotX(r.getWidth() * 0.5f);
                    r.setPivotY(Math.min(origH, firstH));
                }

                float targetY, targetScale, targetAlpha, targetZ;
                int targetH = origH;
                if (i == 0) {
                    targetY = stackAnchorY;
                    targetScale = 1.0f;
                    targetAlpha = 1.0f;
                    targetZ = origZ + dp(20f, d);
                    setRowInnerContentAlpha(r, 1.0f);
                } else if (i == 1) {
                    // Clamp back card height to <= firstH so taller notifications NEVER stick out above Card #0!
                    targetH = Math.min(origH, firstH);
                    targetY = stackAnchorY + (firstH - targetH) + dp(11f, d);
                    targetScale = 0.93f;
                    targetAlpha = 0.88f;
                    targetZ = origZ + dp(10f, d);
                    setRowInnerContentAlpha(r, collapseWeight > 0.55f ? 0f : clamp(1f - collapseWeight * 1.4f, 0f, 1f));
                } else if (i == 2) {
                    targetH = Math.min(origH, firstH);
                    targetY = stackAnchorY + (firstH - targetH) + dp(21f, d);
                    targetScale = 0.86f;
                    targetAlpha = 0.65f;
                    targetZ = origZ + dp(3f, d);
                    setRowInnerContentAlpha(r, collapseWeight > 0.50f ? 0f : clamp(1f - collapseWeight * 1.5f, 0f, 1f));
                } else {
                    targetH = Math.min(origH, firstH);
                    targetY = stackAnchorY + (firstH - targetH) + dp(24f, d);
                    targetScale = 0.82f;
                    targetAlpha = 0.0f;
                    targetZ = origZ;
                    setRowInnerContentAlpha(r, 0f);
                }

                writeFloat(fStateYTrans, st, lerp(origY, targetY, collapseWeight));
                writeFloat(fStateScaleX, st, lerp(origSx, targetScale, collapseWeight));
                writeFloat(fStateScaleY, st, lerp(origSy, targetScale, collapseWeight));
                writeFloat(fStateAlpha, st, lerp(origAlpha, targetAlpha, collapseWeight));
                float finalZ = lerp(origZ, targetZ, collapseWeight);
                writeFloat(fStateZTrans, st, finalZ);
                r.setTranslationZ(finalZ);
                if (i >= 1 && targetH < origH) {
                    writeInt(fStateHeight, st, Math.round(lerp(origH, targetH, collapseWeight)));
                    writeInt(fStateClipBottom, st, 0);
                    writeInt(fStateClipTop, st, 0);
                }
                if (i >= 3 && collapseWeight > 0.82f) {
                    writeBool(fStateHidden, st, true);
                }
            }
        } else if (style == PanelSettings.NotifStack.LOCK_STYLE_CAPSULE) {
            float morphTargetY = viewH - dp(26f, d);
            if (mediaView != null) {
                Object mst = invokeSafe(mGetViewState, mediaView);
                if (mst != null) {
                    float origMY = readFloat(fStateYTrans, mst, morphTargetY) + expandShiftY;
                    float origMA = readFloat(fStateAlpha, mst, 1f);
                    float morphA = clamp(1f - collapseWeight * 1.55f, 0f, 1f);
                    writeFloat(fStateYTrans, mst, lerp(origMY, morphTargetY, collapseWeight));
                    writeFloat(fStateScaleX, mst, lerp(1.0f, 0.72f, collapseWeight));
                    writeFloat(fStateScaleY, mst, lerp(1.0f, 0.56f, collapseWeight));
                    writeFloat(fStateAlpha, mst, origMA * morphA);
                    if (collapseWeight > 0.78f) {
                        writeBool(fStateHidden, mst, true);
                    }
                }
            }
            for (int i = 0; i < count; i++) {
                View r = rows.get(i);
                Object st = invokeSafe(mGetViewState, r);
                if (st == null) continue;
                float origY = readFloat(fStateYTrans, st, morphTargetY) + expandShiftY;
                float origAlpha = readFloat(fStateAlpha, st, 1f);
                float origSx = readFloat(fStateScaleX, st, 1f);
                float origSy = readFloat(fStateScaleY, st, 1f);

                float morphAlpha = clamp(1f - collapseWeight * 1.55f, 0f, 1f);
                writeFloat(fStateYTrans, st, lerp(origY, morphTargetY, collapseWeight));
                writeFloat(fStateScaleX, st, lerp(origSx, 0.76f, collapseWeight));
                writeFloat(fStateScaleY, st, lerp(origSy, 0.64f, collapseWeight));
                writeFloat(fStateAlpha, st, origAlpha * morphAlpha);
                if (collapseWeight > 0.78f) {
                    writeBool(fStateHidden, st, true);
                }
            }
        }
        invalidateCapsuleOverlay();
    }

    private void invalidateCapsuleOverlay() {
        CapsuleOverlayView ov = capsuleOverlayRef != null ? capsuleOverlayRef.get() : null;
        if (ov != null && ov.isAttachedToWindow()) {
            ov.invalidate();
        }
    }

    private boolean handleNsslStackTouch(ViewGroup nssl, MotionEvent ev) {
        int style = stackCfg != null ? stackCfg.lockScreenStyle() : PanelSettings.NotifStack.LOCK_STYLE_NORMAL;
        if (style != PanelSettings.NotifStack.LOCK_STYLE_STACK || !isKeyguardState || isDozing
                || userExpanded || lastVisibleNotifCount <= 0 || lastKgFactor < 0.75f) {
            nsslTrackingStack = false;
            return false;
        }
        int action = ev.getActionMasked();
        float x = ev.getX();
        float y = ev.getY();
        float d = nssl.getResources().getDisplayMetrics().density;
        if (action == MotionEvent.ACTION_DOWN) {
            if (!stackHitRect.isEmpty() && x >= stackHitRect.left - dp(12f, d) && x <= stackHitRect.right + dp(12f, d)
                    && y >= stackHitRect.top - dp(12f, d) && y <= stackHitRect.bottom + dp(12f, d)) {
                nsslTrackingStack = true;
                nsslDownX = x;
                nsslDownY = y;
                return true;
            }
            return false;
        } else if (action == MotionEvent.ACTION_MOVE && nsslTrackingStack) {
            if ((nsslDownY - y) > dp(22f, d)) {
                nsslTrackingStack = false;
                nssl.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                animateExpandTo(true, 1.9f);
            }
            return true;
        } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && nsslTrackingStack) {
            nsslTrackingStack = false;
            if (action == MotionEvent.ACTION_UP) {
                float dist = (float) Math.hypot(x - nsslDownX, y - nsslDownY);
                if (dist < dp(24f, d) || (nsslDownY - y) > dp(14f, d)) {
                    nssl.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    animateExpandTo(true, 1.5f);
                }
            }
            return true;
        }
        return false;
    }

    // =========================================================================
    // NATIVE `CapsuleOverlayView` MOUNTED DIRECTLY INSIDE `KeyguardBottomAreaView`!
    // Matches `1000204034.jpg` & `1000203984.jpg` PIXEL-FOR-PIXEL (0px drift, 0 clipping!)
    // =========================================================================
    private final class CapsuleOverlayView extends View {
        private final LiquidGlassEngine.GlassShaderPainter glassPainter = new LiquidGlassEngine.GlassShaderPainter();
        private final Paint smokyVeilPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint subtitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chipTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconBadgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playBtnBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playBtnRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF activeCapsuleRect = new RectF();
        private final RectF playHitRect = new RectF();
        private final RectF collapsePillRect = new RectF();
        private final Rect tmpTextBounds = new Rect();
        private final Path iconClipPath = new Path();
        private final int[] myLoc = new int[2];
        private final int[] btnLocA = new int[2];
        private final int[] btnLocB = new int[2];

        private boolean dragging = false;
        private boolean hitPlayBtn = false;
        private boolean hitCollapsePill = false;
        private boolean swipingHoriz = false;
        private float downX, downY;

        CapsuleOverlayView(Context context) {
            super(context);
            smokyVeilPaint.setStyle(Paint.Style.FILL);
            titlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            titlePaint.setTextAlign(Paint.Align.LEFT);
            subtitlePaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            subtitlePaint.setTextAlign(Paint.Align.LEFT);
            chipTextPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            chipTextPaint.setTextAlign(Paint.Align.CENTER);
            iconRingPaint.setStyle(Paint.Style.STROKE);
            iconRingPaint.setColor(0xB8FFFFFF);
            iconBadgeBgPaint.setStyle(Paint.Style.FILL);
            iconBadgeBgPaint.setColor(0x88141A24);
            playBtnBgPaint.setStyle(Paint.Style.FILL);
            playBtnBgPaint.setColor(0x3CFFFFFF);
            playBtnRingPaint.setStyle(Paint.Style.STROKE);
            playBtnRingPaint.setColor(0x70FFFFFF);
            playGlyphPaint.setStyle(Paint.Style.FILL);
            playGlyphPaint.setColor(Color.WHITE);
        }

        private float[] measureSiblingShortcutRow(float d) {
            int w = getWidth();
            int h = getHeight();
            // Fallback calibrated from user's exact 1080x2400 screenshot (`1000204033/34.jpg`: cy = bottom - 48.2dp, dia = 57dp!)
            float fallbackY = h - dp(48.2f, d);
            float fallbackDia = dp(56f, d);
            float fallbackCx = w * 0.5f;
            float fallbackMaxW = Math.max(dp(160f, d), w - dp(156f, d));

            View sb = startShortcutBtnRef != null ? startShortcutBtnRef.get() : null;
            View eb = endShortcutBtnRef != null ? endShortcutBtnRef.get() : null;
            if (getParent() instanceof ViewGroup ba && (sb == null || eb == null || !sb.isAttachedToWindow() || !eb.isAttachedToWindow())) {
                resolveShortcutButtonsInBottomArea(ba);
                sb = startShortcutBtnRef != null ? startShortcutBtnRef.get() : null;
                eb = endShortcutBtnRef != null ? endShortcutBtnRef.get() : null;
            }
            try {
                getLocationOnScreen(myLoc);
                boolean sbOk = sb != null && sb.isAttachedToWindow() && sb.isShown() && sb.getHeight() > dp(30f, d);
                boolean ebOk = eb != null && eb.isAttachedToWindow() && eb.isShown() && eb.getHeight() > dp(30f, d);
                if (sbOk && ebOk) {
                    sb.getLocationOnScreen(btnLocA);
                    eb.getLocationOnScreen(btnLocB);
                    float cy = ((btnLocA[1] + sb.getHeight() * 0.5f) + (btnLocB[1] + eb.getHeight() * 0.5f)) * 0.5f - myLoc[1];
                    // Match EXACT height of the Flashlight & Camera circles (`1000204034.jpg`: 56-58dp)!
                    float dia = clamp((sb.getHeight() + eb.getHeight()) * 0.5f, dp(48f, d), dp(60f, d));
                    float leftGapStart = (btnLocA[0] + sb.getWidth()) - myLoc[0];
                    float rightGapEnd = btnLocB[0] - myLoc[0];
                    float gap = dp(12f, d);
                    if (rightGapEnd - leftGapStart > dp(120f, d)) {
                        return new float[]{cy, dia, (leftGapStart + rightGapEnd) * 0.5f, (rightGapEnd - leftGapStart) - gap * 2f};
                    }
                    return new float[]{cy, dia, fallbackCx, fallbackMaxW};
                } else if (sbOk || ebOk) {
                    View b = sbOk ? sb : eb;
                    b.getLocationOnScreen(btnLocA);
                    float cy = (btnLocA[1] + b.getHeight() * 0.5f) - myLoc[1];
                    float dia = clamp(b.getHeight(), dp(48f, d), dp(60f, d));
                    return new float[]{cy, dia, fallbackCx, fallbackMaxW};
                }
            } catch (Throwable ignored) {}
            return new float[]{fallbackY, fallbackDia, fallbackCx, fallbackMaxW};
        }

        @Override protected void onDraw(Canvas canvas) {
            int style = stackCfg != null ? stackCfg.lockScreenStyle() : PanelSettings.NotifStack.LOCK_STYLE_NORMAL;
            if (!closed && isKeyguardState && !isDozing && isUserUnlocked(getContext())
                    && getParent() instanceof ViewGroup baEarly) {
                styleSideShortcutButtons(baEarly);
            }
            if (closed || style == PanelSettings.NotifStack.LOCK_STYLE_NORMAL || !isKeyguardState || isDozing
                    || lastKgFactor <= 0.05f || (lastVisibleNotifCount <= 0 && !mediaHasActiveCard)
                    || !isUserUnlocked(getContext())) {
                activeCapsuleRect.setEmpty();
                playHitRect.setEmpty();
                collapsePillRect.setEmpty();
                syncMiddleBottomAreaChildren(false);
                return;
            }

            float d = getResources().getDisplayMetrics().density;
            int w = getWidth();
            int h = getHeight();
            if (w <= 60 || h <= 60) return;

            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int screenW = Math.max(w, dm.widthPixels);
            int screenH = dm.heightPixels;

            // PIXEL-EXACT geometry measured from user's full-display PNG (`1000204060.png`, 450x1000):
            //   width  = 43.11% of screenW (~155.2dp on 360dp display)
            //   height = 12.89% of screenW (~46.4dp on 360dp display)
            //   centerY = 93.45% of screenH (~52.4dp from screen bottom)
            //   cornerRadius = height * 0.5f (100% pure stadium semicircle)
            // Keep BOTH side round buttons styled with ColorOS 17 frosted glass + contour glow & edge lighting!
            if (getParent() instanceof ViewGroup baParent) {
                styleSideShortcutButtons(baParent);
            }

            float exactPillW = screenW * 0.4311f;
            float exactPillH = screenW * 0.1289f;
            float exactCx = w * 0.5f;
            // Exact 9px downward shift requested on 1080p display (scales cleanly across resolutions!)
            float extraDownPx = 9f * (screenW / 1080f);
            float bottomY = h - dp(49.4f, d);
            try {
                getLocationOnScreen(myLoc);
                float targetScreenY = (screenH * 0.9345f) + extraDownPx;
                bottomY = targetScreenY - myLoc[1];
                exactCx = (screenW * 0.5f) - myLoc[0];
            } catch (Throwable ignored) {}

            float capsuleAlpha = (style == PanelSettings.NotifStack.LOCK_STYLE_CAPSULE)
                    ? clamp((1f - expandProgress * 1.45f) * lastKgFactor, 0f, 1f) : 0f;
            float collapseAlpha = clamp((expandProgress - 0.35f) * 1.55f * lastKgFactor, 0f, 1f);

            syncMiddleBottomAreaChildren(capsuleAlpha > 0.06f || collapseAlpha > 0.06f);

            PanelSettings.LiquidGlass capGlass = PanelSettings.LiquidGlass
                    .preset(PanelSettings.LiquidGlass.STYLE_COUI_GLASS, true, false, false, false)
                    .withHighlightPercent(66)
                    .withTintOpacityPercent(46)
                    .withRimWidthPercent(90)
                    .withEdgeLighting(true);

            if (capsuleAlpha > 0.03f) {
                float popScale = 0.92f + 0.08f * capsuleAlpha;
                boolean hasBoth = mediaHasActiveCard && lastVisibleNotifCount > 0;
                if (!mediaHasActiveCard) activeCapsulePage = 1;
                else if (lastVisibleNotifCount <= 0) activeCapsulePage = 0;
                boolean showMediaNow = (activeCapsulePage == 0 && mediaHasActiveCard);

                float drawH = exactPillH * popScale;
                float drawW = exactPillW * popScale;

                float slideX = hasBoth ? clamp(capsuleDragOffsetX, -dp(72f, d), dp(72f, d)) : 0f;
                float slideAlpha = capsuleAlpha * clamp(1f - Math.abs(slideX) / dp(115f, d), 0.35f, 1f);
                float cx = exactCx + slideX;

                activeCapsuleRect.set(cx - drawW * 0.5f, bottomY - drawH * 0.5f,
                        cx + drawW * 0.5f, bottomY + drawH * 0.5f);
                float pillRadius = drawH * 0.5f;

                drawFrostedCapsulePill(canvas, activeCapsuleRect, pillRadius, capGlass, slideAlpha);

                if (showMediaNow) {
                    float artSize = drawH * 0.68f;
                    float artL = activeCapsuleRect.left + (drawH - artSize) * 0.58f;
                    float artT = activeCapsuleRect.centerY() - artSize * 0.5f;
                    RectF artRect = new RectF(artL, artT, artL + artSize, artT + artSize);
                    float artCorner = dp(9.5f, d) * popScale;
                    if (mediaCoverDrawable != null) {
                        int save = canvas.save();
                        try {
                            iconClipPath.reset();
                            iconClipPath.addRoundRect(artRect, artCorner, artCorner, Path.Direction.CW);
                            canvas.clipPath(iconClipPath);
                            mediaCoverDrawable.setBounds(Math.round(artRect.left), Math.round(artRect.top),
                                    Math.round(artRect.right), Math.round(artRect.bottom));
                            mediaCoverDrawable.setAlpha(Math.round(255f * slideAlpha));
                            mediaCoverDrawable.draw(canvas);
                        } finally {
                            canvas.restoreToCount(save);
                        }
                    } else {
                        iconBadgeBgPaint.setAlpha(Math.round(170f * slideAlpha));
                        canvas.drawRoundRect(artRect, artCorner, artCorner, iconBadgeBgPaint);
                    }

                    float playD = drawH * 0.72f;
                    float playR = playD * 0.5f;
                    float playCx = activeCapsuleRect.right - (drawH - playD) * 0.5f - playR;
                    float playCy = activeCapsuleRect.centerY();
                    playHitRect.set(playCx - playR - dp(6f, d), playCy - playR - dp(6f, d),
                            playCx + playR + dp(6f, d), playCy + playR + dp(6f, d));
                    playBtnBgPaint.setAlpha(Math.round(64f * slideAlpha));
                    canvas.drawCircle(playCx, playCy, playR, playBtnBgPaint);
                    playBtnRingPaint.setStrokeWidth(0.95f * d);
                    playBtnRingPaint.setAlpha(Math.round(115f * slideAlpha));
                    canvas.drawCircle(playCx, playCy, playR - 0.5f * d, playBtnRingPaint);

                    playGlyphPaint.setAlpha(Math.round(248f * slideAlpha));
                    float barW = dp(2.7f, d) * popScale;
                    float barH = dp(10.8f, d) * popScale;
                    float barGap = dp(2.5f, d) * popScale;
                    canvas.drawRoundRect(playCx - barGap - barW, playCy - barH * 0.5f, playCx - barGap, playCy + barH * 0.5f, barW * 0.45f, barW * 0.45f, playGlyphPaint);
                    canvas.drawRoundRect(playCx + barGap, playCy - barH * 0.5f, playCx + barGap + barW, playCy + barH * 0.5f, barW * 0.45f, barW * 0.45f, playGlyphPaint);

                    float textStart = artRect.right + dp(10f, d) * popScale;
                    float textEnd = playCx - playR - dp(8f, d);
                    float textMaxW = Math.max(dp(40f, d), textEnd - textStart);
                    String t1 = TextUtils.isEmpty(mediaTitle) ? "Now Playing" : mediaTitle;
                    String t2 = mediaArtist != null ? mediaArtist : "";

                    int whiteTop = Color.argb(Math.round(250f * slideAlpha), 255, 255, 255);
                    int whiteZero = Color.argb(0, 255, 255, 255);
                    int subTop = Color.argb(Math.round(220f * slideAlpha), 240, 244, 252);
                    int subZero = Color.argb(0, 240, 244, 252);

                    int tSave = canvas.save();
                    try {
                        canvas.clipRect(textStart, activeCapsuleRect.top, textEnd, activeCapsuleRect.bottom);
                        titlePaint.setTextSize(12.2f * d * popScale);
                        if (titlePaint.measureText(t1) > textMaxW) {
                            titlePaint.setShader(new LinearGradient(textEnd - dp(22f, d), 0f, textEnd, 0f, whiteTop, whiteZero, Shader.TileMode.CLAMP));
                        } else {
                            titlePaint.setShader(null);
                            titlePaint.setColor(whiteTop);
                        }
                        if (!t2.isEmpty()) {
                            subtitlePaint.setTextSize(10.6f * d * popScale);
                            if (subtitlePaint.measureText(t2) > textMaxW) {
                                subtitlePaint.setShader(new LinearGradient(textEnd - dp(18f, d), 0f, textEnd, 0f, subTop, subZero, Shader.TileMode.CLAMP));
                            } else {
                                subtitlePaint.setShader(null);
                                subtitlePaint.setColor(subTop);
                            }
                            canvas.drawText(t1, textStart, activeCapsuleRect.centerY() - dp(2.4f, d), titlePaint);
                            canvas.drawText(t2, textStart, activeCapsuleRect.centerY() + dp(11.2f, d), subtitlePaint);
                        } else {
                            titlePaint.getTextBounds(t1, 0, Math.min(t1.length(), 20), tmpTextBounds);
                            canvas.drawText(t1, textStart, activeCapsuleRect.centerY() + tmpTextBounds.height() * 0.36f, titlePaint);
                        }
                    } finally {
                        titlePaint.setShader(null);
                        subtitlePaint.setShader(null);
                        canvas.restoreToCount(tSave);
                    }
                } else {
                    playHitRect.setEmpty();
                    int iconCount = Math.min(3, lastNotifPackages.size());
                    String label = (lastVisibleNotifCount == 1)
                            ? "1 notification"
                            : (lastVisibleNotifCount + " notifications");
                    titlePaint.setShader(null);
                    titlePaint.setTextSize(12.2f * d * popScale);
                    float labelW = titlePaint.measureText(label);
                    float iconSz = dp(23f, d) * popScale;
                    float iconStep = dp(17f, d) * popScale;
                    float iconsBlockW = iconCount > 0 ? (iconSz + (iconCount - 1) * iconStep + dp(10f, d)) : 0f;
                    float contentW = iconsBlockW + labelW;

                    float curX = activeCapsuleRect.centerX() - contentW * 0.5f;
                    float midY = activeCapsuleRect.centerY();
                    Context ctx = getContext();
                    iconRingPaint.setStrokeWidth(1.3f * d);
                    iconRingPaint.setAlpha(Math.round(185f * slideAlpha));
                    iconBadgeBgPaint.setAlpha(Math.round(140f * slideAlpha));

                    for (int i = 0; i < iconCount; i++) {
                        Drawable icon = loadAppIcon(ctx, lastNotifPackages.get(i));
                        float r = iconSz * 0.5f;
                        float icx = curX + r;
                        canvas.drawCircle(icx, midY, r + dp(0.9f, d), iconBadgeBgPaint);
                        if (icon != null) {
                            int save = canvas.save();
                            try {
                                iconClipPath.reset();
                                iconClipPath.addCircle(icx, midY, r - dp(0.6f, d), Path.Direction.CW);
                                canvas.clipPath(iconClipPath);
                                icon.setBounds(Math.round(icx - r), Math.round(midY - r), Math.round(icx + r), Math.round(midY + r));
                                icon.setAlpha(Math.round(255f * slideAlpha));
                                icon.draw(canvas);
                            } finally {
                                canvas.restoreToCount(save);
                            }
                        }
                        canvas.drawCircle(icx, midY, r + dp(0.5f, d), iconRingPaint);
                        curX += iconStep;
                    }
                    if (iconCount > 0) curX += (iconSz - iconStep) + dp(10f, d);

                    titlePaint.setColor(Color.argb(Math.round(250f * slideAlpha), 255, 255, 255));
                    titlePaint.getTextBounds(label, 0, label.length(), tmpTextBounds);
                    canvas.drawText(label, curX, midY + tmpTextBounds.height() * 0.36f, titlePaint);
                }

                if (hasBoth) {
                    float dotY = activeCapsuleRect.bottom + dp(6.5f, d);
                    float dotR = dp(2.0f, d);
                    float dotGap = dp(4.5f, d);
                    dotPaint.setColor(Color.argb(Math.round((activeCapsulePage == 0 ? 235f : 90f) * capsuleAlpha), 255, 255, 255));
                    canvas.drawCircle(exactCx - dotGap, dotY, dotR, dotPaint);
                    dotPaint.setColor(Color.argb(Math.round((activeCapsulePage == 1 ? 235f : 90f) * capsuleAlpha), 255, 255, 255));
                    canvas.drawCircle(exactCx + dotGap, dotY, dotR, dotPaint);
                }
            } else {
                activeCapsuleRect.setEmpty();
                playHitRect.setEmpty();
            }

            if (collapseAlpha > 0.04f) {
                String chipLabel = (style == PanelSettings.NotifStack.LOCK_STYLE_CAPSULE) ? "Minimize" : "Stack";
                chipTextPaint.setTextSize(13.2f * d);
                float tw = chipTextPaint.measureText(chipLabel);
                float cw = tw + dp(36f, d);
                float ch = Math.min(dp(40f, d), exactPillH * 0.78f);
                collapsePillRect.set(exactCx - cw * 0.5f, bottomY - ch * 0.5f, exactCx + cw * 0.5f, bottomY + ch * 0.5f);

                drawFrostedCapsulePill(canvas, collapsePillRect, ch * 0.5f, capGlass, collapseAlpha * 0.95f);
                chipTextPaint.setColor(Color.argb(Math.round(244f * collapseAlpha), 255, 255, 255));
                chipTextPaint.getTextBounds(chipLabel, 0, chipLabel.length(), tmpTextBounds);
                canvas.drawText(chipLabel, collapsePillRect.centerX(), collapsePillRect.centerY() + tmpTextBounds.height() * 0.36f, chipTextPaint);
            } else {
                collapsePillRect.setEmpty();
            }
        }

        private void drawFrostedCapsulePill(Canvas canvas, RectF rect, float radius,
                                            PanelSettings.LiquidGlass cfg, float alpha) {
            boolean dark = LiquidGlassEngine.isDarkMode(getContext());
            PanelSettings.LiquidGlass vividCapCfg = cfg
                    .withStyle(PanelSettings.LiquidGlass.STYLE_COUI_GLASS)
                    .withHighlightPercent(84)
                    .withTintOpacityPercent(dark ? 44 : 36)
                    .withRimWidthPercent(96)
                    .withEdgeLighting(true);

            glassPainter.setHostView(this);
            Bitmap lockWp = WallpaperBackdropCache.getBlurredLockWallpaper(getContext(), 48);
            boolean drewBackdrop = false;
            if (lockWp != null && !lockWp.isRecycled() && WallpaperBackdropCache.resolveViewScreenOrigin(this, myLoc)) {
                android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                RectF capCrop = new RectF();
                WallpaperBackdropCache.mapScreenRectToCrop(
                        lockWp, dm.widthPixels, dm.heightPixels,
                        myLoc[0] + rect.left, myLoc[1] + rect.top,
                        myLoc[0] + rect.right, myLoc[1] + rect.bottom,
                        capCrop);
                drewBackdrop = glassPainter.drawCouiWithBackdrop(canvas, rect, radius, lockWp, capCrop, vividCapCfg, dark, alpha);
            }
            if (!drewBackdrop) {
                glassPainter.draw(canvas, rect, radius, vividCapCfg, dark, false, 0, alpha, true, false);
            }
            // Delicate legibility glaze that lets the blurred wallpaper colors shine richly through!
            smokyVeilPaint.setColor(dark
                    ? Color.argb(Math.round(54f * alpha), 16, 20, 32)
                    : Color.argb(Math.round(38f * alpha), 18, 28, 44));
            canvas.drawRoundRect(rect, radius, radius, smokyVeilPaint);
            // Crisp wallpaper-reactive ColorOS 17 contour glow & edge lighting around the capsule!
            glassPainter.drawRimOnly(canvas, rect, radius, vividCapCfg, dark, alpha * 0.96f);
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (closed || !isKeyguardState || isDozing || lastKgFactor < 0.70f) return false;
            int action = ev.getActionMasked();
            float x = ev.getX();
            float y = ev.getY();
            float d = getResources().getDisplayMetrics().density;

            if (action == MotionEvent.ACTION_DOWN) {
                dragging = false;
                hitPlayBtn = false;
                hitCollapsePill = false;
                swipingHoriz = false;

                if (userExpanded && !collapsePillRect.isEmpty()) {
                    float pad = dp(12f, d);
                    if (x >= collapsePillRect.left - pad && x <= collapsePillRect.right + pad
                            && y >= collapsePillRect.top - pad && y <= collapsePillRect.bottom + pad) {
                        dragging = true;
                        hitCollapsePill = true;
                        downX = x; downY = y;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }
                } else if (!userExpanded && !activeCapsuleRect.isEmpty()) {
                    if (!playHitRect.isEmpty() && playHitRect.contains(x, y)) {
                        dragging = true;
                        hitPlayBtn = true;
                        downX = x; downY = y;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }
                    float pad = dp(12f, d);
                    if (x >= activeCapsuleRect.left - pad && x <= activeCapsuleRect.right + pad
                            && y >= activeCapsuleRect.top - pad && y <= activeCapsuleRect.bottom + pad) {
                        dragging = true;
                        downX = x; downY = y;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }
                }
                return false;
            } else if (action == MotionEvent.ACTION_MOVE && dragging) {
                if (!hitCollapsePill && !hitPlayBtn) {
                    float dx = x - downX;
                    float dy = downY - y;
                    boolean canSwipeHoriz = mediaHasActiveCard && lastVisibleNotifCount > 0;
                    if (canSwipeHoriz && (swipingHoriz || (Math.abs(dx) > dp(12f, d) && Math.abs(dx) > Math.abs(dy) * 1.2f))) {
                        swipingHoriz = true;
                        capsuleDragOffsetX = dx;
                        invalidate();
                    } else if (!swipingHoriz && dy > dp(22f, d)) {
                        dragging = false;
                        capsuleDragOffsetX = 0f;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        animateExpandTo(true, 1.9f);
                    }
                }
                return true;
            } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && dragging) {
                boolean wasHoriz = swipingHoriz;
                float finalDx = x - downX;
                dragging = false;
                swipingHoriz = false;
                capsuleDragOffsetX = 0f;
                if (action == MotionEvent.ACTION_UP) {
                    float dist = (float) Math.hypot(finalDx, y - downY);
                    if (wasHoriz) {
                        if (Math.abs(finalDx) > dp(32f, d) && mediaHasActiveCard && lastVisibleNotifCount > 0) {
                            activeCapsulePage = (activeCapsulePage == 0) ? 1 : 0;
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        }
                        invalidate();
                    } else if (hitPlayBtn && dist < dp(24f, d)) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        View playBtn = mediaPlayBtnRef != null ? mediaPlayBtnRef.get() : null;
                        if (playBtn != null) {
                            try { playBtn.performClick(); } catch (Throwable ignored) {}
                        }
                    } else if (hitCollapsePill && dist < dp(24f, d)) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        animateExpandTo(false, -1.6f);
                    } else if (!hitCollapsePill && !hitPlayBtn && (dist < dp(24f, d) || (downY - y) > dp(14f, d))) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        animateExpandTo(true, 1.5f);
                    }
                } else {
                    invalidate();
                }
                return true;
            }
            return false;
        }
    }

    private void extractMediaCapsuleInfo(View root) {
        if (!(root instanceof ViewGroup vg)) return;
        Drawable bestArt = null;
        int bestArtArea = 0;
        String foundTitle = "";
        String foundArtist = "";
        View foundPlay = null;
        List<TextView> texts = new ArrayList<>();
        List<ImageView> imgs = new ArrayList<>();
        collectMediaChildren(vg, texts, imgs, 0);

        for (ImageView iv : imgs) {
            Drawable d = iv.getDrawable();
            if (d == null) continue;
            String idName = resolveIdName(iv);
            if (idName.contains("play") || idName.contains("action0") || idName.contains("action1") || idName.contains("action2")) {
                if (idName.contains("play") || idName.contains("pause") || (foundPlay == null && iv.isClickable())) {
                    foundPlay = iv;
                }
            }
            int area = iv.getWidth() * iv.getHeight();
            if (idName.contains("album") || idName.contains("cover") || idName.contains("art")
                    || (area > bestArtArea && area >= 900 && !iv.isClickable())) {
                bestArt = d;
                bestArtArea = Math.max(area, bestArtArea);
            }
        }
        for (TextView tv : texts) {
            CharSequence cs = tv.getText();
            if (cs == null || cs.length() == 0) continue;
            String s = cs.toString().trim();
            if (s.isEmpty() || s.matches("\\d+:\\d+")) continue;
            String idName = resolveIdName(tv);
            if (idName.contains("title") || idName.contains("header_title")) {
                foundTitle = s;
            } else if (idName.contains("artist") || idName.contains("text") || idName.contains("header_artist")) {
                if (foundArtist.isEmpty()) foundArtist = s;
            } else if (foundTitle.isEmpty()) {
                foundTitle = s;
            } else if (foundArtist.isEmpty() && !s.equals(foundTitle)) {
                foundArtist = s;
            }
        }

        if (bestArt != null) mediaCoverDrawable = bestArt;
        if (!foundTitle.isEmpty()) mediaTitle = foundTitle;
        if (!foundArtist.isEmpty()) mediaArtist = foundArtist;
        if (foundPlay != null) mediaPlayBtnRef = new WeakReference<>(foundPlay);
    }

    private static void collectMediaChildren(ViewGroup vg, List<TextView> texts, List<ImageView> imgs, int depth) {
        if (vg == null || depth > 7) return;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View ch = vg.getChildAt(i);
            if (ch == null || ch.getVisibility() != View.VISIBLE) continue;
            if (ch instanceof TextView tv) texts.add(tv);
            else if (ch instanceof ImageView iv) imgs.add(iv);
            else if (ch instanceof ViewGroup childVg) collectMediaChildren(childVg, texts, imgs, depth + 1);
        }
    }

    private static String resolveIdName(View v) {
        int id = v.getId();
        if (id == View.NO_ID) return "";
        try {
            return v.getResources().getResourceEntryName(id).toLowerCase();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private void setRowInnerContentAlpha(View row, float alpha) {
        if (row == null || fRowPrivateLayout == null) return;
        try {
            Object priv = fRowPrivateLayout.get(row);
            if (priv instanceof View pv && Math.abs(pv.getAlpha() - alpha) > 0.01f) {
                pv.setAlpha(alpha);
            }
        } catch (Throwable ignored) {}
    }

    private String resolveRowPackageName(View row) {
        try {
            Object entry = mRowGetEntry != null ? mRowGetEntry.invoke(row) : null;
            if (entry == null || mEntryGetSbn == null) return null;
            Object sbnObj = mEntryGetSbn.invoke(entry);
            if (sbnObj instanceof StatusBarNotification sbn) {
                return sbn.getPackageName();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private Drawable loadAppIcon(Context context, String pkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        Drawable cached = appIconCache.get(pkg);
        if (cached != null) return cached;
        try {
            PackageManager pm = context.getPackageManager();
            Drawable d = pm.getApplicationIcon(pkg);
            if (d != null) {
                appIconCache.put(pkg, d);
                return d;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static float dp(float v, float density) { return v * density; }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float clamp(float v, float min, float max) { return Math.max(min, Math.min(max, v)); }

    private static Object invokeSafe(Method m, Object target, Object... args) {
        if (m == null || target == null) return null;
        try { return m.invoke(target, args); } catch (Throwable ignored) { return null; }
    }

    private static float readFloat(Field f, Object o, float def) {
        if (f == null || o == null) return def;
        try { return f.getFloat(o); } catch (Throwable ignored) { return def; }
    }

    private static int readInt(Field f, Object o, int def) {
        if (f == null || o == null) return def;
        try { return f.getInt(o); } catch (Throwable ignored) { return def; }
    }

    private static boolean readBool(Field f, Object o, boolean def) {
        if (f == null || o == null) return def;
        try { return f.getBoolean(o); } catch (Throwable ignored) { return def; }
    }

    private static void writeFloat(Field f, Object o, float val) {
        if (f == null || o == null) return;
        try { f.setFloat(o, val); } catch (Throwable ignored) {}
    }

    private static void writeInt(Field f, Object o, int val) {
        if (f == null || o == null) return;
        try { f.setInt(o, val); } catch (Throwable ignored) {}
    }

    private static void writeBool(Field f, Object o, boolean val) {
        if (f == null || o == null) return;
        try { f.setBoolean(o, val); } catch (Throwable ignored) {}
    }

    private static Class<?> findClass(ClassLoader loader, String name) {
        try { return loader.loadClass(name); } catch (ClassNotFoundException | LinkageError ignored) { return null; }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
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

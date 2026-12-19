package immo.controlcentre;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.UserManager;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * AstroResize V12 — Stacked Group Notification Cards (Ported from ColorOS-GroupNotifStack 1.0.4
 * to Android 15 / OxygenOS 15 + libxposed API 102 + Liquid Glass 2.0 integration).
 *
 * Verified against OOS15 15.00.13 SystemUI:
 *  - ExpandableNotificationRow: getCollapsedHeight(), getIntrinsicHeight(), onLayout(),
 *    onAttachedChildrenCountChanged(), setChildrenExpanded(boolean, boolean), dispatchDraw(Canvas)
 *  - NotificationBackgroundView: setActualHeight(int), mActualWidth, mExpandAnimationRunning, mDrawableAlpha
 *  - NotificationChildrenContainer: getMaxAllowedVisibleChildren() / (boolean), mChildrenExpanded
 *  - NotificationMenuRow: onParentHeightUpdate()
 *  - PlatformBlurDrawable: draw(Canvas)
 */
final class NotificationGroupStackHooker {
    private static final String TAG = ControlCentreModule.TAG;

    private final XposedModule module;
    private final SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener;
    private final List<HookHandle> hooks = new ArrayList<>();

    private volatile PanelSettings.NotifStack stackCfg = PanelSettings.DEFAULT_NOTIF_STACK;
    private volatile PanelSettings.LiquidGlass glassCfg = PanelSettings.DEFAULT_LIQUID_GLASS;
    private volatile boolean closed;

    // Reusable 0-GC draw objects (main UI thread only)
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rectF = new RectF();
    private final Path clipOutPath = new Path();
    private final Path childClipPath = new Path();
    private final PathInterpolator morphInterpolator = new PathInterpolator(0.25f, 0.92f, 0.30f, 1.0f);
    private final LiquidGlassEngine.GlassShaderPainter glassPainter = new LiquidGlassEngine.GlassShaderPainter();

    private final WeakHashMap<Object, Drawable> bgToPbd = new WeakHashMap<>();
    static final int STACK_COLLAPSED_HEIGHT_TAG = 0x5A7B3099;
    private final WeakHashMap<Object, MorphState> morphStates = new WeakHashMap<>();
    private final WeakHashMap<Object, Integer> naturalParentHeights = new WeakHashMap<>();
    private final ThreadLocal<Boolean> drawingChildBlur = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private final ThreadLocal<Boolean> inMenuHeightUpdate = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private float density = 3.0f;
    private float fontScale = 1.0f;
    private boolean cachedDark = true;
    private long darkCheckMs = 0L;

    // Single-entry frame cache for group layer count
    private Object layerCacheRow = null;
    private long layerCacheMs = 0L;
    private int layerCacheVal = 0;

    // Reflected SystemUI members
    private Class<?> rowCls;
    private Class<?> bgCls;
    private Method mIsSummary;
    private Method mAreChildrenExpanded;
    private Method mGetAttachedChildren;
    private Method mGetActualHeight;
    private Method mGetTranslation;
    private Method mGetClipTop;
    private Method mGetClipBottom;
    private Field fBgNormal;
    private Field fChildrenContainer;
    private Field fPrivateLayout;
    private Field fBgActualWidth;
    private Field fBgExpandAnimRunning;
    private Field fBgDrawableAlpha;

    private static final class MorphState {
        long startMs;
        int layers;
        int startRowH;
        final float[] handoffTop = new float[3];
        final float[] handoffH = new float[3];
        final float[] handoffScaleX = {1f, 1f, 1f};
        final float[] startAlpha = {1f, 1f, 1f};
        final boolean[] fromBottomStack = new boolean[3];
        final boolean[] handedOff = new boolean[3];
        final long[] handoffMs = new long[3];
        @SuppressWarnings("unchecked")
        final WeakReference<View>[] childRef = new WeakReference[3];
    }

    private NotificationGroupStackHooker(XposedModule module, SharedPreferences prefs) {
        this.module = module;
        this.prefs = prefs;
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        try {
            float d = Resources.getSystem().getDisplayMetrics().density;
            if (d > 0.5f) density = d;
        } catch (Throwable ignored) {}
        strokePaint.setStrokeWidth(0.85f * density);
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
            stackCfg = PanelSettings.readNotifStack(prefs);
            glassCfg = PanelSettings.readLiquidGlass(prefs);
        } catch (RuntimeException ignored) {}
    }

    static NotificationGroupStackHooker install(XposedModule module, ClassLoader loader) {
        try {
            SharedPreferences remote = module.getRemotePreferences(PanelSettings.PREFERENCES);
            NotificationGroupStackHooker hooker = new NotificationGroupStackHooker(module, remote);
            int groups = hooker.installHooks(loader);
            module.log(Log.INFO, TAG, "AstroResize V12 NotificationGroupStackHooker active (" + groups + " hooks)");
            return hooker;
        } catch (Throwable t) {
            Log.w(TAG, "NotificationGroupStackHooker init failed", t);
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
        bgToPbd.clear();
        morphStates.clear();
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
        rowCls = findClass(loader, "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow");
        bgCls = findClass(loader, "com.android.systemui.statusbar.notification.row.NotificationBackgroundView");
        if (rowCls == null || bgCls == null) return 0;

        mIsSummary = findMethod(rowCls, "isSummaryWithChildren");
        mAreChildrenExpanded = findMethod(rowCls, "areChildrenExpanded");
        mGetAttachedChildren = findMethod(rowCls, "getAttachedChildren");
        mGetActualHeight = findMethod(rowCls, "getActualHeight");
        mGetTranslation = findMethod(rowCls, "getTranslation");
        mGetClipTop = findMethod(rowCls, "getClipTopAmount");
        mGetClipBottom = findMethod(rowCls, "getClipBottomAmount");

        fBgNormal = findField(rowCls, "mBackgroundNormal");
        fChildrenContainer = findField(rowCls, "mChildrenContainer");
        fPrivateLayout = findField(rowCls, "mPrivateLayout");
        fBgActualWidth = findField(bgCls, "mActualWidth");
        fBgExpandAnimRunning = findField(bgCls, "mExpandAnimationRunning");
        fBgDrawableAlpha = findField(bgCls, "mDrawableAlpha");

        if (mIsSummary == null || mAreChildrenExpanded == null || mGetAttachedChildren == null || mGetActualHeight == null) {
            return 0;
        }

        int count = 0;

        // 1. Reserve native open space below collapsed group cards & lock parent height to crisp 2-line height
        Method getCollapsedH = findMethod(rowCls, "getCollapsedHeight");
        if (getCollapsedH != null) {
            hooks.add(module.hook(getCollapsedH).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    Object self = chain.getThisObject();
                    int layers = getRawGroupLayers(self);
                    if (layers > 0 && res instanceof Integer orig && orig > 0) {
                        int natH = recordNaturalParentHeight(self, orig);
                        return natH + getStackPadPx(layers);
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        Method getIntrinsicH = findMethod(rowCls, "getIntrinsicHeight");
        if (getIntrinsicH != null) {
            hooks.add(module.hook(getIntrinsicH).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    Object self = chain.getThisObject();
                    int layers = getRawGroupLayers(self);
                    if (layers > 0 && res instanceof Integer orig && orig > 0) {
                        if (!Boolean.TRUE.equals(mAreChildrenExpanded.invoke(self))) {
                            int natH = getNaturalParentHeightPx(self, orig);
                            return natH + getStackPadPx(layers);
                        }
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        // 2. Shorten NotificationBackgroundView to exactParentH when collapsed
        Method setBgActualH = findMethod(bgCls, "setActualHeight", int.class);
        if (setBgActualH != null) {
            hooks.add(module.hook(setBgActualH).intercept(chain -> {
                Object arg0 = chain.getArg(0);
                int targetH = (arg0 instanceof Integer iv) ? iv : 0;
                boolean modified = false;
                try {
                    if (stackCfg.enabled() && chain.getThisObject() instanceof View bgView) {
                        if (fBgExpandAnimRunning == null || !fBgExpandAnimRunning.getBoolean(bgView)) {
                            ViewParent parent = bgView.getParent();
                            if (parent != null && rowCls.isInstance(parent)) {
                                int minMainH = Math.round(24f * density);
                                int layers = getCollapsedGroupLayers(parent);
                                if (layers > 0) {
                                    int pad = getStackPadPx(layers);
                                    int exactParentH = getNaturalParentHeightPx(parent, Math.max(0, targetH - pad));
                                    if (targetH > pad + minMainH) {
                                        targetH = Math.max(targetH - pad, exactParentH);
                                        if (targetH > ((Integer) arg0) - pad) targetH = ((Integer) arg0) - pad;
                                        modified = true;
                                    }
                                    bgView.setTag(STACK_COLLAPSED_HEIGHT_TAG, targetH);
                                } else {
                                    // Expanded group or normal/child card: CLEAR collapsed tag & NEVER shrink child height!
                                    bgView.setTag(STACK_COLLAPSED_HEIGHT_TAG, null);
                                    if (targetH > minMainH) {
                                        restoreBgBottom(bgView, targetH);
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {}

                Object res = modified ? chain.proceed(new Object[]{targetH}) : chain.proceed();

                try {
                    if (stackCfg.enabled() && chain.getThisObject() instanceof View bgView
                            && targetH > Math.round(24f * density)) {
                        ViewParent parent = bgView.getParent();
                        if (parent != null && rowCls.isInstance(parent)) {
                            int layers = getCollapsedGroupLayers(parent);
                            if (layers > 0) {
                                bgView.setTag(STACK_COLLAPSED_HEIGHT_TAG, targetH);
                                setBgBottom(bgView, targetH);
                            } else {
                                bgView.setTag(STACK_COLLAPSED_HEIGHT_TAG, null);
                                restoreBgBottom(bgView, targetH);
                            }
                        }
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        // 3. Re-sync bg bottom on onLayout / onAttachedChildrenCountChanged & capture collapse morph
        Method onLayout = findMethod(rowCls, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
        if (onLayout != null) {
            hooks.add(module.hook(onLayout).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    if (stackCfg.enabled() && chain.getThisObject() instanceof View row) {
                        syncBgBottom(row);
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        Method onCountChanged = findMethod(rowCls, "onAttachedChildrenCountChanged");
        if (onCountChanged != null) {
            hooks.add(module.hook(onCountChanged).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    if (stackCfg.enabled() && chain.getThisObject() instanceof View row) {
                        syncBgBottom(row);
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        // Hook BOTH setChildrenExpanded(boolean, boolean) [OOS15!] and setChildrenExpanded(boolean) [fallback]
        for (Method m : rowCls.getDeclaredMethods()) {
            if (!"setChildrenExpanded".equals(m.getName()) || m.getParameterCount() < 1
                    || m.getParameterTypes()[0] != boolean.class) continue;
            hooks.add(module.hook(m).intercept(chain -> {
                Object row = chain.getThisObject();
                boolean exp = Boolean.TRUE.equals(chain.getArg(0));
                try {
                    if (!exp) {
                        if (stackCfg.enabled() && stackCfg.collapseMorph()) {
                            captureCollapseMorphState(row);
                        }
                    } else {
                        morphStates.remove(row);
                    }
                } catch (Throwable ignored) {}
                Object res = chain.proceed();
                try {
                    if (row instanceof View rv) {
                        syncBgBottom(rv);
                        if (!exp) rv.postInvalidateOnAnimation();
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            count++;
        }

        // 4. Native Swipe Menu Height Sync (keeps gear & trash icons centered on exactParentH)
        Class<?> menuRowCls = findClass(loader, "com.android.systemui.statusbar.notification.row.NotificationMenuRow");
        if (menuRowCls != null && mGetActualHeight != null) {
            hooks.add(module.hook(mGetActualHeight).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    if (Boolean.TRUE.equals(inMenuHeightUpdate.get()) && stackCfg.enabled()
                            && rowCls.isInstance(chain.getThisObject()) && res instanceof Integer h) {
                        int layers = getCollapsedGroupLayers(chain.getThisObject());
                        int ph = getParentHeightPx();
                        if (layers > 0 && h > ph) return ph;
                    }
                } catch (Throwable ignored) {}
                return res;
            }));
            for (Method m : menuRowCls.getDeclaredMethods()) {
                if (!"onParentHeightUpdate".equals(m.getName())) continue;
                hooks.add(module.hook(m).intercept(chain -> {
                    inMenuHeightUpdate.set(Boolean.TRUE);
                    try {
                        return chain.proceed();
                    } finally {
                        inMenuHeightUpdate.set(Boolean.FALSE);
                    }
                }));
            }
            count++;
        }

        // 5. Attached RenderNode Stacking inside ExpandableNotificationRow.dispatchDraw(Canvas)
        Method dispatchDraw = findMethod(rowCls, "dispatchDraw", Canvas.class);
        if (dispatchDraw != null) {
            hooks.add(module.hook(dispatchDraw).intercept(chain -> {
                try {
                    if (chain.getThisObject() instanceof View row
                            && chain.getArg(0) instanceof Canvas canvas
                            && isUserUnlocked(row.getContext())) {

                        if (stackCfg.enabled()) {
                            int layers = getCollapsedGroupLayers(row);
                            if (layers > 0) {
                                drawStackedAttached(canvas, row, layers);
                            }
                        }
                    }
                } catch (Throwable ignored) {}
                return chain.proceed();
            }));
            count++;
        }

        // 6. Cache OOS15 PlatformBlurDrawable & clamp parent blur bounds when collapsed
        Class<?> pbdCls = findClass(loader, "com.oplusos.systemui.common.blurability.platformblur.PlatformBlurDrawable");
        if (pbdCls != null) {
            Method pbdDraw = findMethod(pbdCls, "draw", Canvas.class);
            if (pbdDraw != null) {
                hooks.add(module.hook(pbdDraw).intercept(chain -> {
                    if (!Boolean.TRUE.equals(drawingChildBlur.get()) && stackCfg.enabled()) {
                        try {
                            if (chain.getThisObject() instanceof Drawable pbd) {
                                Drawable.Callback cb = pbd.getCallback();
                                if (cb instanceof View host && bgCls.isInstance(host)) {
                                    bgToPbd.put(host, pbd);
                                    ViewParent parent = host.getParent();
                                    if (parent != null && rowCls.isInstance(parent)) {
                                        int layers = getCollapsedGroupLayers(parent);
                                        int targetH = -1;
                                        if (layers > 0) {
                                            int rowH = (int) mGetActualHeight.invoke(parent);
                                            int pad = getStackPadPx(layers);
                                            int baseH = (rowH > pad + Math.round(24f * density))
                                                    ? (rowH - pad) : host.getHeight();
                                            targetH = Math.max(baseH, getNaturalParentHeightPx(parent, baseH));
                                            if (rowH > pad + Math.round(24f * density) && targetH > rowH - pad) targetH = rowH - pad;
                                        } else {
                                            ViewParent ncc = parent.getParent();
                                            if (ncc != null && ncc.getClass().getSimpleName().contains("ChildrenContainer")) {
                                                ViewParent groupRow = ncc.getParent();
                                                if (groupRow != null && rowCls.isInstance(groupRow)
                                                        && getCollapsedGroupLayers(groupRow) > 0) {
                                                    targetH = -1;
                                                }
                                            }
                                        }
                                        if (targetH > 0) {
                                            Rect b = pbd.getBounds();
                                            if (b.bottom != targetH) {
                                                pbd.setBounds(b.left, b.top, b.right, targetH);
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                    return chain.proceed();
                }));
                count++;
            }
        }

        // 7. Show ONLY 1 child notification inside collapsed group parent (NotificationChildrenContainer)
        Class<?> nccCls = findClass(loader, "com.android.systemui.statusbar.notification.stack.NotificationChildrenContainer");
        if (nccCls != null) {
            Field fNccExpanded = findField(nccCls, "mChildrenExpanded");
            for (Method m : nccCls.getDeclaredMethods()) {
                if ("getMaxAllowedVisibleChildren".equals(m.getName())) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            if (!stackCfg.enabled()) return res;
                            if (m.getParameterCount() >= 1 && m.getParameterTypes()[0] == boolean.class) {
                                if (Boolean.TRUE.equals(chain.getArg(0))) return 1;
                            } else if (fNccExpanded != null && !fNccExpanded.getBoolean(chain.getThisObject())) {
                                return 1;
                            }
                        } catch (Throwable ignored) {}
                        return res;
                    }));
                } else if (("getCollapsedHeight".equals(m.getName()) || "getIntrinsicHeight".equals(m.getName()))
                        && m.getParameterCount() == 0 && m.getReturnType() == int.class) {
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            if (!stackCfg.enabled() || !(res instanceof Integer orig) || orig <= 0) return res;
                            if (fNccExpanded != null && fNccExpanded.getBoolean(chain.getThisObject())) return res;
                            if (chain.getThisObject() instanceof View nccV) {
                                ViewParent p = nccV.getParent();
                                if (p != null && rowCls.isInstance(p)) {
                                    int layers = getCollapsedGroupLayers(p);
                                    if (layers > 0) {
                                        return getNaturalParentHeightPx(p, orig) + getStackPadPx(layers);
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                        return res;
                    }));
                }
            }
            count++;
        }

        // 8. Optional 2-line Title + Description layout on HybridNotificationView (if present on firmware)
        Class<?> hybridCls = findClass(loader, "com.android.systemui.statusbar.notification.row.HybridNotificationView");
        if (hybridCls != null) {
            Field fTitle = findField(hybridCls, "mTitleView");
            Field fText = findField(hybridCls, "mTextView");
            WeakHashMap<Object, Boolean> modifiedHybrid = new WeakHashMap<>();
            for (Method m : hybridCls.getDeclaredMethods()) {
                if (!"bind".equals(m.getName())) continue;
                hooks.add(module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        boolean enabled = stackCfg.enabled();
                        Object hv = chain.getThisObject();
                        if (!enabled && !modifiedHybrid.containsKey(hv)) return res;
                        Object titleObj = fTitle != null ? fTitle.get(hv) : null;
                        Object textObj = fText != null ? fText.get(hv) : null;
                        if (titleObj instanceof TextView titleV) {
                            if (titleV.getParent() instanceof LinearLayout ll) {
                                ll.setOrientation(enabled ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
                            }
                            titleV.setMaxLines(1);
                        }
                        if (textObj instanceof TextView textV) {
                            textV.setMaxLines(1);
                            textV.setPaddingRelative(0, 0, 0, 0);
                            if (textV.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
                                lp.setMarginStart(enabled ? 0 : Math.round(4f * density));
                                lp.topMargin = enabled ? Math.round(2f * density) : 0;
                                textV.setLayoutParams(lp);
                            }
                        }
                        if (enabled) modifiedHybrid.put(hv, Boolean.TRUE);
                        else modifiedHybrid.remove(hv);
                    } catch (Throwable ignored) {}
                    return res;
                }));
            }
            count++;
        }

        return count;
    }

    private void syncBgBottom(View row) {
        if (row == null || fBgNormal == null) return;
        try {
            Object bgObj = fBgNormal.get(row);
            if (!(bgObj instanceof View bgView)) return;
            int layers = getCollapsedGroupLayers(row);
            int rowH = (int) mGetActualHeight.invoke(row);
            if (layers > 0) {
                int pad = getStackPadPx(layers);
                int minMainH = Math.round(24f * density);
                if (rowH > pad + minMainH) {
                    int mainH = rowH - pad;
                    bgView.setTag(STACK_COLLAPSED_HEIGHT_TAG, mainH);
                    setBgBottom(bgView, mainH);
                }
            } else {
                bgView.setTag(STACK_COLLAPSED_HEIGHT_TAG, null);
                if (rowH > Math.round(24f * density)) {
                    restoreBgBottom(bgView, rowH);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static volatile Field sBgActualH;
    private static volatile Field sBgExt;
    private static volatile Field sExtClipBottom;
    private static volatile boolean sBgFieldsInit;

    private static void setBgBottom(View bgView, int targetH) {
        if (bgView == null || targetH <= 0) return;
        int wantBottom = bgView.getTop() + targetH;
        if (bgView.getBottom() != wantBottom) {
            bgView.setBottom(wantBottom);
        }
        try {
            if (!sBgFieldsInit) {
                sBgFieldsInit = true;
                sBgActualH = findField(bgView.getClass(), "mActualHeight");
                sBgExt = findField(bgView.getClass(), "mExt");
                if (sBgExt != null) {
                    Object extObj = sBgExt.get(bgView);
                    if (extObj != null) sExtClipBottom = findField(extObj.getClass(), "clipBottom");
                }
            }
            if (sBgActualH != null && sBgActualH.getInt(bgView) > targetH) {
                sBgActualH.setInt(bgView, targetH);
            }
            if (sBgExt != null) {
                Object extObj = sBgExt.get(bgView);
                if (extObj != null) {
                    if (sExtClipBottom == null) sExtClipBottom = findField(extObj.getClass(), "clipBottom");
                    if (sExtClipBottom != null && sExtClipBottom.getInt(extObj) > targetH) {
                        sExtClipBottom.setInt(extObj, targetH);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private void captureCollapseMorphState(Object row) {
        try {
            int layers = getRawGroupLayers(row);
            if (layers <= 0) return;
            if (!Boolean.TRUE.equals(mAreChildrenExpanded.invoke(row))) return;

            float nccY = 0f;
            if (fChildrenContainer != null && fChildrenContainer.get(row) instanceof View ncc) {
                nccY = ncc.getTop() + ncc.getTranslationY();
            }

            List<?> children = (List<?>) mGetAttachedChildren.invoke(row);
            MorphState ms = new MorphState();
            ms.startMs = System.nanoTime() / 1_000_000L;
            ms.layers = layers;
            ms.startRowH = (int) mGetActualHeight.invoke(row);
            float defH = getParentHeightPx();

            for (int k = 0; k < layers && k < 3; k++) {
                ms.handoffScaleX[k] = 1.0f;
                ms.startAlpha[k] = 1.0f;
                int childIdx = k + 1;
                if (children != null && children.size() > childIdx && children.get(childIdx) instanceof View ch) {
                    int vis = ch.getVisibility();
                    float chA = ch.getAlpha() * ch.getTransitionAlpha();
                    float chSx = ch.getScaleX();
                    if (chSx < 0.4f || chSx > 1.05f) chSx = 1.0f;
                    float chTop = nccY + ch.getTop() + ch.getTranslationY();
                    int chH = (int) mGetActualHeight.invoke(ch);
                    if (chH <= 0) chH = ch.getHeight();
                    if (chH <= 0) chH = Math.round(defH);
                    int chClipBot = (mGetClipBottom != null) ? (int) mGetClipBottom.invoke(ch) : 0;
                    int visH = Math.max(0, chH - chClipBot);

                    ms.childRef[k] = new WeakReference<>(ch);
                    ms.handoffTop[k] = chTop;
                    ms.handoffH[k] = (visH > 0) ? visH : chH;
                    ms.handoffScaleX[k] = chSx;
                    ms.startAlpha[k] = Math.max(0f, Math.min(1f, chA));
                    if (vis != View.VISIBLE || chA < 0.15f || visH < Math.round(28f * density)) {
                        ms.fromBottomStack[k] = true;
                    }
                }
                if (ms.handoffH[k] <= 0f) {
                    ms.handoffTop[k] = defH * (k + 1);
                    ms.handoffH[k] = defH;
                }
            }
            morphStates.put(row, ms);
        } catch (Throwable ignored) {}
    }

    private void drawStackedAttached(Canvas canvas, View row, int layers) {
        try {
            MorphState ms = morphStates.get(row);
            View bg = (fBgNormal != null && fBgNormal.get(row) instanceof View v) ? v : null;
            boolean bgReady = true;
            float bgAlpha = 1.0f;
            if (bg != null) {
                boolean expAnim = fBgExpandAnimRunning != null && fBgExpandAnimRunning.getBoolean(bg);
                bgAlpha *= bg.getAlpha() * bg.getTransitionAlpha();
                if (fBgDrawableAlpha != null) bgAlpha *= (fBgDrawableAlpha.getInt(bg) / 255f);
                if (bg.getVisibility() != View.VISIBLE || expAnim || bgAlpha < 0.04f) {
                    bgReady = false;
                }
            }
            if (ms == null && !bgReady) return;
            float alpha = bgReady ? bgAlpha : 1.0f;

            int rowH = (int) mGetActualHeight.invoke(row);
            int pad = getStackPadPx(layers);
            int minMainH = Math.round(24f * density);
            if (rowH <= pad + minMainH) return;

            int exactParentH = getNaturalParentHeightPx(row, rowH - pad);
            int mainH = rowH - pad;
            int clipTop = (mGetClipTop != null) ? (int) mGetClipTop.invoke(row) : 0;
            int clipBot = (mGetClipBottom != null) ? (int) mGetClipBottom.invoke(row) : 0;
            int visibleH = rowH - clipBot;
            if (visibleH <= mainH + 2 || clipTop >= visibleH - 2) return;

            if (bg != null) setBgBottom(bg, mainH);

            float nccY = 0f;
            if (ms != null && fChildrenContainer != null && fChildrenContainer.get(row) instanceof View ncc) {
                nccY = ncc.getTop() + ncc.getTranslationY();
            }

            int rowW = row.getWidth();
            if (rowW < Math.round(36f * density)) return;

            float bgTx = (bg != null && bgReady) ? bg.getTranslationX() : 0f;
            float bgLeft = (bg != null && bgReady) ? bg.getLeft() : 0f;
            float swipeTx = (mGetTranslation != null) ? (float) mGetTranslation.invoke(row) : 0f;
            float privTx = 0f;
            if (Math.abs(bgTx) < 0.5f && Math.abs(swipeTx) < 0.5f && Math.abs(bgLeft) < 0.5f) {
                if (fPrivateLayout != null && fPrivateLayout.get(row) instanceof View pl) {
                    privTx = pl.getTranslationX();
                }
                if (Math.abs(privTx) < 0.5f && fChildrenContainer != null && fChildrenContainer.get(row) instanceof View ncc) {
                    privTx = ncc.getTranslationX();
                }
            }
            float effTx = (Math.abs(bgTx) > 0.5f) ? bgTx
                    : (Math.abs(swipeTx) > 0.5f ? swipeTx : (Math.abs(bgLeft) > 0.5f ? bgLeft : privTx));
            float bgTy = (bg != null && bgReady) ? bg.getTranslationY() : 0f;
            float bgSx = (bg != null && bgReady) ? bg.getScaleX() : 1.0f;
            float bgSy = (bg != null && bgReady) ? bg.getScaleY() : 1.0f;
            if (bgSx < 0.1f || bgSy < 0.1f) return;

            float cardLeft = effTx;
            float cardRight = effTx + rowW;
            if (bg != null && fBgActualWidth != null) {
                int actW = fBgActualWidth.getInt(bg);
                if (actW > Math.round(36f * density) && actW <= rowW) {
                    cardLeft = effTx + (rowW - actW) * 0.5f;
                    cardRight = cardLeft + actW;
                }
            }
            float cardW = cardRight - cardLeft;
            if (cardW < 36f * density) return;

            float mainBottomY = bgTy + mainH;
            float clipTopY = bgTy + clipTop;
            float clipBotY = bgTy + visibleH;

            boolean dark = isDarkTheme(row);
            boolean useGlass = glassCfg != null && glassCfg.enabled() && glassCfg.notifCardsGlass();
            boolean iosR = useGlass && (glassCfg.iosNotifStyle() || glassCfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS);
            float pr = (iosR ? 24.0f : 18.0f) * density;
            float r1 = (iosR ? 22.0f : 16.5f) * density;
            float r2 = (iosR ? 20.0f : 15.0f) * density;
            float r3 = (iosR ? 18.0f : 13.5f) * density;

            float targetInset1 = Math.min(14f * density, cardW * 0.044f);
            float targetInset2 = Math.min(28f * density, cardW * 0.088f);
            float targetInset3 = Math.min(42f * density, cardW * 0.132f);

            float endTop1 = bgTy + 12.0f * density, endBot1 = mainBottomY + 12.0f * density;
            float endTop2 = bgTy + 21.5f * density, endBot2 = mainBottomY + 21.5f * density;
            float endTop3 = bgTy + 31.0f * density, endBot3 = mainBottomY + 31.0f * density;

            float[] curTopA = {endTop1, endTop2, endTop3};
            float[] curBotA = {endBot1, endBot2, endBot3};
            float[] curInA = {targetInset1, targetInset2, targetInset3};
            float[] curRA = {r1, r2, r3};
            float[] effAlphaA = {alpha, alpha, alpha};

            if (ms != null) {
                long nowMs = System.nanoTime() / 1_000_000L;
                long elapsed = nowMs - ms.startMs;
                boolean allFinished = true;

                float shelfY = 100000f;
                float shelfFadeSpan = 300f;
                float rowTopInNssl = 0f;
                if (row.getParent() instanceof View parentView) {
                    int nsslH = parentView.getHeight();
                    if (nsslH > Math.round(140f * density)) {
                        shelfY = nsslH * 0.78f;
                        shelfFadeSpan = nsslH * 0.14f;
                        rowTopInNssl = row.getTop() + row.getTranslationY();
                    }
                }

                for (int k = 0; k < layers && k < 3; k++) {
                    float endTop = curTopA[k], endBot = curBotA[k], targetInset = curInA[k], endR = curRA[k];
                    float chAlpha = 0f;
                    boolean chVisible = false;
                    View ch = ms.childRef[k] != null ? ms.childRef[k].get() : null;
                    if (ch != null && ch.getVisibility() == View.VISIBLE) {
                        chAlpha = ch.getAlpha() * ch.getTransitionAlpha();
                        if (chAlpha > 0.03f) {
                            chVisible = true;
                            if (!ms.handedOff[k] && !ms.fromBottomStack[k]) {
                                float liveTop = nccY + ch.getTop() + ch.getTranslationY();
                                int liveH = (int) mGetActualHeight.invoke(ch);
                                if (liveH <= 0) liveH = ch.getHeight();
                                int chClipBot = (mGetClipBottom != null) ? (int) mGetClipBottom.invoke(ch) : 0;
                                int visH = Math.max(0, liveH - chClipBot);
                                if (visH >= Math.round(36f * density) && liveTop >= mainBottomY * 0.20f) {
                                    ms.handoffTop[k] = liveTop;
                                    ms.handoffH[k] = visH;
                                    float sx = ch.getScaleX();
                                    if (sx >= 0.4f && sx <= 1.05f) ms.handoffScaleX[k] = sx;
                                }
                            }
                        }
                    }

                    if (!ms.handedOff[k] && (rowTopInNssl + ms.handoffTop[k]) >= shelfY) {
                        ms.fromBottomStack[k] = true;
                    }
                    if (!ms.handedOff[k]) {
                        if (ms.fromBottomStack[k] || !chVisible || chAlpha <= 0.85f || elapsed >= 210L) {
                            ms.handedOff[k] = true;
                            ms.handoffMs[k] = nowMs;
                            float maxStartTop = Math.max(endTop, clipBotY - 36f * density);
                            if (ms.handoffTop[k] > maxStartTop) ms.handoffTop[k] = maxStartTop;
                            if (ms.handoffTop[k] < clipTopY) ms.handoffTop[k] = clipTopY;
                        }
                    }

                    float p;
                    float layerAlpha;
                    if (!ms.handedOff[k]) {
                        p = 0f;
                        layerAlpha = alpha * Math.max(0f, 1.0f - chAlpha);
                        allFinished = false;
                    } else {
                        float dur = (k == 0) ? 320f : (k == 1 ? 360f : 400f);
                        float rawT = Math.max(0f, Math.min(1f, (nowMs - ms.handoffMs[k]) / dur));
                        int colH = exactParentH + pad;
                        float heightT = 1.0f;
                        if (ms.startRowH > colH + Math.round(10f * density)) {
                            heightT = Math.max(0f, Math.min(1f, (float) (ms.startRowH - rowH) / (float) (ms.startRowH - colH)));
                        }
                        float blendedT = Math.min(rawT, heightT * 0.85f + rawT * 0.15f);
                        if (rawT < 1.0f || heightT < 0.99f) allFinished = false;
                        p = morphInterpolator.getInterpolation(blendedT);
                        if (ms.fromBottomStack[k]) {
                            layerAlpha = alpha * p;
                        } else if (chVisible && chAlpha > 0.02f) {
                            layerAlpha = alpha * Math.max(Math.max(0f, Math.min(1f, 1f - chAlpha)), p);
                        } else {
                            layerAlpha = alpha * (ms.startAlpha[k] + (1f - ms.startAlpha[k]) * p);
                        }
                    }

                    if (ms.fromBottomStack[k]) {
                        curTopA[k] = clipTopY + (endTop - clipTopY) * p;
                        curBotA[k] = mainBottomY + (endBot - mainBottomY) * p;
                        curInA[k] = targetInset;
                        curRA[k] = endR;
                    } else {
                        float sTop = ms.handoffTop[k];
                        float sBot = sTop + ms.handoffH[k];
                        float cT = sTop + (endTop - sTop) * p;
                        float cB = sBot + (endBot - sBot) * p;
                        if (cB > clipBotY - 1f) cB = Math.max(endBot, clipBotY - 1f);
                        float minCardH = 24f * density;
                        if (cT > cB - minCardH) cT = cB - minCardH;
                        float startInset = (ms.handoffScaleX[k] < 0.995f)
                                ? (cardW * (1f - ms.handoffScaleX[k]) * 0.5f) : 0f;
                        float cIn = startInset + (targetInset - startInset) * p;
                        float cardAbsBot = rowTopInNssl + cB;
                        if (cardAbsBot > shelfY && shelfFadeSpan > 10f) {
                            float overflow = Math.max(0f, Math.min(1f, (cardAbsBot - shelfY) / shelfFadeSpan));
                            cIn = Math.min(cardW * 0.14f, cIn + cardW * 0.06f * overflow);
                            layerAlpha *= (1f - 0.80f * overflow);
                        }
                        curTopA[k] = cT;
                        curBotA[k] = cB;
                        curInA[k] = cIn;
                        curRA[k] = pr + (endR - pr) * p;
                    }
                    effAlphaA[k] = layerAlpha;
                }

                if (!allFinished) row.postInvalidateOnAnimation();
                if ((allFinished && bgReady) || elapsed > 1500L) morphStates.remove(row);
            }

            if (effAlphaA[0] < 0.02f && (layers < 2 || effAlphaA[1] < 0.02f) && (layers < 3 || effAlphaA[2] < 0.02f)) {
                return;
            }

            Drawable pbd = (bg != null && stackCfg.childBlur()) ? bgToPbd.get(bg) : null;
            float veilK = stackCfg.veilPercent() / 100f;
            float blurAlphaK = stackCfg.blurAlphaPercent() / 100f;
            int[] veils = {
                    applyAlpha(dark ? 0x16FFFFFF : 0x18FFFFFF, effAlphaA[0] * veilK),
                    applyAlpha(dark ? 0x26FFFFFF : 0x28FFFFFF, effAlphaA[1] * veilK),
                    applyAlpha(dark ? 0x34FFFFFF : 0x38FFFFFF, effAlphaA[2] * veilK)
            };
            int[] fallbacks = {
                    applyAlpha(dark ? 0xC82E2E31 : 0xD8F0F3F8, effAlphaA[0]),
                    applyAlpha(dark ? 0xBC38383C : 0xD0F7F9FC, effAlphaA[1]),
                    applyAlpha(dark ? 0xB0404044 : 0xC8FAFBFE, effAlphaA[2])
            };
            float[] pbdMaxA = {245f, 235f, 225f};

            int save = canvas.save();
            try {
                if (Math.abs(bgSx - 1.0f) > 0.001f || Math.abs(bgSy - 1.0f) > 0.001f) {
                    float px = (bg != null) ? bg.getPivotX() : (rowW * 0.5f);
                    float py = (bg != null) ? bg.getPivotY() : (mainH * 0.5f);
                    canvas.scale(bgSx, bgSy, px, py);
                }
                canvas.clipRect(cardLeft - 1.5f * density, clipTopY, cardRight + 1.5f * density, clipBotY);

                float parentCutBot = mainBottomY;
                if (ms != null && !bgReady && fChildrenContainer != null) {
                    Object ncc = fChildrenContainer.get(row);
                    if (ncc != null && mGetAttachedChildren != null) {
                        List<?> kids = (List<?>) mGetAttachedChildren.invoke(ncc);
                        if (kids != null && !kids.isEmpty() && kids.get(0) instanceof View c0) {
                            float c0Bot = nccY + c0.getTop() + c0.getTranslationY() + (int) mGetActualHeight.invoke(c0);
                            if (c0Bot > bgTy + 20f * density && c0Bot < parentCutBot) parentCutBot = c0Bot;
                        }
                    }
                }
                float cutTuck = !bgReady ? (6.0f * density) : (1.0f * density);
                clipOutPath.reset();
                clipOutPath.addRoundRect(cardLeft, bgTy, cardRight, parentCutBot - cutTuck, pr, pr, Path.Direction.CW);
                canvas.clipOutPath(clipOutPath);

                for (int k = 0; k < layers && k < 3; k++) {
                    if (k > 0 && effAlphaA[k - 1] >= 0.15f && curBotA[k - 1] - curTopA[k - 1] > 6f) {
                        clipOutPath.reset();
                        clipOutPath.addRoundRect(cardLeft + curInA[k - 1], curTopA[k - 1],
                                cardRight - curInA[k - 1], curBotA[k - 1] - 0.5f * density,
                                curRA[k - 1], curRA[k - 1], Path.Direction.CW);
                        canvas.clipOutPath(clipOutPath);
                    }
                    if (effAlphaA[k] < 0.02f) continue;

                    drawStackedChildLayer(canvas, pbd, cardLeft, cardW, curInA[k], curTopA[k], curBotA[k], curRA[k],
                            fallbacks[k], veils[k], Math.round(pbdMaxA[k] * effAlphaA[k] * blurAlphaK),
                            effTx, dark, useGlass, effAlphaA[k] * (1.0f - k * 0.14f));
                }
            } finally {
                canvas.restoreToCount(save);
            }
        } catch (Throwable ignored) {}
    }

    private void drawStackedChildLayer(Canvas canvas, Drawable pbd,
                                       float cardLeft, float cardW, float inset,
                                       float top, float bottom, float radius,
                                       int fallbackColor, int veilColor, int pbdAlpha,
                                       float effTx, boolean dark, boolean useGlass, float glassAlpha) {
        float pbdLeft = cardLeft - effTx;
        float left = Math.max(pbdLeft + inset, cardLeft + inset);
        float right = Math.min(pbdLeft + cardW - inset, cardLeft + cardW - inset);
        int h = Math.round(bottom - top);
        int origW = Math.round(cardW);
        if (right - left <= 4f || h <= 4 || origW <= 4) return;

        if (useGlass && glassCfg != null) {
            // Render stacked child card in matching Liquid Glass 2.0 (or White Overlay!)
            if (pbd != null && stackCfg.childBlur()) {
                drawPbdClipped(canvas, pbd, pbdLeft, cardW, left, right, top, bottom, radius, pbdAlpha, effTx);
            }
            rectF.set(left, top, right, bottom);
            glassPainter.draw(canvas, rectF, radius, glassCfg, dark, false, 0,
                    Math.max(0f, Math.min(1f, glassAlpha * 0.88f)), glassCfg.notifHighlight(), true);
            return;
        }

        if (pbd != null) {
            drawPbdClipped(canvas, pbd, pbdLeft, cardW, left, right, top, bottom, radius, pbdAlpha, effTx);
            if ((veilColor >>> 24) > 0) {
                rectF.set(left, top, right, bottom);
                fillPaint.setColor(veilColor);
                canvas.drawRoundRect(rectF, radius, radius, fillPaint);
            }
        } else {
            rectF.set(left, top, right, bottom);
            fillPaint.setColor(fallbackColor);
            canvas.drawRoundRect(rectF, radius, radius, fillPaint);
            if ((veilColor >>> 24) > 0) {
                fillPaint.setColor(veilColor);
                canvas.drawRoundRect(rectF, radius, radius, fillPaint);
            }
        }
    }

    private void drawPbdClipped(Canvas canvas, Drawable pbd, float pbdLeft, float cardW,
                                float left, float right, float top, float bottom,
                                float radius, int pbdAlpha, float effTx) {
        Rect orig = new Rect(pbd.getBounds());
        int h = Math.round(bottom - top);
        int origW = Math.round(cardW);
        drawingChildBlur.set(Boolean.TRUE);
        int outerSave = canvas.save();
        try {
            childClipPath.reset();
            childClipPath.addRoundRect(left, top, right, bottom, radius, radius, Path.Direction.CW);
            canvas.clipPath(childClipPath);
            int innerSave = canvas.save();
            try {
                int origH = orig.height();
                int drawH = Math.max(h, Math.round(48f * density));
                float scaleY = 1.0f;
                if (origH > Math.round(14f * density) && h > origH) {
                    scaleY = (float) h / (float) origH;
                    drawH = origH;
                }
                float scaleX = (Math.abs(effTx) <= 1.0f) ? ((right - left) / cardW) : 1.0f;
                if (Math.abs(scaleX - 1.0f) > 0.001f || Math.abs(scaleY - 1.0f) > 0.001f) {
                    canvas.scale(scaleX, scaleY, pbdLeft + cardW * 0.5f, top);
                }
                canvas.translate(pbdLeft, top);
                pbd.setBounds(0, 0, origW, drawH);
                pbd.setAlpha(Math.max(0, Math.min(255, pbdAlpha)));
                pbd.draw(canvas);
            } finally {
                canvas.restoreToCount(innerSave);
            }
        } catch (Throwable ignored) {
        } finally {
            canvas.restoreToCount(outerSave);
            pbd.setBounds(orig);
            pbd.setAlpha(255);
            drawingChildBlur.set(Boolean.FALSE);
        }
    }

    private static int applyAlpha(int argb, float mul) {
        int a = (argb >>> 24) & 0xFF;
        int na = Math.max(0, Math.min(255, Math.round(a * mul)));
        return (na << 24) | (argb & 0x00FFFFFF);
    }

    private int getRawGroupLayers(Object row) {
        if (row == null) return 0;
        long now = System.nanoTime() / 1_000_000L;
        if (row == layerCacheRow && now - layerCacheMs < 3L) return layerCacheVal;
        int v = computeRawGroupLayers(row);
        layerCacheRow = row;
        layerCacheMs = now;
        layerCacheVal = v;
        return v;
    }

    private int computeRawGroupLayers(Object row) {
        if (row == null || !stackCfg.enabled()) return 0;
        try {
            if (!Boolean.TRUE.equals(mIsSummary.invoke(row))) return 0;
            List<?> children = (List<?>) mGetAttachedChildren.invoke(row);
            if (children == null || children.size() < 2) return 0;
            int count = children.size();
            return Math.min(stackCfg.maxLayers(), count >= 4 ? 3 : (count >= 3 ? 2 : 1));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private int getCollapsedGroupLayers(Object row) {
        if (LockScreenNotificationStyleHooker.isCollapsedLockStackActive()) return 0;
        int layers = getRawGroupLayers(row);
        if (layers <= 0) return 0;
        try {
            if (Boolean.TRUE.equals(mAreChildrenExpanded.invoke(row))) return 0;
        } catch (Throwable ignored) {}
        return layers;
    }

    private int recordNaturalParentHeight(Object row, int stockCollapsedH) {
        int minH = getParentHeightPx();
        int maxH = Math.round(142.0f * density);
        int clamped = Math.max(minH, Math.min(maxH, stockCollapsedH));
        if (row != null) naturalParentHeights.put(row, clamped);
        return clamped;
    }

    private int getNaturalParentHeightPx(Object row, int fallbackH) {
        if (row != null) {
            Integer saved = naturalParentHeights.get(row);
            if (saved != null && saved > 0) return saved;
        }
        int minH = getParentHeightPx();
        int maxH = Math.round(142.0f * density);
        if (fallbackH > minH && fallbackH <= maxH) return fallbackH;
        return minH;
    }

    private int getParentHeightPx() {
        float mul = (fontScale > 1.02f) ? Math.min(1.35f, 1.0f + (fontScale - 1.0f) * 0.65f) : 1.0f;
        return Math.round(86.0f * density * mul);
    }

    private static void restoreBgBottom(View bgView, int targetH) {
        if (bgView == null || targetH <= 0) return;
        int wantBottom = bgView.getTop() + targetH;
        if (bgView.getBottom() < wantBottom) {
            bgView.setBottom(wantBottom);
        }
        try {
            if (sBgFieldsInit && sBgExt != null && sExtClipBottom != null) {
                Object extObj = sBgExt.get(bgView);
                if (extObj != null && sExtClipBottom.getInt(extObj) < targetH) {
                    sExtClipBottom.setInt(extObj, targetH);
                }
            }
        } catch (Throwable ignored) {}
    }

    private int getStackPadPx(int layers) {
        return layers >= 3 ? Math.round(36.0f * density)
                : (layers >= 2 ? Math.round(26.0f * density) : Math.round(16.0f * density));
    }

    private boolean isDarkTheme(View view) {
        long now = System.nanoTime() / 1_000_000L;
        if (now - darkCheckMs < 1500L) return cachedDark;
        darkCheckMs = now;
        try {
            Resources res = view.getResources();
            Configuration cfg = res.getConfiguration();
            cachedDark = (cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            if (cfg.fontScale >= 0.7f && cfg.fontScale <= 2.5f) fontScale = cfg.fontScale;
            float d = res.getDisplayMetrics().density;
            if (d > 0.5f) density = d;
        } catch (Throwable ignored) {}
        return cachedDark;
    }

    private static Class<?> findClass(ClassLoader loader, String name) {
        if (loader == null) return null;
        try { return loader.loadClass(name); } catch (ClassNotFoundException | LinkageError ignored) { return null; }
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

package immo.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.util.Log;
import android.util.Pair;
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
    private final WeakHashMap<View, LauncherGlassOverlay> glassOverlays = new WeakHashMap<>();
    private final WeakHashMap<Object, LiquidGlassEngine.GlassShaderPainter> canvasFolderPainters = new WeakHashMap<>();
    private final WeakHashMap<Object, WeakReference<View>> pendingFolderClose = new WeakHashMap<>();

    private SharedPreferences remotePrefs;
    private SharedPreferences.OnSharedPreferenceChangeListener prefsListener;
    private volatile LauncherSettings.Config config = LauncherSettings.DEFAULT;
    private LiquidGlassEngine.TiltTracker tiltTracker;
    private List<Pair<Integer, Pair<Integer, Integer>>> cachedDesktopLayouts;
    private volatile boolean closed;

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

        module.log(Log.INFO, TAG, "AstroResize V11 OOS15 Launcher hooks active (" + installedGroups + " groups)");
    }

    public void close() {
        closed = true;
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
        trackedGlassViews.clear();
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

    private void refreshTrackedGlassViews() {
        if (closed) return;
        boolean wantTilt = config.glassEnabled() && config.glassTilt() && !trackedGlassViews.isEmpty();
        if (tiltTracker != null) tiltTracker.setActive(wantTilt);
        for (View v : new ArrayList<>(trackedGlassViews)) {
            if (v == null || !v.isAttachedToWindow()) continue;
            LauncherGlassOverlay ov = glassOverlays.get(v);
            if (ov != null) {
                ov.update(v, config);
                v.invalidate();
            }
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

        Method updateDockerBg = findMethod(hotseat, "updateDockerBgIfNecessary");
        if (updateDockerBg != null) {
            hooks.add(module.hook(updateDockerBg).intercept(chain -> {
                Object res = chain.proceed();
                if (chain.getThisObject() instanceof View v) {
                    syncDockAppearance(v, config, dockerBgDrawableField);
                }
                return res;
            }));
            any = true;
        }

        return any;
    }

    private void syncDockAppearance(View hotseat, LauncherSettings.Config c, Field dockerBgField) {
        if (hotseat == null || hotseat.getWidth() <= 0 || hotseat.getHeight() <= 0) return;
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

        View target = hotseat;
        if (hotseat instanceof ViewGroup vg && vg.getChildCount() > 0) {
            View first = vg.getChildAt(0);
            if (first != null && first.getWidth() > 0 && first.getHeight() > 0) {
                target = first;
            }
        }

        if (c.glassEnabled() && c.glassDock()) {
            int insetPx = c.dockShapeIos() ? Math.round(14f * density) : Math.round(c.dockWidthMarginDp() * density);
            float cornerPx = c.dockShapeIos()
                    ? Math.min(target.getWidth(), target.getHeight()) * 0.42f
                    : (c.dockCornerDp() >= 0 ? c.dockCornerDp() * density : Math.min(target.getWidth(), target.getHeight()) * 0.36f);
            attachGlassToView(target, c, cornerPx, insetPx, LauncherGlassOverlay.Role.DOCK);
        } else {
            clearViewGlass(target);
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

            // OShin Glass Icons: add crisp liquid glass rim around app icon drawables when enabled
            Method applyIcon = findMethod(bubble, "applyCompoundDrawables", Drawable.class);
            if (applyIcon != null) {
                hooks.add(module.hook(applyIcon).intercept(chain -> {
                    LauncherSettings.Config c = config;
                    if (c.glassEnabled() && c.glassIcons() && chain.getArg(0) instanceof Drawable icon
                            && chain.getThisObject() instanceof View v) {
                        Drawable wrapped = new GlassIconDrawable(icon, c, LiquidGlassEngine.isDarkMode(v.getContext()));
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

            // Attach Glass directly to mBgView (FolderRoundImageView) whenever initialized or updated!
            for (String mName : new String[]{"initBgViewIfNeed", "initBgDrawable", "updateBgBounds", "setBackground"}) {
                for (Method m : previewBg.getDeclaredMethods()) {
                    if (!mName.equals(m.getName())) continue;
                    hooks.add(module.hook(m).intercept(chain -> {
                        Object res = chain.proceed();
                        syncFolderPreviewBgView(chain.getThisObject(), fBgView, fBgDrawable, fRadius);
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
                            syncFolderPreviewBgView(self, fBgView, fBgDrawable, fRadius);
                            return null;
                        }
                    } catch (Throwable ignored) {}

                    // Otherwise draw AGSL SDF Liquid Glass 2.0 directly in getBackgroundRect()!
                    try {
                        Rect r = mGetBgRect != null ? (Rect) mGetBgRect.invoke(self) : null;
                        if (r != null && !r.isEmpty() && canvas != null) {
                            float rad = mGetBgRadius != null ? (float) mGetBgRadius.invoke(self) : r.width() * 0.25f;
                            if (c.folderBlurCornerDp() >= 0) {
                                float density = (chain.getArg(1) instanceof View v)
                                        ? v.getResources().getDisplayMetrics().density : 3f;
                                rad = c.folderBlurCornerDp() * density;
                            }
                            boolean dark = (chain.getArg(1) instanceof View v)
                                    ? LiquidGlassEngine.isDarkMode(v.getContext()) : true;
                            LiquidGlassEngine.GlassShaderPainter painter = canvasFolderPainters.get(self);
                            if (painter == null) {
                                painter = new LiquidGlassEngine.GlassShaderPainter();
                                canvasFolderPainters.put(self, painter);
                            }
                            painter.draw(canvas, new RectF(r), rad, c.toLiquidGlass(), dark, false, 0, 1f, true, false);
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

    private void syncFolderPreviewBgView(Object previewBgObj, Field fBgView, Field fBgDrawable, Field fRadius) {
        if (previewBgObj == null) return;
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
                if (bgv instanceof ImageView iv) iv.setImageDrawable(null);
                if (fBgDrawable != null && fBgDrawable.get(previewBgObj) instanceof Drawable d) {
                    d.mutate().setAlpha(0);
                }
                float density = bgv.getResources().getDisplayMetrics().density;
                float stockR = fRadius != null ? fRadius.getFloat(previewBgObj) : 0f;
                float r = c.folderBlurCornerDp() >= 0
                        ? c.folderBlurCornerDp() * density
                        : (stockR > 1f ? stockR : Math.min(bgv.getWidth(), bgv.getHeight()) * 0.25f);
                attachGlassToView(bgv, c, r, 0, LauncherGlassOverlay.Role.FOLDER_CLOSED);
            } else {
                clearViewGlass(bgv);
            }
        } catch (Throwable ignored) {}
    }

    private void syncOpenFolder(View folderView, Field fContentBg, Field fContentAnimBg, Field fIndicator, Field fFolderName) {
        LauncherSettings.Config c = config;
        try {
            if (fIndicator != null && fIndicator.get(folderView) instanceof View iv) {
                if (c.hideFolderIndicator() && iv.getVisibility() == View.VISIBLE) {
                    iv.setVisibility(View.INVISIBLE);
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
                    if (bgTarget instanceof ImageView iv) iv.setImageDrawable(null);
                    float density = bgTarget.getResources().getDisplayMetrics().density;
                    float r = c.folderBlurCornerDp() >= 0 ? c.folderBlurCornerDp() * density : 32f * density;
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
        ensureTiltTracker(target.getContext());
        if (tiltTracker != null && cfg.glassTilt()) tiltTracker.setActive(true);

        LauncherGlassOverlay overlay = glassOverlays.get(target);
        if (overlay == null) {
            overlay = new LauncherGlassOverlay(target, role);
            glassOverlays.put(target, overlay);
            trackedGlassViews.add(target);
        }
        overlay.setGeometry(cornerPx, insetX);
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
        private final LiquidGlassEngine.GlassShaderPainter painter = new LiquidGlassEngine.GlassShaderPainter();
        private final PanelSettings.LiquidGlass cfg;
        private final boolean dark;
        private final RectF rect = new RectF();

        GlassIconDrawable(Drawable wrapped, LauncherSettings.Config c, boolean dark) {
            this.wrapped = wrapped;
            this.cfg = c.toLiquidGlass();
            this.dark = dark;
            setBounds(wrapped.getBounds());
        }

        @Override public void setBounds(int left, int top, int right, int bottom) {
            super.setBounds(left, top, right, bottom);
            wrapped.setBounds(left, top, right, bottom);
        }

        @Override public void draw(Canvas canvas) {
            wrapped.draw(canvas);
            Rect b = getBounds();
            if (b.isEmpty()) return;
            rect.set(b);
            float r = Math.min(rect.width(), rect.height()) * 0.28f;
            painter.draw(canvas, rect, r, cfg, dark, false, 0, 0.42f, true, false);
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
        private final LiquidGlassEngine.GlassShaderPainter painter = new LiquidGlassEngine.GlassShaderPainter();
        private final RectF rect = new RectF();
        private final Drawable savedBackground;
        private final Drawable savedForeground;
        private final ViewOutlineProvider savedOutline;
        private final boolean savedClip;
        private Drawable hardwareBlur;
        private float cornerRadius;
        private int insetX;
        private boolean darkSurface = true;
        private PanelSettings.LiquidGlass glass = PanelSettings.defaultLiquidGlass();
        private int lastBlurPx = -1;
        private float lastBlurCorner = -1f;

        LauncherGlassOverlay(View view, Role role) {
            this.role = role;
            this.savedBackground = view.getBackground();
            this.savedForeground = view.getForeground();
            this.savedOutline = view.getOutlineProvider();
            this.savedClip = view.getClipToOutline();

            if (role != Role.DOCK) {
                view.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View v, Outline outline) {
                        if (v.getWidth() <= 0 || v.getHeight() <= 0) return;
                        float r = Math.min(cornerRadius, Math.min(v.getWidth(), v.getHeight()) * 0.5f);
                        outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
                    }
                });
                view.setClipToOutline(true);
            }
            view.setForeground(this);
        }

        void setGeometry(float r, int inset) {
            this.cornerRadius = Math.max(0f, r);
            this.insetX = Math.max(0, inset);
        }

        void update(View view, LauncherSettings.Config cfg) {
            float density = view.getResources().getDisplayMetrics().density;
            darkSurface = LiquidGlassEngine.isDarkMode(view.getContext());
            PanelSettings.LiquidGlass next = cfg.toLiquidGlass();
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

            int blurPx = LiquidGlassEngine.computeBlurRadiusPx(next, density);
            int w = view.getWidth();
            int h = view.getHeight();
            float clampedR = Math.min(cornerRadius, Math.min(Math.max(1, w - 2 * insetX), Math.max(1, h)) * 0.5f);
            if (blurPx > 0 && view.isAttachedToWindow()) {
                if (hardwareBlur == null) {
                    hardwareBlur = LiquidGlassEngine.createHardwareBlurDrawable(view);
                    if (hardwareBlur != null) {
                        view.setBackground(hardwareBlur);
                        lastBlurPx = -1;
                    }
                }
                if (hardwareBlur != null && (blurPx != lastBlurPx || Math.abs(clampedR - lastBlurCorner) > 0.5f)) {
                    lastBlurPx = blurPx;
                    lastBlurCorner = clampedR;
                    LiquidGlassEngine.updateHardwareBlurDrawable(hardwareBlur, blurPx, clampedR, Color.TRANSPARENT);
                    hardwareBlur.setAlpha(255);
                }
            }
            if (view.getForeground() != this) {
                view.setForeground(this);
            }
            invalidateSelf();
        }

        void detach(View view) {
            if (hardwareBlur != null) {
                LiquidGlassEngine.updateHardwareBlurDrawable(hardwareBlur, 0, 0f, Color.TRANSPARENT);
                hardwareBlur.setAlpha(0);
                hardwareBlur = null;
            }
            if (view.getForeground() == this) view.setForeground(savedForeground);
            view.setBackground(savedBackground);
            view.setOutlineProvider(savedOutline != null ? savedOutline : ViewOutlineProvider.BACKGROUND);
            view.setClipToOutline(savedClip);
            view.invalidate();
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 2 || h <= 2 || !glass.enabled()) return;
            float left = b.left + insetX;
            float right = Math.max(left + 2f, b.right - insetX);
            rect.set(left, b.top, right, b.bottom);
            float opacityScale = (role == Role.CARD) ? 0.65f : 0.92f;
            painter.draw(canvas, rect, cornerRadius, glass, darkSurface, false, 0, opacityScale, true, false);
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

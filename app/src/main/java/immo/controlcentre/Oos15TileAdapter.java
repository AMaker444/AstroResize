package immo.controlcentre;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class Oos15TileAdapter implements TileSource {
    private static final List<TileLayout.Span> SIZES = List.of(
            TileLayout.Span.SMALL, TileLayout.Span.WIDE, TileLayout.Span.TALL, TileLayout.Span.LARGE);

    static final class Api {
        final Class<?> callback, toggleState;
        final Method addCallback, removeCallback, getState, getLabel, listening;
        final Method click, longClick, secondaryClick, fromView, iconDrawable;
        final Field label, importantLabel, secondary, stateDescription, vendorDescription, state, icon, iconSupplier;
        final Field tint, toggleable, dualTarget, handlesSecondaryClick, handlesLongClick;

        final Constructor<?> ctorIconView;
        final Object enumFixedLargeIcon, enumSmallIcon;
        final Constructor<?> ctorHighlightTileView, ctorSmallTileView;
        final Method tileViewInit, tileViewOnStateChanged, tileViewGetLabelContainer;
        final Method hlGetBackgroundView, baseGetBackgroundView, baseGetBgSize;

        final Object expandableFactory;
        final Object specialModeProvider;
        final Method specialModeGetActiveColor;

        final Method qsColorGetState;
        final Method qsColorNeedLightText;

        Api(ClassLoader loader) throws ReflectiveOperationException {
            String qsName = "com.android.systemui.plugins.qs.QSTile";
            Class<?> tile = loader.loadClass(qsName);
            Class<?> tileState = loader.loadClass(qsName + "$State");
            Class<?> expandable = loader.loadClass("com.android.systemui.animation.Expandable");
            Class<?> qsTileView = loader.loadClass("com.android.systemui.plugins.qs.QSTileView");
            Class<?> qsIconBase = loader.loadClass("com.android.systemui.plugins.qs.QSIconView");

            callback = loader.loadClass(qsName + "$Callback");
            toggleState = loader.loadClass(qsName + "$BooleanState");
            addCallback = tile.getMethod("addCallback", callback);
            removeCallback = tile.getMethod("removeCallback", callback);
            getState = tile.getMethod("getState");
            getLabel = tile.getMethod("getTileLabel");
            listening = tile.getMethod("setListening", Object.class, boolean.class);
            click = tile.getMethod("click", expandable);
            longClick = tile.getMethod("longClick", expandable);
            secondaryClick = tile.getMethod("secondaryClick", expandable);
            expandableFactory = expandable.getField("Companion").get(null);
            fromView = expandableFactory.getClass().getMethod("fromView", View.class);
            iconDrawable = loader.loadClass(qsName + "$Icon").getMethod("getDrawable", Context.class);

            label = tileState.getField("label");
            importantLabel = optionalField(tileState, "importantLabel");
            secondary = optionalField(tileState, "secondaryLabel");
            stateDescription = optionalField(tileState, "stateDescription");
            vendorDescription = optionalField(tileState, "labelDesc");
            state = tileState.getField("state");
            icon = optionalField(tileState, "icon");
            iconSupplier = optionalField(tileState, "iconSupplier");
            tint = optionalField(tileState, "colorfulConfig");
            toggleable = optionalField(tileState, "toggleable");
            dualTarget = optionalField(tileState, "dualTarget");
            handlesSecondaryClick = optionalField(tileState, "handlesSecondaryClick");
            handlesLongClick = optionalField(tileState, "handlesLongClick");

            Class<?> oplusIconView = loader.loadClass("com.oplus.systemui.plugins.qs.tile.OplusQSIconView");
            Class<?> iconType = loader.loadClass("com.oplus.systemui.plugins.qs.tile.OplusQSIconView$IconViewType");
            Class<?> hlView = loader.loadClass("com.oplus.systemui.plugins.qs.tile.OplusQSHighlightTileViewImpl");
            Class<?> smallView = loader.loadClass("com.oplus.systemui.plugins.qs.tile.OplusQSTileView");
            Class<?> baseView = loader.loadClass("com.oplus.systemui.qs.base.tile.OplusQSTileBaseView");

            ctorIconView = oplusIconView.getConstructor(iconType, Context.class);
            enumFixedLargeIcon = enumByName(iconType, "FIXED_LARGE_ICON");
            enumSmallIcon = enumByName(iconType, "SMALL_ICON");
            ctorHighlightTileView = hlView.getConstructor(Context.class, qsIconBase, boolean.class);
            ctorSmallTileView = smallView.getConstructor(Context.class, qsIconBase, boolean.class);
            tileViewInit = qsTileView.getMethod("init", tile);
            tileViewOnStateChanged = qsTileView.getMethod("onStateChanged", tileState);
            tileViewGetLabelContainer = qsTileView.getMethod("getLabelContainer");

            hlGetBackgroundView = optionalMethod(hlView, "getBackgroundView");
            baseGetBackgroundView = optionalMethod(baseView, "getBackgroundView");
            baseGetBgSize = optionalMethod(baseView, "getBgSize");

            Object smProvider = null;
            Method smActiveColor = null;
            try {
                Class<?> smClass = Class.forName("com.oplus.systemui.plugins.qs.OplusQSSpecialModeProvider", false, loader);
                smActiveColor = smClass.getMethod("getActiveColor");
            } catch (ReflectiveOperationException ignored) {
            }
            specialModeProvider = smProvider;
            specialModeGetActiveColor = smActiveColor;

            Method cState = null;
            Method cLight = null;
            try {
                Class<?> cu = loader.loadClass("com.oplus.systemui.qs.base.util.QsColorUtil");
                cState = cu.getMethod("getQsColorState");
                cLight = cu.getMethod("isTextNeedUseLightColorWhenLight", Context.class, int.class);
            } catch (ReflectiveOperationException ignored) {
            }
            qsColorGetState = cState;
            qsColorNeedLightText = cLight;
        }

        boolean isLightTextSurface(Context ctx) {
            if (qsColorGetState != null && qsColorNeedLightText != null) {
                try {
                    int colorState = (int) qsColorGetState.invoke(null);
                    return Boolean.TRUE.equals(qsColorNeedLightText.invoke(null, ctx, colorState));
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                }
            }
            int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night == Configuration.UI_MODE_NIGHT_YES;
        }

        int resolveLabelColor(Context ctx, boolean unavailable) {
            if (isLightTextSurface(ctx)) {
                return unavailable ? 0x80FFFFFF : 0xE6FFFFFF;
            }
            return unavailable ? 0x66000000 : 0xE6000000;
        }

        private static Method optionalMethod(Class<?> owner, String name, Class<?>... params) {
            try {
                return owner.getMethod(name, params);
            } catch (NoSuchMethodException ignored) {
                return null;
            }
        }

        private static Field optionalField(Class<?> owner, String name) {
            try {
                return owner.getField(name);
            } catch (NoSuchFieldException ignored) {
                return null;
            }
        }

        private static Object enumByName(Class<?> enumClass, String name) throws NoSuchFieldException {
            Object[] constants = enumClass.getEnumConstants();
            if (constants != null) {
                for (Object c : constants) {
                    if (name.equals(c.toString())) return c;
                }
            }
            throw new NoSuchFieldException(enumClass.getName() + "." + name);
        }
    }

    private final Api api;
    private final String id;
    private final Context context;
    private final Object tile;
    private final boolean defaultWide;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Consumer<State> observer;
    private Object callback;
    private int generation;
    private State latestState;

    Oos15TileAdapter(Api api, String id, Context context, Object tile, boolean defaultWide) {
        this.api = api;
        this.id = id;
        this.context = context;
        this.tile = tile;
        this.defaultWide = defaultWide;
    }

    boolean wraps(Object candidate) {
        return tile == candidate;
    }

    int labelColor(boolean unavailable) {
        return api.resolveLabelColor(context, unavailable);
    }

    @Override public String id() { return id; }
    @Override public TileLayout.Span defaultSize() {
        return defaultWide ? TileLayout.Span.WIDE : TileLayout.Span.SMALL;
    }
    @Override public TileLayout.Span allowedSize(TileLayout.Span proposed) {
        return proposed.columns() <= 2 ? proposed : new TileLayout.Span(2, proposed.rows());
    }
    @Override public List<TileLayout.Span> resizeSizes() { return SIZES; }
    @Override public boolean nativeTouch(TileLayout.Span span) {
        return span.equals(TileLayout.Span.SMALL) || span.equals(TileLayout.Span.WIDE);
    }

    @Override public View createView(TileLayout.Span span) {
        try {
            if (span.equals(TileLayout.Span.LARGE) || span.equals(TileLayout.Span.TALL)) {
                AdaptiveTileCard card = new AdaptiveTileCard(context, span.equals(TileLayout.Span.TALL), api);
                if (latestState != null) card.render(latestState);
                return card;
            }
            boolean wide = span.equals(TileLayout.Span.WIDE);
            Object icon = api.ctorIconView.newInstance(wide ? api.enumFixedLargeIcon : api.enumSmallIcon, context);
            View view = (View) (wide
                    ? api.ctorHighlightTileView.newInstance(context, icon, false)
                    : api.ctorSmallTileView.newInstance(context, icon, false));
            api.tileViewInit.invoke(view, tile);
            if (!wide) {
                View labelContainer = (View) api.tileViewGetLabelContainer.invoke(view);
                if (labelContainer != null) labelContainer.setVisibility(View.GONE);
            }
            Object state = api.getState.invoke(tile);
            if (state != null) api.tileViewOnStateChanged.invoke(view, state);
            if (!wide) {
                int bgSize = 0;
                if (api.baseGetBgSize != null) {
                    try {
                        bgSize = (int) api.baseGetBgSize.invoke(view);
                    } catch (Throwable ignored) {
                    }
                }
                return new ScaledTileHost(context, view, bgSize);
            }
            return view;
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(ControlCentreModule.TAG, "OOS15 unable to create tile view for " + id, error);
            return null;
        }
    }

    @Override public void updateView(View view) {
        if (view instanceof AdaptiveTileCard card) {
            if (latestState != null) card.render(latestState);
            return;
        }
        View target = view instanceof ScaledTileHost host ? host.child : view;
        try {
            Object state = api.getState.invoke(tile);
            if (state != null) api.tileViewOnStateChanged.invoke(target, state);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        Object savedCfg = view.getTag(LAST_GLASS_CFG_TAG);
        if (savedCfg instanceof PanelSettings.LiquidGlass cfg && cfg.enabled()) {
            boolean act = latestState != null && (latestState.state() == 2 || latestState.state() == 101);
            applyLiquidGlass(view, cfg, act);
            target.post(() -> {
                Object curCfg = view.getTag(LAST_GLASS_CFG_TAG);
                if (curCfg instanceof PanelSettings.LiquidGlass c2 && c2.enabled()) {
                    boolean actNow = latestState != null && (latestState.state() == 2 || latestState.state() == 101);
                    applyLiquidGlass(view, c2, actNow);
                }
            });
        }
    }

    @Override public void releaseView(View view) {}

    @Override public void start(Consumer<State> consumer) {
        observer = consumer;
        int token = ++generation;
        callback = Proxy.newProxyInstance(api.callback.getClassLoader(), new Class<?>[]{api.callback},
                (proxy, method, args) -> switch (method.getName()) {
                    case "onStateChanged" -> {
                        main.post(() -> update(token));
                        yield null;
                    }
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "AstroResize OOS15 tile listener";
                    default -> null;
                });
        try {
            api.addCallback.invoke(tile, callback);
            api.listening.invoke(tile, this, true);
            update(token);
        } catch (ReflectiveOperationException | RuntimeException error) {
            stop();
            Log.w(ControlCentreModule.TAG, "OOS15 unable to observe tile state", error);
        }
    }

    @Override public void stop() {
        ++generation;
        observer = null;
        if (callback == null) return;
        try {
            api.removeCallback.invoke(tile, callback);
        } catch (ReflectiveOperationException ignored) {
        } finally {
            callback = null;
            try {
                api.listening.invoke(tile, this, false);
            } catch (ReflectiveOperationException ignored) {
            }
        }
    }

    private void update(int token) {
        if (token != generation || observer == null) return;
        try {
            Object state = api.getState.invoke(tile);
            if (state == null) return;
            CharSequence label = readLabel(state);
            CharSequence status = api.secondary != null ? (CharSequence) api.secondary.get(state) : null;
            if (TextUtils.isEmpty(status) && api.vendorDescription != null) {
                status = (CharSequence) api.vendorDescription.get(state);
            }
            if (TextUtils.isEmpty(status) && api.stateDescription != null) {
                status = (CharSequence) api.stateDescription.get(state);
            }
            int value = api.state != null ? api.state.getInt(state) : 1;
            if (TextUtils.isEmpty(status)
                    && (value == 0 || (api.toggleable != null && api.toggleable.getBoolean(state)) || api.toggleState.isInstance(state))) {
                status = switch (value) {
                    case 0 -> "Unavailable";
                    case 2, 101 -> "On";
                    default -> "Off";
                };
            }
            Object icon = api.icon != null ? api.icon.get(state) : null;
            if (api.iconSupplier != null) {
                Supplier<?> supplier = (Supplier<?>) api.iconSupplier.get(state);
                if (supplier != null) {
                    Object dynamic = supplier.get();
                    if (dynamic != null) icon = dynamic;
                }
            }
            Drawable drawable = icon == null ? null : (Drawable) api.iconDrawable.invoke(icon, context);
            if (drawable != null) {
                Drawable.ConstantState cs = drawable.getConstantState();
                if (cs != null) drawable = cs.newDrawable(context.getResources());
                drawable = drawable.mutate();
            }
            int activeTint = 0xFF0A84FF;
            if (api.tint != null) {
                try {
                    int cfg = api.tint.getInt(state);
                    if (cfg != 0) activeTint = cfg;
                } catch (Throwable ignored) {
                }
            }
            if (api.specialModeProvider != null && api.specialModeGetActiveColor != null) {
                try {
                    int c = (int) api.specialModeGetActiveColor.invoke(api.specialModeProvider);
                    if (c != 0) activeTint = c;
                } catch (Throwable ignored) {
                }
            }
            boolean sec = (api.dualTarget != null && api.dualTarget.getBoolean(state))
                    || (api.handlesSecondaryClick != null && api.handlesSecondaryClick.getBoolean(state));
            boolean lc = api.handlesLongClick != null && api.handlesLongClick.getBoolean(state);
            State next = new State(label, status, drawable, "•", activeTint, value, sec, lc);
            latestState = next;
            observer.accept(next);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(ControlCentreModule.TAG, "OOS15 unable to read tile state", error);
        }
    }

    private CharSequence readLabel(Object state) throws ReflectiveOperationException {
        if (state != null) {
            CharSequence l = api.importantLabel != null ? (CharSequence) api.importantLabel.get(state) : null;
            if (TextUtils.isEmpty(l) && api.label != null) l = (CharSequence) api.label.get(state);
            if (!TextUtils.isEmpty(l)) return l;
        }
        return (CharSequence) api.getLabel.invoke(tile);
    }

    @Override public void click(View view) { invokeAction(api.click, view); }
    @Override public void longClick(View view) { invokeAction(api.longClick, view); }
    @Override public void secondaryClick(View view) { invokeAction(api.secondaryClick, view); }

    private void invokeAction(Method action, View view) {
        try {
            action.invoke(tile, api.fromView.invoke(api.expandableFactory, view));
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(ControlCentreModule.TAG, "OOS15 tile action failed", error);
        }
    }

    void applyCornerRadius(View renderer, float requested, float fallback) {
        if (renderer instanceof AdaptiveTileCard card) {
            float defaultR = card.tall ? -1f : fallback;
            card.setCornerRadius(requested >= 0 ? requested : defaultR);
            return;
        }
        if (requested < 0) return;
        float r = requested;
        View target = renderer instanceof ScaledTileHost host ? host.child : renderer;
        try {
            View bg = null;
            if (target.getClass().getName().endsWith("OplusQSHighlightTileViewImpl") && api.hlGetBackgroundView != null) {
                bg = (View) api.hlGetBackgroundView.invoke(target);
            } else if (api.baseGetBackgroundView != null && api.baseGetBackgroundView.getDeclaringClass().isInstance(target)) {
                bg = (View) api.baseGetBackgroundView.invoke(target);
            }
            if (bg != null) {
                bg.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                    }
                });
                bg.setClipToOutline(true);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    void applyLiquidGlass(View renderer, PanelSettings.LiquidGlass cfg, boolean active) {
        if (renderer == null) return;
        renderer.setTag(LAST_GLASS_CFG_TAG, cfg);
        boolean glassOn = cfg != null && cfg.enabled() && cfg.ccTilesEnabled();
        boolean forceBlack = cfg != null && cfg.enabled() && (cfg.blackIconsAndFont() || (active && cfg.keepWhiteActive()));
        if (renderer instanceof AdaptiveTileCard card) {
            card.setGlassMode(glassOn, forceBlack);
            return;
        }
        View target = renderer instanceof ScaledTileHost host ? host.child : renderer;
        try {
            View bg = null;
            if (target.getClass().getName().endsWith("OplusQSHighlightTileViewImpl") && api.hlGetBackgroundView != null) {
                bg = (View) api.hlGetBackgroundView.invoke(target);
            } else if (api.baseGetBackgroundView != null && api.baseGetBackgroundView.getDeclaringClass().isInstance(target)) {
                bg = (View) api.baseGetBackgroundView.invoke(target);
            }
            if (bg != null) {
                bg.setAlpha(glassOn ? 0f : 1f);
                bg.setVisibility(glassOn ? View.INVISIBLE : View.VISIBLE);
                if (bg.getBackground() != null) {
                    bg.getBackground().mutate().setAlpha(glassOn ? 0 : 255);
                }
            }
            if (target.getBackground() != null) {
                target.getBackground().mutate().setAlpha(glassOn ? 0 : 255);
            }
            stripStockTileBlurAndBg(target, glassOn);
            styleHighlightIconCircle(target, glassOn, active, cfg != null && cfg.keepWhiteActive());
            applyForegroundInk(target, bg, forceBlack, active);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    /**
     * Styles a closed 2x2 FolderPreview thumbnail so it matches the user's Active tile colour
     * (White vs System colour), Black icons setting, and Glass theme cleanly!
     */
    void applyFolderThumbnailAppearance(View renderer, PanelSettings.LiquidGlass cfg) {
        if (renderer == null) return;
        boolean active = latestState != null && (latestState.state() == 2 || latestState.state() == 101);
        boolean glassOn = cfg != null && cfg.enabled() && cfg.ccTilesEnabled();
        boolean dark = LiquidGlassEngine.isDarkMode(renderer.getContext());
        if (!glassOn) {
            applyLiquidGlass(renderer, PanelSettings.DEFAULT_LIQUID_GLASS, active);
            return;
        }
        // Strip OOS15 stock blue/grey circle and paint clean circular background matching Active tile colour setting!
        applyLiquidGlass(renderer, cfg, active);
        int bgColor;
        if (active) {
            float actOp = cfg.activeTintOpacityPercent() / 100f;
            if (cfg.keepWhiteActive()) {
                int a = Math.min(255, Math.max(210, Math.round(220f + 35f * actOp)));
                bgColor = Color.argb(a, 252, 253, 255);
            } else {
                int acc = (latestState != null && latestState.tint() != 0) ? latestState.tint() : 0xFF1F7AE8;
                int a = Math.min(248, Math.max(115, Math.round(128f + 118f * actOp)));
                bgColor = Color.argb(a, Color.red(acc), Color.green(acc), Color.blue(acc));
            }
        } else {
            bgColor = dark ? 0x26FFFFFF : 0x2E1A2234;
        }
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(bgColor);
        if (cfg.edgeLighting() && !active) {
            circle.setStroke(Math.max(1, Math.round(renderer.getResources().getDisplayMetrics().density * 0.75f)),
                    dark ? 0x2AFFFFFF : 0x38FFFFFF);
        }
        renderer.setBackground(circle);

        // Enforce foreground icon ink (black when Black Icons ON or White Active tile; crisp white on System colour active!)
        boolean wantBlackInk = cfg.blackIconsAndFont() || (active && cfg.keepWhiteActive());
        int fg = wantBlackInk ? 0xFF121418 : Color.WHITE;
        View target = renderer instanceof ScaledTileHost host ? host.child : renderer;
        tintTree(target, null, wantBlackInk, fg, fg);
    }

    private static final int SAVED_ICON_FRAME_BG_TAG = 0x5A7B3012;
    private static final int ICON_FRAME_OVERRIDDEN_TAG = 0x5A7B3013;
    private static final int LAST_GLASS_CFG_TAG = 0x5A7B3014;

    /**
     * Fixes OOS15 OplusQSHighlightTileViewImpl (2x1 wide tiles like Aeroplane / Vibrate / Ring):
     * OOS15 paints the bright system-accent (blue/pink) inner circle inside
     * `OplusQSIconView.iconBackground` (a GradientDrawable animated by `iconBgAnimator`) and/or
     * `leftView` / `mIconFrame`. When Active tile colour = White (`keepWhiteActive`), cancel
     * `iconBgAnimator` and neutralize `iconBackground` + container backgrounds cleanly!
     */
    private static void styleHighlightIconCircle(View target, boolean glassOn, boolean active, boolean keepWhiteActive) {
        if (target == null) return;
        boolean wantWhiteNeutral = glassOn && active && keepWhiteActive;
        boolean wasOverridden = Boolean.TRUE.equals(target.getTag(ICON_FRAME_OVERRIDDEN_TAG));
        if (!wantWhiteNeutral && !wasOverridden) return;
        target.setTag(ICON_FRAME_OVERRIDDEN_TAG, wantWhiteNeutral);

        // 1. Stop OplusQSHighlightTileViewImpl.iconBgAnimator from repainting blue/pink on the next frame!
        if (wantWhiteNeutral) {
            Object animObj = findObjectField(target, "iconBgAnimator");
            if (animObj instanceof ValueAnimator va && va.isRunning()) {
                try { va.cancel(); } catch (Throwable ignored) {}
            }
        }

        // 2. Neutralize OplusQSIconView.iconBackground (the actual blue/pink circle GradientDrawable!)
        View iconView = findViewField(target, "iconView");
        if (iconView == null) iconView = findViewField(target, "mIcon");
        if (iconView != null) {
            Object iconBgObj = findObjectField(iconView, "iconBackground");
            if (iconBgObj instanceof GradientDrawable gd) {
                if (wantWhiteNeutral) {
                    gd.mutate();
                    gd.setColor(0x14000000);
                    gd.setAlpha(255);
                } else {
                    gd.mutate().setAlpha(255);
                }
            } else if (iconBgObj instanceof Drawable d) {
                d.mutate().setAlpha(wantWhiteNeutral ? 0 : 255);
            }
            if (iconView.getBackground() != null) {
                iconView.getBackground().mutate().setAlpha(wantWhiteNeutral ? 0 : 255);
            }
            if (iconView instanceof ViewGroup ivg) {
                for (int i = 0; i < ivg.getChildCount(); i++) {
                    View ch = ivg.getChildAt(i);
                    if (ch != null && ch.getBackground() != null) {
                        ch.getBackground().mutate().setAlpha(wantWhiteNeutral ? 0 : 255);
                    }
                }
            }
            iconView.invalidate();
        }

        // 3. Neutralize leftView / mIconFrame circular container backgrounds if present
        for (String fname : new String[]{"leftView", "mIconFrame"}) {
            View frame = findViewField(target, fname);
            if (frame == null) continue;
            if (wantWhiteNeutral) {
                if (frame.getTag(SAVED_ICON_FRAME_BG_TAG) == null && frame.getBackground() != null) {
                    frame.setTag(SAVED_ICON_FRAME_BG_TAG, frame.getBackground());
                }
                if (frame.getBackground() != null) {
                    frame.getBackground().mutate().setAlpha(0);
                }
            } else {
                Object saved = frame.getTag(SAVED_ICON_FRAME_BG_TAG);
                if (saved instanceof Drawable d) {
                    d.mutate().setAlpha(255);
                    frame.setBackground(d);
                    frame.setTag(SAVED_ICON_FRAME_BG_TAG, null);
                } else if (frame.getBackground() != null) {
                    frame.getBackground().mutate().setAlpha(255);
                }
            }
        }
    }

    private static Object findObjectField(Object obj, String fieldName) {
        if (obj == null) return null;
        Class<?> c = obj.getClass();
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(obj);
            } catch (Throwable ignored) {}
            c = c.getSuperclass();
        }
        return null;
    }

    private static View findViewField(Object obj, String fieldName) {
        Object v = findObjectField(obj, fieldName);
        return v instanceof View vw ? vw : null;
    }

    private static final int BLACK_INK_TAG = 0x5A7B3011;

    private static void stripStockTileBlurAndBg(View target, boolean glassOn) {
        if (target == null) return;
        Class<?> c = target.getClass();
        while (c != null && c != View.class && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                try {
                    String tn = f.getType().getName();
                    if (tn.contains("ViewBlurProxy") || tn.contains("BackgroundProxy")) {
                        f.setAccessible(true);
                        Object obj = f.get(target);
                        if (obj != null) {
                            try {
                                Method setEn = obj.getClass().getMethod("setBlurEnabled", boolean.class);
                                setEn.invoke(obj, !glassOn);
                            } catch (NoSuchMethodException ignored) {}
                        }
                    } else if (Drawable.class.isAssignableFrom(f.getType())) {
                        String fn = f.getName().toLowerCase();
                        if (fn.contains("bg") || fn.contains("background") || fn.contains("mask")) {
                            f.setAccessible(true);
                            Object d = f.get(target);
                            if (d instanceof Drawable dr) {
                                dr.mutate().setAlpha(glassOn ? 0 : 255);
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }
            c = c.getSuperclass();
        }
    }

    private static void applyForegroundInk(View root, View bgView, boolean forceBlack, boolean active) {
        if (root == null) return;
        boolean wasBlack = Boolean.TRUE.equals(root.getTag(BLACK_INK_TAG));
        if (!forceBlack && !wasBlack && !active) return;
        root.setTag(BLACK_INK_TAG, forceBlack);
        int fg = forceBlack ? 0xFF121418 : Color.WHITE;
        int subFg = forceBlack ? 0xB3121418 : 0xCCFFFFFF;
        tintTree(root, bgView, forceBlack, fg, subFg);
    }

    private static void tintTree(View view, View bgView, boolean forceBlack, int fg, int subFg) {
        if (view == null || view == bgView) return;
        if (view instanceof TextView tv) {
            String name = "";
            if (tv.getId() != View.NO_ID) {
                try { name = tv.getResources().getResourceEntryName(tv.getId()); } catch (RuntimeException ignored) {}
            }
            boolean isSecondary = name.contains("second") || name.contains("desc") || name.contains("status");
            tv.setTextColor(isSecondary ? subFg : fg);
        } else if (view instanceof ImageView iv) {
            if (forceBlack) {
                iv.setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN);
            } else {
                iv.clearColorFilter();
            }
        }
        if (view instanceof ViewGroup vg) {
            for (int i = 0; i < vg.getChildCount(); i++) {
                tintTree(vg.getChildAt(i), bgView, forceBlack, fg, subFg);
            }
        }
    }

    /**
     * Prevents OOS15's fixed-size OplusQSTileView circle (mBgSize) from getting clipped
     * into an octagon when placed inside a slightly smaller TileGrid cell.
     */
    private static final class ScaledTileHost extends ViewGroup {
        final View child;
        private final int nativeBgSize;

        ScaledTileHost(Context context, View child, int nativeBgSize) {
            super(context);
            this.child = child;
            this.nativeBgSize = nativeBgSize;
            setClipChildren(false);
            setClipToPadding(false);
            addView(child);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            int h = MeasureSpec.getSize(heightSpec);
            setMeasuredDimension(w, h);
            int targetSide = Math.max(1, Math.min(w, h));
            int childSide = Math.max(targetSide, nativeBgSize);
            int spec = MeasureSpec.makeMeasureSpec(childSide, MeasureSpec.EXACTLY);
            child.measure(spec, spec);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int w = right - left;
            int h = bottom - top;
            int cw = child.getMeasuredWidth();
            int ch = child.getMeasuredHeight();
            int cx = (w - cw) / 2;
            int cy = (h - ch) / 2;
            child.layout(cx, cy, cx + cw, cy + ch);
            int targetSide = Math.max(1, Math.min(w, h));
            float scale = (cw > targetSide) ? (targetSide / (float) cw) : 1f;
            child.setPivotX(cw / 2f);
            child.setPivotY(ch / 2f);
            child.setScaleX(scale);
            child.setScaleY(scale);
        }
    }

    /**
     * Clean native-styled card for 1x2 (tall pill) and 2x2 (large square) OOS15 tiles.
     */
    private static final class AdaptiveTileCard extends LinearLayout {
        final boolean tall;
        private final Api api;
        private final ImageView iconView;
        private final TextView titleView;
        private final TextView statusView;
        private final GradientDrawable bgDrawable = new GradientDrawable();
        private float requestedRadius = -1f;
        private float appliedRadius;
        private boolean glassMode;
        private boolean forceBlackInk;
        private State lastRenderedState;

        AdaptiveTileCard(Context context, boolean tall, Api api) {
            super(context);
            this.tall = tall;
            this.api = api;
            float dp = context.getResources().getDisplayMetrics().density;
            appliedRadius = (tall ? 36 : 24) * dp;
            setOrientation(VERTICAL);
            setGravity(tall ? Gravity.CENTER_HORIZONTAL : (Gravity.START | Gravity.TOP));
            int padH = Math.round((tall ? 8 : 16) * dp);
            int padV = Math.round((tall ? 16 : 16) * dp);
            setPadding(padH, padV, padH, padV);
            bgDrawable.setCornerRadius(appliedRadius);
            bgDrawable.setColor(0x9980848B);
            setBackground(bgDrawable);

            FrameLayout badge = new FrameLayout(context);
            int badgeSize = Math.round((tall ? 38 : 44) * dp);
            iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int iconSize = Math.round((tall ? 24 : 26) * dp);
            badge.addView(iconView, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
            LayoutParams badgeLp = new LayoutParams(badgeSize, badgeSize);
            if (tall) badgeLp.gravity = Gravity.CENTER_HORIZONTAL;
            addView(badge, badgeLp);

            View spacer = new View(context);
            addView(spacer, new LayoutParams(1, 0, 1f));

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, tall ? 12 : 15);
            titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            titleView.setMaxLines(2);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleView.setGravity(tall ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            addView(titleView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            statusView = new TextView(context);
            statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, tall ? 11 : 13);
            statusView.setSingleLine(true);
            statusView.setEllipsize(TextUtils.TruncateAt.END);
            statusView.setGravity(tall ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            LayoutParams statusLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            statusLp.topMargin = Math.round(2 * dp);
            addView(statusView, statusLp);
        }

        void setCornerRadius(float r) {
            requestedRadius = r;
            updateRadius(getWidth(), getHeight());
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            updateRadius(w, h);
        }

        private void updateRadius(int w, int h) {
            float target;
            if (requestedRadius >= 0f) {
                target = requestedRadius;
            } else if (tall && w > 0) {
                target = w / 2f;
            } else {
                target = 24f * getResources().getDisplayMetrics().density;
            }
            if (Math.abs(appliedRadius - target) < 0.5f) return;
            appliedRadius = target;
            bgDrawable.setCornerRadius(target);
            invalidate();
        }

        void setGlassMode(boolean enabled, boolean blackInk) {
            if (glassMode == enabled && forceBlackInk == blackInk) return;
            glassMode = enabled;
            forceBlackInk = blackInk;
            if (lastRenderedState != null) render(lastRenderedState);
            else {
                bgDrawable.setColor(enabled ? Color.TRANSPARENT : 0x9980848B);
                invalidate();
            }
        }

        void render(State state) {
            lastRenderedState = state;
            boolean active = state.state() == 2 || state.state() == 101;
            boolean unavailable = state.state() == 0;
            boolean darkSurface = api.isLightTextSurface(getContext());
            int inactiveBg = darkSurface ? 0x80383C42 : 0x9980848B;
            int unavailableBg = darkSurface ? 0x4D2C3036 : 0x5580848B;
            int bgColor = glassMode ? Color.TRANSPARENT
                    : (active ? (state.tint() != 0 ? state.tint() : 0xFF0A84FF)
                    : (unavailable ? unavailableBg : inactiveBg));
            bgDrawable.setColor(bgColor);
            int fg = forceBlackInk
                    ? (unavailable ? 0x73121418 : 0xFF121418)
                    : (unavailable ? 0x80FFFFFF : Color.WHITE);
            int subFg = forceBlackInk
                    ? (unavailable ? 0x59121418 : 0xB3121418)
                    : (unavailable ? 0x66FFFFFF : 0xCCFFFFFF);
            titleView.setText(state.label());
            titleView.setTextColor(fg);
            statusView.setText(state.status());
            statusView.setTextColor(subFg);
            statusView.setVisibility(TextUtils.isEmpty(state.status()) ? GONE : VISIBLE);
            if (state.icon() != null) {
                state.icon().setTint(fg);
                iconView.setImageDrawable(state.icon());
            } else {
                iconView.setImageDrawable(null);
            }
        }
    }
}

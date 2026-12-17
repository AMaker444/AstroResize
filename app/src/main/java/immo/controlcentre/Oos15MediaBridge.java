package immo.controlcentre;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

final class Oos15MediaBridge extends SystemControls.Media {
    private final View nativeMediaView;
    private final ViewGroup stockMediaContainer;
    private final ElementRefs refs;
    private ViewGroup originalParent;
    private ViewGroup.LayoutParams originalParams;
    private int originalIndex;
    private MediaHost activeHost;

    private Oos15MediaBridge(Context context, View nativeMediaView, ViewGroup stockMediaContainer, ElementRefs refs) {
        super(context);
        this.nativeMediaView = nativeMediaView;
        this.stockMediaContainer = stockMediaContainer;
        this.refs = refs;
    }

    static Oos15MediaBridge create(ClassLoader loader, Context context, ViewGroup stockMediaContainer) {
        if (stockMediaContainer == null) return null;
        View mediaView = findMediaPanelView(loader, stockMediaContainer);
        if (mediaView == null) return null;
        try {
            ElementRefs refs = new ElementRefs(loader, mediaView);
            return new Oos15MediaBridge(context, mediaView, stockMediaContainer, refs);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(ControlCentreModule.TAG, "OOS15 media bridge init failed", error);
            return null;
        }
    }

    boolean wrapsMediaView(Object candidate) {
        return candidate != null && candidate == nativeMediaView;
    }

    void reapplyGlassBackground() {
        if (activeHost != null) activeHost.reapplyGlassBackground();
    }

    private static View findMediaPanelView(ClassLoader loader, View root) {
        try {
            Class<?> target = loader.loadClass("com.oplus.systemui.qs.media.OplusQsMediaPanelView");
            return findInstance(target, root);
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }

    private static View findInstance(Class<?> type, View view) {
        if (type.isInstance(view)) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findInstance(type, group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    @Override public boolean nativeTouch(TileLayout.Span span) { return true; }
    @Override public boolean reuseViewOnResize() { return true; }

    @Override public View createView(TileLayout.Span span) {
        if (nativeMediaView == null) return null;
        if (nativeMediaView.getParent() instanceof ViewGroup parent && !(parent instanceof MediaHost)) {
            originalParent = parent;
            originalParams = nativeMediaView.getLayoutParams();
            originalIndex = parent.indexOfChild(nativeMediaView);
            parent.removeView(nativeMediaView);
        } else if (nativeMediaView.getParent() instanceof MediaHost oldHost) {
            oldHost.removeView(nativeMediaView);
        }
        resetViewState(nativeMediaView);
        activeHost = new MediaHost(nativeMediaView.getContext(), nativeMediaView, refs, span);
        return activeHost;
    }

    @Override public void resizeView(View view, TileLayout.Span span) {
        if (view instanceof MediaHost host) {
            host.setSpan(span);
        }
    }

    @Override public void releaseView(View view) {
        if (view instanceof MediaHost host) {
            host.setLiquidGlass(PanelSettings.DEFAULT_LIQUID_GLASS);
            host.removeView(nativeMediaView);
            if (activeHost == host) activeHost = null;
        }
        restoreToStock();
    }

    void restoreToStock() {
        if (nativeMediaView == null) return;
        if (nativeMediaView.getParent() instanceof MediaHost host) {
            host.setLiquidGlass(PanelSettings.DEFAULT_LIQUID_GLASS);
            host.removeView(nativeMediaView);
            if (activeHost == host) activeHost = null;
        }
        refs.restoreStock();
        refs.restoreStockBackground(nativeMediaView);
        nativeMediaView.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        nativeMediaView.setClipToOutline(false);
        resetViewState(nativeMediaView);
        if (stockMediaContainer != null) {
            resetViewState(stockMediaContainer);
        }
        if (nativeMediaView.getParent() == null && originalParent != null) {
            int idx = Math.min(Math.max(0, originalIndex), originalParent.getChildCount());
            if (originalParams != null) {
                originalParent.addView(nativeMediaView, idx, originalParams);
            } else {
                originalParent.addView(nativeMediaView, idx);
            }
            nativeMediaView.forceLayout();
            originalParent.requestLayout();
        }
    }

    private static void resetViewState(View v) {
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

    static void applyCornerRadius(View view, float requested, float fallback) {
        float r = requested >= 0 ? requested : fallback;
        if (view instanceof MediaHost host) {
            host.setCornerRadius(r);
        }
    }

    static void applyRowAlpha(View view, float alpha) {
        if (view instanceof MediaHost host) {
            host.applyRowAlpha(alpha);
        }
    }

    static void applyLiquidGlass(View view, PanelSettings.LiquidGlass cfg) {
        if (view instanceof MediaHost host) {
            host.setLiquidGlass(cfg);
        }
    }

    private static final class ElementRefs {
        final View cover, output, title, artist, idle, loading, prev, play, next;
        final Map<View, ViewGroup.LayoutParams> stockParams = new IdentityHashMap<>();
        final Constructor<?> clParamsCtor;
        final Field clLeft, clTop;
        final Method mGetBgView;
        final Method mRefreshBg;
        final Field fBgProxy;
        final Field fBgReference;
        Drawable savedPlayerBg;
        boolean hasSavedBg;
        boolean stockApplied = true;

        ElementRefs(ClassLoader loader, View player) throws ReflectiveOperationException {
            Class<?> clParams = loader.loadClass("androidx.constraintlayout.widget.ConstraintLayout$LayoutParams");
            clParamsCtor = clParams.getConstructor(int.class, int.class);
            clLeft = clParams.getField("leftToLeft");
            clTop = clParams.getField("topToTop");

            mGetBgView = optionalMethod(player.getClass(), "getBackgroundView");
            mRefreshBg = optionalMethod(player.getClass(), "refreshViewBackground");
            fBgProxy = optionalField(player.getClass(), "backgroundProxy");
            Field refField = null;
            if (fBgProxy != null) {
                refField = optionalField(fBgProxy.getType(), "backgroundReference");
            }
            fBgReference = refField;

            cover = findById(player, "oplus_media_cover_image");
            output = findById(player, "oplus_media_output_switch_btn");
            title = findById(player, "oplus_media_panel_title");
            artist = findById(player, "oplus_media_panel_text");
            idle = findById(player, "oplus_media_panel_defaulttip");
            loading = findById(player, "oplus_dot_animation");
            prev = findById(player, "oplus_media_panel_action_pre");
            play = findById(player, "oplus_media_panel_action_play_or_pause");
            next = findById(player, "oplus_media_panel_action_next");

            for (View v : all()) {
                if (v != null) stockParams.put(v, v.getLayoutParams());
            }
        }

        private static Method optionalMethod(Class<?> cls, String name) {
            try {
                Method m = cls.getMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                return null;
            }
        }

        private static Field optionalField(Class<?> cls, String name) {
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

        void hideStockBackground(View player) {
            if (player == null) return;
            Drawable cur = player.getBackground();
            if (cur != null && !(cur instanceof TransparentSentinelDrawable)) {
                savedPlayerBg = cur;
                hasSavedBg = true;
                cur.mutate().setAlpha(0);
            }
            if (!(cur instanceof TransparentSentinelDrawable)) {
                player.setBackground(new TransparentSentinelDrawable());
            }
            try {
                if (mGetBgView != null) {
                    Object bgv = mGetBgView.invoke(player);
                    if (bgv instanceof View v && v != player) {
                        v.setAlpha(0f);
                        if (v.getBackground() != null) v.getBackground().mutate().setAlpha(0);
                    }
                }
                if (fBgProxy != null && fBgReference != null) {
                    Object proxy = fBgProxy.get(player);
                    if (proxy != null) {
                        Object refObj = fBgReference.get(proxy);
                        if (refObj instanceof AtomicReference<?> ref) {
                            Object qsBg = ref.get();
                            if (qsBg != null) {
                                disableViewBlurProxyFields(qsBg, true);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        void restoreStockBackground(View player) {
            if (player == null) return;
            try {
                if (fBgProxy != null && fBgReference != null) {
                    Object proxy = fBgProxy.get(player);
                    if (proxy != null) {
                        Object refObj = fBgReference.get(proxy);
                        if (refObj instanceof AtomicReference<?> ref) {
                            Object qsBg = ref.get();
                            if (qsBg != null) {
                                disableViewBlurProxyFields(qsBg, false);
                            }
                        }
                    }
                }
                if (mGetBgView != null) {
                    Object bgv = mGetBgView.invoke(player);
                    if (bgv instanceof View v && v != player) {
                        v.setAlpha(1f);
                        if (v.getBackground() != null) v.getBackground().mutate().setAlpha(255);
                    }
                }
            } catch (Throwable ignored) {
            }
            if (hasSavedBg) {
                if (savedPlayerBg != null) savedPlayerBg.mutate().setAlpha(255);
                player.setBackground(savedPlayerBg);
                hasSavedBg = false;
                savedPlayerBg = null;
            } else if (player.getBackground() instanceof TransparentSentinelDrawable) {
                player.setBackground(null);
            }
            if (mRefreshBg != null) {
                try {
                    mRefreshBg.invoke(player);
                } catch (Throwable ignored) {
                }
            }
        }

        private static void disableViewBlurProxyFields(Object target, boolean disable) {
            Class<?> c = target.getClass();
            while (c != null && c != Object.class) {
                for (Field f : c.getDeclaredFields()) {
                    try {
                        String tn = f.getType().getName();
                        if (tn.contains("ViewBlurProxy")) {
                            f.setAccessible(true);
                            Object proxy = f.get(target);
                            if (proxy != null) {
                                Method setEn = proxy.getClass().getMethod("setBlurEnabled", boolean.class);
                                setEn.invoke(proxy, !disable);
                            }
                        } else if (Drawable.class.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            Object d = f.get(target);
                            if (d instanceof Drawable dr) {
                                dr.mutate().setAlpha(disable ? 0 : 255);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
                c = c.getSuperclass();
            }
        }

        View[] all() {
            return new View[]{cover, output, title, artist, idle, loading, prev, play, next};
        }

        void restoreStock() {
            if (stockApplied) return;
            for (Map.Entry<View, ViewGroup.LayoutParams> e : stockParams.entrySet()) {
                View v = e.getKey();
                v.setLayoutParams(e.getValue());
                v.setTransitionAlpha(1f);
            }
            stockApplied = true;
        }

        ViewGroup.MarginLayoutParams newParams(int w, int h, int x, int y) throws ReflectiveOperationException {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) clParamsCtor.newInstance(w, h);
            clLeft.setInt(p, 0);
            clTop.setInt(p, 0);
            p.leftMargin = x;
            p.topMargin = y;
            return p;
        }

        private static View findById(View root, String name) {
            int id = root.getResources().getIdentifier(name, "id", "com.android.systemui");
            return id == 0 ? null : root.findViewById(id);
        }
    }

    private static final class TransparentSentinelDrawable extends ColorDrawable {
        TransparentSentinelDrawable() { super(Color.TRANSPARENT); }
    }

    private static final class MediaHost extends FrameLayout {
        private final View player;
        private final ElementRefs refs;
        private final ImageView bigArtView;
        private final View bigArtScrim;
        private TileLayout.Span span;
        private float cornerRadius;
        private float rowAlpha = 1f;
        private int lastW, lastH;
        private boolean glassEnabled;
        private boolean bigMediaArt;
        private boolean forceBlackInk;
        private Drawable lastCoverDrawable;
        private PanelSettings.LiquidGlass lastGlassCfg = PanelSettings.DEFAULT_LIQUID_GLASS;
        private final CouiMediaMultiLight multiLight = new CouiMediaMultiLight();
        private final RectF multiLightRect = new RectF();

        MediaHost(Context context, View player, ElementRefs refs, TileLayout.Span span) {
            super(context);
            this.player = player;
            this.refs = refs;
            this.span = span;
            this.cornerRadius = 24 * context.getResources().getDisplayMetrics().density;
            setClipChildren(true);
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadius);
                }
            });

            bigArtView = new ImageView(context);
            bigArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            bigArtView.setVisibility(GONE);
            bigArtView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(bigArtView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            bigArtScrim = new View(context);
            bigArtScrim.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x4D000000, 0x8C000000}));
            bigArtScrim.setVisibility(GONE);
            bigArtScrim.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(bigArtScrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
            lp.setMargins(0, 0, 0, 0);
            addView(player, lp);
            updateTitleEllipsize();
        }

        void reapplyGlassBackground() {
            if (glassEnabled) {
                refs.hideStockBackground(player);
                if (refs.cover instanceof ImageView civ && civ.getDrawable() != null) {
                    multiLight.updateAlbumArt(civ.getDrawable());
                }
                if (bigMediaArt) syncBigArtFromCover();
                invalidate();
            }
        }

        void setLiquidGlass(PanelSettings.LiquidGlass cfg) {
            lastGlassCfg = cfg != null ? cfg : PanelSettings.DEFAULT_LIQUID_GLASS;
            boolean nextGlass = cfg != null && cfg.enabled() && cfg.ccTilesEnabled();
            boolean nextBigArt = nextGlass && cfg.bigMediaArt();
            boolean nextBlack = cfg != null && cfg.enabled() && cfg.blackIconsAndFont() && !nextBigArt;
            if (glassEnabled == nextGlass && bigMediaArt == nextBigArt && forceBlackInk == nextBlack) {
                if (nextGlass) refs.hideStockBackground(player);
                if (nextBigArt) syncBigArtFromCover();
                applyMediaInk(nextBlack);
                return;
            }
            glassEnabled = nextGlass;
            bigMediaArt = nextBigArt;
            forceBlackInk = nextBlack;
            if (glassEnabled) {
                refs.hideStockBackground(player);
            } else {
                refs.restoreStockBackground(player);
            }
            if (!bigMediaArt) {
                bigArtView.setVisibility(GONE);
                bigArtScrim.setVisibility(GONE);
                if (refs.cover != null) refs.cover.setAlpha(1f);
            } else {
                syncBigArtFromCover();
            }
            applyMediaInk(nextBlack);
            invalidate();
        }

        private void applyMediaInk(boolean black) {
            int fg = black ? 0xFF121418 : Color.WHITE;
            int sub = black ? 0xB3121418 : 0xCCFFFFFF;
            if (refs.title instanceof TextView tv) tv.setTextColor(fg);
            if (refs.artist instanceof TextView tv) tv.setTextColor(sub);
            if (refs.idle instanceof TextView tv) tv.setTextColor(fg);
            for (View btn : new View[]{refs.prev, refs.play, refs.next, refs.output}) {
                if (btn instanceof ImageView iv) {
                    if (black) iv.setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN);
                    else iv.clearColorFilter();
                }
            }
        }

        private void syncBigArtFromCover() {
            if (!bigMediaArt || !(refs.cover instanceof ImageView coverIv)) return;
            Drawable d = coverIv.getDrawable();
            if (d != null && d != lastCoverDrawable) {
                lastCoverDrawable = d;
                multiLight.updateAlbumArt(d);
                Drawable.ConstantState cs = d.getConstantState();
                bigArtView.setImageDrawable(cs != null ? cs.newDrawable(getResources()).mutate() : d);
            }
            boolean hasArt = d != null && refs.cover.getVisibility() == VISIBLE;
            bigArtView.setVisibility(hasArt ? VISIBLE : GONE);
            bigArtScrim.setVisibility(hasArt ? VISIBLE : GONE);
            refs.cover.setAlpha(hasArt && !span.equals(TileLayout.Span.SMALL) ? 0f : 1f);
        }

        void applyRowAlpha(float alpha) {
            float a = Math.max(0f, Math.min(1f, alpha));
            if (Math.abs(rowAlpha - a) < 0.005f
                    && (player.getVisibility() == (a <= 0.02f ? INVISIBLE : VISIBLE))) {
                return;
            }
            rowAlpha = a;
            setAlpha(a);
            player.setAlpha(a);
            player.setTransitionAlpha(a);
            int vis = a <= 0.02f ? INVISIBLE : VISIBLE;
            if (player.getVisibility() != vis) {
                player.setVisibility(vis);
            }
            if (glassEnabled) refs.hideStockBackground(player);
            if (refs.cover instanceof ImageView civ && civ.getDrawable() != null) {
                multiLight.updateAlbumArt(civ.getDrawable());
            }
            if (bigMediaArt) syncBigArtFromCover();
        }

        private boolean isActuallyPlayingMedia() {
            // When idle ("Not playing"), refs.idle is VISIBLE and cover is hidden or empty
            if (refs.idle != null && refs.idle.getVisibility() == VISIBLE && refs.idle.getAlpha() > 0.2f) {
                return false;
            }
            return refs.cover instanceof ImageView civ
                    && civ.getVisibility() == VISIBLE
                    && civ.getDrawable() != null;
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            if (glassEnabled && lastGlassCfg.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS
                    && !bigMediaArt && rowAlpha > 0.04f && getWidth() > 4 && getHeight() > 4) {
                if (isActuallyPlayingMedia() && refs.cover instanceof ImageView civ) {
                    multiLight.updateAlbumArt(civ.getDrawable());
                    multiLightRect.set(0f, 0f, getWidth(), getHeight());
                    boolean dark = LiquidGlassEngine.isDarkMode(getContext());
                    multiLight.draw(canvas, this, multiLightRect, cornerRadius, lastGlassCfg, dark, rowAlpha);
                } else {
                    multiLight.clearAlbumArt();
                }
            }
            super.dispatchDraw(canvas);
        }

        void setCornerRadius(float r) {
            if (Math.abs(cornerRadius - r) < 0.5f) return;
            cornerRadius = r;
            invalidateOutline();
        }

        void setSpan(TileLayout.Span next) {
            if (span.equals(next)) return;
            span = next;
            lastW = lastH = 0;
            updateTitleEllipsize();
            if (bigMediaArt) syncBigArtFromCover();
            requestLayout();
        }

        private void updateTitleEllipsize() {
            if (refs.title instanceof TextView tv) {
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
            }
        }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            } else if ((event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) && getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            return super.dispatchTouchEvent(event);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            player.setTranslationX(0f);
            player.setTranslationY(0f);
            player.setScaleX(1f);
            player.setScaleY(1f);
            if (glassEnabled) {
                refs.hideStockBackground(player);
            }
            if (bigMediaArt) syncBigArtFromCover();
            int w = MeasureSpec.getSize(widthSpec);
            int h = MeasureSpec.getSize(heightSpec);
            if (span.equals(TileLayout.Span.LARGE)) {
                refs.restoreStock();
                lastW = lastH = 0;
            } else if (w > 0 && h > 0 && (w != lastW || h != lastH)) {
                lastW = w;
                lastH = h;
                arrangeCustom(w, h);
            }
            setMeasuredDimension(w, h);
            int exactW = MeasureSpec.makeMeasureSpec(Math.max(1, w), MeasureSpec.EXACTLY);
            int exactH = MeasureSpec.makeMeasureSpec(Math.max(1, h), MeasureSpec.EXACTLY);
            bigArtView.measure(exactW, exactH);
            bigArtScrim.measure(exactW, exactH);
            player.measure(exactW, exactH);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int w = right - left;
            int h = bottom - top;
            bigArtView.layout(0, 0, w, h);
            bigArtScrim.layout(0, 0, w, h);
            player.setTranslationX(0f);
            player.setTranslationY(0f);
            player.layout(0, 0, w, h);
        }

        private void arrangeCustom(int w, int h) {
            refs.stockApplied = false;
            float dp = getResources().getDisplayMetrics().density;
            int edge = Math.round(10 * dp);
            try {
                if (span.equals(TileLayout.Span.SMALL)) {
                    int coverSize = Math.max(1, Math.min(w, h) - 2 * edge);
                    place(refs.cover, coverSize, coverSize, (w - coverSize) / 2, (h - coverSize) / 2, 1f);
                    hide(refs.output, w);
                    hide(refs.title, w);
                    hide(refs.artist, w);
                    hide(refs.idle, w);
                    hide(refs.prev, w);
                    hide(refs.play, w);
                    hide(refs.next, w);
                    hide(refs.loading, w);
                } else if (span.equals(TileLayout.Span.WIDE)) {
                    int coverSize = Math.max(1, Math.min(Math.round(44 * dp), h - 2 * edge));
                    int coverY = (h - coverSize) / 2;
                    place(refs.cover, coverSize, coverSize, edge, coverY, 1f);
                    int start = edge * 2 + coverSize;
                    int trackW = Math.max(1, w - start - edge);
                    int lineH = Math.round(18 * dp);
                    int btn = Math.max(1, Math.min(Math.round(28 * dp), trackW / 3));
                    int topY = Math.max(0, (h - lineH - btn) / 2);
                    place(refs.title, trackW, lineH, start, topY, 1f);
                    place(refs.idle, trackW, lineH, start, topY, 1f);
                    int btnY = topY + lineH;
                    int gap = Math.max(0, (trackW - 3 * btn) / 2);
                    place(refs.prev, btn, btn, start, btnY, 1f);
                    place(refs.play, btn, btn, start + btn + gap, btnY, 1f);
                    place(refs.loading, btn, btn, start + btn + gap, btnY, 1f);
                    place(refs.next, btn, btn, start + 2 * (btn + gap), btnY, 1f);
                    hide(refs.artist, w);
                    hide(refs.output, w);
                } else {
                    boolean tall = span.rows() >= 2;
                    int pad = Math.round(14 * dp);
                    int coverSize = Math.max(1, Math.min(Math.round((tall ? 54 : 44) * dp), h - 2 * pad));
                    place(refs.cover, coverSize, coverSize, pad, (h - coverSize) / 2, 1f);
                    int outSize = Math.round(28 * dp);
                    int rightX = w - pad - outSize;
                    place(refs.output, outSize, outSize, rightX, tall ? pad : (h - outSize) / 2, 1f);

                    int textX = pad * 2 + coverSize;
                    int btn = Math.round(32 * dp);
                    int btnGap = Math.round(10 * dp);
                    int controlsW = 3 * btn + 2 * btnGap;
                    int controlsX = tall ? textX : Math.max(textX, rightX - pad - controlsW);
                    int textW = Math.max(1, (tall ? rightX - pad : controlsX - pad) - textX);
                    int lineH = Math.round(19 * dp);
                    int textY = tall ? pad : Math.max(0, h / 2 - lineH);

                    place(refs.title, textW, lineH, textX, textY, 1f);
                    place(refs.artist, textW, lineH, textX, textY + lineH, 1f);
                    place(refs.idle, textW, lineH, textX, tall ? textY : (h - lineH) / 2, 1f);

                    int btnY = tall ? Math.max(0, h - pad - btn) : Math.max(0, (h - btn) / 2);
                    place(refs.prev, btn, btn, controlsX, btnY, 1f);
                    place(refs.play, btn, btn, controlsX + btn + btnGap, btnY, 1f);
                    place(refs.loading, btn, btn, controlsX + btn + btnGap, btnY, 1f);
                    place(refs.next, btn, btn, controlsX + 2 * (btn + btnGap), btnY, 1f);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }

        private void place(View v, int w, int h, int x, int y, float alpha) throws ReflectiveOperationException {
            if (v == null) return;
            v.setLayoutParams(refs.newParams(w, h, x, y));
            v.setTransitionAlpha(alpha);
        }

        private void hide(View v, int offscreenX) throws ReflectiveOperationException {
            if (v == null) return;
            v.setLayoutParams(refs.newParams(1, 1, offscreenX, 0));
            v.setTransitionAlpha(0f);
        }
    }
}

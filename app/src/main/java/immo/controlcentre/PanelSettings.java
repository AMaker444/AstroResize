package immo.controlcentre;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.Log;
import io.github.libxposed.service.HookedTarget;
import io.github.libxposed.service.HotReloadResult;
import io.github.libxposed.service.XposedService;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PanelSettings {
    public static final String PREFERENCES = "panel_settings";
    static final String ENABLED = "enabled";
    static final String CASCADE = "opening_cascade";
    private static final int DEFAULT_CASCADE = 100;
    static final String APPEARANCE = "tile_appearance";
    static final String WIDE_FOLDERS = "wide_folders";
    static final String LIQUID_GLASS = "liquid_glass";
    static final String EXTRAS = "control_centre_extras";
    private static final String EXTRAS_FORMAT = "e1,";
    static final String BG_BLUR = "cc_background_blur";
    private static final String BG_BLUR_FORMAT = "b1,";
    private static final String RADIUS_FORMAT = "radius,";
    private static final String GLASS_FORMAT_V1 = "v1,";
    private static final String GLASS_FORMAT_V2 = "v2,";
    private static final String GLASS_FORMAT = "v3,";
    private static final int MAX_RADIUS = 900;

    public record Appearance(List<Integer> radii, int iconPercent) {
        float radiusFraction(TileLayout.Span span) {
            int index = span == null ? -1 : TileLayout.SIZES.indexOf(span);
            int radius = index >= 0 ? radii.get(index) : -1;
            return radius < 0 ? -1 : radius / (float) MAX_RADIUS;
        }

        public float radiusPercent(int index) {
            int radius = radii.get(index);
            return radius < 0 ? -1 : radius / 9f;
        }

        public Appearance withRadiusPercent(int index, int percent) {
            List<Integer> updated = new java.util.ArrayList<>(radii);
            updated.set(index, percent < 0 ? -1 : Math.min(100, percent) * 9);
            return new Appearance(List.copyOf(updated), iconPercent);
        }
    }

    public record LiquidGlass(
            boolean enabled,
            int style,
            int blurPercent,
            int refractionPercent,
            int highlightPercent,
            int tintOpacityPercent,
            boolean dispersion,
            boolean tiltReactive,
            boolean bottomButtons,
            boolean bigMediaArt,
            boolean keepWhiteActive,
            // V11 OShin Control Center features
            boolean ccTilesEnabled,
            boolean circularTiles,
            boolean autoDarkenLightBg,
            int darkenStrengthPercent,
            int activeTintOpacityPercent,
            boolean blackIconsAndFont,
            boolean slidersGlass,
            boolean secondaryPanels,
            // V11 OShin System Notification features
            boolean notifCardsGlass,
            boolean notifHighlight,
            int notifGreyMaskRemovalPercent,
            boolean headsUpGlass,
            boolean iosNotifStyle,
            // V11 Fluid Cloud & Volume Panel
            boolean fluidCloudGlass,
            boolean volumePanelGlass,
            boolean volumePanelHighlight
    ) {
        public static final int STYLE_SOFT_LIGHT = 0;
        public static final int STYLE_REFRACTION = 1;
        public static final int STYLE_LIQUID = 2;
        public static final int STYLE_CLEAR = 3;
        public static final int STYLE_FROSTED = 4;
        public static final int STYLE_COUNT = 5;
        public static final int STYLE_SOFT = STYLE_SOFT_LIGHT;

        public static LiquidGlass preset(int style, boolean enabled, boolean bottomButtons,
                                         boolean bigMediaArt, boolean keepWhiteActive) {
            int blur, ref, hi, tint;
            boolean disp;
            switch (style) {
                case STYLE_REFRACTION -> { blur = 42; ref = 92; hi = 88; tint = 28; disp = true; }
                case STYLE_LIQUID -> { blur = 34; ref = 96; hi = 92; tint = 22; disp = true; }
                case STYLE_CLEAR -> { blur = 18; ref = 78; hi = 88; tint = 14; disp = true; }
                case STYLE_FROSTED -> { blur = 88; ref = 34; hi = 56; tint = 64; disp = false; }
                default -> { style = STYLE_SOFT_LIGHT; blur = 54; ref = 52; hi = 76; tint = 36; disp = false; }
            }
            return new LiquidGlass(
                    enabled, style, blur, ref, hi, tint, disp, true,
                    bottomButtons, bigMediaArt, keepWhiteActive,
                    true, true, true, 30, 68, false, true, false,
                    true, true, 40, true, false,
                    false, true, true);
        }

        public static LiquidGlass preset(int style, boolean enabled, boolean bottomButtons, boolean bigMediaArt) {
            return preset(style, enabled, bottomButtons, bigMediaArt, false);
        }

        public LiquidGlass withStylePreset(int nextStyle) {
            int s = Math.max(0, Math.min(STYLE_COUNT - 1, nextStyle));
            int blur, ref, hi, tint;
            boolean disp;
            switch (s) {
                case STYLE_REFRACTION -> { blur = 42; ref = 92; hi = 88; tint = 28; disp = true; }
                case STYLE_LIQUID -> { blur = 34; ref = 96; hi = 92; tint = 22; disp = true; }
                case STYLE_CLEAR -> { blur = 18; ref = 78; hi = 88; tint = 14; disp = true; }
                case STYLE_FROSTED -> { blur = 88; ref = 34; hi = 56; tint = 64; disp = false; }
                default -> { blur = 54; ref = 52; hi = 76; tint = 36; disp = false; }
            }
            return new LiquidGlass(
                    enabled, s, blur, ref, hi, tint, disp, tiltReactive,
                    bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withEnabled(boolean v) {
            return new LiquidGlass(v, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withBlurPercent(int v) {
            return new LiquidGlass(enabled, style, clamp100(v), refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withRefractionPercent(int v) {
            return new LiquidGlass(enabled, style, blurPercent, clamp100(v), highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withHighlightPercent(int v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, clamp100(v), tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withTintOpacityPercent(int v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, clamp100(v),
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withDispersion(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    v, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withTiltReactive(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, v, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withBottomButtons(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, v, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withBigMediaArt(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, v, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withKeepWhiteActive(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, v,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withCcTilesEnabled(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    v, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withCircularTiles(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, v, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withAutoDarkenLightBg(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, v, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withDarkenStrengthPercent(int v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, clamp100(v),
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withActiveTintOpacityPercent(int v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    clamp100(v), blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withBlackIconsAndFont(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, v, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withSlidersGlass(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, v, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withSecondaryPanels(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, v,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withNotifCardsGlass(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    v, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withNotifHighlight(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, v, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withNotifGreyMaskRemovalPercent(int v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, clamp100(v), headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withHeadsUpGlass(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, v, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withIosNotifStyle(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, v,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withFluidCloudGlass(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    v, volumePanelGlass, volumePanelHighlight);
        }

        public LiquidGlass withVolumePanelGlass(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, v, volumePanelHighlight);
        }

        public LiquidGlass withVolumePanelHighlight(boolean v) {
            return new LiquidGlass(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, v);
        }

        private static int clamp100(int v) {
            return Math.max(0, Math.min(100, v));
        }
    }

    static final Appearance DEFAULT_APPEARANCE = new Appearance(List.of(-1, -1, -1, -1, -1, -1), 100);

    public record Extras(
            boolean sliderPercentage,
            boolean clockSeconds,
            boolean hideTileLabels,
            boolean hideSettingsBtn,
            boolean hideEditBtn,
            boolean hideMoreBtn
    ) {
        public Extras withSliderPercentage(boolean v) {
            return new Extras(v, clockSeconds, hideTileLabels, hideSettingsBtn, hideEditBtn, hideMoreBtn);
        }
        public Extras withClockSeconds(boolean v) {
            return new Extras(sliderPercentage, v, hideTileLabels, hideSettingsBtn, hideEditBtn, hideMoreBtn);
        }
        public Extras withHideTileLabels(boolean v) {
            return new Extras(sliderPercentage, clockSeconds, v, hideSettingsBtn, hideEditBtn, hideMoreBtn);
        }
        public Extras withHideSettingsBtn(boolean v) {
            return new Extras(sliderPercentage, clockSeconds, hideTileLabels, v, hideEditBtn, hideMoreBtn);
        }
        public Extras withHideEditBtn(boolean v) {
            return new Extras(sliderPercentage, clockSeconds, hideTileLabels, hideSettingsBtn, v, hideMoreBtn);
        }
        public Extras withHideMoreBtn(boolean v) {
            return new Extras(sliderPercentage, clockSeconds, hideTileLabels, hideSettingsBtn, hideEditBtn, v);
        }
    }

    public record BackgroundBlur(
            boolean enabled,
            int blurPercent,
            int scrimOpacityPercent
    ) {
        public BackgroundBlur withEnabled(boolean v) {
            return new BackgroundBlur(v, blurPercent, scrimOpacityPercent);
        }
        public BackgroundBlur withBlurPercent(int v) {
            return new BackgroundBlur(enabled, Math.max(0, Math.min(200, v)), scrimOpacityPercent);
        }
        public BackgroundBlur withScrimOpacityPercent(int v) {
            return new BackgroundBlur(enabled, blurPercent, Math.max(0, Math.min(150, v)));
        }
    }

    static final LiquidGlass DEFAULT_LIQUID_GLASS = LiquidGlass.preset(
            LiquidGlass.STYLE_LIQUID, false, true, false, false);
    static final Extras DEFAULT_EXTRAS = new Extras(false, false, false, false, false, false);
    static final BackgroundBlur DEFAULT_BG_BLUR = new BackgroundBlur(false, 100, 100);

    private static volatile XposedService service;
    private static final Executor PUBLISHER = Executors.newSingleThreadExecutor();
    private static volatile String reloadResult = "not requested";
    private static final AtomicBoolean reloadRequested = new AtomicBoolean();
    private static final AtomicBoolean reloadInFlight = new AtomicBoolean();

    private PanelSettings() {}

    public static Appearance appearance(Context context) { return readAppearance(local(context)); }
    public static Appearance defaultAppearance() { return DEFAULT_APPEARANCE; }

    public static LiquidGlass liquidGlass(Context context) { return readLiquidGlass(local(context)); }
    public static LiquidGlass defaultLiquidGlass() { return DEFAULT_LIQUID_GLASS; }

    public static BackgroundBlur backgroundBlur(Context context) { return readBackgroundBlur(local(context)); }
    public static BackgroundBlur defaultBackgroundBlur() { return DEFAULT_BG_BLUR; }

    public static Extras extras(Context context) { return readExtras(local(context)); }
    public static Extras defaultExtras() { return DEFAULT_EXTRAS; }

    static BackgroundBlur readBackgroundBlur(SharedPreferences preferences) {
        String stored = preferences.getString(BG_BLUR, "");
        if (!stored.startsWith(BG_BLUR_FORMAT)) return DEFAULT_BG_BLUR;
        String[] f = stored.substring(BG_BLUR_FORMAT.length()).split(",");
        if (f.length < 3) return DEFAULT_BG_BLUR;
        try {
            boolean en = "1".equals(f[0]);
            int blur = Math.max(0, Math.min(200, Integer.parseInt(f[1])));
            int scrim = Math.max(0, Math.min(150, Integer.parseInt(f[2])));
            return new BackgroundBlur(en, blur, scrim);
        } catch (NumberFormatException ignored) {
            return DEFAULT_BG_BLUR;
        }
    }

    private static String serializeBackgroundBlur(BackgroundBlur b) {
        return BG_BLUR_FORMAT + (b.enabled() ? "1" : "0") + ',' + b.blurPercent() + ',' + b.scrimOpacityPercent();
    }

    public static boolean setBackgroundBlur(Context context, BackgroundBlur value) {
        if (!local(context).edit().putString(BG_BLUR, serializeBackgroundBlur(value)).commit()) return false;
        publishLater(context, false);
        return true;
    }

    public static boolean resetBackgroundBlur(Context context) {
        if (!local(context).edit().remove(BG_BLUR).commit()) return false;
        publishLater(context, false);
        return true;
    }

    static Extras readExtras(SharedPreferences preferences) {
        String stored = preferences.getString(EXTRAS, "");
        if (!stored.startsWith(EXTRAS_FORMAT)) return DEFAULT_EXTRAS;
        String[] f = stored.substring(EXTRAS_FORMAT.length()).split(",");
        if (f.length < 6) return DEFAULT_EXTRAS;
        return new Extras(
                "1".equals(f[0]),
                "1".equals(f[1]),
                "1".equals(f[2]),
                "1".equals(f[3]),
                "1".equals(f[4]),
                "1".equals(f[5]));
    }

    private static String serializeExtras(Extras e) {
        return EXTRAS_FORMAT
                + (e.sliderPercentage() ? "1" : "0") + ','
                + (e.clockSeconds() ? "1" : "0") + ','
                + (e.hideTileLabels() ? "1" : "0") + ','
                + (e.hideSettingsBtn() ? "1" : "0") + ','
                + (e.hideEditBtn() ? "1" : "0") + ','
                + (e.hideMoreBtn() ? "1" : "0");
    }

    public static boolean setExtras(Context context, Extras value) {
        if (!local(context).edit().putString(EXTRAS, serializeExtras(value)).commit()) return false;
        publishLater(context, false);
        return true;
    }

    static LiquidGlass readLiquidGlass(SharedPreferences preferences) {
        String stored = preferences.getString(LIQUID_GLASS, "");
        boolean isV3 = stored.startsWith(GLASS_FORMAT);
        boolean isV2 = !isV3 && stored.startsWith(GLASS_FORMAT_V2);
        boolean isV1 = !isV3 && !isV2 && stored.startsWith(GLASS_FORMAT_V1);
        if (!isV3 && !isV2 && !isV1) return DEFAULT_LIQUID_GLASS;
        int prefixLen = isV3 ? GLASS_FORMAT.length() : (isV2 ? GLASS_FORMAT_V2.length() : GLASS_FORMAT_V1.length());
        String[] f = stored.substring(prefixLen).split(",");
        if (f.length < 10) return DEFAULT_LIQUID_GLASS;
        try {
            boolean enabled = "1".equals(f[0]);
            int rawStyle = Integer.parseInt(f[1]);
            int style = isV1
                    ? switch (rawStyle) {
                        case 0 -> LiquidGlass.STYLE_CLEAR;
                        case 2 -> LiquidGlass.STYLE_FROSTED;
                        default -> LiquidGlass.STYLE_SOFT_LIGHT;
                    }
                    : Math.max(0, Math.min(LiquidGlass.STYLE_COUNT - 1, rawStyle));
            int blur = clamp100(Integer.parseInt(f[2]));
            int refraction = clamp100(Integer.parseInt(f[3]));
            int highlight = clamp100(Integer.parseInt(f[4]));
            int tint = clamp100(Integer.parseInt(f[5]));
            boolean dispersion = "1".equals(f[6]);
            boolean tilt = "1".equals(f[7]);
            boolean bottomBtns = "1".equals(f[8]);
            boolean bigMedia = "1".equals(f[9]);
            boolean keepWhite = f.length >= 11 && "1".equals(f[10]);

            boolean ccTiles = !isV3 || f.length < 12 || "1".equals(f[11]);
            boolean circular = !isV3 || f.length < 13 || "1".equals(f[12]);
            boolean autoDarken = !isV3 || f.length < 14 || "1".equals(f[13]);
            int darkenStr = (isV3 && f.length >= 15) ? clamp100(Integer.parseInt(f[14])) : 30;
            int activeTintOp = (isV3 && f.length >= 16) ? clamp100(Integer.parseInt(f[15])) : 68;
            boolean blackIcons = isV3 && f.length >= 17 && "1".equals(f[16]);
            boolean sliders = !isV3 || f.length < 18 || "1".equals(f[17]);
            boolean secondary = isV3 && f.length >= 19 && "1".equals(f[18]);

            boolean notifCards = !isV3 || f.length < 20 || "1".equals(f[19]);
            boolean notifHi = !isV3 || f.length < 21 || "1".equals(f[20]);
            int notifMaskRem = (isV3 && f.length >= 22) ? clamp100(Integer.parseInt(f[21])) : 40;
            boolean headsUp = !isV3 || f.length < 23 || "1".equals(f[22]);
            boolean iosNotif = isV3 && f.length >= 24 && "1".equals(f[23]);

            boolean fluidCloud = isV3 && f.length >= 25 && "1".equals(f[24]);
            boolean volGlass = !isV3 || f.length < 26 || "1".equals(f[25]);
            boolean volHi = !isV3 || f.length < 27 || "1".equals(f[26]);

            return new LiquidGlass(
                    enabled, style, blur, refraction, highlight, tint, dispersion, tilt,
                    bottomBtns, bigMedia, keepWhite,
                    ccTiles, circular, autoDarken, darkenStr, activeTintOp, blackIcons, sliders, secondary,
                    notifCards, notifHi, notifMaskRem, headsUp, iosNotif,
                    fluidCloud, volGlass, volHi);
        } catch (NumberFormatException invalid) {
            return DEFAULT_LIQUID_GLASS;
        }
    }

    private static int clamp100(int v) { return Math.max(0, Math.min(100, v)); }

    private static String serializeLiquidGlass(LiquidGlass g) {
        return GLASS_FORMAT
                + (g.enabled() ? "1" : "0") + ','
                + g.style() + ','
                + g.blurPercent() + ','
                + g.refractionPercent() + ','
                + g.highlightPercent() + ','
                + g.tintOpacityPercent() + ','
                + (g.dispersion() ? "1" : "0") + ','
                + (g.tiltReactive() ? "1" : "0") + ','
                + (g.bottomButtons() ? "1" : "0") + ','
                + (g.bigMediaArt() ? "1" : "0") + ','
                + (g.keepWhiteActive() ? "1" : "0") + ','
                + (g.ccTilesEnabled() ? "1" : "0") + ','
                + (g.circularTiles() ? "1" : "0") + ','
                + (g.autoDarkenLightBg() ? "1" : "0") + ','
                + g.darkenStrengthPercent() + ','
                + g.activeTintOpacityPercent() + ','
                + (g.blackIconsAndFont() ? "1" : "0") + ','
                + (g.slidersGlass() ? "1" : "0") + ','
                + (g.secondaryPanels() ? "1" : "0") + ','
                + (g.notifCardsGlass() ? "1" : "0") + ','
                + (g.notifHighlight() ? "1" : "0") + ','
                + g.notifGreyMaskRemovalPercent() + ','
                + (g.headsUpGlass() ? "1" : "0") + ','
                + (g.iosNotifStyle() ? "1" : "0") + ','
                + (g.fluidCloudGlass() ? "1" : "0") + ','
                + (g.volumePanelGlass() ? "1" : "0") + ','
                + (g.volumePanelHighlight() ? "1" : "0");
    }

    public static boolean setLiquidGlass(Context context, LiquidGlass value) {
        if (!local(context).edit().putString(LIQUID_GLASS, serializeLiquidGlass(value)).commit()) return false;
        publishLater(context, false);
        return true;
    }

    public static boolean resetLiquidGlass(Context context) {
        if (!local(context).edit().remove(LIQUID_GLASS).commit()) return false;
        publishLater(context, false);
        return true;
    }

    static Appearance readAppearance(SharedPreferences preferences) {
        String stored = preferences.getString(APPEARANCE, "");
        boolean radiusFormat = stored.startsWith(RADIUS_FORMAT);
        String[] fields = (radiusFormat ? stored.substring(RADIUS_FORMAT.length()) : stored).split(",");
        if (fields.length != 7 && (radiusFormat || fields.length != 9)) return DEFAULT_APPEARANCE;
        try {
            List<Integer> radii = new java.util.ArrayList<>(6);
            for (int i = 0; i < 6; i++) {
                int value = Integer.parseInt(fields[i]);
                radii.add(radiusFormat ? boundedRadius(value) : legacyRadius(value));
            }
            if (fields.length == 9 && "1".equals(fields[6])) {
                java.util.Collections.fill(radii, Math.max(0, legacyRadius(Integer.parseInt(fields[7]))));
            }
            return new Appearance(List.copyOf(radii),
                    Math.max(75, Math.min(150, Integer.parseInt(fields[fields.length - 1]))));
        } catch (NumberFormatException invalid) {
            return DEFAULT_APPEARANCE;
        }
    }

    private static int boundedRadius(int radius) { return radius < 0 ? -1 : Math.min(MAX_RADIUS, radius); }
    private static int legacyRadius(int value) { return value < 0 ? -1 : Math.min(90, value) * 10; }

    public static boolean setAppearance(Context context, Appearance appearance) {
        StringBuilder data = new StringBuilder(RADIUS_FORMAT);
        for (int radius : appearance.radii()) data.append(boundedRadius(radius)).append(',');
        data.append(appearance.iconPercent());
        if (!local(context).edit().putString(APPEARANCE, data.toString()).commit()) return false;
        publishLater(context, false);
        return true;
    }

    public static boolean resetAppearance(Context context) {
        if (!local(context).edit().remove(APPEARANCE).commit()) return false;
        publishLater(context, false);
        return true;
    }

    public static String lastReloadResult() { return reloadResult; }

    private static SharedPreferences local(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    public static boolean configured(Context context) {
        SharedPreferences preferences = local(context);
        if (preferences.contains(ENABLED)) return preferences.getBoolean(ENABLED, false);
        return !standaloneInstalled(context);
    }

    public static boolean standaloneInstalled(Context context) {
        try {
            context.getPackageManager().getPackageInfo("immo.controlcentre", PackageManager.PackageInfoFlags.of(0));
            return true;
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        }
    }

    public static boolean setConfigured(Context context, boolean enabled) {
        if (!local(context).edit().putBoolean(ENABLED, enabled).commit()) return false;
        publishLater(context, true);
        return true;
    }

    public static int configuredCascade(Context context) {
        return Math.max(0, Math.min(200, local(context).getInt(CASCADE, DEFAULT_CASCADE)));
    }

    public static boolean configuredWideFolders(Context context) {
        return local(context).getBoolean(WIDE_FOLDERS, false);
    }

    public static boolean setWideFolders(Context context, boolean enabled) {
        if (!local(context).edit().putBoolean(WIDE_FOLDERS, enabled).commit()) return false;
        publishLater(context, false);
        return true;
    }

    public static boolean setCascade(Context context, int value) {
        int bounded = Math.max(0, Math.min(200, value));
        if (!local(context).edit().putInt(CASCADE, bounded).commit()) return false;
        publishLater(context, false);
        return true;
    }

    public static void connect(Context context, XposedService connectedService) {
        service = connectedService;
        if (connectedService != null) publishLater(context, true);
    }

    private static void publishLater(Context context, boolean reload) {
        Context application = context.getApplicationContext();
        PUBLISHER.execute(() -> {
            publish(application);
            if (reload) reloadRequested.set(true);
            reloadIfUpdated();
        });
    }

    private static void reloadIfUpdated() {
        XposedService connected = service;
        if (connected == null || !reloadRequested.get() || !reloadInFlight.compareAndSet(false, true)) return;
        reloadRequested.set(false);
        CompletableFuture.runAsync(() -> {
            boolean submitted = false;
            reloadResult = "no running SystemUI target reported";
            try {
                for (HookedTarget target : connected.getRunningTargets()) {
                    if (!"com.android.systemui".equals(target.getProcessName())) continue;
                    reloadResult = "versionCode=" + target.getLoadedVersionCode() + ", state=" + target.getState();
                    if (target.getState() != HookedTarget.State.STALE
                            && target.getState() != HookedTarget.State.FAILED) continue;
                    reloadResult = "request sent for versionCode=" + target.getLoadedVersionCode();
                    connected.hotReloadModule(target, null, (finished, result) -> {
                        reloadResult = result.status() + (result.message() == null ? "" : ": " + result.message());
                        if (result.status() == HotReloadResult.Status.SUCCEEDED) {
                            Log.i(ControlCentreModule.TAG, "AstroResize reloaded in SystemUI");
                        } else {
                            Log.w(ControlCentreModule.TAG, "SystemUI hot reload: " + result.status()
                                    + " " + result.message());
                        }
                        finishReloadRequest();
                    });
                    submitted = true;
                    break;
                }
            } catch (RuntimeException error) {
                reloadResult = error.toString();
                Log.w(ControlCentreModule.TAG, "Unable to request SystemUI hot reload", error);
            } finally {
                if (!submitted) finishReloadRequest();
            }
        });
    }

    private static void finishReloadRequest() {
        reloadInFlight.set(false);
        reloadIfUpdated();
    }

    private static void publish(Context context) {
        XposedService connected = service;
        if (connected == null) return;
        try {
            SharedPreferences preferences = connected.getRemotePreferences(PREFERENCES);
            boolean enabled = configured(context);
            int cascade = configuredCascade(context);
            boolean wideFolders = configuredWideFolders(context);
            String appearance = local(context).getString(APPEARANCE, "");
            String glass = local(context).getString(LIQUID_GLASS, "");
            String extras = local(context).getString(EXTRAS, "");
            String bgBlur = local(context).getString(BG_BLUR, "");
            if (!preferences.contains(ENABLED) || preferences.getBoolean(ENABLED, false) != enabled
                    || preferences.getInt(CASCADE, DEFAULT_CASCADE) != cascade
                    || !appearance.equals(preferences.getString(APPEARANCE, ""))
                    || !glass.equals(preferences.getString(LIQUID_GLASS, ""))
                    || !extras.equals(preferences.getString(EXTRAS, ""))
                    || !bgBlur.equals(preferences.getString(BG_BLUR, ""))
                    || preferences.getBoolean(WIDE_FOLDERS, false) != wideFolders) {
                if (!preferences.edit().putBoolean(ENABLED, enabled).putInt(CASCADE, cascade)
                        .putString(APPEARANCE, appearance)
                        .putString(LIQUID_GLASS, glass)
                        .putString(EXTRAS, extras)
                        .putString(BG_BLUR, bgBlur)
                        .putBoolean(WIDE_FOLDERS, wideFolders).commit()) {
                    Log.w(ControlCentreModule.TAG, "Unable to publish grid settings to LSPosed");
                }
            }
        } catch (RuntimeException error) {
            Log.w(ControlCentreModule.TAG, "Unable to publish grid settings to LSPosed", error);
        }
    }
}

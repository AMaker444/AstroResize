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
    static final String NOTIF_STACK = "notif_group_stack";
    private static final String NOTIF_STACK_FORMAT = "s1,";
    private static final String RADIUS_FORMAT = "radius,";
    private static final String GLASS_FORMAT_V1 = "v1,";
    private static final String GLASS_FORMAT_V2 = "v2,";
    private static final String GLASS_FORMAT_V3 = "v3,";
    private static final String GLASS_FORMAT_V4 = "v4,";
    private static final String GLASS_FORMAT = "v5,";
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
            // Control Centre surface options
            boolean ccTilesEnabled,
            boolean circularTiles,
            boolean autoDarkenLightBg,
            int darkenStrengthPercent,
            int activeTintOpacityPercent,
            boolean blackIconsAndFont,
            boolean slidersGlass,
            boolean secondaryPanels,
            // System Notification surface options
            boolean notifCardsGlass,
            boolean notifHighlight,
            int notifGreyMaskRemovalPercent,
            boolean headsUpGlass,
            boolean iosNotifStyle,
            // Fluid Cloud & Volume Panel
            boolean fluidCloudGlass,
            boolean volumePanelGlass,
            boolean volumePanelHighlight,
            // V13 Rim / Edge Lighting
            boolean edgeLighting,
            // V13.2 Fine-Grained Glass & LiquidGlass Calibration
            boolean lowPerformanceMode,
            int rimWidthPercent,
            int saturationPercent,
            int brightnessOffset,
            int glassDimmingPercent,
            int glassWarmth,
            int glassContrast,
            int highlightAngleDeg
    ) {
        public static final int STYLE_SOFT_LIGHT = 0;
        public static final int STYLE_REFRACTION = 1;
        public static final int STYLE_LIQUID = 2;
        public static final int STYLE_CLEAR = 3;
        public static final int STYLE_FROSTED = 4;
        public static final int STYLE_EDGE_LIGHTING = 5;
        public static final int STYLE_WHITE_OVERLAY = STYLE_EDGE_LIGHTING;
        public static final int STYLE_COUI_GLASS = 6;
        public static final int STYLE_COUNT = 7;
        public static final int STYLE_SOFT = STYLE_SOFT_LIGHT;

        public boolean isLiquidGlassFamily() {
            return style == STYLE_LIQUID || style == STYLE_REFRACTION || style == STYLE_CLEAR;
        }

        public static LiquidGlass preset(int style, boolean enabled, boolean bottomButtons,
                                         boolean bigMediaArt, boolean keepWhiteActive) {
            int blur, ref, hi, tint;
            boolean disp;
            switch (style) {
                case STYLE_REFRACTION -> { blur = 40; ref = 92; hi = 88; tint = 24; disp = true; }
                case STYLE_LIQUID -> { blur = 30; ref = 96; hi = 92; tint = 18; disp = true; }
                case STYLE_CLEAR -> { blur = 14; ref = 80; hi = 88; tint = 12; disp = true; }
                case STYLE_FROSTED -> { blur = 84; ref = 26; hi = 52; tint = 60; disp = false; }
                case STYLE_EDGE_LIGHTING -> { blur = 0; ref = 0; hi = 82; tint = 36; disp = false; }
                case STYLE_COUI_GLASS -> { blur = 0; ref = 0; hi = 88; tint = 44; disp = false; }
                default -> { style = STYLE_SOFT_LIGHT; blur = 52; ref = 48; hi = 74; tint = 36; disp = false; }
            }
            boolean couiWhite = (style == STYLE_COUI_GLASS) || keepWhiteActive;
            return new LiquidGlass(
                    enabled, style, blur, ref, hi, tint, disp, false,
                    bottomButtons, bigMediaArt, couiWhite,
                    true, true, true, 30, 68, false, true, false,
                    true, true, 40, true, false,
                    false, true, true, true,
                    false, 100, 105, 0, 100, 0, 0, 0);
        }

        public static LiquidGlass preset(int style, boolean enabled, boolean bottomButtons, boolean bigMediaArt) {
            return preset(style, enabled, bottomButtons, bigMediaArt, false);
        }

        private LiquidGlass copy(
                boolean enabled, int style, int blurPercent, int refractionPercent,
                int highlightPercent, int tintOpacityPercent, boolean dispersion,
                boolean tiltReactive, boolean bottomButtons, boolean bigMediaArt,
                boolean keepWhiteActive, boolean ccTilesEnabled, boolean circularTiles,
                boolean autoDarkenLightBg, int darkenStrengthPercent, int activeTintOpacityPercent,
                boolean blackIconsAndFont, boolean slidersGlass, boolean secondaryPanels,
                boolean notifCardsGlass, boolean notifHighlight, int notifGreyMaskRemovalPercent,
                boolean headsUpGlass, boolean iosNotifStyle, boolean fluidCloudGlass,
                boolean volumePanelGlass, boolean volumePanelHighlight, boolean edgeLighting,
                boolean lowPerformanceMode, int rimWidthPercent, int saturationPercent,
                int brightnessOffset, int glassDimmingPercent, int glassWarmth,
                int glassContrast, int highlightAngleDeg) {
            return new LiquidGlass(
                    enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent,
                    dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting,
                    lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset,
                    glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }

        public LiquidGlass withStylePreset(int nextStyle) {
            int s = Math.max(0, Math.min(STYLE_COUNT - 1, nextStyle));
            int blur, ref, hi, tint;
            boolean disp;
            switch (s) {
                case STYLE_REFRACTION -> { blur = 40; ref = 92; hi = 88; tint = 24; disp = true; }
                case STYLE_LIQUID -> { blur = 30; ref = 96; hi = 92; tint = 18; disp = true; }
                case STYLE_CLEAR -> { blur = 14; ref = 80; hi = 88; tint = 12; disp = true; }
                case STYLE_FROSTED -> { blur = 84; ref = 26; hi = 52; tint = 60; disp = false; }
                case STYLE_EDGE_LIGHTING -> { blur = 0; ref = 0; hi = 82; tint = 36; disp = false; }
                case STYLE_COUI_GLASS -> { blur = 0; ref = 0; hi = 88; tint = 44; disp = false; }
                default -> { blur = 52; ref = 48; hi = 74; tint = 36; disp = false; }
            }
            boolean nextWhiteActive = (s == STYLE_COUI_GLASS) ? true : keepWhiteActive;
            return copy(enabled, s, blur, ref, hi, tint, disp, tiltReactive,
                    bottomButtons, bigMediaArt, nextWhiteActive,
                    ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent,
                    activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels,
                    notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle,
                    fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting,
                    lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset,
                    glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }

        public LiquidGlass withStyle(int v) {
            return copy(enabled, Math.max(0, Math.min(STYLE_COUNT - 1, v)), blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withEnabled(boolean v) {
            return copy(v, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withBlurPercent(int v) {
            return copy(enabled, style, clamp(v, 0, 100), refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withRefractionPercent(int v) {
            return copy(enabled, style, blurPercent, clamp(v, 0, 100), highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withHighlightPercent(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, clamp(v, 0, 100), tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withTintOpacityPercent(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, clamp(v, 0, 100), dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withDispersion(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, v, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withTiltReactive(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, v, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withBottomButtons(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, v, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withBigMediaArt(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, v, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withKeepWhiteActive(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, v, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withCcTilesEnabled(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, v, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withCircularTiles(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, v, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withAutoDarkenLightBg(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, v, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withDarkenStrengthPercent(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, clamp(v, 0, 100), activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withActiveTintOpacityPercent(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, clamp(v, 0, 100), blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withBlackIconsAndFont(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, v, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withSlidersGlass(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, v, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withSecondaryPanels(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, v, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withNotifCardsGlass(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, v, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withNotifHighlight(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, v, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withNotifGreyMaskRemovalPercent(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, clamp(v, 0, 100), headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withHeadsUpGlass(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, v, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withIosNotifStyle(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, v, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withFluidCloudGlass(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, v, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withVolumePanelGlass(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, v, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withVolumePanelHighlight(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, v, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withEdgeLighting(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, v, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withLowPerformanceMode(boolean v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, v, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withRimWidthPercent(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, clamp(v, 50, 200), saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withSaturationPercent(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, clamp(v, 50, 180), brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withBrightnessOffset(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, clamp(v, -50, 50), glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withGlassDimmingPercent(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, clamp(v, 0, 200), glassWarmth, glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withGlassWarmth(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, clamp(v, -50, 50), glassContrast, highlightAngleDeg);
        }
        public LiquidGlass withGlassContrast(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, clamp(v, -50, 50), highlightAngleDeg);
        }
        public LiquidGlass withHighlightAngleDeg(int v) {
            return copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, bottomButtons, bigMediaArt, keepWhiteActive, ccTilesEnabled, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, slidersGlass, secondaryPanels, notifCardsGlass, notifHighlight, notifGreyMaskRemovalPercent, headsUpGlass, iosNotifStyle, fluidCloudGlass, volumePanelGlass, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, clamp(v, 0, 360));
        }

        public LiquidGlass withApplyScope(int scopeIndex) {
            return switch (scopeIndex) {
                case 1 -> copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, true, bigMediaArt, keepWhiteActive, true, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, true, secondaryPanels, false, notifHighlight, notifGreyMaskRemovalPercent, false, iosNotifStyle, false, false, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
                case 2 -> copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, false, bigMediaArt, keepWhiteActive, false, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, false, secondaryPanels, true, notifHighlight, notifGreyMaskRemovalPercent, true, iosNotifStyle, false, false, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
                default -> copy(enabled, style, blurPercent, refractionPercent, highlightPercent, tintOpacityPercent, dispersion, tiltReactive, true, bigMediaArt, keepWhiteActive, true, circularTiles, autoDarkenLightBg, darkenStrengthPercent, activeTintOpacityPercent, blackIconsAndFont, true, secondaryPanels, true, notifHighlight, notifGreyMaskRemovalPercent, true, iosNotifStyle, true, true, volumePanelHighlight, edgeLighting, lowPerformanceMode, rimWidthPercent, saturationPercent, brightnessOffset, glassDimmingPercent, glassWarmth, glassContrast, highlightAngleDeg);
            };
        }

        public int applyScopeIndex() {
            boolean allCc = ccTilesEnabled && slidersGlass && bottomButtons;
            boolean allNotif = notifCardsGlass && headsUpGlass;
            if (allCc && allNotif && volumePanelGlass) return 0; // All supported surfaces
            if (allCc && !notifCardsGlass && !headsUpGlass && !volumePanelGlass && !fluidCloudGlass) return 1; // Control Centre only
            if (!ccTilesEnabled && !slidersGlass && allNotif && !volumePanelGlass && !fluidCloudGlass) return 2; // Notifications only
            return 3; // Custom
        }

        private static int clamp(int v, int lo, int hi) {
            return Math.max(lo, Math.min(hi, v));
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

    public record NotifStack(
            boolean enabled,
            boolean collapseMorph,
            boolean childBlur,
            int maxLayers,
            int veilPercent,
            int blurAlphaPercent,
            int lockScreenStyle,
            boolean clockContourGlow
    ) {
        public static final int LOCK_STYLE_NORMAL = 0;
        public static final int LOCK_STYLE_STACK = 1;
        public static final int LOCK_STYLE_CAPSULE = 2;

        public NotifStack withEnabled(boolean v) {
            return new NotifStack(v, collapseMorph, childBlur, maxLayers, veilPercent, blurAlphaPercent, lockScreenStyle, clockContourGlow);
        }
        public NotifStack withCollapseMorph(boolean v) {
            return new NotifStack(enabled, v, childBlur, maxLayers, veilPercent, blurAlphaPercent, lockScreenStyle, clockContourGlow);
        }
        public NotifStack withChildBlur(boolean v) {
            return new NotifStack(enabled, collapseMorph, v, maxLayers, veilPercent, blurAlphaPercent, lockScreenStyle, clockContourGlow);
        }
        public NotifStack withMaxLayers(int v) {
            return new NotifStack(enabled, collapseMorph, childBlur, Math.max(1, Math.min(3, v)), veilPercent, blurAlphaPercent, lockScreenStyle, clockContourGlow);
        }
        public NotifStack withVeilPercent(int v) {
            return new NotifStack(enabled, collapseMorph, childBlur, maxLayers, Math.max(0, Math.min(200, v)), blurAlphaPercent, lockScreenStyle, clockContourGlow);
        }
        public NotifStack withBlurAlphaPercent(int v) {
            return new NotifStack(enabled, collapseMorph, childBlur, maxLayers, veilPercent, Math.max(40, Math.min(100, v)), lockScreenStyle, clockContourGlow);
        }
        public NotifStack withLockScreenStyle(int v) {
            return new NotifStack(enabled, collapseMorph, childBlur, maxLayers, veilPercent, blurAlphaPercent, Math.max(0, Math.min(2, v)), clockContourGlow);
        }
        public NotifStack withClockContourGlow(boolean v) {
            return new NotifStack(enabled, collapseMorph, childBlur, maxLayers, veilPercent, blurAlphaPercent, lockScreenStyle, v);
        }
    }

    static final LiquidGlass DEFAULT_LIQUID_GLASS = LiquidGlass.preset(
            LiquidGlass.STYLE_LIQUID, false, true, false, false);
    static final Extras DEFAULT_EXTRAS = new Extras(false, false, false, false, false, false);
    static final BackgroundBlur DEFAULT_BG_BLUR = new BackgroundBlur(false, 100, 100);
    static final NotifStack DEFAULT_NOTIF_STACK = new NotifStack(false, true, true, 2, 100, 100, NotifStack.LOCK_STYLE_NORMAL, false);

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

    public static NotifStack notifStack(Context context) { return readNotifStack(local(context)); }
    public static NotifStack defaultNotifStack() { return DEFAULT_NOTIF_STACK; }

    static NotifStack readNotifStack(SharedPreferences preferences) {
        if (preferences == null) return DEFAULT_NOTIF_STACK;
        String stored = preferences.getString(NOTIF_STACK, "");
        if (!stored.startsWith(NOTIF_STACK_FORMAT)) return DEFAULT_NOTIF_STACK;
        String[] f = stored.substring(NOTIF_STACK_FORMAT.length()).split(",");
        if (f.length < 6) return DEFAULT_NOTIF_STACK;
        try {
            int lsStyle = f.length >= 7 ? Math.max(0, Math.min(2, Integer.parseInt(f[6]))) : NotifStack.LOCK_STYLE_NORMAL;
            boolean clockGlow = f.length >= 8 && "1".equals(f[7]);
            return new NotifStack(
                    "1".equals(f[0]),
                    "1".equals(f[1]),
                    "1".equals(f[2]),
                    Math.max(1, Math.min(3, Integer.parseInt(f[3]))),
                    Math.max(0, Math.min(200, Integer.parseInt(f[4]))),
                    Math.max(40, Math.min(100, Integer.parseInt(f[5]))),
                    lsStyle,
                    clockGlow);
        } catch (NumberFormatException ignored) {
            return DEFAULT_NOTIF_STACK;
        }
    }

    private static String serializeNotifStack(NotifStack s) {
        return NOTIF_STACK_FORMAT
                + (s.enabled() ? "1" : "0") + ','
                + (s.collapseMorph() ? "1" : "0") + ','
                + (s.childBlur() ? "1" : "0") + ','
                + s.maxLayers() + ','
                + s.veilPercent() + ','
                + s.blurAlphaPercent() + ','
                + s.lockScreenStyle() + ','
                + (s.clockContourGlow() ? "1" : "0");
    }

    public static boolean setNotifStack(Context context, NotifStack value) {
        if (!local(context).edit().putString(NOTIF_STACK, serializeNotifStack(value)).commit()) return false;
        publishLater(context, false);
        return true;
    }

    public static boolean resetNotifStack(Context context) {
        if (!local(context).edit().remove(NOTIF_STACK).commit()) return false;
        publishLater(context, false);
        return true;
    }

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
        boolean isV5 = stored.startsWith(GLASS_FORMAT);
        boolean isV4 = !isV5 && stored.startsWith(GLASS_FORMAT_V4);
        boolean isV3 = !isV5 && !isV4 && stored.startsWith(GLASS_FORMAT_V3);
        boolean isV2 = !isV5 && !isV4 && !isV3 && stored.startsWith(GLASS_FORMAT_V2);
        boolean isV1 = !isV5 && !isV4 && !isV3 && !isV2 && stored.startsWith(GLASS_FORMAT_V1);
        if (!isV5 && !isV4 && !isV3 && !isV2 && !isV1) return DEFAULT_LIQUID_GLASS;
        boolean hasV3Fields = isV5 || isV4 || isV3;
        boolean hasV4Fields = isV5 || isV4;
        int prefixLen = isV5 ? GLASS_FORMAT.length()
                : (isV4 ? GLASS_FORMAT_V4.length()
                : (isV3 ? GLASS_FORMAT_V3.length()
                : (isV2 ? GLASS_FORMAT_V2.length() : GLASS_FORMAT_V1.length())));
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

            boolean ccTiles = !hasV3Fields || f.length < 12 || "1".equals(f[11]);
            boolean circular = !hasV3Fields || f.length < 13 || "1".equals(f[12]);
            boolean autoDarken = !hasV3Fields || f.length < 14 || "1".equals(f[13]);
            int darkenStr = (hasV3Fields && f.length >= 15) ? clamp100(Integer.parseInt(f[14])) : 30;
            int activeTintOp = (hasV3Fields && f.length >= 16) ? clamp100(Integer.parseInt(f[15])) : 68;
            boolean blackIcons = hasV3Fields && f.length >= 17 && "1".equals(f[16]);
            boolean sliders = !hasV3Fields || f.length < 18 || "1".equals(f[17]);
            boolean secondary = hasV3Fields && f.length >= 19 && "1".equals(f[18]);

            boolean notifCards = !hasV3Fields || f.length < 20 || "1".equals(f[19]);
            boolean notifHi = !hasV3Fields || f.length < 21 || "1".equals(f[20]);
            int notifMaskRem = (hasV3Fields && f.length >= 22) ? clamp100(Integer.parseInt(f[21])) : 40;
            boolean headsUp = !hasV3Fields || f.length < 23 || "1".equals(f[22]);
            boolean iosNotif = hasV3Fields && f.length >= 24 && "1".equals(f[23]);

            boolean fluidCloud = hasV3Fields && f.length >= 25 && "1".equals(f[24]);
            boolean volGlass = !hasV3Fields || f.length < 26 || "1".equals(f[25]);
            boolean volHi = !hasV3Fields || f.length < 27 || "1".equals(f[26]);
            boolean edgeLight = !hasV4Fields || f.length < 28 || "1".equals(f[27]);

            boolean lowPerf = isV5 && f.length >= 29 && "1".equals(f[28]);
            int rimWidth = (isV5 && f.length >= 30) ? clampRange(Integer.parseInt(f[29]), 50, 200) : 100;
            int satPct = (isV5 && f.length >= 31) ? clampRange(Integer.parseInt(f[30]), 50, 180) : 105;
            int brightOff = (isV5 && f.length >= 32) ? clampRange(Integer.parseInt(f[31]), -50, 50) : 0;
            int dimPct = (isV5 && f.length >= 33) ? clampRange(Integer.parseInt(f[32]), 0, 200) : 100;
            int warmth = (isV5 && f.length >= 34) ? clampRange(Integer.parseInt(f[33]), -50, 50) : 0;
            int contrast = (isV5 && f.length >= 35) ? clampRange(Integer.parseInt(f[34]), -50, 50) : 0;
            int angleDeg = (isV5 && f.length >= 36) ? clampRange(Integer.parseInt(f[35]), 0, 360) : 0;

            return new LiquidGlass(
                    enabled, style, blur, refraction, highlight, tint, dispersion, tilt,
                    bottomBtns, bigMedia, keepWhite,
                    ccTiles, circular, autoDarken, darkenStr, activeTintOp, blackIcons, sliders, secondary,
                    notifCards, notifHi, notifMaskRem, headsUp, iosNotif,
                    fluidCloud, volGlass, volHi, edgeLight,
                    lowPerf, rimWidth, satPct, brightOff, dimPct, warmth, contrast, angleDeg);
        } catch (NumberFormatException invalid) {
            return DEFAULT_LIQUID_GLASS;
        }
    }

    private static int clamp100(int v) { return Math.max(0, Math.min(100, v)); }
    private static int clampRange(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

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
                + (g.volumePanelHighlight() ? "1" : "0") + ','
                + (g.edgeLighting() ? "1" : "0") + ','
                + (g.lowPerformanceMode() ? "1" : "0") + ','
                + g.rimWidthPercent() + ','
                + g.saturationPercent() + ','
                + g.brightnessOffset() + ','
                + g.glassDimmingPercent() + ','
                + g.glassWarmth() + ','
                + g.glassContrast() + ','
                + g.highlightAngleDeg();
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
            String notifStack = local(context).getString(NOTIF_STACK, "");
            if (!preferences.contains(ENABLED) || preferences.getBoolean(ENABLED, false) != enabled
                    || preferences.getInt(CASCADE, DEFAULT_CASCADE) != cascade
                    || !appearance.equals(preferences.getString(APPEARANCE, ""))
                    || !glass.equals(preferences.getString(LIQUID_GLASS, ""))
                    || !extras.equals(preferences.getString(EXTRAS, ""))
                    || !bgBlur.equals(preferences.getString(BG_BLUR, ""))
                    || !notifStack.equals(preferences.getString(NOTIF_STACK, ""))
                    || preferences.getBoolean(WIDE_FOLDERS, false) != wideFolders) {
                if (!preferences.edit().putBoolean(ENABLED, enabled).putInt(CASCADE, cascade)
                        .putString(APPEARANCE, appearance)
                        .putString(LIQUID_GLASS, glass)
                        .putString(EXTRAS, extras)
                        .putString(BG_BLUR, bgBlur)
                        .putString(NOTIF_STACK, notifStack)
                        .putBoolean(WIDE_FOLDERS, wideFolders).commit()) {
                    Log.w(ControlCentreModule.TAG, "Unable to publish grid settings to LSPosed");
                }
            }
        } catch (RuntimeException error) {
            Log.w(ControlCentreModule.TAG, "Unable to publish grid settings to LSPosed", error);
        }
    }
}

package immo.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import immo.controlcentre.PanelSettings;
import io.github.libxposed.service.XposedService;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public final class LauncherSettings {
    public static final String PREFERENCES = "launcher_settings";
    public static final String PACKAGE = "com.android.launcher";
    public static final String KEY_CONFIG = "launcher_config";
    private static final String FORMAT_V1 = "l1,";
    private static final String FORMAT_V2 = "l2,";
    private static final String FORMAT = "l3,";

    public static final int CORNER_MODE_SYSTEM = 0;
    public static final int CORNER_MODE_ICON = 1;
    public static final int CORNER_MODE_CUSTOM = 2;

    public record Config(
            boolean glassEnabled,
            int glassStyle,
            int glassBlurPercent,
            int glassRefractionPercent,
            int glassHighlightPercent,
            int glassTintPercent,
            boolean glassDispersion,
            boolean glassTilt,
            boolean glassDock,
            boolean glassFolders,
            boolean glassPopups,
            boolean forceDockBg,
            boolean forceDockBlur,
            int dockCornerDp,
            int dockOpacityPercent,
            boolean moreDesktopLayouts,
            int animLevel,
            boolean hideIconLabels,
            boolean hideWidgetLabels,
            boolean hideUpdateDot,
            boolean hideAppBadges,
            boolean freeFolderResize,
            boolean folderReturnHome,
            boolean hideFolderBg,
            boolean hideFolderIndicator,
            boolean unlimitedFolderName,
            int folderBlurCornerDp,
            boolean forceDisplayMemory,
            boolean hideClearButton,
            boolean disablePrevTaskAutoFocus,
            boolean dockShapeIos,
            int dockWidthMarginDp,
            boolean glassIcons,
            boolean glassDesktopCards,
            // V13.3 ONextBox 17 A17 Dock & Folder Size, Alignment & Per-Surface Glass
            int dockCornerMode,           // 0=System, 1=Match icon corners, 2=Custom dp
            int dockHeightDp,             // 56..116 dp (default 86)
            int dockVerticalOffsetDp,     // -28..+28 dp (default 0)
            int dockHorizontalPaddingDp,  // 0..32 dp (default 13)
            boolean folderFollowIconCorners,
            int folderPaddingDp,          // -8..+16 dp (default 0)
            int folderVerticalOffsetDp,   // -16..+16 dp (default 0)
            boolean blockFolderIndicatorTouch,
            boolean customFolderLayout,
            int folderColumns,            // 3..6 (default 4)
            int folderRows,               // 3..6 (default 4)
            int folderIconScalePercent,   // 75..125 (default 100)
            boolean separateDockFolderGlass,
            int dockGlassBlurPercent,     // 0..100 (default 34)
            int dockGlassTintPercent,     // 0..100 (default 24)
            int folderGlassBlurPercent,   // 0..100 (default 30)
            int folderGlassTintPercent    // 0..100 (default 22)
    ) {
        public PanelSettings.LiquidGlass toLiquidGlass() {
            return PanelSettings.LiquidGlass.preset(glassStyle, glassEnabled, false, false, false)
                    .withBlurPercent(glassBlurPercent)
                    .withRefractionPercent(glassRefractionPercent)
                    .withHighlightPercent(glassHighlightPercent)
                    .withTintOpacityPercent(glassTintPercent)
                    .withDispersion(glassDispersion)
                    .withTiltReactive(glassTilt);
        }

        public PanelSettings.LiquidGlass toDockLiquidGlass() {
            PanelSettings.LiquidGlass base = toLiquidGlass();
            if (!separateDockFolderGlass) return base;
            return base.withBlurPercent(dockGlassBlurPercent).withTintOpacityPercent(dockGlassTintPercent);
        }

        public PanelSettings.LiquidGlass toFolderLiquidGlass() {
            PanelSettings.LiquidGlass base = toLiquidGlass();
            if (!separateDockFolderGlass) return base;
            return base.withBlurPercent(folderGlassBlurPercent).withTintOpacityPercent(folderGlassTintPercent);
        }

        private Config copy(
                boolean gEn, int gSt, int gBl, int gRf, int gHi, int gTi, boolean gDi, boolean gTl,
                boolean gDk, boolean gFo, boolean gPo,
                boolean fBg, boolean fBl, int dkCr, int dkOp,
                boolean mLay, int aLvl, boolean hIc, boolean hWi, boolean hDot, boolean hBdg,
                boolean fFol, boolean fRet, boolean hFBg, boolean hFIn, boolean uFNm, int fBCr,
                boolean fMem, boolean hClr, boolean dAut,
                boolean dkIos, int dkMar, boolean gIc, boolean gCrd,
                int dkMode, int dkH, int dkVOff, int dkHPad,
                boolean foIconCr, int foPad, int foVOff, boolean blkInd,
                boolean cFoLay, int foCols, int foRows, int foIcSc,
                boolean sepGl, int dkBl, int dkTi, int foBl, int foTi) {
            return new Config(gEn, gSt, gBl, gRf, gHi, gTi, gDi, gTl, gDk, gFo, gPo,
                    fBg, fBl, dkCr, dkOp, mLay, aLvl, hIc, hWi, hDot, hBdg,
                    fFol, fRet, hFBg, hFIn, uFNm, fBCr, fMem, hClr, dAut,
                    dkIos, dkMar, gIc, gCrd,
                    dkMode, dkH, dkVOff, dkHPad,
                    foIconCr, foPad, foVOff, blkInd,
                    cFoLay, foCols, foRows, foIcSc,
                    sepGl, dkBl, dkTi, foBl, foTi);
        }

        public Config withGlassStylePreset(int style) {
            PanelSettings.LiquidGlass p = PanelSettings.LiquidGlass.preset(style, glassEnabled, false, false, false);
            return copy(glassEnabled, p.style(), p.blurPercent(), p.refractionPercent(), p.highlightPercent(),
                    p.tintOpacityPercent(), p.dispersion(), p.tiltReactive(),
                    glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent,
                    moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges,
                    freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp,
                    forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards,
                    dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp,
                    folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch,
                    customFolderLayout, folderColumns, folderRows, folderIconScalePercent,
                    separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent);
        }

        public Config withGlassEnabled(boolean v) { return copy(v, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassBlur(int v) { return copy(glassEnabled, glassStyle, clamp(v, 0, 100), glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassRefraction(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, clamp(v, 0, 100), glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassHighlight(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, clamp(v, 0, 100), glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassTint(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, clamp(v, 0, 100), glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassDispersion(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, v, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassTilt(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, v, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassDock(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, v, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassFolders(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, v, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassPopups(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, v, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withForceDockBg(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, v, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withForceDockBlur(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, v, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockCornerDp(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, v < 0 ? -1 : clamp(v, 0, 64), dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockOpacityPercent(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, clamp(v, 0, 100), moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withMoreDesktopLayouts(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, v, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withAnimLevel(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, v < 0 ? -1 : clamp(v, 0, 4), hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withHideIconLabels(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, v, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withHideWidgetLabels(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, v, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withHideUpdateDot(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, v, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withHideAppBadges(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, v, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFreeFolderResize(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, v, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderReturnHome(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, v, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withHideFolderBg(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, v, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withHideFolderIndicator(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, v, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withUnlimitedFolderName(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, v, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderBlurCornerDp(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, v < 0 ? -1 : clamp(v, 0, 64), forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withForceDisplayMemory(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, v, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withHideClearButton(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, v, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDisablePrevTaskAutoFocus(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, v, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockShapeIos(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, v, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockWidthMarginDp(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, clamp(v, 0, 48), glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassIcons(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, v, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withGlassDesktopCards(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, v, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockCornerMode(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, clamp(v, 0, 2), dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockHeightDp(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, clamp(v, 56, 116), dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockVerticalOffsetDp(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, clamp(v, -28, 28), dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockHorizontalPaddingDp(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, clamp(v, 0, 32), folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderFollowIconCorners(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, v, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderPaddingDp(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, clamp(v, -8, 16), folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderVerticalOffsetDp(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, clamp(v, -16, 16), blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withBlockFolderIndicatorTouch(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, v, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withCustomFolderLayout(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, v, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderColumns(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, clamp(v, 3, 6), folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderRows(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, clamp(v, 3, 6), folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderIconScalePercent(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, clamp(v, 75, 125), separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withSeparateDockFolderGlass(boolean v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, v, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockGlassBlurPercent(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, clamp(v, 0, 100), dockGlassTintPercent, folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withDockGlassTintPercent(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, clamp(v, 0, 100), folderGlassBlurPercent, folderGlassTintPercent); }
        public Config withFolderGlassBlurPercent(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, clamp(v, 0, 100), folderGlassTintPercent); }
        public Config withFolderGlassTintPercent(int v) { return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent, glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus, dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards, dockCornerMode, dockHeightDp, dockVerticalOffsetDp, dockHorizontalPaddingDp, folderFollowIconCorners, folderPaddingDp, folderVerticalOffsetDp, blockFolderIndicatorTouch, customFolderLayout, folderColumns, folderRows, folderIconScalePercent, separateDockFolderGlass, dockGlassBlurPercent, dockGlassTintPercent, folderGlassBlurPercent, clamp(v, 0, 100)); }

        private static int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
    }

    public static final Config DEFAULT = new Config(
            false, PanelSettings.LiquidGlass.STYLE_COUI_GLASS, 34, 92, 88, 36, false, false,
            true, true, false,
            false, false, 26, 100,
            false, -1, false, false, false, false,
            false, false, false, false, false, -1,
            false, false, false,
            true, 12, false, true,
            CORNER_MODE_SYSTEM, 86, 0, 13,
            false, 0, 0, false,
            false, 4, 4, 100,
            false, 34, 24, 30, 22);

    private static volatile XposedService service;
    private static final Executor PUBLISHER = Executors.newSingleThreadExecutor();

    private LauncherSettings() {}

    private static SharedPreferences local(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    public static Config read(Context context) { return read(local(context)); }

    public static Config read(SharedPreferences prefs) {
        if (prefs == null) return DEFAULT;
        String raw = prefs.getString(KEY_CONFIG, "");
        boolean v3 = raw.startsWith(FORMAT);
        boolean v2 = !v3 && raw.startsWith(FORMAT_V2);
        boolean v1 = !v3 && !v2 && raw.startsWith(FORMAT_V1);
        if (!v3 && !v2 && !v1) return DEFAULT;
        boolean hasV2 = v3 || v2;
        int prefixLen = v3 ? FORMAT.length() : (v2 ? FORMAT_V2.length() : FORMAT_V1.length());
        String[] f = raw.substring(prefixLen).split(",");
        if (f.length < 30) return DEFAULT;
        try {
            return new Config(
                    b(f[0]), i(f[1], 0, PanelSettings.LiquidGlass.STYLE_COUNT - 1), i(f[2], 0, 100), i(f[3], 0, 100), i(f[4], 0, 100), i(f[5], 0, 100),
                    b(f[6]), b(f[7]), b(f[8]), b(f[9]), b(f[10]),
                    b(f[11]), b(f[12]), i(f[13], -1, 64), i(f[14], 0, 100),
                    b(f[15]), i(f[16], -1, 4), b(f[17]), b(f[18]), b(f[19]), b(f[20]),
                    b(f[21]), b(f[22]), b(f[23]), b(f[24]), b(f[25]), i(f[26], -1, 64),
                    b(f[27]), b(f[28]), b(f[29]),
                    !hasV2 || f.length < 31 || b(f[30]),
                    (hasV2 && f.length >= 32) ? i(f[31], 0, 48) : 12,
                    hasV2 && f.length >= 33 && b(f[32]),
                    !hasV2 || f.length < 34 || b(f[33]),
                    (v3 && f.length >= 35) ? i(f[34], 0, 2) : CORNER_MODE_SYSTEM,
                    (v3 && f.length >= 36) ? i(f[35], 56, 116) : 86,
                    (v3 && f.length >= 37) ? i(f[36], -28, 28) : 0,
                    (v3 && f.length >= 38) ? i(f[37], 0, 32) : 13,
                    v3 && f.length >= 39 && b(f[38]),
                    (v3 && f.length >= 40) ? i(f[39], -8, 16) : 0,
                    (v3 && f.length >= 41) ? i(f[40], -16, 16) : 0,
                    v3 && f.length >= 42 && b(f[41]),
                    v3 && f.length >= 43 && b(f[42]),
                    (v3 && f.length >= 44) ? i(f[43], 3, 6) : 4,
                    (v3 && f.length >= 45) ? i(f[44], 3, 6) : 4,
                    (v3 && f.length >= 46) ? i(f[45], 75, 125) : 100,
                    v3 && f.length >= 47 && b(f[46]),
                    (v3 && f.length >= 48) ? i(f[47], 0, 100) : 34,
                    (v3 && f.length >= 49) ? i(f[48], 0, 100) : 24,
                    (v3 && f.length >= 50) ? i(f[49], 0, 100) : 30,
                    (v3 && f.length >= 51) ? i(f[50], 0, 100) : 22);
        } catch (NumberFormatException ignored) {
            return DEFAULT;
        }
    }

    private static boolean b(String s) { return "1".equals(s); }
    private static int i(String s, int min, int max) { return Math.max(min, Math.min(max, Integer.parseInt(s))); }

    private static String serialize(Config c) {
        StringBuilder sb = new StringBuilder(FORMAT);
        sb.append(c.glassEnabled() ? '1' : '0').append(',')
                .append(c.glassStyle()).append(',')
                .append(c.glassBlurPercent()).append(',')
                .append(c.glassRefractionPercent()).append(',')
                .append(c.glassHighlightPercent()).append(',')
                .append(c.glassTintPercent()).append(',')
                .append(c.glassDispersion() ? '1' : '0').append(',')
                .append(c.glassTilt() ? '1' : '0').append(',')
                .append(c.glassDock() ? '1' : '0').append(',')
                .append(c.glassFolders() ? '1' : '0').append(',')
                .append(c.glassPopups() ? '1' : '0').append(',')
                .append(c.forceDockBg() ? '1' : '0').append(',')
                .append(c.forceDockBlur() ? '1' : '0').append(',')
                .append(c.dockCornerDp()).append(',')
                .append(c.dockOpacityPercent()).append(',')
                .append(c.moreDesktopLayouts() ? '1' : '0').append(',')
                .append(c.animLevel()).append(',')
                .append(c.hideIconLabels() ? '1' : '0').append(',')
                .append(c.hideWidgetLabels() ? '1' : '0').append(',')
                .append(c.hideUpdateDot() ? '1' : '0').append(',')
                .append(c.hideAppBadges() ? '1' : '0').append(',')
                .append(c.freeFolderResize() ? '1' : '0').append(',')
                .append(c.folderReturnHome() ? '1' : '0').append(',')
                .append(c.hideFolderBg() ? '1' : '0').append(',')
                .append(c.hideFolderIndicator() ? '1' : '0').append(',')
                .append(c.unlimitedFolderName() ? '1' : '0').append(',')
                .append(c.folderBlurCornerDp()).append(',')
                .append(c.forceDisplayMemory() ? '1' : '0').append(',')
                .append(c.hideClearButton() ? '1' : '0').append(',')
                .append(c.disablePrevTaskAutoFocus() ? '1' : '0').append(',')
                .append(c.dockShapeIos() ? '1' : '0').append(',')
                .append(c.dockWidthMarginDp()).append(',')
                .append(c.glassIcons() ? '1' : '0').append(',')
                .append(c.glassDesktopCards() ? '1' : '0').append(',')
                .append(c.dockCornerMode()).append(',')
                .append(c.dockHeightDp()).append(',')
                .append(c.dockVerticalOffsetDp()).append(',')
                .append(c.dockHorizontalPaddingDp()).append(',')
                .append(c.folderFollowIconCorners() ? '1' : '0').append(',')
                .append(c.folderPaddingDp()).append(',')
                .append(c.folderVerticalOffsetDp()).append(',')
                .append(c.blockFolderIndicatorTouch() ? '1' : '0').append(',')
                .append(c.customFolderLayout() ? '1' : '0').append(',')
                .append(c.folderColumns()).append(',')
                .append(c.folderRows()).append(',')
                .append(c.folderIconScalePercent()).append(',')
                .append(c.separateDockFolderGlass() ? '1' : '0').append(',')
                .append(c.dockGlassBlurPercent()).append(',')
                .append(c.dockGlassTintPercent()).append(',')
                .append(c.folderGlassBlurPercent()).append(',')
                .append(c.folderGlassTintPercent());
        return sb.toString();
    }

    public static boolean write(Context context, Config config) {
        if (!local(context).edit().putString(KEY_CONFIG, serialize(config)).commit()) return false;
        publishLater(context);
        return true;
    }

    public static boolean reset(Context context) {
        if (!local(context).edit().remove(KEY_CONFIG).commit()) return false;
        publishLater(context);
        return true;
    }

    public static void connect(Context context, XposedService connectedService) {
        service = connectedService;
        if (connectedService != null) publishLater(context);
    }

    private static void publishLater(Context context) {
        Context app = context.getApplicationContext();
        PUBLISHER.execute(() -> {
            XposedService connected = service;
            if (connected == null) return;
            try {
                SharedPreferences remote = connected.getRemotePreferences(PREFERENCES);
                String data = local(app).getString(KEY_CONFIG, "");
                if (!data.equals(remote.getString(KEY_CONFIG, ""))) {
                    if (!remote.edit().putString(KEY_CONFIG, data).commit()) {
                        Log.w("AstroResize-Launcher", "Unable to publish launcher settings to LSPosed");
                    }
                }
            } catch (RuntimeException error) {
                Log.w("AstroResize-Launcher", "Unable to publish launcher settings", error);
            }
        });
    }
}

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
    private static final String FORMAT = "l2,";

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
            // V11 OShin Launcher additions
            boolean dockShapeIos,
            int dockWidthMarginDp,
            boolean glassIcons,
            boolean glassDesktopCards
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

        private Config copy(
                boolean gEn, int gSt, int gBl, int gRf, int gHi, int gTi, boolean gDi, boolean gTl,
                boolean gDk, boolean gFo, boolean gPo,
                boolean fBg, boolean fBl, int dkCr, int dkOp,
                boolean mLay, int aLvl, boolean hIc, boolean hWi, boolean hDot, boolean hBdg,
                boolean fFol, boolean fRet, boolean hFBg, boolean hFIn, boolean uFNm, int fBCr,
                boolean fMem, boolean hClr, boolean dAut,
                boolean dkIos, int dkMar, boolean gIc, boolean gCrd) {
            return new Config(gEn, gSt, gBl, gRf, gHi, gTi, gDi, gTl, gDk, gFo, gPo,
                    fBg, fBl, dkCr, dkOp, mLay, aLvl, hIc, hWi, hDot, hBdg,
                    fFol, fRet, hFBg, hFIn, uFNm, fBCr, fMem, hClr, dAut,
                    dkIos, dkMar, gIc, gCrd);
        }

        public Config withGlassStylePreset(int style) {
            PanelSettings.LiquidGlass p = PanelSettings.LiquidGlass.preset(style, glassEnabled, false, false, false);
            return copy(glassEnabled, p.style(), p.blurPercent(), p.refractionPercent(), p.highlightPercent(),
                    p.tintOpacityPercent(), p.dispersion(), p.tiltReactive(),
                    glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur, dockCornerDp, dockOpacityPercent,
                    moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels, hideUpdateDot, hideAppBadges,
                    freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator, unlimitedFolderName, folderBlurCornerDp,
                    forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassEnabled(boolean v) {
            return copy(v, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassBlur(int v) {
            return copy(glassEnabled, glassStyle, clamp(v, 0, 100), glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassRefraction(int v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, clamp(v, 0, 100), glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassHighlight(int v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, clamp(v, 0, 100), glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassTint(int v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, clamp(v, 0, 100),
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassDispersion(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    v, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassTilt(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, v, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassDock(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, v, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassFolders(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, v, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withGlassPopups(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, v, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withForceDockBg(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, v, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withForceDockBlur(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, v,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withDockCornerDp(int v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    clamp(v, -1, 48), dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withDockOpacityPercent(int v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, clamp(v, 0, 100), moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withMoreDesktopLayouts(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, v, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withAnimLevel(int v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, clamp(v, -1, 4), hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withHideIconLabels(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, v, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withHideWidgetLabels(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, v,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withHideUpdateDot(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    v, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withHideAppBadges(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, v, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withFreeFolderResize(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, v, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withFolderReturnHome(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, v, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withHideFolderBg(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, v, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withHideFolderIndicator(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, v,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withUnlimitedFolderName(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    v, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withFolderBlurCornerDp(int v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, clamp(v, -1, 48), forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withForceDisplayMemory(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, v, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withHideClearButton(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, v, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withDisablePrevTaskAutoFocus(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, v,
                    dockShapeIos, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withDockShapeIos(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    v, dockWidthMarginDp, glassIcons, glassDesktopCards);
        }

        public Config withDockWidthMarginDp(int v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, clamp(v, 0, 48), glassIcons, glassDesktopCards);
        }

        public Config withGlassIcons(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, v, glassDesktopCards);
        }

        public Config withGlassDesktopCards(boolean v) {
            return copy(glassEnabled, glassStyle, glassBlurPercent, glassRefractionPercent, glassHighlightPercent, glassTintPercent,
                    glassDispersion, glassTilt, glassDock, glassFolders, glassPopups, forceDockBg, forceDockBlur,
                    dockCornerDp, dockOpacityPercent, moreDesktopLayouts, animLevel, hideIconLabels, hideWidgetLabels,
                    hideUpdateDot, hideAppBadges, freeFolderResize, folderReturnHome, hideFolderBg, hideFolderIndicator,
                    unlimitedFolderName, folderBlurCornerDp, forceDisplayMemory, hideClearButton, disablePrevTaskAutoFocus,
                    dockShapeIos, dockWidthMarginDp, glassIcons, v);
        }

        private static int clamp(int v, int min, int max) {
            return Math.max(min, Math.min(max, v));
        }
    }

    public static final Config DEFAULT = new Config(
            false, PanelSettings.LiquidGlass.STYLE_LIQUID, 34, 96, 92, 22, true, true,
            true, true, true,
            false, false, -1, 100,
            false, -1, false, false, false, false,
            false, false, false, false, false, -1,
            false, false, false,
            true, 12, false, true);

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
        boolean v2 = raw.startsWith(FORMAT);
        boolean v1 = !v2 && raw.startsWith(FORMAT_V1);
        if (!v2 && !v1) return DEFAULT;
        String[] f = raw.substring((v2 ? FORMAT : FORMAT_V1).length()).split(",");
        if (f.length < 30) return DEFAULT;
        try {
            return new Config(
                    b(f[0]), i(f[1], 0, 4), i(f[2], 0, 100), i(f[3], 0, 100), i(f[4], 0, 100), i(f[5], 0, 100),
                    b(f[6]), b(f[7]), b(f[8]), b(f[9]), b(f[10]),
                    b(f[11]), b(f[12]), i(f[13], -1, 48), i(f[14], 0, 100),
                    b(f[15]), i(f[16], -1, 4), b(f[17]), b(f[18]), b(f[19]), b(f[20]),
                    b(f[21]), b(f[22]), b(f[23]), b(f[24]), b(f[25]), i(f[26], -1, 48),
                    b(f[27]), b(f[28]), b(f[29]),
                    !v2 || f.length < 31 || b(f[30]),
                    (v2 && f.length >= 32) ? i(f[31], 0, 48) : 12,
                    v2 && f.length >= 33 && b(f[32]),
                    !v2 || f.length < 34 || b(f[33]));
        } catch (NumberFormatException ignored) {
            return DEFAULT;
        }
    }

    private static boolean b(String s) { return "1".equals(s); }
    private static int i(String s, int min, int max) {
        return Math.max(min, Math.min(max, Integer.parseInt(s)));
    }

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
                .append(c.glassDesktopCards() ? '1' : '0');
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

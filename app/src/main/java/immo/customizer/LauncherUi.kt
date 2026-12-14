package immo.customizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import immo.controlcentre.PanelSettings
import immo.launcher.LauncherSettings
import astro.resize.R
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import kotlin.math.roundToInt

@Composable
private fun LauncherGlyph(resId: Int, size: Dp, tint: Color) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        modifier = Modifier.size(size),
        tint = tint,
    )
}

@Composable
internal fun LauncherSettingsContent(
    colors: SettingsColors,
    config: LauncherSettings.Config,
    restarting: Boolean,
    onChange: (LauncherSettings.Config) -> Unit,
    onCommit: () -> Unit,
    onImmediate: (LauncherSettings.Config) -> Unit,
    onRestartLauncher: () -> Unit,
    onReset: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.oshin_launcher_tab_dock),
        stringResource(R.string.oshin_launcher_tab_icons),
        stringResource(R.string.oshin_launcher_tab_cards),
        stringResource(R.string.oshin_launcher_tab_more),
    )

    OshinPillTabBar(
        tabs = tabs,
        selectedIndex = selectedTab,
        colors = colors,
        onSelect = { selectedTab = it },
    )

    AnimatedContent(
        targetState = selectedTab,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "oshinLauncherPreview",
    ) { tab ->
        OshinLauncherPreviewCard(config = config, tab = tab, accent = colors.accent)
    }

    when (selectedTab) {
        0 -> {
            SettingsGroup(colors) {
                SettingsToggle(
                    title = stringResource(R.string.launcher_glass_enable),
                    summary = stringResource(R.string.launcher_glass_enable_help),
                    checked = config.glassEnabled(),
                ) { onImmediate(config.withGlassEnabled(it)) }
            }

            SettingsGroup(colors, stringResource(R.string.oshin_tab_appearance)) {
                val launcherStyles = listOf(
                    PanelSettings.LiquidGlass.STYLE_COUI_GLASS,
                    PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING,
                    PanelSettings.LiquidGlass.STYLE_LIQUID,
                    PanelSettings.LiquidGlass.STYLE_SOFT_LIGHT,
                    PanelSettings.LiquidGlass.STYLE_REFRACTION,
                    PanelSettings.LiquidGlass.STYLE_CLEAR,
                    PanelSettings.LiquidGlass.STYLE_FROSTED,
                )
                CouiDropdownRow(
                    colors = colors,
                    title = stringResource(R.string.glass_style_label),
                    items = launcherStyles.map { glassStyleLabel(it) },
                    selectedIndex = launcherStyles.indexOf(config.glassStyle()).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        onImmediate(config.withGlassStylePreset(launcherStyles[idx]).withGlassEnabled(true))
                    },
                )
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.liquid_glass_dispersion),
                    summary = stringResource(R.string.liquid_glass_dispersion_help),
                    checked = config.glassDispersion(),
                ) { onImmediate(config.withGlassDispersion(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.liquid_glass_tilt),
                    summary = stringResource(R.string.liquid_glass_tilt_help),
                    checked = config.glassTilt(),
                ) { onImmediate(config.withGlassTilt(it)) }
            }

            SettingsGroup(colors, stringResource(R.string.launcher_dock_group)) {
                SettingsToggle(
                    title = stringResource(R.string.launcher_glass_dock),
                    summary = stringResource(R.string.launcher_glass_dock_help),
                    checked = config.glassDock(),
                ) { onImmediate(config.withGlassDock(it)) }
                SettingsDivider(colors)
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.dock_corner_mode_title), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    SegmentButton(
                        items = listOf(
                            stringResource(R.string.dock_corner_mode_system),
                            stringResource(R.string.dock_corner_mode_icon),
                            stringResource(R.string.dock_corner_mode_custom),
                        ),
                        selectedIndex = config.dockCornerMode().coerceIn(0, 2),
                        onSelectedIndexChange = { onImmediate(config.withDockCornerMode(it)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (config.dockCornerMode() == LauncherSettings.CORNER_MODE_CUSTOM) {
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.launcher_dock_corner),
                        value = "${config.dockCornerDp().coerceAtLeast(0)} dp",
                    )
                    Slider(
                        value = config.dockCornerDp().coerceIn(0, 64).toFloat(),
                        valueRange = 0f..64f,
                        onValueChange = { onChange(config.withDockCornerDp(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                }
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.dock_height_title),
                    value = "${config.dockHeightDp()} dp",
                )
                Slider(
                    value = config.dockHeightDp().toFloat(),
                    valueRange = 56f..116f,
                    onValueChange = { onChange(config.withDockHeightDp(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.oshin_dock_margin),
                    value = "${config.dockWidthMarginDp()} dp",
                )
                Slider(
                    value = config.dockWidthMarginDp().toFloat(),
                    valueRange = 0f..48f,
                    onValueChange = { onChange(config.withDockWidthMarginDp(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.dock_horizontal_pad_title),
                    value = "${config.dockHorizontalPaddingDp()} dp",
                )
                Slider(
                    value = config.dockHorizontalPaddingDp().toFloat(),
                    valueRange = 0f..32f,
                    onValueChange = { onChange(config.withDockHorizontalPaddingDp(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.dock_vertical_offset_title),
                    value = "${config.dockVerticalOffsetDp()} dp",
                )
                Slider(
                    value = config.dockVerticalOffsetDp().toFloat(),
                    valueRange = -28f..28f,
                    onValueChange = { onChange(config.withDockVerticalOffsetDp(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.dock_separate_glass_title),
                    summary = stringResource(R.string.dock_separate_glass_help),
                    checked = config.separateDockFolderGlass(),
                ) { onImmediate(config.withSeparateDockFolderGlass(it)) }
                if (config.separateDockFolderGlass()) {
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.dock_glass_blur_title),
                        value = "${config.dockGlassBlurPercent()}%",
                    )
                    Slider(
                        value = config.dockGlassBlurPercent().toFloat(),
                        valueRange = 0f..100f,
                        onValueChange = { onChange(config.withDockGlassBlurPercent(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.dock_glass_tint_title),
                        value = "${config.dockGlassTintPercent()}%",
                    )
                    Slider(
                        value = config.dockGlassTintPercent().toFloat(),
                        valueRange = 0f..100f,
                        onValueChange = { onChange(config.withDockGlassTintPercent(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_force_dock_bg),
                    summary = stringResource(R.string.launcher_force_dock_bg_help),
                    checked = config.forceDockBg(),
                ) { onImmediate(config.withForceDockBg(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_force_dock_blur),
                    summary = stringResource(R.string.launcher_force_dock_blur_help),
                    checked = config.forceDockBlur(),
                ) { onImmediate(config.withForceDockBlur(it)) }
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.launcher_dock_opacity),
                    value = stringResource(R.string.grid_scale_percent, config.dockOpacityPercent()),
                )
                Slider(
                    value = config.dockOpacityPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(config.withDockOpacityPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
            }
        }

        1 -> {
            SettingsGroup(colors, stringResource(R.string.launcher_folders_group)) {
                SettingsToggle(
                    title = stringResource(R.string.launcher_glass_folders),
                    summary = stringResource(R.string.launcher_glass_folders_help),
                    checked = config.glassFolders(),
                ) { onImmediate(config.withGlassFolders(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_launcher_glass_icons),
                    summary = stringResource(R.string.oshin_launcher_glass_icons_help),
                    checked = config.glassIcons(),
                ) { onImmediate(config.withGlassIcons(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_glass_popups),
                    summary = stringResource(R.string.launcher_glass_popups_help),
                    checked = config.glassPopups(),
                ) { onImmediate(config.withGlassPopups(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_free_folder),
                    summary = stringResource(R.string.launcher_free_folder_help),
                    checked = config.freeFolderResize(),
                ) { onImmediate(config.withFreeFolderResize(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_folder_return),
                    summary = stringResource(R.string.launcher_folder_return_help),
                    checked = config.folderReturnHome(),
                ) { onImmediate(config.withFolderReturnHome(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_hide_folder_bg),
                    summary = stringResource(R.string.launcher_hide_folder_bg_help),
                    checked = config.hideFolderBg(),
                ) { onImmediate(config.withHideFolderBg(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_hide_folder_indicator),
                    summary = stringResource(R.string.launcher_hide_folder_indicator_help),
                    checked = config.hideFolderIndicator(),
                ) { onImmediate(config.withHideFolderIndicator(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_unlimited_folder_name),
                    summary = stringResource(R.string.launcher_unlimited_folder_name_help),
                    checked = config.unlimitedFolderName(),
                ) { onImmediate(config.withUnlimitedFolderName(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.folder_follow_icon_corners_title),
                    summary = stringResource(R.string.folder_follow_icon_corners_help),
                    checked = config.folderFollowIconCorners(),
                ) { onImmediate(config.withFolderFollowIconCorners(it)) }
                if (!config.folderFollowIconCorners()) {
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.launcher_folder_blur_corner),
                        value = if (config.folderBlurCornerDp() < 0) stringResource(R.string.launcher_folder_match_dock)
                        else "${config.folderBlurCornerDp()} dp",
                    )
                    Slider(
                        value = config.folderBlurCornerDp().toFloat(),
                        valueRange = -1f..64f,
                        onValueChange = { onChange(config.withFolderBlurCornerDp(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                }
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.folder_padding_title),
                    value = "${config.folderPaddingDp()} dp",
                )
                Slider(
                    value = config.folderPaddingDp().toFloat(),
                    valueRange = -8f..16f,
                    onValueChange = { onChange(config.withFolderPaddingDp(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.folder_vertical_offset_title),
                    value = "${config.folderVerticalOffsetDp()} dp",
                )
                Slider(
                    value = config.folderVerticalOffsetDp().toFloat(),
                    valueRange = -16f..16f,
                    onValueChange = { onChange(config.withFolderVerticalOffsetDp(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                if (config.hideFolderIndicator()) {
                    SettingsDivider(colors)
                    SettingsToggle(
                        title = stringResource(R.string.folder_block_indicator_touch_title),
                        summary = stringResource(R.string.folder_block_indicator_touch_help),
                        checked = config.blockFolderIndicatorTouch(),
                    ) { onImmediate(config.withBlockFolderIndicatorTouch(it)) }
                }
                if (config.separateDockFolderGlass()) {
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.folder_glass_blur_title),
                        value = "${config.folderGlassBlurPercent()}%",
                    )
                    Slider(
                        value = config.folderGlassBlurPercent().toFloat(),
                        valueRange = 0f..100f,
                        onValueChange = { onChange(config.withFolderGlassBlurPercent(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.folder_glass_tint_title),
                        value = "${config.folderGlassTintPercent()}%",
                    )
                    Slider(
                        value = config.folderGlassTintPercent().toFloat(),
                        valueRange = 0f..100f,
                        onValueChange = { onChange(config.withFolderGlassTintPercent(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                }
            }

            SettingsGroup(colors, stringResource(R.string.launcher_desktop_group)) {
                SettingsToggle(
                    title = stringResource(R.string.launcher_hide_icon_labels),
                    summary = stringResource(R.string.launcher_hide_icon_labels_help),
                    checked = config.hideIconLabels(),
                ) { onImmediate(config.withHideIconLabels(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_hide_update_dot),
                    summary = stringResource(R.string.launcher_hide_update_dot_help),
                    checked = config.hideUpdateDot(),
                ) { onImmediate(config.withHideUpdateDot(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_hide_app_badges),
                    summary = stringResource(R.string.launcher_hide_app_badges_help),
                    checked = config.hideAppBadges(),
                ) { onImmediate(config.withHideAppBadges(it)) }
            }
        }

        2 -> {
            SettingsGroup(colors, stringResource(R.string.oshin_launcher_tab_cards)) {
                SettingsToggle(
                    title = stringResource(R.string.oshin_launcher_glass_cards),
                    summary = stringResource(R.string.oshin_launcher_glass_cards_help),
                    checked = config.glassDesktopCards(),
                ) { onImmediate(config.withGlassDesktopCards(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_hide_widget_labels),
                    summary = stringResource(R.string.launcher_hide_widget_labels_help),
                    checked = config.hideWidgetLabels(),
                ) { onImmediate(config.withHideWidgetLabels(it)) }
            }

            SettingsGroup(colors, stringResource(R.string.liquid_glass_tuning_group)) {
                SettingsRow(colors, stringResource(R.string.liquid_glass_blur),
                    value = stringResource(R.string.grid_scale_percent, config.glassBlurPercent()))
                Slider(
                    value = config.glassBlurPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(config.withGlassBlur(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(colors, stringResource(R.string.liquid_glass_refraction),
                    value = stringResource(R.string.grid_scale_percent, config.glassRefractionPercent()))
                Slider(
                    value = config.glassRefractionPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(config.withGlassRefraction(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(colors, stringResource(R.string.liquid_glass_highlight),
                    value = stringResource(R.string.grid_scale_percent, config.glassHighlightPercent()))
                Slider(
                    value = config.glassHighlightPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(config.withGlassHighlight(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(colors, stringResource(R.string.liquid_glass_tint),
                    value = stringResource(R.string.grid_scale_percent, config.glassTintPercent()))
                Slider(
                    value = config.glassTintPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(config.withGlassTint(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
            }
        }

        3 -> {
            SettingsGroup(colors, stringResource(R.string.launcher_desktop_group)) {
                SettingsToggle(
                    title = stringResource(R.string.launcher_more_layouts),
                    summary = stringResource(R.string.launcher_more_layouts_help),
                    checked = config.moreDesktopLayouts(),
                ) { onImmediate(config.withMoreDesktopLayouts(it)) }
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.launcher_anim_level),
                    summary = stringResource(R.string.launcher_anim_level_help),
                    value = if (config.animLevel() < 0) stringResource(R.string.grid_system_radius)
                    else config.animLevel().toString(),
                )
                Slider(
                    value = config.animLevel().toFloat(),
                    valueRange = -1f..4f,
                    steps = 4,
                    onValueChange = { onChange(config.withAnimLevel(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
            }

            SettingsGroup(colors, stringResource(R.string.launcher_recents_group)) {
                SettingsToggle(
                    title = stringResource(R.string.launcher_force_memory),
                    summary = stringResource(R.string.launcher_force_memory_help),
                    checked = config.forceDisplayMemory(),
                ) { onImmediate(config.withForceDisplayMemory(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_hide_clear_btn),
                    summary = stringResource(R.string.launcher_hide_clear_btn_help),
                    checked = config.hideClearButton(),
                ) { onImmediate(config.withHideClearButton(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.launcher_disable_autofocus),
                    summary = stringResource(R.string.launcher_disable_autofocus_help),
                    checked = config.disablePrevTaskAutoFocus(),
                ) { onImmediate(config.withDisablePrevTaskAutoFocus(it)) }
            }
        }
    }

    SettingsGroup(colors) {
        SettingsRow(
            colors = colors,
            title = stringResource(R.string.restart_launcher),
            summary = stringResource(if (restarting) R.string.restart_in_progress else R.string.restart_launcher_help),
            enabled = !restarting,
            onClick = onRestartLauncher,
        )
        SettingsDivider(colors)
        SettingsRow(
            colors = colors,
            title = stringResource(R.string.launcher_reset),
            onClick = onReset,
        )
    }
    SettingsNote(colors, stringResource(R.string.launcher_scope_hint))
}

@Composable
private fun OshinLauncherPreviewCard(
    config: LauncherSettings.Config,
    tab: Int,
    accent: Color,
) {
    val glass = config.toLiquidGlass()
    val dockGlassCfg = config.toDockLiquidGlass()
    val folderGlassCfg = config.toFolderLiquidGlass()
    val isCoui = config.glassStyle() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS
    val dockHeightPreview = (config.dockHeightDp() * 0.90f).coerceIn(58f, 92f).dp
    val dockRadius = when (config.dockCornerMode()) {
        LauncherSettings.CORNER_MODE_CUSTOM -> config.dockCornerDp().coerceIn(0, 40).dp
        LauncherSettings.CORNER_MODE_ICON -> 22.dp
        else -> if (isCoui) 26.dp else 32.dp
    }
    val dockSidePad = (config.dockWidthMarginDp() * 0.65f).coerceIn(0f, 28f).dp
    val folderRadius = when {
        config.folderBlurCornerDp() >= 0 -> config.folderBlurCornerDp().coerceIn(0, 54).dp
        config.folderFollowIconCorners() -> 22.dp
        else -> dockRadius
    }

    Box(Modifier.fillMaxWidth().height(268.dp).clip(SquircleShape(26.dp))) {
        PreviewRealWallpaper(
            resId = R.drawable.ios_wallpaper,
            blurDp = 3.dp,
            scrimAlpha = 0.28f,
        )

        Column(
            Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            when (tab) {
                0 -> {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FastAgslGlassCard(
                            glass = glass,
                            enabled = config.glassEnabled() && config.glassDesktopCards(),
                            shape = SquircleShape(24.dp),
                            cornerRadiusDp = 24.dp,
                            fallbackColor = Color(0xBB1E1F22),
                            modifier = Modifier.size(112.dp),
                        ) {
                            Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
                                Text("12", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.TopCenter))
                                Text("6", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomCenter))
                                Text("9", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterStart))
                                Text("3", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterEnd))
                                Text("01:38", color = Color.White.copy(alpha = 0.92f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        val folderGlass = config.glassEnabled() && config.glassFolders() && !config.hideFolderBg()
                        FastAgslGlassCard(
                            glass = folderGlassCfg,
                            enabled = folderGlass,
                            shape = SquircleShape(folderRadius),
                            cornerRadiusDp = folderRadius,
                            fallbackColor = if (config.hideFolderBg()) Color.Transparent else Color(0x9926282E),
                            modifier = Modifier.size(112.dp),
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(11.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Box(Modifier.size(41.dp).clip(SquircleShape(12.dp)).background(Color(0x99232428)), contentAlignment = Alignment.Center) {
                                        LauncherGlyph(R.drawable.ic_cc_wifi, 20.dp, Color.White)
                                    }
                                    Box(Modifier.size(41.dp).clip(SquircleShape(12.dp)).background(Color(0x99232428)), contentAlignment = Alignment.Center) {
                                        LauncherGlyph(R.drawable.ic_cc_cellular, 20.dp, Color.White)
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Box(Modifier.size(41.dp).clip(SquircleShape(12.dp)).background(Color(0x99232428)), contentAlignment = Alignment.Center) {
                                        LauncherGlyph(R.drawable.ic_cc_play, 18.dp, Color.White)
                                    }
                                    Box(Modifier.size(41.dp).clip(SquircleShape(12.dp)).background(Color(0x99232428)), contentAlignment = Alignment.Center) {
                                        LauncherGlyph(R.drawable.ic_cc_music_note, 19.dp, Color.White)
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FastAgslGlassCard(
                            glass = glass,
                            enabled = config.glassEnabled(),
                            shape = CircleShape,
                            cornerRadiusDp = 11.dp,
                            fallbackColor = Color(0x77202226),
                            modifier = Modifier.height(20.dp),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                repeat(5) { i ->
                                    Box(Modifier.size(4.5.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == 0) 0.96f else 0.42f)))
                                }
                            }
                        }

                        val dockGlass = config.glassEnabled() && config.glassDock()
                        FastAgslGlassCard(
                            glass = dockGlassCfg,
                            enabled = dockGlass,
                            shape = SquircleShape(dockRadius),
                            cornerRadiusDp = dockRadius,
                            fallbackColor = Color(0x8824262B).copy(alpha = (config.dockOpacityPercent() / 100f * 0.65f).coerceIn(0.08f, 0.72f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = dockSidePad)
                                .height(dockHeightPreview),
                        ) {
                            Row(
                                Modifier.fillMaxSize().padding(horizontal = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(
                                    R.drawable.ic_dock_phone to Color(0xCC282A2F),
                                    R.drawable.ic_dock_messages to Color(0xCC282A2F),
                                    R.drawable.ic_cc_camera to Color(0xCC282A2F),
                                    R.drawable.ic_dock_gallery to Color(0xCC282A2F),
                                ).forEach { (iconRes, bg) ->
                                    Box(
                                        Modifier.size(56.dp).clip(SquircleShape(16.dp)).background(bg)
                                            .then(if (config.glassEnabled() && config.glassIcons()) Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), SquircleShape(16.dp)) else Modifier),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LauncherGlyph(iconRes, 26.dp, Color.White)
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val folderGlass = config.glassEnabled() && config.glassFolders() && !config.hideFolderBg()
                        FastAgslGlassCard(
                            glass = folderGlassCfg,
                            enabled = folderGlass,
                            shape = SquircleShape(folderRadius),
                            cornerRadiusDp = folderRadius,
                            fallbackColor = if (config.hideFolderBg()) Color.Transparent else Color(0x9926282E),
                            modifier = Modifier.size(134.dp),
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(13.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Box(Modifier.size(48.dp).clip(SquircleShape(14.dp)).background(Color(0xA6232428)), contentAlignment = Alignment.Center) {
                                        LauncherGlyph(R.drawable.ic_cc_wifi, 22.dp, Color.White)
                                    }
                                    Box(Modifier.size(48.dp).clip(SquircleShape(14.dp)).background(Color(0xA6232428)), contentAlignment = Alignment.Center) {
                                        LauncherGlyph(R.drawable.ic_cc_cellular, 22.dp, Color.White)
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Box(Modifier.size(48.dp).clip(SquircleShape(14.dp)).background(Color(0xA6232428)), contentAlignment = Alignment.Center) {
                                        LauncherGlyph(R.drawable.ic_cc_play, 20.dp, Color.White)
                                    }
                                    Box(Modifier.size(48.dp).clip(SquircleShape(14.dp)).background(Color(0xA6232428)), contentAlignment = Alignment.Center) {
                                        LauncherGlyph(R.drawable.ic_cc_music_note, 22.dp, Color.White)
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                listOf(R.drawable.ic_cc_music_note to "Music", R.drawable.ic_dock_messages to "Chat").forEach { (iconRes, name) ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            Modifier.size(54.dp).clip(SquircleShape(16.dp)).background(Color(0xB825272C))
                                                .then(if (config.glassEnabled() && config.glassIcons()) Modifier.border(1.2.dp, Color.White.copy(alpha = 0.55f), SquircleShape(16.dp)) else Modifier),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            LauncherGlyph(iconRes, 24.dp, Color.White)
                                        }
                                        if (!config.hideIconLabels()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(name, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                listOf(R.drawable.ic_cc_airplane to "Telegram", R.drawable.ic_cc_camera to "Camera").forEach { (iconRes, name) ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            Modifier.size(54.dp).clip(SquircleShape(16.dp)).background(Color(0xB825272C))
                                                .then(if (config.glassEnabled() && config.glassIcons()) Modifier.border(1.2.dp, Color.White.copy(alpha = 0.55f), SquircleShape(16.dp)) else Modifier),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            LauncherGlyph(iconRes, 24.dp, Color.White)
                                        }
                                        if (!config.hideIconLabels()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(name, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                else -> {
                    Spacer(Modifier.height(24.dp))
                    val cardGlass = config.glassEnabled() && config.glassDesktopCards()
                    FastAgslGlassCard(
                        glass = glass,
                        enabled = cardGlass,
                        shape = SquircleShape(26.dp),
                        cornerRadiusDp = 26.dp,
                        rimOnly = !isCoui && glass.style() != PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING,
                        fallbackColor = Color(0xCC24262B),
                        modifier = Modifier.fillMaxWidth().height(132.dp).padding(horizontal = 6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("24° Clear", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                Text("COUI 17 Squircle · Contour Glow", color = Color.White.copy(alpha = 0.80f), fontSize = 12.sp)
                            }
                            LauncherGlyph(R.drawable.ic_cc_sun, 34.dp, Color(0xFFFFD84D))
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

package immo.customizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import immo.controlcentre.PanelSettings
import immo.launcher.LauncherSettings
import immo.yamada.R
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.blur
import io.github.suqi8.coui.kmp.blur.drawBackdrop
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import kotlin.math.roundToInt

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
        // -----------------------------------------------------------------
        // TAB 0: DOCK (Exact OShin screenshot layout!)
        // -----------------------------------------------------------------
        0 -> {
            SettingsGroup(colors) {
                SettingsToggle(
                    title = stringResource(R.string.launcher_glass_enable),
                    summary = stringResource(R.string.launcher_glass_enable_help),
                    checked = config.glassEnabled(),
                ) { onImmediate(config.withGlassEnabled(it)) }
            }

            SettingsGroup(colors, stringResource(R.string.oshin_tab_appearance)) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            PanelSettings.LiquidGlass.STYLE_SOFT_LIGHT,
                            PanelSettings.LiquidGlass.STYLE_REFRACTION,
                            PanelSettings.LiquidGlass.STYLE_LIQUID,
                        ).forEach { styleId ->
                            GlassThemeChip(
                                label = glassStyleLabel(styleId),
                                selected = config.glassStyle() == styleId,
                                colors = colors,
                                onClick = { onImmediate(config.withGlassStylePreset(styleId)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            PanelSettings.LiquidGlass.STYLE_CLEAR,
                            PanelSettings.LiquidGlass.STYLE_FROSTED,
                        ).forEach { styleId ->
                            GlassThemeChip(
                                label = glassStyleLabel(styleId),
                                selected = config.glassStyle() == styleId,
                                colors = colors,
                                onClick = { onImmediate(config.withGlassStylePreset(styleId)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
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
                    Text(stringResource(R.string.oshin_dock_shape), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(stringResource(R.string.oshin_dock_shape_help), color = colors.secondary, fontSize = 12.sp)
                    SegmentButton(
                        items = listOf(
                            stringResource(R.string.oshin_dock_shape_ios),
                            stringResource(R.string.oshin_dock_shape_custom),
                        ),
                        selectedIndex = if (config.dockShapeIos()) 0 else 1,
                        onSelectedIndexChange = { onImmediate(config.withDockShapeIos(it == 0)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!config.dockShapeIos()) {
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.oshin_dock_margin),
                        value = "${config.dockWidthMarginDp()} dp",
                    )
                    Slider(
                        value = config.dockWidthMarginDp().toFloat(),
                        valueRange = 0f..40f,
                        onValueChange = { onChange(config.withDockWidthMarginDp(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.launcher_dock_corner),
                        value = if (config.dockCornerDp() < 0) stringResource(R.string.grid_system_radius)
                        else "${config.dockCornerDp()} dp",
                    )
                    Slider(
                        value = config.dockCornerDp().toFloat(),
                        valueRange = -1f..48f,
                        onValueChange = { onChange(config.withDockCornerDp(it.roundToInt())) },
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

        // -----------------------------------------------------------------
        // TAB 1: ICONS & FOLDERS (Folders Liquid Glass + Glass Icons + Folder tweaks)
        // -----------------------------------------------------------------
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
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.launcher_folder_blur_corner),
                    value = if (config.folderBlurCornerDp() < 0) stringResource(R.string.grid_system_radius)
                    else "${config.folderBlurCornerDp()} dp",
                )
                Slider(
                    value = config.folderBlurCornerDp().toFloat(),
                    valueRange = -1f..48f,
                    onValueChange = { onChange(config.withFolderBlurCornerDp(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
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

        // -----------------------------------------------------------------
        // TAB 2: DESKTOP CARDS & GLASS TUNING
        // -----------------------------------------------------------------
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

        // -----------------------------------------------------------------
        // TAB 3: LAYOUT & RECENTS
        // -----------------------------------------------------------------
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
    val backdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val glass = config.toLiquidGlass()
    val blurPx = with(density) { (glass.blurPercent() / 100f * 16f).dp.toPx() }
    val rimAlpha = ((glass.highlightPercent() / 100f) * 0.90f).coerceIn(0.18f, 1f)
    val rimBrush = Brush.linearGradient(
        colors = if (glass.dispersion()) {
            listOf(
                Color.White.copy(alpha = rimAlpha),
                Color(0xFF7BE8FF).copy(alpha = rimAlpha * 0.50f),
                Color(0xFFFFA8E6).copy(alpha = rimAlpha * 0.45f),
                Color.White.copy(alpha = rimAlpha * 0.78f),
            )
        } else {
            listOf(Color.White.copy(alpha = rimAlpha), Color.White.copy(alpha = rimAlpha * 0.28f), Color.White.copy(alpha = rimAlpha * 0.72f))
        },
        start = Offset.Zero,
        end = Offset(420f, 180f),
    )

    val dockRadius = if (config.dockShapeIos()) 28.dp else (if (config.dockCornerDp() >= 0) config.dockCornerDp().coerceIn(8, 30).dp else 24.dp)
    val dockSidePad = if (config.dockShapeIos()) 14.dp else config.dockWidthMarginDp().coerceIn(0, 32).dp
    val folderRadius = if (config.folderBlurCornerDp() >= 0) config.folderBlurCornerDp().coerceIn(8, 26).dp else 20.dp

    Box(Modifier.fillMaxWidth().height(196.dp).clip(SquircleShape(26.dp))) {
        // Exact OShin Launcher coral-pink-mint diagonal wallpaper
        Box(Modifier.matchParentSize().layerBackdrop(backdrop)) {
            DiagonalStripeWallpaper(
                colors = listOf(Color(0xFFE07A8E), Color(0xFFF49EA3), Color(0xFF5CE2A8), Color(0xFFF6A266)),
            )
        }

        Column(
            Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top badge
            Box(
                Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.25f))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(stringResource(R.string.oshin_sample_bg), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }

            when (tab) {
                // Dock Preview (exact OShin screenshot: floating dots pill + glass pill dock with 4 rounded icons)
                0 -> {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Glass page indicator pill
                        PreviewGlassSurface(
                            backdrop = backdrop,
                            enabled = config.glassEnabled(),
                            blurPx = blurPx,
                            shape = CircleShape,
                            fillColor = Color.White.copy(alpha = 0.24f),
                            rimBrush = rimBrush,
                            rimEnabled = config.glassEnabled(),
                            modifier = Modifier.height(22.dp),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                repeat(4) { i ->
                                    Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == 0) 0.95f else 0.55f)))
                                }
                            }
                        }

                        // Glass Dock Pill
                        val dockGlass = config.glassEnabled() && config.glassDock()
                        PreviewGlassSurface(
                            backdrop = backdrop,
                            enabled = dockGlass,
                            blurPx = blurPx,
                            shape = RoundedCornerShape(dockRadius),
                            fillColor = if (dockGlass) Color.White.copy(alpha = (0.18f + config.glassTintPercent() / 240f).coerceIn(0.14f, 0.58f))
                            else Color.White.copy(alpha = (config.dockOpacityPercent() / 100f * 0.36f).coerceIn(0.06f, 0.55f)),
                            rimBrush = rimBrush,
                            rimEnabled = dockGlass,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = dockSidePad)
                                .height(68.dp),
                        ) {
                            Row(
                                Modifier.fillMaxSize().padding(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf("📷" to Color(0xFFF6F7FA), "⚙" to Color(0xFF8392A6), "📷" to Color(0xFFF6F7FA), "⚙" to Color(0xFF8392A6)).forEach { (sym, bg) ->
                                    Box(
                                        Modifier.size(44.dp).clip(SquircleShape(14.dp)).background(bg),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(sym, fontSize = 20.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Icons & Folders Preview (Glass 2x2 Folder + Glass Icons)
                1 -> {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val folderGlass = config.glassEnabled() && config.glassFolders() && !config.hideFolderBg()
                        PreviewGlassSurface(
                            backdrop = backdrop,
                            enabled = folderGlass,
                            blurPx = blurPx,
                            shape = RoundedCornerShape(folderRadius),
                            fillColor = when {
                                config.hideFolderBg() -> Color.Transparent
                                folderGlass -> Color.White.copy(alpha = 0.24f)
                                else -> Color.White.copy(alpha = 0.32f)
                            },
                            rimBrush = rimBrush,
                            rimEnabled = folderGlass,
                            modifier = Modifier.size(92.dp),
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(12.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Box(Modifier.size(28.dp).clip(SquircleShape(9.dp)).background(accent))
                                    Box(Modifier.size(28.dp).clip(SquircleShape(9.dp)).background(Color(0xFF28C864)))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Box(Modifier.size(28.dp).clip(SquircleShape(9.dp)).background(Color(0xFFFF922E)))
                                    Box(Modifier.size(28.dp).clip(SquircleShape(9.dp)).background(Color(0xFFA955FF)))
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            listOf("Camera" to Color(0xFF3E4A5C), "Photos" to Color(0xFFEC5C7B)).forEach { (name, col) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier.size(46.dp).clip(SquircleShape(14.dp)).background(col)
                                            .then(if (config.glassEnabled() && config.glassIcons()) Modifier.border(1.5.dp, rimBrush, SquircleShape(14.dp)) else Modifier),
                                    )
                                    if (!config.hideIconLabels()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(name, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }

                // Desktop Cards & Recents Preview
                else -> {
                    val cardGlass = config.glassEnabled() && config.glassDesktopCards()
                    PreviewGlassSurface(
                        backdrop = backdrop,
                        enabled = cardGlass,
                        blurPx = blurPx,
                        shape = RoundedCornerShape(24.dp),
                        fillColor = if (cardGlass) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.72f),
                        rimBrush = rimBrush,
                        rimEnabled = cardGlass,
                        modifier = Modifier.fillMaxWidth().height(98.dp).padding(horizontal = 8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("24° Sunny", color = if (cardGlass) Color.White else Color(0xFF17181A), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text("Desktop Card · Liquid Glass", color = if (cardGlass) Color.White.copy(alpha = 0.85f) else Color(0xFF555B66), fontSize = 12.sp)
                            }
                            Text("☀", fontSize = 32.sp)
                        }
                    }
                }
            }
        }
    }
}

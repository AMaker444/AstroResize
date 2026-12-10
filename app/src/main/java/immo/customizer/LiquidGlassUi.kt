package immo.customizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import immo.controlcentre.PanelSettings
import immo.yamada.R
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.blur
import io.github.suqi8.coui.kmp.blur.drawBackdrop
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import kotlin.math.roundToInt

@Composable
internal fun glassStyleLabel(style: Int): String = when (style) {
    PanelSettings.LiquidGlass.STYLE_SOFT_LIGHT -> stringResource(R.string.liquid_glass_style_soft_light)
    PanelSettings.LiquidGlass.STYLE_REFRACTION -> stringResource(R.string.liquid_glass_style_refraction)
    PanelSettings.LiquidGlass.STYLE_LIQUID -> stringResource(R.string.liquid_glass_style_liquid)
    PanelSettings.LiquidGlass.STYLE_CLEAR -> stringResource(R.string.liquid_glass_style_clear)
    PanelSettings.LiquidGlass.STYLE_FROSTED -> stringResource(R.string.liquid_glass_style_frosted)
    else -> stringResource(R.string.liquid_glass_style_liquid)
}

@Composable
internal fun OshinPillTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    colors: SettingsColors,
    onSelect: (Int) -> Unit,
) {
    val scroll = rememberScrollState()
    val trackBg = if (colors.dark) Color(0xFF19191B) else Color(0xFFE6E8EC)
    val pillBg = if (colors.dark) Color(0xFF3A3A3E) else Color.White
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(trackBg)
            .horizontalScroll(scroll)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (selected) pillBg else Color.Transparent)
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) colors.primary else colors.secondary,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun LiquidGlassSettingsContent(
    colors: SettingsColors,
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
    onChange: (PanelSettings.LiquidGlass) -> Unit,
    onCommit: () -> Unit,
    onImmediate: (PanelSettings.LiquidGlass) -> Unit,
    onBgBlurChange: (PanelSettings.BackgroundBlur) -> Unit,
    onBgBlurCommit: () -> Unit,
    onBgBlurImmediate: (PanelSettings.BackgroundBlur) -> Unit,
    onReset: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(1) } // Default to Control Center like OShin
    val tabs = listOf(
        stringResource(R.string.oshin_tab_appearance),
        stringResource(R.string.oshin_tab_control_center),
        stringResource(R.string.oshin_tab_notifications),
        stringResource(R.string.oshin_tab_fluid_cloud),
        stringResource(R.string.oshin_tab_volume_panel),
    )

    OshinPillTabBar(
        tabs = tabs,
        selectedIndex = selectedTab,
        colors = colors,
        onSelect = { selectedTab = it },
    )

    // Live OShin-style Sample Background Preview Card synced to active tab
    AnimatedContent(
        targetState = selectedTab,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        label = "oshinGlassPreview",
    ) { tab ->
        when (tab) {
            2 -> OshinNotificationPreviewCard(glass, bgBlur)
            3 -> OshinFluidCloudPreviewCard(glass)
            4 -> OshinVolumePanelPreviewCard(glass)
            else -> OshinControlCenterPreviewCard(glass, bgBlur, colors.accent)
        }
    }

    when (selectedTab) {
        // -----------------------------------------------------------------
        // TAB 0: APPEARANCE (Master toggle, 5 styles, optical sliders, synced BG blur)
        // -----------------------------------------------------------------
        0 -> {
            SettingsGroup(colors) {
                SettingsToggle(
                    title = stringResource(R.string.liquid_glass_enable),
                    summary = stringResource(R.string.liquid_glass_enable_help),
                    checked = glass.enabled(),
                ) { onImmediate(glass.withEnabled(it)) }
            }

            SettingsGroup(colors, stringResource(R.string.liquid_glass_style_group)) {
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
                                selected = glass.style() == styleId,
                                colors = colors,
                                onClick = { onImmediate(glass.withStylePreset(styleId)) },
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
                                selected = glass.style() == styleId,
                                colors = colors,
                                onClick = { onImmediate(glass.withStylePreset(styleId)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            SettingsGroup(colors, stringResource(R.string.liquid_glass_tuning_group)) {
                SettingsRow(colors, stringResource(R.string.liquid_glass_blur),
                    value = stringResource(R.string.grid_scale_percent, glass.blurPercent()))
                Slider(
                    value = glass.blurPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(glass.withBlurPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(colors, stringResource(R.string.liquid_glass_refraction),
                    value = stringResource(R.string.grid_scale_percent, glass.refractionPercent()))
                Slider(
                    value = glass.refractionPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(glass.withRefractionPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(colors, stringResource(R.string.liquid_glass_highlight),
                    value = stringResource(R.string.grid_scale_percent, glass.highlightPercent()))
                Slider(
                    value = glass.highlightPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(glass.withHighlightPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(colors, stringResource(R.string.liquid_glass_tint),
                    value = stringResource(R.string.grid_scale_percent, glass.tintOpacityPercent()))
                Slider(
                    value = glass.tintOpacityPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(glass.withTintOpacityPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.liquid_glass_dispersion),
                    summary = stringResource(R.string.liquid_glass_dispersion_help),
                    checked = glass.dispersion(),
                ) { onImmediate(glass.withDispersion(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.liquid_glass_tilt),
                    summary = stringResource(R.string.liquid_glass_tilt_help),
                    checked = glass.tiltReactive(),
                ) { onImmediate(glass.withTiltReactive(it)) }
            }

            SyncedBackgroundBlurCard(
                colors = colors,
                bgBlur = bgBlur,
                onBgBlurChange = onBgBlurChange,
                onBgBlurCommit = onBgBlurCommit,
                onBgBlurImmediate = onBgBlurImmediate,
            )

            SettingsGroup(colors) {
                SettingsRow(colors, stringResource(R.string.liquid_glass_reset), onClick = onReset)
            }
        }

        // -----------------------------------------------------------------
        // TAB 1: CONTROL CENTER (Exact OShin switches + Black Icons & Font!)
        // -----------------------------------------------------------------
        1 -> {
            SettingsGroup(colors) {
                SettingsToggle(
                    title = stringResource(R.string.liquid_glass_enable),
                    summary = stringResource(R.string.liquid_glass_enable_help),
                    checked = glass.enabled(),
                ) { onImmediate(glass.withEnabled(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_tiles_panels),
                    summary = stringResource(R.string.oshin_cc_tiles_panels_help),
                    checked = glass.ccTilesEnabled(),
                ) { onImmediate(glass.withCcTilesEnabled(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_circular_tiles),
                    summary = stringResource(R.string.oshin_cc_circular_tiles_help),
                    checked = glass.circularTiles(),
                ) { onImmediate(glass.withCircularTiles(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_black_ink),
                    summary = stringResource(R.string.oshin_cc_black_ink_help),
                    checked = glass.blackIconsAndFont(),
                ) { onImmediate(glass.withBlackIconsAndFont(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_auto_darken),
                    summary = stringResource(R.string.oshin_cc_auto_darken_help),
                    checked = glass.autoDarkenLightBg(),
                ) { onImmediate(glass.withAutoDarkenLightBg(it)) }
                if (glass.autoDarkenLightBg()) {
                    SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = stringResource(R.string.oshin_cc_darken_strength),
                        summary = stringResource(R.string.oshin_cc_darken_strength_help),
                        value = stringResource(R.string.grid_scale_percent, glass.darkenStrengthPercent()),
                    )
                    Slider(
                        value = glass.darkenStrengthPercent().toFloat(),
                        valueRange = 0f..100f,
                        onValueChange = { onChange(glass.withDarkenStrengthPercent(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                    )
                }
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.oshin_cc_active_tint_opacity),
                    summary = stringResource(R.string.oshin_cc_active_tint_opacity_help),
                    value = stringResource(R.string.grid_scale_percent, glass.activeTintOpacityPercent()),
                )
                Slider(
                    value = glass.activeTintOpacityPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(glass.withActiveTintOpacityPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_top_bottom_btns),
                    summary = stringResource(R.string.oshin_cc_top_bottom_btns_help),
                    checked = glass.bottomButtons(),
                ) { onImmediate(glass.withBottomButtons(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_sliders_glass),
                    summary = stringResource(R.string.oshin_cc_sliders_glass_help),
                    checked = glass.slidersGlass(),
                ) { onImmediate(glass.withSlidersGlass(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_secondary_panels),
                    summary = stringResource(R.string.oshin_cc_secondary_panels_help),
                    checked = glass.secondaryPanels(),
                ) { onImmediate(glass.withSecondaryPanels(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.liquid_glass_keep_white),
                    summary = stringResource(R.string.liquid_glass_keep_white_help),
                    checked = glass.keepWhiteActive(),
                ) { onImmediate(glass.withKeepWhiteActive(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.liquid_glass_big_media_art),
                    summary = stringResource(R.string.liquid_glass_big_media_art_help),
                    checked = glass.bigMediaArt(),
                ) { onImmediate(glass.withBigMediaArt(it)) }
            }
        }

        // -----------------------------------------------------------------
        // TAB 2: SYSTEM NOTIFICATION (Exact OShin Notification Cards + Synced BG)
        // -----------------------------------------------------------------
        2 -> {
            SettingsGroup(colors) {
                SettingsToggle(
                    title = stringResource(R.string.oshin_notif_cards_glass),
                    summary = stringResource(R.string.oshin_notif_cards_glass_help),
                    checked = glass.notifCardsGlass(),
                ) { onImmediate(glass.withNotifCardsGlass(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_notif_highlight),
                    summary = stringResource(R.string.oshin_notif_highlight_help),
                    checked = glass.notifHighlight(),
                ) { onImmediate(glass.withNotifHighlight(it)) }
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.oshin_notif_grey_mask),
                    summary = stringResource(R.string.oshin_notif_grey_mask_help),
                    value = stringResource(R.string.grid_scale_percent, glass.notifGreyMaskRemovalPercent()),
                )
                Slider(
                    value = glass.notifGreyMaskRemovalPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onChange(glass.withNotifGreyMaskRemovalPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_notif_headsup_glass),
                    summary = stringResource(R.string.oshin_notif_headsup_glass_help),
                    checked = glass.headsUpGlass(),
                ) { onImmediate(glass.withHeadsUpGlass(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_notif_ios_style),
                    summary = stringResource(R.string.oshin_notif_ios_style_help),
                    checked = glass.iosNotifStyle(),
                ) { onImmediate(glass.withIosNotifStyle(it)) }
            }

            SyncedBackgroundBlurCard(
                colors = colors,
                bgBlur = bgBlur,
                onBgBlurChange = onBgBlurChange,
                onBgBlurCommit = onBgBlurCommit,
                onBgBlurImmediate = onBgBlurImmediate,
            )
        }

        // -----------------------------------------------------------------
        // TAB 3: FLUID CLOUD / LIVE ALERT
        // -----------------------------------------------------------------
        3 -> {
            SettingsGroup(colors) {
                SettingsToggle(
                    title = stringResource(R.string.oshin_fluid_cloud_glass),
                    summary = stringResource(R.string.oshin_fluid_cloud_glass_help),
                    checked = glass.fluidCloudGlass(),
                ) { onImmediate(glass.withFluidCloudGlass(it)) }
            }
        }

        // -----------------------------------------------------------------
        // TAB 4: VOLUME PANEL (Exact OShin Volume Panel toggles)
        // -----------------------------------------------------------------
        4 -> {
            SettingsGroup(colors) {
                SettingsToggle(
                    title = stringResource(R.string.oshin_volume_glass),
                    summary = stringResource(R.string.oshin_volume_glass_help),
                    checked = glass.volumePanelGlass(),
                ) { onImmediate(glass.withVolumePanelGlass(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_volume_highlight),
                    summary = stringResource(R.string.oshin_volume_highlight_help),
                    checked = glass.volumePanelHighlight(),
                ) { onImmediate(glass.withVolumePanelHighlight(it)) }
            }
        }
    }
}

@Composable
private fun SyncedBackgroundBlurCard(
    colors: SettingsColors,
    bgBlur: PanelSettings.BackgroundBlur,
    onBgBlurChange: (PanelSettings.BackgroundBlur) -> Unit,
    onBgBlurCommit: () -> Unit,
    onBgBlurImmediate: (PanelSettings.BackgroundBlur) -> Unit,
) {
    SettingsGroup(colors, stringResource(R.string.cc_bg_blur_group)) {
        SettingsToggle(
            title = stringResource(R.string.cc_bg_blur_enable),
            summary = stringResource(R.string.oshin_bg_sync_help),
            checked = bgBlur.enabled(),
        ) { onBgBlurImmediate(bgBlur.withEnabled(it)) }
        if (bgBlur.enabled()) {
            SettingsDivider(colors)
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.cc_bg_blur_intensity),
                value = stringResource(R.string.grid_scale_percent, bgBlur.blurPercent()),
            )
            Slider(
                value = bgBlur.blurPercent().toFloat(),
                valueRange = 0f..200f,
                onValueChange = { onBgBlurChange(bgBlur.withBlurPercent(it.roundToInt())) },
                onValueChangeFinished = onBgBlurCommit,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
            )
            SettingsDivider(colors)
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.cc_bg_scrim_opacity),
                summary = stringResource(R.string.oshin_bg_sync_help),
                value = stringResource(R.string.grid_scale_percent, bgBlur.scrimOpacityPercent()),
            )
            Slider(
                value = bgBlur.scrimOpacityPercent().toFloat(),
                valueRange = 0f..150f,
                onValueChange = { onBgBlurChange(bgBlur.withScrimOpacityPercent(it.roundToInt())) },
                onValueChangeFinished = onBgBlurCommit,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
internal fun GlassThemeChip(
    label: String,
    selected: Boolean,
    colors: SettingsColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.accent else colors.canvas)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else colors.primary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

// =============================================================================
// OSHIN LIVE PREVIEW CARDS
// =============================================================================

@Composable
private fun SampleBgTag(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.28f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(
            text = stringResource(R.string.oshin_sample_bg),
            color = Color.White.copy(alpha = 0.90f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun makeGlassRimBrush(glass: PanelSettings.LiquidGlass, allowHighlight: Boolean = true): Brush {
    val rimAlpha = if (!allowHighlight) 0.22f
    else ((glass.highlightPercent() / 100f) * when (glass.style()) {
        PanelSettings.LiquidGlass.STYLE_LIQUID -> 0.94f
        PanelSettings.LiquidGlass.STYLE_CLEAR -> 0.90f
        PanelSettings.LiquidGlass.STYLE_REFRACTION -> 0.88f
        PanelSettings.LiquidGlass.STYLE_FROSTED -> 0.45f
        else -> 0.68f
    }).coerceIn(0.12f, 1f)
    return Brush.linearGradient(
        colors = if (glass.dispersion() && glass.style() != PanelSettings.LiquidGlass.STYLE_FROSTED) {
            listOf(
                Color.White.copy(alpha = rimAlpha),
                Color(0xFF7BE8FF).copy(alpha = rimAlpha * 0.56f),
                Color.White.copy(alpha = rimAlpha * 0.16f),
                Color(0xFFFFA8E6).copy(alpha = rimAlpha * 0.50f),
                Color.White.copy(alpha = rimAlpha * 0.78f),
            )
        } else {
            listOf(
                Color.White.copy(alpha = rimAlpha),
                Color.White.copy(alpha = rimAlpha * 0.16f),
                Color.White.copy(alpha = rimAlpha * 0.62f),
            )
        },
        start = Offset.Zero,
        end = Offset(320f, 320f),
    )
}

@Composable
private fun OshinControlCenterPreviewCard(
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
    accent: Color,
) {
    val backdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val blurPx = with(density) { (glass.blurPercent() / 100f * 16f).dp.toPx() }
    val rimBrush = makeGlassRimBrush(glass)
    val glassOn = glass.enabled() && glass.ccTilesEnabled()
    val slidersOn = glass.enabled() && glass.slidersGlass()
    val blackInk = glass.enabled() && glass.blackIconsAndFont()
    val inkColor = if (blackInk) Color(0xFF121418) else Color.White
    val subInk = if (blackInk) Color(0xB3121418) else Color.White.copy(alpha = 0.80f)

    val activeAlpha = (0.24f + 0.66f * (glass.activeTintOpacityPercent() / 100f)).coerceIn(0.18f, 0.92f)
    val activeFill = when {
        !glassOn -> accent
        glass.keepWhiteActive() -> Color(0xFFF2F6FF).copy(alpha = activeAlpha)
        else -> Color(0xFF399BFF).copy(alpha = activeAlpha)
    }
    val inactiveFill = when {
        !glassOn -> Color(0x99303642)
        glass.autoDarkenLightBg() && !blackInk -> Color(0xFF141822).copy(alpha = (0.14f + 0.42f * (glass.darkenStrengthPercent() / 100f)).coerceIn(0.14f, 0.68f))
        else -> Color.White.copy(alpha = (0.16f + 0.34f * (glass.tintOpacityPercent() / 100f)).coerceIn(0.12f, 0.56f))
    }
    val scrimOverlay = if (bgBlur.enabled()) (0.24f * (bgBlur.scrimOpacityPercent() / 100f)).coerceIn(0f, 0.62f) else 0.14f
    val smallShape = if (glass.circularTiles()) CircleShape else RoundedCornerShape(18.dp)

    Box(Modifier.fillMaxWidth().height(216.dp).clip(SquircleShape(26.dp))) {
        // Vibrant OShin gradient backdrop
        Box(
            Modifier.matchParentSize().layerBackdrop(backdrop).background(
                Brush.linearGradient(
                    listOf(Color(0xFF1D4F7A), Color(0xFF4742B8), Color(0xFF7B4BD9), Color(0xFF4F5A46)),
                    start = Offset(0f, 0f),
                    end = Offset(920f, 620f),
                ),
            ),
        ) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 52.dp).size(100.dp).clip(CircleShape).background(Color(0x889C62FF)))
            Box(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 10.dp).size(92.dp).clip(CircleShape).background(Color(0x8832D4FF)))
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = scrimOverlay)))
        }

        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            // Top bar: Sample bg + Date + 3 circular Edit/Settings/More glass buttons
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SampleBgTag()
                    Text("Wednesday 9 Dec", color = inkColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf("✎", "⚙", "⋮").forEach { sym ->
                        PreviewGlassSurface(
                            backdrop = backdrop,
                            enabled = glass.enabled() && glass.bottomButtons(),
                            blurPx = blurPx,
                            shape = CircleShape,
                            fillColor = Color(0xFF6B5BFF).copy(alpha = if (glass.enabled() && glass.bottomButtons()) 0.36f else 0.55f),
                            rimBrush = rimBrush,
                            rimEnabled = glass.enabled() && glass.bottomButtons(),
                            modifier = Modifier.size(30.dp),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(sym, color = inkColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Main Control Centre Grid: Left (2x1 WLAN + two 1x1 tiles) | Right (Brightness + Volume sliders)
            Row(Modifier.fillMaxWidth().weight(1f).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1.28f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    // 2x1 WLAN tile
                    PreviewGlassSurface(
                        backdrop = backdrop,
                        enabled = glassOn,
                        blurPx = blurPx,
                        shape = RoundedCornerShape(30.dp),
                        fillColor = activeFill,
                        rimBrush = rimBrush,
                        rimEnabled = glassOn,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.88f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Wi", color = Color(0xFF1D78D8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Column {
                                Text("WLAN", color = if (glassOn && glass.keepWhiteActive()) Color(0xFF121418) else inkColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("Connected", color = if (glassOn && glass.keepWhiteActive()) Color(0x99121418) else subInk, fontSize = 11.sp)
                            }
                        }
                    }

                    // Bottom two 1x1 tiles (Location + Auto-rotate)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PreviewGlassSurface(
                                backdrop = backdrop,
                                enabled = glassOn,
                                blurPx = blurPx,
                                shape = smallShape,
                                fillColor = Color(0xFFD6E4FA).copy(alpha = if (glassOn) 0.72f else 0.88f),
                                rimBrush = rimBrush,
                                rimEnabled = glassOn,
                                modifier = Modifier.size(54.dp),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("⌖", color = Color(0xFF1D6CE0), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text("Location", color = inkColor, fontSize = 10.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PreviewGlassSurface(
                                backdrop = backdrop,
                                enabled = glassOn,
                                blurPx = blurPx,
                                shape = smallShape,
                                fillColor = inactiveFill,
                                rimBrush = rimBrush,
                                rimEnabled = glassOn,
                                modifier = Modifier.size(54.dp),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("↻", color = inkColor, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Text("Auto-rotate", color = inkColor, fontSize = 10.sp)
                        }
                    }
                }

                // Two vertical OShin glass sliders (Brightness + Volume)
                Row(Modifier.weight(0.92f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("☀" to 0.58f, "🔊" to 0.48f).forEach { (sym, fillFrac) ->
                        PreviewGlassSurface(
                            backdrop = backdrop,
                            enabled = slidersOn,
                            blurPx = blurPx,
                            shape = RoundedCornerShape(24.dp),
                            fillColor = if (slidersOn) Color(0xFF5D46D8).copy(alpha = 0.34f) else Color(0x99343946),
                            rimBrush = rimBrush,
                            rimEnabled = slidersOn,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                Box(
                                    Modifier.align(Alignment.BottomCenter)
                                        .fillMaxWidth().fillMaxHeight(fillFrac)
                                        .background(Color.White.copy(alpha = if (slidersOn) 0.82f else 0.92f)),
                                )
                                Text(
                                    sym,
                                    color = Color(0xFF1D2028),
                                    fontSize = 18.sp,
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OshinNotificationPreviewCard(
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
) {
    val backdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val blurPx = with(density) { (glass.blurPercent() / 100f * 16f).dp.toPx() }
    val cardGlassOn = glass.enabled() && glass.notifCardsGlass()
    val rimBrush = makeGlassRimBrush(glass, allowHighlight = glass.notifHighlight())
    val maskKeep = (1f - glass.notifGreyMaskRemovalPercent() / 100f).coerceIn(0f, 1f)
    val cardCorner = if (glass.iosNotifStyle()) 24.dp else 18.dp
    val scrimOverlay = if (bgBlur.enabled()) (0.22f * (bgBlur.scrimOpacityPercent() / 100f)).coerceIn(0f, 0.62f) else 0.12f

    Box(Modifier.fillMaxWidth().height(206.dp).clip(SquircleShape(26.dp))) {
        Box(Modifier.matchParentSize().layerBackdrop(backdrop)) {
            DiagonalStripeWallpaper(
                colors = listOf(Color(0xFF33B8F2), Color(0xFF6B5DF8), Color(0xFF5F3DC4), Color(0xFF3E4E6E)),
            )
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = scrimOverlay)))
        }

        Column(
            Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SampleBgTag()
            repeat(2) { idx ->
                val cardFill = if (!cardGlassOn) {
                    Color(0xCC282D38)
                } else {
                    val base = Color.White.copy(alpha = (0.14f + 0.18f * (glass.tintOpacityPercent() / 100f)).coerceIn(0.10f, 0.42f))
                    if (idx == 0) base else Color(0xFF2B2F3B).copy(alpha = (0.16f + 0.44f * maskKeep).coerceIn(0.14f, 0.68f))
                }
                PreviewGlassSurface(
                    backdrop = backdrop,
                    enabled = cardGlassOn,
                    blurPx = blurPx,
                    shape = RoundedCornerShape(cardCorner),
                    fillColor = cardFill,
                    rimBrush = rimBrush,
                    rimEnabled = cardGlassOn,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("⚙", color = Color.White, fontSize = 18.sp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Settings · Now", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Notification content will appear here",
                                color = Color.White.copy(alpha = 0.80f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OshinFluidCloudPreviewCard(glass: PanelSettings.LiquidGlass) {
    val backdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val blurPx = with(density) { (glass.blurPercent() / 100f * 14f).dp.toPx() }
    val on = glass.enabled() && glass.fluidCloudGlass()
    val rimBrush = makeGlassRimBrush(glass)

    Box(Modifier.fillMaxWidth().height(176.dp).clip(SquircleShape(26.dp))) {
        Box(Modifier.matchParentSize().layerBackdrop(backdrop)) {
            DiagonalStripeWallpaper(
                colors = listOf(Color(0xFF1F6EE0), Color(0xFF8348E8), Color(0xFFE0599B), Color(0xFFFFA552)),
            )
        }
        SampleBgTag(Modifier.align(Alignment.TopStart).padding(14.dp))
        PreviewGlassSurface(
            backdrop = backdrop,
            enabled = on,
            blurPx = blurPx,
            shape = CircleShape,
            fillColor = if (on) Color(0xFF121622).copy(alpha = 0.44f) else Color(0xEE101216),
            rimBrush = rimBrush,
            rimEnabled = on,
            modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.76f).height(50.dp),
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF39C5FF)), contentAlignment = Alignment.Center) {
                        Text("♫", color = Color.White, fontSize = 13.sp)
                    }
                    Text("Fluid Cloud · Live Alert", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("02:14", color = Color.White.copy(alpha = 0.82f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun OshinVolumePanelPreviewCard(glass: PanelSettings.LiquidGlass) {
    val backdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val blurPx = with(density) { (glass.blurPercent() / 100f * 16f).dp.toPx() }
    val on = glass.enabled() && glass.volumePanelGlass()
    val rimBrush = makeGlassRimBrush(glass, allowHighlight = glass.volumePanelHighlight())

    Box(Modifier.fillMaxWidth().height(196.dp).clip(SquircleShape(26.dp))) {
        Box(Modifier.matchParentSize().layerBackdrop(backdrop)) {
            DiagonalStripeWallpaper(
                colors = listOf(Color(0xFF6B5DF8), Color(0xFFA95AE2), Color(0xFFD670B8), Color(0xFFFFD178)),
            )
        }
        SampleBgTag(Modifier.align(Alignment.TopStart).padding(14.dp))

        PreviewGlassSurface(
            backdrop = backdrop,
            enabled = on,
            blurPx = blurPx,
            shape = RoundedCornerShape(22.dp),
            fillColor = if (on) Color.White.copy(alpha = 0.22f) else Color(0xCC242832),
            rimBrush = rimBrush,
            rimEnabled = on,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 26.dp)
                .width(50.dp)
                .height(152.dp),
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth().fillMaxHeight(0.58f)
                        .background(Color.White.copy(alpha = if (on) 0.90f else 0.96f)),
                )
                Text(
                    "🔊",
                    color = Color(0xFF1A1D24),
                    fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                )
            }
        }
    }
}

@Composable
internal fun DiagonalStripeWallpaper(colors: List<Color>, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.linearGradient(
                colors = colors,
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )
        val step = 52.dp.toPx()
        var x = -size.height
        while (x < size.width + size.height) {
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = Offset(x, 0f),
                end = Offset(x + size.height * 0.72f, size.height),
                strokeWidth = 6.dp.toPx(),
            )
            x += step
        }
    }
}

@Composable
internal fun PreviewGlassSurface(
    backdrop: LayerBackdrop,
    enabled: Boolean,
    blurPx: Float,
    shape: Shape,
    fillColor: Color,
    rimBrush: Brush,
    rimEnabled: Boolean,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val blurred = if (enabled && blurPx > 0.5f) {
        modifier.clip(shape).drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { blur(blurPx) },
            highlight = { null },
        )
    } else {
        modifier.clip(shape)
    }
    Box(
        blurred
            .background(fillColor)
            .then(if (rimEnabled) Modifier.border(1.3.dp, rimBrush, shape) else Modifier),
    ) {
        content()
    }
}

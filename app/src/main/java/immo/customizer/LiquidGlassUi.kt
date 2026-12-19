package immo.customizer

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur as composeBlur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import immo.controlcentre.LiquidGlassEngine
import immo.controlcentre.PanelSettings
import astro.resize.R
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import kotlin.math.roundToInt

@Composable
internal fun glassStyleLabel(style: Int): String = when (style) {
    PanelSettings.LiquidGlass.STYLE_COUI_GLASS -> stringResource(R.string.liquid_glass_style_coui)
    PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING -> stringResource(R.string.liquid_glass_style_edge_lighting)
    PanelSettings.LiquidGlass.STYLE_SOFT_LIGHT -> stringResource(R.string.liquid_glass_style_soft_light)
    PanelSettings.LiquidGlass.STYLE_REFRACTION -> stringResource(R.string.liquid_glass_style_refraction)
    PanelSettings.LiquidGlass.STYLE_LIQUID -> stringResource(R.string.liquid_glass_style_liquid)
    PanelSettings.LiquidGlass.STYLE_CLEAR -> stringResource(R.string.liquid_glass_style_clear)
    PanelSettings.LiquidGlass.STYLE_FROSTED -> stringResource(R.string.liquid_glass_style_frosted)
    else -> stringResource(R.string.liquid_glass_style_coui)
}

@Composable
private fun applyScopeLabel(scopeIndex: Int): String = when (scopeIndex) {
    0 -> stringResource(R.string.glass_apply_all)
    1 -> stringResource(R.string.glass_apply_cc)
    2 -> stringResource(R.string.glass_apply_notif)
    else -> stringResource(R.string.glass_apply_custom)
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
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .couiPressScale(interactionSource = interaction, enabled = true)
                    .clip(CircleShape)
                    .background(if (selected) pillBg else Color.Transparent)
                    .clickable(interactionSource = interaction, indication = null) { onSelect(idx) }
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
private fun GlassSliderBlock(
    colors: SettingsColors,
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    canReset: Boolean,
    onReset: () -> Unit,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            color = colors.primary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = valueText,
                color = colors.secondary,
                fontSize = 13.sp,
            )
            if (canReset) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onReset),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_reset_inline),
                        contentDescription = stringResource(R.string.liquid_glass_reset),
                        modifier = Modifier.size(15.dp),
                        tint = colors.secondary,
                    )
                }
            }
        }
        Slider(
            value = value,
            valueRange = valueRange,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        )
    }
}

// =============================================================================
// PAGE 1: MAIN GLASS PAGE (Exact 1000043327 / 1000043335 Well-Organised Structure)
// =============================================================================
@Composable
internal fun GlassMainSettingsContent(
    colors: SettingsColors,
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
    onChange: (PanelSettings.LiquidGlass) -> Unit,
    onCommit: () -> Unit,
    onImmediate: (PanelSettings.LiquidGlass) -> Unit,
    onOpenLiquidGlassSettings: () -> Unit,
    onOpenLauncher: () -> Unit,
    onOpenControlCentreCorners: () -> Unit,
    onOpenNotifications: () -> Unit,
    onReset: () -> Unit,
) {
    var customScopeExpanded by rememberSaveable { mutableStateOf(glass.applyScopeIndex() == 3) }
    val glassStyleOrder = remember {
        listOf(
            PanelSettings.LiquidGlass.STYLE_COUI_GLASS,
            PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING,
            PanelSettings.LiquidGlass.STYLE_LIQUID,
            PanelSettings.LiquidGlass.STYLE_SOFT_LIGHT,
            PanelSettings.LiquidGlass.STYLE_REFRACTION,
            PanelSettings.LiquidGlass.STYLE_CLEAR,
            PanelSettings.LiquidGlass.STYLE_FROSTED,
        )
    }
    val glassStyleLabels = glassStyleOrder.map { glassStyleLabel(it) }
    val scopeLabels = listOf(
        applyScopeLabel(0),
        applyScopeLabel(1),
        applyScopeLabel(2),
        applyScopeLabel(3),
    )

    // Live device-accurate Control Centre preview
    OshinControlCenterPreviewCard(glass = glass, bgBlur = bgBlur)

    // BLOCK 1: Core Glass Controls + Conditional `LiquidGlass settings >`
    SettingsGroup(colors) {
        SettingsToggle(
            title = stringResource(R.string.glass_master_title),
            summary = stringResource(R.string.glass_master_help),
            checked = glass.enabled(),
        ) { onImmediate(glass.withEnabled(it)) }

        if (glass.enabled()) {
            SettingsDivider(colors)
            CouiDropdownRow(
                colors = colors,
                title = stringResource(R.string.glass_style_label),
                items = glassStyleLabels,
                selectedIndex = glassStyleOrder.indexOf(glass.style()).coerceAtLeast(0),
                onSelectedIndexChange = { idx ->
                    onImmediate(glass.withStylePreset(glassStyleOrder[idx]))
                },
            )
            SettingsDivider(colors)
            SettingsToggle(
                title = stringResource(R.string.glass_low_perf_title),
                summary = stringResource(R.string.glass_low_perf_help),
                checked = glass.lowPerformanceMode(),
            ) { onImmediate(glass.withLowPerformanceMode(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                title = stringResource(R.string.glass_rim_lighting_title),
                summary = stringResource(R.string.liquid_glass_edge_lighting_help),
                checked = glass.edgeLighting(),
            ) { onImmediate(glass.withEdgeLighting(it)) }

            // Conditional dedicated sub-page row when LiquidGlass family is active!
            if (glass.isLiquidGlassFamily()) {
                SettingsDivider(colors)
                SettingsRow(
                    colors = colors,
                    title = stringResource(R.string.liquid_glass_settings_entry),
                    summary = stringResource(R.string.liquid_glass_settings_entry_help),
                    onClick = onOpenLiquidGlassSettings,
                )
            }
        }
    }

    if (glass.enabled()) {
        // BLOCK 2: Apply to (Clean surface scope block)
        val scopeIdx = if (customScopeExpanded) 3 else glass.applyScopeIndex()
        SettingsGroup(colors, stringResource(R.string.glass_apply_to_group)) {
            CouiDropdownRow(
                colors = colors,
                title = stringResource(R.string.glass_apply_to_group),
                items = scopeLabels,
                selectedIndex = scopeIdx.coerceIn(0, 3),
                onSelectedIndexChange = { idx ->
                    if (idx == 3) {
                        customScopeExpanded = true
                    } else {
                        customScopeExpanded = false
                        onImmediate(glass.withApplyScope(idx))
                    }
                },
            )
            if (scopeIdx == 3) {
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_tiles_panels),
                    summary = stringResource(R.string.oshin_cc_tiles_panels_help),
                    checked = glass.ccTilesEnabled(),
                ) { onImmediate(glass.withCcTilesEnabled(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_sliders_glass),
                    summary = stringResource(R.string.oshin_cc_sliders_glass_help),
                    checked = glass.slidersGlass(),
                ) { onImmediate(glass.withSlidersGlass(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_cc_top_bottom_btns),
                    summary = stringResource(R.string.oshin_cc_top_bottom_btns_help),
                    checked = glass.bottomButtons(),
                ) { onImmediate(glass.withBottomButtons(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_notif_cards_glass),
                    summary = stringResource(R.string.oshin_notif_cards_glass_help),
                    checked = glass.notifCardsGlass(),
                ) { onImmediate(glass.withNotifCardsGlass(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_fluid_cloud_glass),
                    summary = stringResource(R.string.oshin_fluid_cloud_glass_help),
                    checked = glass.fluidCloudGlass(),
                ) { onImmediate(glass.withFluidCloudGlass(it)) }
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.oshin_volume_glass),
                    summary = stringResource(R.string.oshin_volume_glass_help),
                    checked = glass.volumePanelGlass(),
                ) { onImmediate(glass.withVolumePanelGlass(it)) }
            }
        }

        // BLOCK 3: Glass appearance (for LiquidGlass family, optical sliders live cleanly inside `LiquidGlass settings >`)
        val styleDefaults = remember(glass.style()) {
            PanelSettings.LiquidGlass.preset(glass.style(), true, true, false, false)
        }
        SettingsGroup(colors, stringResource(R.string.glass_appearance_group)) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.glass_active_tile_color_title),
                    color = colors.primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = stringResource(R.string.glass_active_tile_color_help),
                    color = colors.secondary,
                    fontSize = 12.sp,
                )
                SegmentButton(
                    items = listOf(
                        stringResource(R.string.glass_active_color_white),
                        stringResource(R.string.glass_active_color_system),
                    ),
                    selectedIndex = if (glass.keepWhiteActive()) 0 else 1,
                    onSelectedIndexChange = { idx ->
                        onImmediate(glass.withKeepWhiteActive(idx == 0))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SettingsDivider(colors)
            GlassSliderBlock(
                colors = colors,
                title = stringResource(R.string.oshin_cc_active_tint_opacity),
                valueText = "${glass.activeTintOpacityPercent()}%",
                value = glass.activeTintOpacityPercent().toFloat(),
                valueRange = 0f..100f,
                canReset = glass.activeTintOpacityPercent() != styleDefaults.activeTintOpacityPercent(),
                onReset = { onImmediate(glass.withActiveTintOpacityPercent(styleDefaults.activeTintOpacityPercent())) },
                onValueChange = { onChange(glass.withActiveTintOpacityPercent(it.roundToInt())) },
                onValueChangeFinished = onCommit,
            )

            if (!glass.isLiquidGlassFamily()) {
                SettingsDivider(colors)
                GlassSliderBlock(
                    colors = colors,
                    title = stringResource(R.string.glass_effect_strength),
                    valueText = "${glass.tintOpacityPercent()}%",
                    value = glass.tintOpacityPercent().toFloat(),
                    valueRange = 0f..100f,
                    canReset = glass.tintOpacityPercent() != styleDefaults.tintOpacityPercent(),
                    onReset = { onImmediate(glass.withTintOpacityPercent(styleDefaults.tintOpacityPercent())) },
                    onValueChange = { onChange(glass.withTintOpacityPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                )
                if (!LiquidGlassEngine.usesControlCentreBackdropOnly(glass)) {
                    SettingsDivider(colors)
                    GlassSliderBlock(
                        colors = colors,
                        title = stringResource(R.string.glass_blur_spread),
                        valueText = "${glass.blurPercent()}%",
                        value = glass.blurPercent().toFloat(),
                        valueRange = 0f..100f,
                        canReset = glass.blurPercent() != styleDefaults.blurPercent(),
                        onReset = { onImmediate(glass.withBlurPercent(styleDefaults.blurPercent())) },
                        onValueChange = { onChange(glass.withBlurPercent(it.roundToInt())) },
                        onValueChangeFinished = onCommit,
                    )
                }
                SettingsDivider(colors)
                GlassSliderBlock(
                    colors = colors,
                    title = stringResource(R.string.glass_rim_width),
                    valueText = "${glass.rimWidthPercent()}%",
                    value = glass.rimWidthPercent().toFloat(),
                    valueRange = 50f..200f,
                    canReset = glass.rimWidthPercent() != 100,
                    onReset = { onImmediate(glass.withRimWidthPercent(100)) },
                    onValueChange = { onChange(glass.withRimWidthPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                )
                SettingsDivider(colors)
                GlassSliderBlock(
                    colors = colors,
                    title = stringResource(R.string.glass_rim_highlight),
                    valueText = "${glass.highlightPercent()}%",
                    value = glass.highlightPercent().toFloat(),
                    valueRange = 0f..100f,
                    canReset = glass.highlightPercent() != styleDefaults.highlightPercent(),
                    onReset = { onImmediate(glass.withHighlightPercent(styleDefaults.highlightPercent())) },
                    onValueChange = { onChange(glass.withHighlightPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                )
                SettingsDivider(colors)
                GlassSliderBlock(
                    colors = colors,
                    title = stringResource(R.string.glass_brightness_offset),
                    valueText = "${glass.brightnessOffset()}%",
                    value = glass.brightnessOffset().toFloat(),
                    valueRange = -50f..50f,
                    canReset = glass.brightnessOffset() != 0,
                    onReset = { onImmediate(glass.withBrightnessOffset(0)) },
                    onValueChange = { onChange(glass.withBrightnessOffset(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                )
                SettingsDivider(colors)
                GlassSliderBlock(
                    colors = colors,
                    title = stringResource(R.string.glass_dimming),
                    valueText = "${glass.glassDimmingPercent()}%",
                    value = glass.glassDimmingPercent().toFloat(),
                    valueRange = 0f..200f,
                    canReset = glass.glassDimmingPercent() != 100,
                    onReset = { onImmediate(glass.withGlassDimmingPercent(100)) },
                    onValueChange = { onChange(glass.withGlassDimmingPercent(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                )
                SettingsDivider(colors)
                GlassSliderBlock(
                    colors = colors,
                    title = stringResource(R.string.glass_warmth),
                    valueText = "${glass.glassWarmth()}%",
                    value = glass.glassWarmth().toFloat(),
                    valueRange = -50f..50f,
                    canReset = glass.glassWarmth() != 0,
                    onReset = { onImmediate(glass.withGlassWarmth(0)) },
                    onValueChange = { onChange(glass.withGlassWarmth(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                )
                SettingsDivider(colors)
                GlassSliderBlock(
                    colors = colors,
                    title = stringResource(R.string.glass_contrast),
                    valueText = "${glass.glassContrast()}%",
                    value = glass.glassContrast().toFloat(),
                    valueRange = -50f..50f,
                    canReset = glass.glassContrast() != 0,
                    onReset = { onImmediate(glass.withGlassContrast(0)) },
                    onValueChange = { onChange(glass.withGlassContrast(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                )
                SettingsDivider(colors)
                GlassSliderBlock(
                    colors = colors,
                    title = stringResource(R.string.glass_highlight_direction),
                    valueText = "${glass.highlightAngleDeg()}°",
                    value = glass.highlightAngleDeg().toFloat(),
                    valueRange = 0f..360f,
                    canReset = glass.highlightAngleDeg() != 0,
                    onReset = { onImmediate(glass.withHighlightAngleDeg(0)) },
                    onValueChange = { onChange(glass.withHighlightAngleDeg(it.roundToInt())) },
                    onValueChangeFinished = onCommit,
                )
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.glass_tilt_sensitive),
                    summary = stringResource(R.string.liquid_glass_tilt_help),
                    checked = glass.tiltReactive(),
                    enabled = glass.edgeLighting() && !glass.lowPerformanceMode(),
                ) { onImmediate(glass.withTiltReactive(it)) }
            }
        }
    }

    // BLOCK 4: You might be looking for (Quick related shortcuts — exact 1000043335.jpg!)
    SettingsGroup(colors, stringResource(R.string.glass_related_group)) {
        SettingsRow(
            colors = colors,
            title = stringResource(R.string.glass_related_dock),
            onClick = onOpenLauncher,
        )
        SettingsDivider(colors)
        SettingsRow(
            colors = colors,
            title = stringResource(R.string.glass_related_cc_corners),
            onClick = onOpenControlCentreCorners,
        )
        SettingsDivider(colors)
        SettingsRow(
            colors = colors,
            title = stringResource(R.string.glass_related_notifications),
            onClick = onOpenNotifications,
        )
        SettingsDivider(colors)
        SettingsRow(
            colors = colors,
            title = stringResource(R.string.liquid_glass_reset),
            onClick = onReset,
        )
    }

}

// =============================================================================
// PAGE 2: DEDICATED `LiquidGlass settings` SUB-PAGE (ONLY LiquidGlass tuning!)
// =============================================================================
@Composable
internal fun LiquidGlassSubPageContent(
    colors: SettingsColors,
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
    onChange: (PanelSettings.LiquidGlass) -> Unit,
    onCommit: () -> Unit,
    onImmediate: (PanelSettings.LiquidGlass) -> Unit,
    onReset: () -> Unit,
) {
    val styleDefaults = remember(glass.style()) {
        PanelSettings.LiquidGlass.preset(glass.style(), true, true, false, false)
    }

    OshinControlCenterPreviewCard(glass = glass, bgBlur = bgBlur)

    // Block 1: Optical Refraction & Blur
    SettingsGroup(colors, stringResource(R.string.lg_section_optics)) {
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_effect_strength),
            valueText = "${glass.tintOpacityPercent()}%",
            value = glass.tintOpacityPercent().toFloat(),
            valueRange = 0f..100f,
            canReset = glass.tintOpacityPercent() != styleDefaults.tintOpacityPercent(),
            onReset = { onImmediate(glass.withTintOpacityPercent(styleDefaults.tintOpacityPercent())) },
            onValueChange = { onChange(glass.withTintOpacityPercent(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_blur_spread),
            valueText = "${glass.blurPercent()}%",
            value = glass.blurPercent().toFloat(),
            valueRange = 0f..100f,
            canReset = glass.blurPercent() != styleDefaults.blurPercent(),
            onReset = { onImmediate(glass.withBlurPercent(styleDefaults.blurPercent())) },
            onValueChange = { onChange(glass.withBlurPercent(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.liquid_glass_refraction),
            valueText = "${glass.refractionPercent()}%",
            value = glass.refractionPercent().toFloat(),
            valueRange = 0f..100f,
            canReset = glass.refractionPercent() != styleDefaults.refractionPercent(),
            onReset = { onImmediate(glass.withRefractionPercent(styleDefaults.refractionPercent())) },
            onValueChange = { onChange(glass.withRefractionPercent(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        SettingsToggle(
            title = stringResource(R.string.liquid_glass_dispersion),
            summary = stringResource(R.string.liquid_glass_dispersion_help),
            checked = glass.dispersion(),
            enabled = !glass.lowPerformanceMode(),
        ) { onImmediate(glass.withDispersion(it)) }
    }

    // Block 2: Rim & Specular Lighting
    SettingsGroup(colors, stringResource(R.string.lg_section_rim)) {
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_rim_width),
            valueText = "${glass.rimWidthPercent()}%",
            value = glass.rimWidthPercent().toFloat(),
            valueRange = 50f..200f,
            canReset = glass.rimWidthPercent() != 100,
            onReset = { onImmediate(glass.withRimWidthPercent(100)) },
            onValueChange = { onChange(glass.withRimWidthPercent(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_rim_highlight),
            valueText = "${glass.highlightPercent()}%",
            value = glass.highlightPercent().toFloat(),
            valueRange = 0f..100f,
            canReset = glass.highlightPercent() != styleDefaults.highlightPercent(),
            onReset = { onImmediate(glass.withHighlightPercent(styleDefaults.highlightPercent())) },
            onValueChange = { onChange(glass.withHighlightPercent(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_highlight_direction),
            valueText = "${glass.highlightAngleDeg()}°",
            value = glass.highlightAngleDeg().toFloat(),
            valueRange = 0f..360f,
            canReset = glass.highlightAngleDeg() != 0,
            onReset = { onImmediate(glass.withHighlightAngleDeg(0)) },
            onValueChange = { onChange(glass.withHighlightAngleDeg(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        SettingsToggle(
            title = stringResource(R.string.glass_tilt_sensitive),
            summary = stringResource(R.string.liquid_glass_tilt_help),
            checked = glass.tiltReactive(),
            enabled = glass.edgeLighting() && !glass.lowPerformanceMode(),
        ) { onImmediate(glass.withTiltReactive(it)) }
    }

    // Block 3: Color & Tone Calibration (exact 1000043329 / 1000043331 sliders!)
    SettingsGroup(colors, stringResource(R.string.lg_section_tone)) {
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_saturation),
            valueText = "${glass.saturationPercent()}%",
            value = glass.saturationPercent().toFloat(),
            valueRange = 50f..180f,
            canReset = glass.saturationPercent() != 105,
            onReset = { onImmediate(glass.withSaturationPercent(105)) },
            onValueChange = { onChange(glass.withSaturationPercent(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_brightness_offset),
            valueText = "${glass.brightnessOffset()}%",
            value = glass.brightnessOffset().toFloat(),
            valueRange = -50f..50f,
            canReset = glass.brightnessOffset() != 0,
            onReset = { onImmediate(glass.withBrightnessOffset(0)) },
            onValueChange = { onChange(glass.withBrightnessOffset(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_dimming),
            valueText = "${glass.glassDimmingPercent()}%",
            value = glass.glassDimmingPercent().toFloat(),
            valueRange = 0f..200f,
            canReset = glass.glassDimmingPercent() != 100,
            onReset = { onImmediate(glass.withGlassDimmingPercent(100)) },
            onValueChange = { onChange(glass.withGlassDimmingPercent(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_warmth),
            valueText = "${glass.glassWarmth()}%",
            value = glass.glassWarmth().toFloat(),
            valueRange = -50f..50f,
            canReset = glass.glassWarmth() != 0,
            onReset = { onImmediate(glass.withGlassWarmth(0)) },
            onValueChange = { onChange(glass.withGlassWarmth(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
        SettingsDivider(colors)
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.glass_contrast),
            valueText = "${glass.glassContrast()}%",
            value = glass.glassContrast().toFloat(),
            valueRange = -50f..50f,
            canReset = glass.glassContrast() != 0,
            onReset = { onImmediate(glass.withGlassContrast(0)) },
            onValueChange = { onChange(glass.withGlassContrast(it.roundToInt())) },
            onValueChangeFinished = onCommit,
        )
    }

    SettingsGroup(colors) {
        SettingsRow(colors, stringResource(R.string.liquid_glass_reset), onClick = onReset)
    }
}

// =============================================================================
// PAGE 3: NOTIFICATIONS & SYSTEM UI (Notifications, Stacked Groups, Fluid Cloud, Volume)
// =============================================================================
@Composable
internal fun NotificationsAndSystemUiContent(
    colors: SettingsColors,
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
    notifStack: PanelSettings.NotifStack,
    onChange: (PanelSettings.LiquidGlass) -> Unit,
    onCommit: () -> Unit,
    onImmediate: (PanelSettings.LiquidGlass) -> Unit,
    onNotifStackChange: (PanelSettings.NotifStack) -> Unit,
    onNotifStackCommit: () -> Unit,
    onNotifStackImmediate: (PanelSettings.NotifStack) -> Unit,
) {
    var previewTab by rememberSaveable { mutableIntStateOf(0) }
    OshinPillTabBar(
        tabs = listOf(
            stringResource(R.string.oshin_tab_notifications),
            stringResource(R.string.oshin_tab_fluid_cloud),
            stringResource(R.string.oshin_tab_volume_panel),
        ),
        selectedIndex = previewTab,
        colors = colors,
        onSelect = { previewTab = it },
    )

    AnimatedContent(
        targetState = previewTab,
        transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(110)) },
        label = "notifSysUiPreview",
    ) { tab ->
        when (tab) {
            1 -> OshinFluidCloudPreviewCard(glass)
            2 -> OshinVolumePanelPreviewCard(glass)
            else -> OshinNotificationPreviewCard(glass, bgBlur, notifStack)
        }
    }

    // Block 1: Notification Cards
    SettingsGroup(colors, stringResource(R.string.oshin_tab_notifications)) {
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
        GlassSliderBlock(
            colors = colors,
            title = stringResource(R.string.oshin_notif_grey_mask),
            valueText = "${glass.notifGreyMaskRemovalPercent()}%",
            value = glass.notifGreyMaskRemovalPercent().toFloat(),
            valueRange = 0f..100f,
            canReset = glass.notifGreyMaskRemovalPercent() != 40,
            onReset = { onImmediate(glass.withNotifGreyMaskRemovalPercent(40)) },
            onValueChange = { onChange(glass.withNotifGreyMaskRemovalPercent(it.roundToInt())) },
            onValueChangeFinished = onCommit,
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

    // Block 2: Stacked Group Notifications (Android 15)
    SettingsGroup(colors, stringResource(R.string.notif_stack_group)) {
        SettingsToggle(
            title = stringResource(R.string.notif_stack_enable),
            summary = stringResource(R.string.notif_stack_enable_help),
            checked = notifStack.enabled(),
        ) { onNotifStackImmediate(notifStack.withEnabled(it)) }
        if (notifStack.enabled()) {
            SettingsDivider(colors)
            SettingsToggle(
                title = stringResource(R.string.notif_stack_morph),
                summary = stringResource(R.string.notif_stack_morph_help),
                checked = notifStack.collapseMorph(),
            ) { onNotifStackImmediate(notifStack.withCollapseMorph(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                title = stringResource(R.string.notif_stack_child_blur),
                summary = stringResource(R.string.notif_stack_child_blur_help),
                checked = notifStack.childBlur(),
            ) { onNotifStackImmediate(notifStack.withChildBlur(it)) }
            SettingsDivider(colors)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.notif_stack_layers), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                SegmentButton(
                    items = listOf("1", "2", "3"),
                    selectedIndex = (notifStack.maxLayers() - 1).coerceIn(0, 2),
                    onSelectedIndexChange = { onNotifStackImmediate(notifStack.withMaxLayers(it + 1)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SettingsDivider(colors)
            GlassSliderBlock(
                colors = colors,
                title = stringResource(R.string.notif_stack_veil),
                valueText = "${notifStack.veilPercent()}%",
                value = notifStack.veilPercent().toFloat(),
                valueRange = 0f..200f,
                canReset = notifStack.veilPercent() != 100,
                onReset = { onNotifStackImmediate(notifStack.withVeilPercent(100)) },
                onValueChange = { onNotifStackChange(notifStack.withVeilPercent(it.roundToInt())) },
                onValueChangeFinished = onNotifStackCommit,
            )
            SettingsDivider(colors)
            GlassSliderBlock(
                colors = colors,
                title = stringResource(R.string.notif_stack_blur_alpha),
                valueText = "${notifStack.blurAlphaPercent()}%",
                value = notifStack.blurAlphaPercent().toFloat(),
                valueRange = 40f..100f,
                canReset = notifStack.blurAlphaPercent() != 100,
                onReset = { onNotifStackImmediate(notifStack.withBlurAlphaPercent(100)) },
                onValueChange = { onNotifStackChange(notifStack.withBlurAlphaPercent(it.roundToInt())) },
                onValueChangeFinished = onNotifStackCommit,
            )
        }
    }

    // Block 3: Fluid Cloud / Live Alert
    SettingsGroup(colors, stringResource(R.string.oshin_tab_fluid_cloud)) {
        SettingsToggle(
            title = stringResource(R.string.oshin_fluid_cloud_glass),
            summary = stringResource(R.string.oshin_fluid_cloud_glass_help),
            checked = glass.fluidCloudGlass(),
        ) { onImmediate(glass.withFluidCloudGlass(it)) }
    }

    // Block 4: Side Volume Panel
    SettingsGroup(colors, stringResource(R.string.oshin_tab_volume_panel)) {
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

@Composable
internal fun GlassThemeChip(
    label: String,
    selected: Boolean,
    colors: SettingsColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .couiPressScale(interactionSource = interaction, enabled = true)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.accent else colors.canvas)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else colors.primary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun PreviewRealWallpaper(
    resId: Int,
    blurDp: Dp = 0.dp,
    scrimAlpha: Float = 0.16f,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        Image(
            painter = painterResource(resId),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(if (blurDp > 0.dp) Modifier.composeBlur(blurDp) else Modifier),
        )
        if (scrimAlpha > 0.001f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrimAlpha)))
        }
    }
}

@Composable
private fun PreviewGlyph(resId: Int, size: Dp, tint: Color, modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        modifier = modifier.size(size),
        tint = tint,
    )
}

@Composable
private fun OshinControlCenterPreviewCard(
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
) {
    val glassOn = glass.enabled() && glass.ccTilesEnabled()
    val slidersOn = glass.enabled() && glass.slidersGlass()
    val isCoui = glass.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS
    val blackInk = glass.enabled() && glass.blackIconsAndFont()
    val inkColor = if (blackInk) Color(0xFF121418) else Color.White
    val subInk = if (blackInk) Color(0xA6121418) else Color.White.copy(alpha = 0.72f)
    val scrimOverlay = if (bgBlur.enabled()) (0.32f * (bgBlur.scrimOpacityPercent() / 100f)).coerceIn(0f, 0.70f) else 0.34f
    val ccBgBlurDp = if (bgBlur.enabled()) (20f * (bgBlur.blurPercent() / 100f)).coerceIn(0f, 28f).dp else 20.dp
    val activeBlue = Color(0xFF1F7AE8)

    // Compact, premium showcase (~224dp) presenting ONE true-proportion panel of every size:
    // 2x2 Square Card + 2x1 Vertical Slider + 1x1 Circular Tiles (active & inactive) + 1x2 Horizontal Pill!
    BoxWithConstraints(Modifier.fillMaxWidth().clip(SquircleShape(26.dp))) {
        val pad = 15.dp
        val gap = 10.dp
        val unit = ((maxWidth - pad * 2 - gap * 3) / 4f).coerceIn(50.dp, 64.dp)
        val twoSpan = unit * 2 + gap
        val card2x2Radius = (unit * 0.42f).coerceIn(20.dp, 26.dp)
        val pillRadius = unit / 2f
        val smallShape = if (glass.circularTiles() || isCoui) CircleShape else RoundedCornerShape(unit * 0.30f)
        val smallRadius = if (glass.circularTiles() || isCoui) unit / 2f else unit * 0.30f
        val totalHeight = pad * 2 + twoSpan + gap + unit

        Box(Modifier.fillMaxWidth().height(totalHeight)) {
            PreviewRealWallpaper(
                resId = R.drawable.ios_control_center_bg,
                blurDp = ccBgBlurDp,
                scrimAlpha = scrimOverlay,
            )

            Column(
                Modifier.fillMaxSize().padding(pad),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                // TOP 2 ROWS: [2x2 Media Card] | [2x1 Vertical Brightness Slider] | [Two 1x1 Tiles: Active + Inactive]
                Row(
                    Modifier.fillMaxWidth().height(twoSpan),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    // 2x2 Panel (Media / Showcase Card)
                    FastAgslGlassCard(
                        glass = glass,
                        enabled = glassOn,
                        shape = RoundedCornerShape(card2x2Radius),
                        cornerRadiusDp = card2x2Radius,
                        fallbackColor = Color(0x8A2C3038),
                        modifier = Modifier.size(twoSpan),
                    ) {
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(listOf(Color.Transparent, Color(0x2ED4B858))),
                            ),
                        ) {
                            Column(
                                Modifier.fillMaxSize().padding(11.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Box(
                                        Modifier.size(32.dp).clip(RoundedCornerShape(9.dp))
                                            .background(Brush.linearGradient(listOf(Color(0xFF476258), Color(0xFFB5A470)))),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        PreviewGlyph(R.drawable.ic_cc_music_note, 15.dp, Color.White)
                                    }
                                    PreviewGlyph(R.drawable.ic_cc_airplay, 16.dp, inkColor.copy(alpha = 0.85f))
                                }
                                Column {
                                    Text("Sawaal", color = inkColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text("Third Hour", color = subInk, fontSize = 10.sp, maxLines = 1)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    PreviewGlyph(R.drawable.ic_cc_backward, 14.dp, inkColor)
                                    PreviewGlyph(R.drawable.ic_cc_play, 15.dp, inkColor)
                                    PreviewGlyph(R.drawable.ic_cc_forward, 14.dp, inkColor)
                                }
                            }
                        }
                    }

                    // 2x1 Vertical Slider Panel (Brightness)
                    FastAgslGlassCard(
                        glass = glass,
                        enabled = slidersOn,
                        shape = RoundedCornerShape(pillRadius),
                        cornerRadiusDp = pillRadius,
                        fallbackColor = Color(0x9A282C34),
                        modifier = Modifier.width(unit).fillMaxHeight(),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            Box(
                                Modifier.align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .fillMaxHeight(0.52f)
                                    .background(Color.White.copy(alpha = if (slidersOn) 0.92f else 0.96f)),
                            )
                            PreviewGlyph(
                                R.drawable.ic_cc_sun,
                                18.dp,
                                if (isCoui) Color(0xFFF5A623) else Color(0xFF16191F),
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                            )
                        }
                    }

                    // 1x1 Column: Active White Tile + Inactive Glass Tile
                    Column(
                        Modifier.width(unit).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        FastAgslGlassCard(
                            glass = glass,
                            enabled = glassOn,
                            active = true,
                            accentColor = activeBlue,
                            shape = smallShape,
                            cornerRadiusDp = smallRadius,
                            fallbackColor = if (isCoui) Color.White else activeBlue,
                            modifier = Modifier.size(unit),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                PreviewGlyph(
                                    R.drawable.ic_cc_darkmode,
                                    20.dp,
                                    if (glassOn && (glass.keepWhiteActive() || isCoui)) Color(0xFF14171D) else Color.White,
                                )
                            }
                        }
                        FastAgslGlassCard(
                            glass = glass,
                            enabled = glassOn,
                            shape = smallShape,
                            cornerRadiusDp = smallRadius,
                            fallbackColor = Color(0x8A2C3038),
                            modifier = Modifier.size(unit),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                PreviewGlyph(R.drawable.ic_cc_flashlight, 19.dp, inkColor)
                            }
                        }
                    }
                }

                // BOTTOM ROW: [1x2 Horizontal Wi-Fi Pill] | [1x2 Horizontal Bluetooth/Torch Pill]
                Row(
                    Modifier.fillMaxWidth().height(unit),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    // 1x2 Horizontal Pill (Wi-Fi Connected)
                    FastAgslGlassCard(
                        glass = glass,
                        enabled = glassOn,
                        shape = RoundedCornerShape(pillRadius),
                        cornerRadiusDp = pillRadius,
                        fallbackColor = Color(0x8A2C3038),
                        modifier = Modifier.width(twoSpan).fillMaxHeight(),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Box(
                                Modifier.size(unit - 14.dp).clip(CircleShape)
                                    .background(if (isCoui) Color.White else activeBlue),
                                contentAlignment = Alignment.Center,
                            ) {
                                PreviewGlyph(R.drawable.ic_cc_wifi, 17.dp, if (isCoui) activeBlue else Color.White)
                            }
                            Column {
                                Text("Wi-Fi 5G", color = inkColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("Connected", color = subInk, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }

                    // 1x2 Horizontal Pill (AirPods / Aeroplane)
                    FastAgslGlassCard(
                        glass = glass,
                        enabled = glassOn,
                        shape = RoundedCornerShape(pillRadius),
                        cornerRadiusDp = pillRadius,
                        fallbackColor = Color(0x8A2C3038),
                        modifier = Modifier.width(twoSpan).fillMaxHeight(),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Box(
                                Modifier.size(unit - 14.dp).clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                PreviewGlyph(R.drawable.ic_cc_bluetooth, 17.dp, inkColor)
                            }
                            Column {
                                Text("AirPods", color = inkColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("Ready", color = subInk, fontSize = 10.sp, maxLines = 1)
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
    notifStack: PanelSettings.NotifStack,
) {
    val cardGlassOn = glass.enabled() && glass.notifCardsGlass()
    val cardCorner = if (glass.iosNotifStyle()) 24.dp else 20.dp
    val scrimOverlay = if (bgBlur.enabled()) (0.30f * (bgBlur.scrimOpacityPercent() / 100f)).coerceIn(0f, 0.65f) else 0.28f
    val ccBgBlurDp = if (bgBlur.enabled()) (18f * (bgBlur.blurPercent() / 100f)).coerceIn(0f, 28f).dp else 18.dp
    val lsStyle = PanelSettings.NotifStack.LOCK_STYLE_NORMAL
    val stackOn = notifStack.enabled()
    val stackLayers = if (stackOn) notifStack.maxLayers().coerceIn(1, 3) else 0

    Box(Modifier.fillMaxWidth().height(234.dp).clip(SquircleShape(26.dp))) {
        PreviewRealWallpaper(resId = R.drawable.ios_control_center_bg, blurDp = ccBgBlurDp, scrimAlpha = scrimOverlay)

        AnimatedContent(
            targetState = lsStyle,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
            label = "lockNotifStylePreview",
        ) { mode ->
            when (mode) {
                PanelSettings.NotifStack.LOCK_STYLE_CAPSULE -> {
                    Column(
                        Modifier.fillMaxSize().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Thu, 17 Dec", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text("01:12", color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                        }
                        FastAgslGlassCard(
                            glass = glass,
                            enabled = true,
                            shape = RoundedCornerShape(999.dp),
                            cornerRadiusDp = 22.dp,
                            allowHighlight = true,
                            isNotifCard = false,
                            fallbackColor = Color(0xCC222834),
                            modifier = Modifier.height(42.dp),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                                    Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF24A0ED)), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_airplane, 11.dp, Color.White)
                                    }
                                    Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF25D366)), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_bell, 11.dp, Color.White)
                                    }
                                    Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF6C63FF)), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_dashboard_settings, 11.dp, Color.White)
                                    }
                                }
                                Text("3 notifications", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                PanelSettings.NotifStack.LOCK_STYLE_STACK -> {
                    Column(
                        Modifier.fillMaxSize().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Thu, 17 Dec", color = Color.White.copy(alpha = 0.82f), fontSize = 11.sp)
                            Text("01:12", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.fillMaxWidth().height(98.dp)) {
                            for (k in 2 downTo 1) {
                                FastAgslGlassCard(
                                    glass = glass,
                                    enabled = cardGlassOn,
                                    shape = RoundedCornerShape((cardCorner.value - k * 2f).dp),
                                    cornerRadiusDp = (cardCorner.value - k * 2f).dp,
                                    allowHighlight = glass.notifHighlight(),
                                    isNotifCard = true,
                                    alphaMul = if (k == 2) 0.58f else 0.82f,
                                    fallbackColor = Color(0xFF2B303C).copy(alpha = if (k == 2) 0.52f else 0.74f),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = (k * 12).dp).padding(top = (k * 11).dp).height(66.dp),
                                ) {}
                            }
                            FastAgslGlassCard(
                                glass = glass,
                                enabled = cardGlassOn,
                                shape = RoundedCornerShape(cardCorner),
                                cornerRadiusDp = cardCorner,
                                allowHighlight = glass.notifHighlight(),
                                isNotifCard = true,
                                fallbackColor = Color(0xCC242934),
                                modifier = Modifier.fillMaxWidth().height(68.dp),
                            ) {
                                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF24A0ED)), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_airplane, 18.dp, Color.White)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Telegram", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Text("3 stacked · Now", color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                                        }
                                        Text("Tap or swipe up to fan out cards", color = Color.White.copy(alpha = 0.84f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.fillMaxWidth().height(if (stackOn) 114.dp else 72.dp)) {
                            for (k in stackLayers downTo 1) {
                                val hPad = (k * 13).dp
                                val topOff = (k * 10).dp
                                val layerCorner = (cardCorner.value - k * 1.5f).coerceAtLeast(13f).dp
                                FastAgslGlassCard(
                                    glass = glass,
                                    enabled = cardGlassOn,
                                    shape = RoundedCornerShape(layerCorner),
                                    cornerRadiusDp = layerCorner,
                                    allowHighlight = glass.notifHighlight(),
                                    isNotifCard = true,
                                    alphaMul = (0.86f - k * 0.14f).coerceIn(0.35f, 0.90f),
                                    fallbackColor = Color(0xFF2B303C).copy(alpha = (0.76f - k * 0.10f).coerceIn(0.40f, 0.85f)),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = hPad).padding(top = topOff).height(68.dp),
                                ) {}
                            }

                            FastAgslGlassCard(
                                glass = glass,
                                enabled = cardGlassOn,
                                shape = RoundedCornerShape(cardCorner),
                                cornerRadiusDp = cardCorner,
                                allowHighlight = glass.notifHighlight(),
                                isNotifCard = true,
                                fallbackColor = Color(0xCC242934),
                                modifier = Modifier.fillMaxWidth().height(70.dp),
                            ) {
                                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF24A0ED)), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_airplane, 19.dp, Color.White)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Telegram", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Text(if (stackOn) "${stackLayers + 1} · Now" else "Now", color = Color.White.copy(alpha = 0.70f), fontSize = 11.sp)
                                        }
                                        Text("COUI 17 & LiquidGlass active!", color = Color.White.copy(alpha = 0.84f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        FastAgslGlassCard(
                            glass = glass,
                            enabled = cardGlassOn,
                            shape = RoundedCornerShape(cardCorner),
                            cornerRadiusDp = cardCorner,
                            allowHighlight = glass.notifHighlight(),
                            isNotifCard = true,
                            fallbackColor = Color(0xCC242934),
                            modifier = Modifier.fillMaxWidth().height(68.dp),
                        ) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                                    PreviewGlyph(R.drawable.ic_dashboard_settings, 19.dp, Color.White)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text("System UI · 2m", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Clean zero-lag card with crisp edge bloom", color = Color.White.copy(alpha = 0.80f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OshinFluidCloudPreviewCard(glass: PanelSettings.LiquidGlass) {
    val on = glass.enabled() && glass.fluidCloudGlass()
    Box(Modifier.fillMaxWidth().height(164.dp).clip(SquircleShape(26.dp))) {
        PreviewRealWallpaper(resId = R.drawable.ios_wallpaper, blurDp = 0.dp, scrimAlpha = 0.14f)
        Row(Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(horizontal = 18.dp, vertical = 20.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("6:22", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            FastAgslGlassCard(glass, on, CircleShape, 16.dp, Color(0xEE101218), Modifier.width(156.dp).height(32.dp)) {
                Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF1F85F5)), contentAlignment = Alignment.Center) { PreviewGlyph(R.drawable.ic_cc_music_note, 10.dp, Color.White) }
                        Text("Playing", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("02:14", color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
                }
            }
            Text("5G 88%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun OshinVolumePanelPreviewCard(glass: PanelSettings.LiquidGlass) {
    val on = glass.enabled() && glass.volumePanelGlass()
    Box(Modifier.fillMaxWidth().height(232.dp).clip(SquircleShape(26.dp))) {
        PreviewRealWallpaper(resId = R.drawable.ios_wallpaper, blurDp = 0.dp, scrimAlpha = 0.14f)
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FastAgslGlassCard(glass, on, RoundedCornerShape(22.dp), 22.dp, Color(0xCC242834), Modifier.width(44.dp).height(140.dp), allowHighlight = glass.volumePanelHighlight()) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.56f).background(Color.White.copy(alpha = if (on) 0.90f else 0.96f)))
                    PreviewGlyph(R.drawable.ic_cc_volume, 18.dp, Color(0xFF16191F), Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
                }
            }
            FastAgslGlassCard(glass, on, CircleShape, 20.dp, Color(0xCC242834), Modifier.size(40.dp), allowHighlight = glass.volumePanelHighlight()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { PreviewGlyph(R.drawable.ic_cc_more, 18.dp, Color.White) }
            }
        }
    }
}

@Composable
internal fun FastAgslGlassCard(
    glass: PanelSettings.LiquidGlass,
    enabled: Boolean,
    shape: Shape,
    cornerRadiusDp: Dp,
    fallbackColor: Color,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    accentColor: Color = Color(0xFF1F7AE8),
    allowHighlight: Boolean = true,
    isNotifCard: Boolean = false,
    rimOnly: Boolean = false,
    alphaMul: Float = 1f,
    content: @Composable () -> Unit,
) {
    val couiShader = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching { RuntimeShader(LiquidGlassEngine.COUI17_SHADOW_EDGE_AGSL) }.getOrNull()
        } else null
    }
    val shader = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching { RuntimeShader(LiquidGlassEngine.LIQUID_GLASS_AGSL) }.getOrNull()
        } else null
    }
    val density = LocalDensity.current
    val densityVal = density.density
    val cornerPx = with(density) { cornerRadiusDp.toPx() }
    val isCoui = glass.style() == PanelSettings.LiquidGlass.STYLE_COUI_GLASS
    val ccBackdropMode = LiquidGlassEngine.usesControlCentreBackdropOnly(glass)
    val edgeOn = glass.edgeLighting() && allowHighlight
    val perfMul = if (glass.lowPerformanceMode()) 0.72f else 1.0f

    val accentArgb = android.graphics.Color.argb(
        255,
        (accentColor.red * 255f).roundToInt(),
        (accentColor.green * 255f).roundToInt(),
        (accentColor.blue * 255f).roundToInt(),
    )
    val rawBase = if (rimOnly) android.graphics.Color.TRANSPARENT
    else LiquidGlassEngine.computeGlassBaseColor(glass, true, active, accentArgb, isNotifCard)
    val baseArgb = if (rimOnly) android.graphics.Color.TRANSPARENT
    else LiquidGlassEngine.applyToneCalibration(rawBase, glass)

    val clipped = modifier.clip(shape)
    val surfaceMod = if (!enabled) {
        clipped.background(fallbackColor)
    } else if (isCoui && couiShader != null && Build.VERSION.SDK_INT >= 33) {
        clipped.drawWithCache {
            val w = size.width.coerceAtLeast(2f)
            val h = size.height.coerceAtLeast(2f)
            val r = cornerPx.coerceIn(1f, minOf(w, h) * 0.5f)
            val hiNorm = if (edgeOn) (glass.highlightPercent() / 100f) * perfMul else 0f
            val rimWidthMul = glass.rimWidthPercent() / 100f
            val isCircle = kotlin.math.abs(w - h) <= minOf(w, h) * 0.16f && r >= minOf(w, h) * 0.45f
            val isCapsule = !isCircle && r >= minOf(w, h) * 0.43f
            val weight = if (isCapsule) 1.0f else 2.0f
            val activeScale = if (active && glass.keepWhiteActive()) 0.30f else 1.0f
            val edgeAlpha = if (edgeOn) (0.58f * (0.35f + 0.85f * hiNorm) * activeScale) else 0f
            val lineW = (if (isCircle) 2.0f else 2.2f) * rimWidthMul * densityVal
            val shadowIn = if (edgeOn) (0.24f * (0.40f + 0.85f * hiNorm) * activeScale) else 0f
            val shadowOut = if (edgeOn) (0.45f * (0.40f + 0.70f * hiNorm)) else 0f
            val angleShift = glass.highlightAngleDeg() / 360f

            couiShader.setFloatUniform("u_commonArray", LiquidGlassEngine.buildCouiCommonArray(w, h, r, weight))
            couiShader.setFloatUniform("u_shadow", if (edgeOn && !rimOnly) 1.0f else 0.0f)
            couiShader.setFloatUniform("u_shadowArray", LiquidGlassEngine.buildCouiShadowArray(w, h, r, 1.0f, shadowIn, shadowOut, densityVal))
            couiShader.setFloatUniform("u_edge", if (edgeOn) 1.0f else 0.0f)
            couiShader.setFloatUniform("u_edgeArray", LiquidGlassEngine.buildCouiEdgeArray(w, h, r, lineW, edgeAlpha, angleShift, densityVal))
            couiShader.setFloatUniform(
                "u_baseColor",
                android.graphics.Color.red(baseArgb) / 255f,
                android.graphics.Color.green(baseArgb) / 255f,
                android.graphics.Color.blue(baseArgb) / 255f,
                android.graphics.Color.alpha(baseArgb) / 255f,
            )
            couiShader.setFloatUniform("u_alpha", alphaMul.coerceIn(0f, 1f))
            val brush = ShaderBrush(couiShader)
            onDrawBehind {
                drawRect(brush = brush)
            }
        }
    } else if (shader != null && Build.VERSION.SDK_INT >= 33) {
        clipped.drawWithCache {
            val w = size.width.coerceAtLeast(2f)
            val h = size.height.coerceAtLeast(2f)
            val r = cornerPx.coerceIn(1f, minOf(w, h) * 0.5f)
            val refNorm = if (ccBackdropMode) 0f else (glass.refractionPercent() / 100f)
            val hiNorm = if (edgeOn) (glass.highlightPercent() / 100f) * perfMul else 0f
            val dispNorm = if (glass.dispersion() && !glass.lowPerformanceMode() && !ccBackdropMode && glass.style() != PanelSettings.LiquidGlass.STYLE_FROSTED) 1f else 0f
            shader.setFloatUniform("uSize", w, h)
            shader.setFloatUniform("uRadius", r)
            shader.setFloatUniform("uRefraction", refNorm)
            shader.setFloatUniform("uHighlight", hiNorm)
            shader.setFloatUniform("uDispersion", dispNorm)
            shader.setFloatUniform("uDarkMode", 1f)
            shader.setFloatUniform("uIsActive", if (active) 1f else 0f)
            shader.setFloatUniform("uTintStrength", if (rimOnly) 0f else (glass.tintOpacityPercent() / 100f))
            shader.setFloatUniform("uStyle", glass.style().toFloat())
            shader.setFloatUniform("uLightDir", LiquidGlassEngine.resolvedLightX(glass), LiquidGlassEngine.resolvedLightY(glass))
            shader.setFloatUniform(
                "uBaseColor",
                android.graphics.Color.red(baseArgb) / 255f,
                android.graphics.Color.green(baseArgb) / 255f,
                android.graphics.Color.blue(baseArgb) / 255f,
                android.graphics.Color.alpha(baseArgb) / 255f,
            )
            shader.setFloatUniform("uAlpha", alphaMul.coerceIn(0f, 1f))
            shader.setFloatUniform("uEdgeLighting", if (edgeOn) 1f else 0f)
            val brush = ShaderBrush(shader)
            onDrawBehind {
                drawRect(brush = brush)
            }
        }
    } else {
        clipped
            .background(Color(baseArgb))
            .then(if (edgeOn) Modifier.border(1.2.dp, Color.White.copy(alpha = 0.55f), shape) else Modifier)
    }

    Box(surfaceMod) {
        content()
    }
}


// =============================================================================
// PAGE 4: DEDICATED LOCK SCREEN CUSTOMIZATION (ColorOS 17 Clock, Notifications & Widgets)
// =============================================================================
@Composable
internal fun LockScreenCustomizationContent(
    colors: SettingsColors,
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
    notifStack: PanelSettings.NotifStack,
    widgetCount: Int,
    onNotifStackImmediate: (PanelSettings.NotifStack) -> Unit,
    onOpenWallpapersClockEditor: () -> Unit,
    onOpenLockWidgets: () -> Unit,
) {
    LockScreenLivePreviewCard(glass = glass, bgBlur = bgBlur, notifStack = notifStack)

    // 1. Lock Screen Clock Section
    SettingsGroup(colors, stringResource(R.string.lock_clock_section_title)) {
        SettingsRow(
            colors = colors,
            title = stringResource(R.string.lock_clock_editor_title),
            summary = stringResource(R.string.lock_clock_editor_summary),
            onClick = onOpenWallpapersClockEditor,
        )
        SettingsDivider(colors)
        SettingsToggle(
            title = stringResource(R.string.lock_clock_contour_glow_title),
            summary = stringResource(R.string.lock_clock_contour_glow_summary),
            checked = notifStack.clockContourGlow(),
        ) { onNotifStackImmediate(notifStack.withClockContourGlow(it)) }
    }

    // 2. Lock Screen Notifications Section (ColorOS 17 Normal / Stack / Capsule)
    SettingsGroup(colors, stringResource(R.string.lock_notif_style_group)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.lock_notif_style_title),
                color = colors.primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(R.string.lock_notif_style_summary),
                color = colors.secondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )
            SegmentButton(
                items = listOf(
                    stringResource(R.string.lock_notif_style_normal),
                    stringResource(R.string.lock_notif_style_stack),
                    stringResource(R.string.lock_notif_style_capsule),
                ),
                selectedIndex = notifStack.lockScreenStyle().coerceIn(0, 2),
                onSelectedIndexChange = { idx ->
                    onNotifStackImmediate(notifStack.withLockScreenStyle(idx))
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = when (notifStack.lockScreenStyle()) {
                    PanelSettings.NotifStack.LOCK_STYLE_STACK -> stringResource(R.string.lock_notif_style_stack_hint)
                    PanelSettings.NotifStack.LOCK_STYLE_CAPSULE -> stringResource(R.string.lock_notif_style_capsule_hint)
                    else -> stringResource(R.string.lock_notif_style_normal_hint)
                },
                color = colors.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }

    // 3. Lock Screen Widgets Section
    SettingsGroup(colors, stringResource(R.string.lock_screen_widgets)) {
        SettingsRow(
            colors = colors,
            title = stringResource(R.string.lock_screen_widgets),
            summary = if (widgetCount > 0) {
                stringResource(R.string.lock_widgets_active_summary, widgetCount)
            } else {
                stringResource(R.string.lock_widgets_empty_summary)
            },
            onClick = onOpenLockWidgets,
        )
    }
}

@Composable
private fun LockScreenLivePreviewCard(
    glass: PanelSettings.LiquidGlass,
    bgBlur: PanelSettings.BackgroundBlur,
    notifStack: PanelSettings.NotifStack,
) {
    val lsStyle = notifStack.lockScreenStyle()
    val glowOn = notifStack.clockContourGlow()
    val cardGlassOn = glass.enabled() && glass.notifCardsGlass()
    val cardCorner = if (glass.iosNotifStyle()) 22.dp else 18.dp
    val couiGlass = glass.withStyle(PanelSettings.LiquidGlass.STYLE_COUI_GLASS)

    Box(Modifier.fillMaxWidth().height(286.dp).clip(SquircleShape(26.dp))) {
        PreviewRealWallpaper(resId = R.drawable.ios_wallpaper, blurDp = 0.dp, scrimAlpha = 0.14f)

        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Authentic ColorOS 17 Side Tall Clock (21 with OnePlus Red '1' + 52) & Top-Right Date!
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy((-14).dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "2",
                            color = if (glowOn) Color(0xDCE8F6FF) else Color.White,
                            fontSize = if (lsStyle == PanelSettings.NotifStack.LOCK_STYLE_CAPSULE) 50.sp else 40.sp,
                            fontWeight = FontWeight.Light,
                        )
                        Text(
                            text = "1",
                            color = Color(0xFFE53935),
                            fontSize = if (lsStyle == PanelSettings.NotifStack.LOCK_STYLE_CAPSULE) 50.sp else 40.sp,
                            fontWeight = FontWeight.Light,
                        )
                    }
                    Text(
                        text = "52",
                        color = if (glowOn) Color(0xDCE8F6FF) else Color.White,
                        fontSize = if (lsStyle == PanelSettings.NotifStack.LOCK_STYLE_CAPSULE) 50.sp else 40.sp,
                        fontWeight = FontWeight.Light,
                    )
                }
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(top = 6.dp)) {
                    Text("Fri, 18 Dec", color = Color.White.copy(alpha = 0.92f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    if (glowOn) {
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text("Edge Glow", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = lsStyle,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                label = "lockScreenPreviewMode",
            ) { mode ->
                when (mode) {
                    PanelSettings.NotifStack.LOCK_STYLE_CAPSULE -> {
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FastAgslGlassCard(
                                    glass = couiGlass,
                                    enabled = true,
                                    shape = CircleShape,
                                    cornerRadiusDp = 21.dp,
                                    allowHighlight = true,
                                    fallbackColor = Color(0x70202838),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_flashlight, 17.dp, Color.White)
                                    }
                                }
                                FastAgslGlassCard(
                                    glass = couiGlass,
                                    enabled = true,
                                    shape = RoundedCornerShape(999.dp),
                                    cornerRadiusDp = 21.dp,
                                    allowHighlight = true,
                                    fallbackColor = Color(0x881E2838),
                                    modifier = Modifier.width(164.dp).height(42.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxSize().padding(horizontal = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1F2430)), contentAlignment = Alignment.Center) {
                                            PreviewGlyph(R.drawable.ic_cc_music_note, 15.dp, Color(0xFF7FD4FF))
                                        }
                                        Column(Modifier.weight(1f).padding(horizontal = 7.dp)) {
                                            Text("MONTAG...", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Ravenzyss", color = Color.White.copy(alpha = 0.78f), fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Box(
                                            Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.24f))
                                                .border(0.8.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            PreviewGlyph(R.drawable.ic_cc_play, 13.dp, Color.White)
                                        }
                                    }
                                }
                                FastAgslGlassCard(
                                    glass = couiGlass,
                                    enabled = true,
                                    shape = CircleShape,
                                    cornerRadiusDp = 21.dp,
                                    allowHighlight = true,
                                    fallbackColor = Color(0x70202838),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_camera, 17.dp, Color.White)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(4.dp).clip(CircleShape).background(Color.White))
                                Box(Modifier.size(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.40f)))
                            }
                        }
                    }
                    PanelSettings.NotifStack.LOCK_STYLE_STACK -> {
                        Box(Modifier.fillMaxWidth().height(90.dp)) {
                            for (k in 2 downTo 1) {
                                FastAgslGlassCard(
                                    glass = couiGlass,
                                    enabled = cardGlassOn,
                                    shape = RoundedCornerShape((cardCorner.value - k * 2f).dp),
                                    cornerRadiusDp = (cardCorner.value - k * 2f).dp,
                                    allowHighlight = glass.notifHighlight(),
                                    isNotifCard = true,
                                    alphaMul = if (k == 2) 0.62f else 0.84f,
                                    fallbackColor = Color(0x99242E3E),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = (k * 11).dp).padding(top = (k * 9).dp).height(62.dp),
                                ) {}
                            }
                            FastAgslGlassCard(
                                glass = couiGlass,
                                enabled = cardGlassOn,
                                shape = RoundedCornerShape(cardCorner),
                                cornerRadiusDp = cardCorner,
                                allowHighlight = glass.notifHighlight(),
                                isNotifCard = true,
                                fallbackColor = Color(0xB8202B3C),
                                modifier = Modifier.fillMaxWidth().height(64.dp),
                            ) {
                                Row(Modifier.fillMaxSize().padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF24A0ED)), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_airplane, 17.dp, Color.White)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Telegram", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                            Text("3 stacked · Now", color = Color.White.copy(alpha = 0.72f), fontSize = 10.5.sp)
                                        }
                                        Text("Tap or swipe up to expand deck", color = Color.White.copy(alpha = 0.84f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            FastAgslGlassCard(
                                glass = couiGlass,
                                enabled = cardGlassOn,
                                shape = RoundedCornerShape(cardCorner),
                                cornerRadiusDp = cardCorner,
                                allowHighlight = glass.notifHighlight(),
                                isNotifCard = true,
                                fallbackColor = Color(0xB8202B3C),
                                modifier = Modifier.fillMaxWidth().height(54.dp),
                            ) {
                                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1F2430)), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_music_note, 16.dp, Color(0xFF7FD4FF))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("MONTAG... · M3Play", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        Text("Ravenzyss", color = Color.White.copy(alpha = 0.76f), fontSize = 10.5.sp)
                                    }
                                    PreviewGlyph(R.drawable.ic_cc_play, 16.dp, Color.White)
                                }
                            }
                            FastAgslGlassCard(
                                glass = couiGlass,
                                enabled = cardGlassOn,
                                shape = RoundedCornerShape(cardCorner),
                                cornerRadiusDp = cardCorner,
                                allowHighlight = glass.notifHighlight(),
                                isNotifCard = true,
                                fallbackColor = Color(0xB8202B3C),
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF24A0ED)), contentAlignment = Alignment.Center) {
                                        PreviewGlyph(R.drawable.ic_cc_airplane, 14.dp, Color.White)
                                    }
                                    Text("Telegram · 2 new messages", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

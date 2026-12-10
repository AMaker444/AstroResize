package immo.customizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import immo.yamada.R
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape

@Composable
internal fun DisplayThemeSettingsContent(
    colors: SettingsColors,
    state: UiAppearanceState,
    onUpdate: ((UiAppearanceState) -> UiAppearanceState) -> Unit,
) {
    DisplayThemeLivePreview(state)

    // Interface & Theme group
    SettingsGroup(colors, stringResource(R.string.settings_display_theme_colors)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.setting_ui_style), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            SegmentButton(
                items = AppUiStyle.entries.map { it.label },
                selectedIndex = state.uiStyle.ordinal,
                onSelectedIndexChange = { idx -> onUpdate { it.copy(uiStyle = AppUiStyle.entries[idx]) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.uiStyle == AppUiStyle.ColorOs17) {
            SettingsDivider(colors)
            SettingsToggle(
                title = stringResource(R.string.setting_smoother_card_corners),
                summary = stringResource(R.string.setting_smoother_card_corners_help),
                checked = state.smootherCardCorners,
            ) { checked -> onUpdate { it.copy(smootherCardCorners = checked) } }
        }
        SettingsDivider(colors)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.setting_theme_mode), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            // Row 1: Standard brightness modes
            val standardModes = listOf(AppThemeMode.System, AppThemeMode.Light, AppThemeMode.Dark)
            val monetModes = listOf(AppThemeMode.MonetSystem, AppThemeMode.MonetLight, AppThemeMode.MonetDark)
            ThemeChipRow(
                items = standardModes.map { it to stringResource(it.labelRes) },
                selected = state.themeMode,
                colors = colors,
                onSelect = { mode -> onUpdate { it.copy(themeMode = mode) } },
            )
            ThemeChipRow(
                items = monetModes.map { it to stringResource(it.labelRes) },
                selected = state.themeMode,
                colors = colors,
                onSelect = { mode -> onUpdate { it.copy(themeMode = mode) } },
            )
        }
        if (!state.themeMode.isMonet) {
            SettingsDivider(colors)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.setting_accent_color), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val context = LocalContext.current
                    val dark = state.themeMode.resolveDark(isSystemInDarkTheme())
                    AccentPreset.entries.forEach { preset ->
                        val swatch = preset.resolve(context, dark, monet = false)
                        val selected = state.accentPreset == preset
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (preset == AccentPreset.System) colors.accent else swatch)
                                .then(
                                    if (selected) Modifier.border(2.5.dp, colors.primary, CircleShape)
                                    else Modifier.border(1.dp, colors.divider, CircleShape)
                                )
                                .clickable { onUpdate { it.copy(accentPreset = preset) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(Color.White))
                            } else if (preset == AccentPreset.System) {
                                Text("A", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    // Features page style group
    SettingsGroup(colors, stringResource(R.string.settings_display_features)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.setting_feature_page_style), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            SegmentButton(
                items = listOf(
                    stringResource(R.string.feature_style_new_grid),
                    stringResource(R.string.feature_style_classic),
                ),
                selectedIndex = if (state.featuresNewStyle) 0 else 1,
                onSelectedIndexChange = { idx -> onUpdate { it.copy(featuresNewStyle = idx == 0) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SettingsDivider(colors)
        SettingsToggle(
            title = stringResource(R.string.setting_feature_background),
            summary = stringResource(R.string.setting_feature_background_help),
            checked = state.featuresBackgroundGlow,
        ) { checked -> onUpdate { it.copy(featuresBackgroundGlow = checked) } }
    }

    // Bottom Navigation Pill group
    SettingsGroup(colors, stringResource(R.string.setting_floating_bottom_bar)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.setting_bottom_bar_style), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val modes = BottomBarMode.entries
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                modes.forEach { mode ->
                    val selected = state.bottomBarMode == mode
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) colors.accent else colors.canvas)
                            .clickable { onUpdate { it.copy(bottomBarMode = mode) } }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(mode.labelRes),
                            color = if (selected) Color.White else colors.primary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        SettingsDivider(colors)
        SettingsToggle(
            title = stringResource(R.string.setting_bottom_bar_hide_labels),
            summary = stringResource(R.string.setting_bottom_bar_hide_labels_help),
            checked = state.bottomBarHideLabels,
            enabled = state.bottomBarMode.visible,
        ) { checked -> onUpdate { it.copy(bottomBarHideLabels = checked) } }
    }
}

@Composable
private fun ThemeChipRow(
    items: List<Pair<AppThemeMode, String>>,
    selected: AppThemeMode,
    colors: SettingsColors,
    onSelect: (AppThemeMode) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (mode, label) ->
            val active = selected == mode
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) colors.accent else colors.canvas)
                    .clickable { onSelect(mode) }
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) Color.White else colors.primary,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun DisplayThemeLivePreview(
    state: UiAppearanceState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dark = state.themeMode.resolveDark(isSystemInDarkTheme())
    val accent = state.accentPreset.resolve(context, dark, state.themeMode.isMonet)
    val canvasBg = if (dark) Color(0xFF0A0B0E) else Color(0xFFF0F2F5)
    val cardBg = if (dark) Color(0xFF1A1C22) else Color.White
    val ink = if (dark) Color(0xFFF4F6FA) else Color(0xFF17181A)
    val muted = if (dark) Color(0x88FFFFFF) else Color(0x78000000)
    val radius = (state.cardCornerDp * 0.65f).dp

    AnimatedContent(
        targetState = Triple(dark, accent, state.uiStyle),
        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
        label = "displayThemePreview",
        modifier = modifier
            .fillMaxWidth()
            .height(196.dp)
            .clip(SquircleShape(26.dp)),
    ) { _ ->
        Box(Modifier.fillMaxSize().background(canvasBg)) {
            if (state.featuresBackgroundGlow) {
                FeatureBackgroundEffect(dark = dark, surface = canvasBg, accent = accent)
            }
            Column(
                Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("AstroResize", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        Modifier.clip(CircleShape).background(accent.copy(alpha = 0.18f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(state.uiStyle.label, color = accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (state.featuresNewStyle) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(2) { idx ->
                            Column(
                                Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(radius))
                                    .background(cardBg.copy(alpha = 0.92f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(
                                    Modifier.size(22.dp).clip(CircleShape)
                                        .background((if (idx == 0) accent else Color(0xFF9C78E8)).copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (idx == 0) accent else Color(0xFF9C78E8)))
                                }
                                Column {
                                    Box(Modifier.fillMaxWidth(0.7f).height(6.dp).clip(CircleShape).background(ink.copy(alpha = 0.78f)))
                                    Spacer(Modifier.height(4.dp))
                                    Box(Modifier.fillMaxWidth(0.45f).height(4.dp).clip(CircleShape).background(muted))
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(radius))
                            .background(cardBg.copy(alpha = 0.92f))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        repeat(2) { idx ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.size(16.dp).clip(CircleShape).background(if (idx == 0) accent else Color(0xFF9C78E8)))
                                Box(Modifier.fillMaxWidth(if (idx == 0) 0.55f else 0.42f).height(6.dp).clip(CircleShape).background(ink.copy(alpha = 0.75f)))
                            }
                        }
                    }
                }

                // Miniature bottom navigation bar preview
                if (state.bottomBarMode.visible) {
                    val isGlass = state.bottomBarMode == BottomBarMode.LiquidGlass
                    val isStandard = state.bottomBarMode == BottomBarMode.Standard
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .fillMaxWidth(if (isStandard) 1f else 0.72f)
                            .height(if (state.bottomBarHideLabels) 30.dp else 36.dp)
                            .clip(if (isStandard) RoundedCornerShape(12.dp) else CircleShape)
                            .background(
                                if (isGlass) {
                                    if (dark) Color(0x661C2230) else Color(0x88FFFFFF)
                                } else {
                                    cardBg.copy(alpha = 0.92f)
                                },
                            )
                            .then(
                                if (isGlass) Modifier.border(
                                    1.dp,
                                    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.45f))),
                                    CircleShape,
                                ) else Modifier
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("Home", "Mods", "Set").forEachIndexed { idx, lbl ->
                                val sel = idx == 1
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (sel) accent else muted))
                                    if (!state.bottomBarHideLabels) {
                                        Text(lbl, color = if (sel) accent else muted, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

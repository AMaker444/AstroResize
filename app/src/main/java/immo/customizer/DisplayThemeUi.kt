package immo.customizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import astro.resize.R
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme

@Composable
internal fun DisplayThemeSettingsContent(
    colors: SettingsColors,
    state: UiAppearanceState,
    onUpdate: ((UiAppearanceState) -> UiAppearanceState) -> Unit,
) {
    DisplayThemeLivePreview(state = state, colors = colors)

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
        AnimatedVisibility(
            visible = state.uiStyle == AppUiStyle.ColorOs17,
            enter = expandVertically(tween(240, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(150)),
        ) {
            Column {
                SettingsDivider(colors)
                SettingsToggle(
                    title = stringResource(R.string.setting_smoother_card_corners),
                    summary = stringResource(R.string.setting_smoother_card_corners_help),
                    checked = state.smootherCardCorners,
                ) { checked -> onUpdate { it.copy(smootherCardCorners = checked) } }
            }
        }
        SettingsDivider(colors)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.setting_theme_mode), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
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
        AnimatedVisibility(
            visible = !state.themeMode.isMonet,
            enter = expandVertically(tween(240, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(150)),
        ) {
            Column {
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

// =============================================================================
// FLAGSHIP COUI 2.1.0 PHONE-FRAME LIVE INTERFACE & LAYOUT PREVIEW
// =============================================================================
@Composable
internal fun DisplayThemeLivePreview(
    state: UiAppearanceState,
    modifier: Modifier = Modifier,
    colors: SettingsColors? = null,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val previewColors = remember(context, systemDark, state) {
        SettingsColors.fromAppearance(context, systemDark, state)
    }
    val hostColors = colors ?: previewColors
    var previewTabIdx by rememberSaveable { mutableIntStateOf(0) }
    val previewTab = if (previewTabIdx == 0) DashboardTab.HOME else DashboardTab.MODULES
    val frameShape = remember { SquircleShape(26.dp) }
    val screenShape = remember { SquircleShape(22.dp) }

    Card(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = hostColors.cardCorner,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(color = hostColors.card),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().height(326.dp),
                contentAlignment = Alignment.Center,
            ) {
                // COUI ambient radial spotlight behind the phone frame
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    previewColors.accent.copy(alpha = if (hostColors.dark) 0.28f else 0.20f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )

                // Realistic ColorOS 17 Phone Frame (9 : 19.5)
                Box(
                    Modifier
                        .height(312.dp)
                        .aspectRatio(9f / 19.5f)
                        .border(1.4.dp, Color(0xFF4C5361), frameShape)
                        .background(Color(0xFF0A0C10), frameShape)
                        .padding(4.5.dp)
                        .clip(screenShape)
                        .background(previewColors.canvas),
                ) {
                    val hostDensity = LocalDensity.current
                    val previewDensity = remember(hostDensity) {
                        Density(hostDensity.density * 0.37f, hostDensity.fontScale)
                    }
                    CompositionLocalProvider(LocalDensity provides previewDensity) {
                        COUITheme(colors = previewColors.scheme) {
                            PhoneScreenPreviewBody(
                                previewColors = previewColors,
                                state = state,
                                selectedTab = previewTab,
                                onSelectTab = { t ->
                                    previewTabIdx = if (t == DashboardTab.MODULES) 1 else 0
                                },
                            )
                        }
                    }
                }
            }

            // Live Home / Modules preview switcher (COUI SegmentButton)
            SegmentButton(
                items = listOf(
                    stringResource(R.string.customizer_home),
                    stringResource(R.string.customizer_modules),
                ),
                selectedIndex = previewTabIdx,
                onSelectedIndexChange = { previewTabIdx = it },
                modifier = Modifier.fillMaxWidth(0.72f),
            )
        }
    }
}

@Composable
private fun PhoneScreenPreviewBody(
    previewColors: SettingsColors,
    state: UiAppearanceState,
    selectedTab: DashboardTab,
    onSelectTab: (DashboardTab) -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val material = rememberSettingsBackdrop(backdrop)
    val cardCorner = previewColors.cardCorner

    Box(Modifier.fillMaxSize().background(previewColors.canvas)) {
        // Screen content layer captured into COUI LayerBackdrop for authentic live blur behind nav pill!
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            if (selectedTab == DashboardTab.MODULES && state.featuresBackgroundGlow) {
                FeatureBackgroundEffect(
                    dark = previewColors.dark,
                    surface = previewColors.canvas,
                    accent = previewColors.accent,
                )
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .padding(start = 18.dp, end = 18.dp, top = 46.dp, bottom = 78.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header row (large COUI title + optional actions)
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(selectedTab.label),
                        color = previewColors.primary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!state.bottomBarMode.visible) {
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(previewColors.card)
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            listOf(DashboardTab.HOME, DashboardTab.MODULES).forEach { tab ->
                                val isSel = tab == selectedTab
                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(if (isSel) previewColors.accent else Color.Transparent)
                                        .clickable { onSelectTab(tab) }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(tab.label),
                                        color = if (isSel) Color.White else previewColors.primary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    } else if (selectedTab == DashboardTab.MODULES) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(previewColors.card),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh_restart),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = previewColors.primary,
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = Triple(selectedTab, state.featuresNewStyle, state.uiStyle),
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "phoneContentPreview",
                ) { (tab, newGridStyle, uiStyle) ->
                    if (tab == DashboardTab.HOME) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            // Real Red-Flower Hero Banner
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(124.dp)
                                    .clip(SquircleShape(previewColors.cardCorner)),
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.astro_home_hero),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize(),
                                )
                                Box(
                                    Modifier.matchParentSize().background(
                                        Brush.horizontalGradient(
                                            0f to Color(0xCC160204),
                                            0.6f to Color(0x801E0306),
                                            1f to Color(0x221A0204),
                                        ),
                                    ),
                                )
                                Column(
                                    Modifier.align(Alignment.BottomStart).padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("AstroResize", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                    Box(
                                        Modifier.clip(CircleShape).background(previewColors.accent.copy(alpha = 0.85f))
                                            .padding(horizontal = 9.dp, vertical = 2.dp),
                                    ) {
                                        Text(uiStyle.label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            // Side-by-side COUI Status Cards
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                listOf("Root status" to "KernelSU", "LSPosed" to "Active · API 102").forEach { (h, sub) ->
                                    Card(
                                        modifier = Modifier.weight(1f),
                                        cornerRadius = cardCorner,
                                        insideMargin = PaddingValues(0.dp),
                                        colors = CardDefaults.defaultColors(color = previewColors.card),
                                    ) {
                                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(h, color = previewColors.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(sub, color = previewColors.secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }

                            // System Info COUI Card
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = cardCorner,
                                insideMargin = PaddingValues(0.dp),
                                colors = CardDefaults.defaultColors(color = previewColors.card),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                    PreviewInfoRow(previewColors, "Country / Region", "IN India", "🇮🇳")
                                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = previewColors.divider)
                                    PreviewInfoRow(previewColors, "Android / API", "Android 15 / API 35", "15")
                                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = previewColors.divider)
                                    PreviewInfoRow(previewColors, "Device model", "RMX3785", null)
                                }
                            }
                        }
                    } else if (newGridStyle) {
                        // Modern 2-column COUI Squircle Feature Grid Preview
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PreviewModuleGridCard(
                                    title = stringResource(R.string.control_centre),
                                    badge = "On",
                                    iconRes = R.drawable.ic_module_controls,
                                    tint = previewColors.accent,
                                    colors = previewColors,
                                    cornerRadius = cardCorner,
                                    modifier = Modifier.weight(1f),
                                )
                                PreviewModuleGridCard(
                                    title = stringResource(R.string.glass_page_title),
                                    badge = "COUI",
                                    iconRes = R.drawable.ic_customizer_mark,
                                    tint = Color(0xFF00B8D4),
                                    colors = previewColors,
                                    cornerRadius = cardCorner,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PreviewModuleGridCard(
                                    title = stringResource(R.string.notifications_module_title),
                                    badge = "Stack",
                                    iconRes = R.drawable.ic_cc_bell,
                                    tint = Color(0xFFFF8F00),
                                    colors = previewColors,
                                    cornerRadius = cardCorner,
                                    modifier = Modifier.weight(1f),
                                )
                                PreviewModuleGridCard(
                                    title = stringResource(R.string.launcher_title),
                                    badge = "COUI",
                                    iconRes = R.drawable.ic_tab_home,
                                    tint = Color(0xFF24B865),
                                    colors = previewColors,
                                    cornerRadius = cardCorner,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            PreviewModuleGridCard(
                                title = stringResource(R.string.lock_screen_widgets),
                                badge = null,
                                iconRes = R.drawable.ic_module_widgets,
                                tint = previewColors.scheme.purple,
                                colors = previewColors,
                                cornerRadius = cardCorner,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        // Classic COUI Grouped List Preview
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = cardCorner,
                            insideMargin = PaddingValues(0.dp),
                            colors = CardDefaults.defaultColors(color = previewColors.card),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                val rows = listOf(
                                    Triple(stringResource(R.string.control_centre), R.drawable.ic_module_controls, previewColors.accent),
                                    Triple(stringResource(R.string.glass_page_title), R.drawable.ic_customizer_mark, Color(0xFF00B8D4)),
                                    Triple(stringResource(R.string.notifications_module_title), R.drawable.ic_cc_bell, Color(0xFFFF8F00)),
                                    Triple(stringResource(R.string.launcher_title), R.drawable.ic_tab_home, Color(0xFF24B865)),
                                    Triple(stringResource(R.string.lock_screen_widgets), R.drawable.ic_module_widgets, previewColors.scheme.purple),
                                )
                                rows.forEachIndexed { idx, (label, iconRes, tint) ->
                                    if (idx > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = previewColors.divider)
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Box(
                                            Modifier.size(30.dp).clip(SquircleShape(10.dp)).background(tint.copy(alpha = 0.16f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(painterResource(iconRes), null, Modifier.size(16.dp), tint = tint)
                                        }
                                        Text(label, color = previewColors.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Authentic COUI Phone Status Bar + Camera Cutout
        PreviewPhoneStatusBar(ink = previewColors.primary)

        // Authentic Real COUI / LiquidGlass / Standard Bottom Bar inside the phone!
        when (state.bottomBarMode) {
            BottomBarMode.Coui -> {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp),
                ) {
                    CompositionLocalProvider(LocalMaterialBackdrop provides material) {
                        FloatingNavigationBar(
                            materialEffect = true,
                            expansionVisible = selectedTab == DashboardTab.MODULES,
                            defaultWindowInsetsPadding = false,
                            horizontalOutSidePadding = 12.dp,
                            expansion = {
                                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                                    IconButton(
                                        onClick = {},
                                        material = true,
                                        cornerRadius = 28.dp,
                                        minWidth = 56.dp,
                                        minHeight = 56.dp,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_nav_search),
                                            contentDescription = null,
                                            modifier = Modifier.size(22.dp),
                                            tint = previewColors.primary,
                                        )
                                    }
                                }
                            },
                        ) {
                            DashboardTab.entries.forEach { tab ->
                                FloatingNavigationBarItem(
                                    selected = selectedTab == tab,
                                    icon = ImageVector.vectorResource(tab.icon),
                                    label = if (state.bottomBarHideLabels) "" else stringResource(tab.label),
                                    onClick = { onSelectTab(tab) },
                                    colors = FloatingNavigationBarDefaults.itemColors(selectedColor = previewColors.accent),
                                )
                            }
                        }
                    }
                }
            }

            BottomBarMode.LiquidGlass -> {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LiquidGlassNavigationPill(
                            backdrop = backdrop,
                            colors = previewColors,
                            selected = selectedTab,
                            hideLabels = state.bottomBarHideLabels,
                            onSelect = onSelectTab,
                        )
                        if (selectedTab == DashboardTab.MODULES) {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(if (previewColors.dark) Color(0x70161B24) else Color(0x99FFFFFF))
                                    .border(1.2.dp, Color.White.copy(alpha = if (previewColors.dark) 0.45f else 0.85f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_nav_search),
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                    tint = previewColors.primary,
                                )
                            }
                        }
                    }
                }
            }

            BottomBarMode.Standard -> {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(previewColors.card.copy(alpha = 0.96f))
                        .padding(top = 8.dp, bottom = 18.dp, start = 14.dp, end = 14.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DashboardTab.entries.forEach { tab ->
                            val isSel = tab == selectedTab
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectTab(tab) }
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    painter = painterResource(tab.icon),
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                    tint = if (isSel) previewColors.accent else previewColors.secondary,
                                )
                                if (!state.bottomBarHideLabels) {
                                    Text(
                                        text = stringResource(tab.label),
                                        color = if (isSel) previewColors.accent else previewColors.secondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            BottomBarMode.Off -> Unit
        }

        // Bottom Gesture Indicator Pill
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .size(width = 112.dp, height = 4.5.dp)
                .clip(CircleShape)
                .background(previewColors.primary.copy(alpha = 0.48f)),
        )
    }
}

@Composable
private fun PreviewInfoRow(
    colors: SettingsColors,
    title: String,
    subtitle: String,
    badge: String?,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text(subtitle, color = colors.secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge != null) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.14f))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(badge, color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PreviewModuleGridCard(
    title: String,
    badge: String?,
    iconRes: Int,
    tint: Color,
    colors: SettingsColors,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.height(106.dp),
        cornerRadius = cornerRadius,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(color = colors.card.copy(alpha = if (colors.dark) 0.90f else 0.95f)),
    ) {
        Column(
            Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).clip(SquircleShape(12.dp)).background(tint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(iconRes), null, Modifier.size(18.dp), tint = tint)
                }
                if (badge != null) {
                    Box(Modifier.clip(CircleShape).background(tint.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text(badge, color = tint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text(title, color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PreviewPhoneStatusBar(ink: Color) {
    Box(Modifier.fillMaxWidth().height(34.dp)) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("12:00", color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(width = 16.dp, height = 11.dp)) {
                    val bw = size.width / 6f
                    repeat(4) { idx ->
                        val bh = size.height * (0.35f + 0.21f * idx)
                        drawRoundRect(
                            color = ink,
                            topLeft = Offset(idx * size.width / 4f, size.height - bh),
                            size = Size(bw, bh),
                            cornerRadius = CornerRadius(bw * 0.4f),
                        )
                    }
                }
                Text("5G", color = ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Canvas(Modifier.size(width = 20.dp, height = 10.dp)) {
                    drawRoundRect(ink, size = Size(size.width * 0.86f, size.height), cornerRadius = CornerRadius(2.5.dp.toPx()))
                    drawRoundRect(
                        ink.copy(alpha = 0.55f),
                        topLeft = Offset(size.width * 0.91f, size.height * 0.28f),
                        size = Size(size.width * 0.09f, size.height * 0.44f),
                        cornerRadius = CornerRadius(1.dp.toPx()),
                    )
                }
            }
        }
        // Punch-hole camera cutout
        Box(
            Modifier
                .align(Alignment.Center)
                .size(width = 18.dp, height = 18.dp)
                .clip(CircleShape)
                .background(Color(0xFF0A0C10)),
        )
    }
}

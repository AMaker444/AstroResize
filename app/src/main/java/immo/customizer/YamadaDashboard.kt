package immo.customizer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import immo.yamada.R
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.blur
import io.github.suqi8.coui.kmp.blur.drawBackdrop
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.COUIMaterialEffect.materialPanel
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme

internal enum class DashboardTab(val label: Int, val icon: Int) {
    HOME(R.string.customizer_home, R.drawable.ic_tab_home),
    MODULES(R.string.customizer_modules, R.drawable.ic_tab_modules),
    SETTINGS(R.string.customizer_settings, R.drawable.ic_dashboard_settings),
}

private val dockMargin = 10.dp

@Composable
internal fun YamadaDashboard(
    colors: SettingsColors,
    appearance: UiAppearanceState,
    active: Boolean,
    screen: @Composable (DashboardTab, Dp, (DashboardTab) -> Unit) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(DashboardTab.HOME) }
    var dockSpace by remember { mutableStateOf(66.dp) }
    val tabState = rememberSaveableStateHolder()
    val backdrop = rememberLayerBackdrop()
    val material = rememberSettingsBackdrop(backdrop)
    val density = LocalDensity.current

    BackHandler(enabled = active && selected != DashboardTab.HOME) { selected = DashboardTab.HOME }
    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        AnimatedContent(
            targetState = selected,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            transitionSpec = {
                val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (fadeIn(tween(100), initialAlpha = .9f) + slideInHorizontally(tween(150)) { direction * it / 18 }) togetherWith
                    (fadeOut(tween(90)) + slideOutHorizontally(tween(150)) { -direction * it / 24 })
            },
            label = "dashboard tabs",
        ) { tab ->
            val effectiveDock = if (appearance.bottomBarMode.visible) dockSpace else 0.dp
            tabState.SaveableStateProvider(tab.name) {
                screen(tab, effectiveDock) { next -> selected = next }
            }
        }

        when (appearance.bottomBarMode) {
            BottomBarMode.Coui -> {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(bottom = dockMargin)
                        .onSizeChanged { dockSpace = with(density) { it.height.toDp() } + dockMargin },
                ) {
                    CompositionLocalProvider(LocalMaterialBackdrop provides material) {
                        FloatingNavigationBar(
                            materialEffect = true,
                            defaultWindowInsetsPadding = false,
                            horizontalOutSidePadding = 12.dp,
                        ) {
                            DashboardTab.entries.forEach { tab ->
                                FloatingNavigationBarItem(
                                    selected = selected == tab,
                                    icon = ImageVector.vectorResource(tab.icon),
                                    label = if (appearance.bottomBarHideLabels) "" else stringResource(tab.label),
                                    onClick = { selected = tab },
                                    colors = FloatingNavigationBarDefaults.itemColors(
                                        selectedColor = colors.accent,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            BottomBarMode.LiquidGlass -> {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(bottom = dockMargin)
                        .onSizeChanged { dockSpace = with(density) { it.height.toDp() } + dockMargin },
                ) {
                    LiquidGlassNavigationPill(
                        backdrop = backdrop,
                        colors = colors,
                        selected = selected,
                        hideLabels = appearance.bottomBarHideLabels,
                        onSelect = { selected = it },
                    )
                }
            }

            BottomBarMode.Standard -> {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(colors.card.copy(alpha = 0.96f))
                        .border(0.5.dp, colors.divider, RoundedCornerShape(0.dp))
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .onSizeChanged { dockSpace = with(density) { it.height.toDp() } },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DashboardTab.entries.forEach { tab ->
                            val isSel = selected == tab
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { selected = tab }
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = ImageVector.vectorResource(tab.icon),
                                    contentDescription = stringResource(tab.label),
                                    modifier = Modifier.size(22.dp),
                                    tint = if (isSel) colors.accent else colors.secondary,
                                )
                                if (!appearance.bottomBarHideLabels) {
                                    Text(
                                        text = stringResource(tab.label),
                                        color = if (isSel) colors.accent else colors.secondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            BottomBarMode.Off -> Unit
        }
    }
}

@Composable
private fun LiquidGlassNavigationPill(
    backdrop: LayerBackdrop,
    colors: SettingsColors,
    selected: DashboardTab,
    hideLabels: Boolean,
    onSelect: (DashboardTab) -> Unit,
) {
    val blurPx = with(LocalDensity.current) { 22.dp.toPx() }
    val glassFill = if (colors.dark) Color(0x66161B24) else Color(0x88FFFFFF)
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (colors.dark) 0.65f else 0.92f),
            Color(0xFF7CE6FF).copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.14f),
            Color(0xFFFFA8E6).copy(alpha = 0.28f),
            Color.White.copy(alpha = if (colors.dark) 0.50f else 0.78f),
        ),
        start = Offset.Zero,
        end = Offset(520f, 160f),
    )
    Box(
        Modifier
            .clip(CircleShape)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = { blur(blurPx) },
                highlight = { null },
            )
            .background(glassFill)
            .border(1.25.dp, rimBrush, CircleShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DashboardTab.entries.forEach { tab ->
                val isSel = selected == tab
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(
                            if (isSel) {
                                if (colors.dark) Color.White.copy(alpha = 0.14f) else colors.accent.copy(alpha = 0.14f)
                            } else Color.Transparent,
                        )
                        .then(
                            if (isSel) Modifier.border(
                                0.8.dp,
                                Color.White.copy(alpha = if (colors.dark) 0.26f else 0.55f),
                                CircleShape,
                            ) else Modifier,
                        )
                        .clickable { onSelect(tab) }
                        .padding(horizontal = if (hideLabels) 18.dp else 16.dp, vertical = if (hideLabels) 10.dp else 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(tab.icon),
                            contentDescription = stringResource(tab.label),
                            modifier = Modifier.size(21.dp),
                            tint = if (isSel) colors.accent else colors.primary.copy(alpha = 0.72f),
                        )
                        if (!hideLabels) {
                            Text(
                                text = stringResource(tab.label),
                                color = if (isSel) colors.accent else colors.primary.copy(alpha = 0.72f),
                                fontSize = 10.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun YamadaHero(version: String) {
    val picture = rememberLayerBackdrop()
    val material = rememberSettingsBackdrop(picture)
    val materialColors = remember { SettingsColors(true).scheme }
    val interaction = remember { MutableInteractionSource() }
    val title = stringResource(R.string.customizer_name)
    Box(Modifier.fillMaxWidth().heightIn(min = 164.dp).clip(SquircleShape(28.dp))) {
        Box(Modifier.matchParentSize().layerBackdrop(picture).background(Color(0xFF201923))) {
            LandscapeArtwork(Modifier.matchParentSize())
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(
                        0f to Color(0xDB111017), .36f to Color(0xA0111017), .74f to Color(0x16111017),
                    ),
                ),
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x50110C16))),
                ),
            )
        }
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 18.dp, top = 18.dp, bottom = 17.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                title, Modifier.semantics { heading() },
                color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.SemiBold,
            )
            COUITheme(colors = materialColors) {
                CompositionLocalProvider(LocalMaterialBackdrop provides material) {
                    Box(
                        Modifier.defaultMinSize(minWidth = 54.dp, minHeight = 34.dp)
                            .materialPanel(interaction, cornerRadius = 50.dp, enabled = true, motionEnabled = false)
                            .padding(horizontal = 13.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(version, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun LandscapeArtwork(modifier: Modifier) {
    Layout(
        modifier = modifier,
        content = {
            Image(painterResource(R.drawable.yamada_hero), contentDescription = null, contentScale = ContentScale.Crop)
        },
    ) { content, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val artwork = content.single().measure(Constraints.fixed(height, width))
        layout(width, height) {
            artwork.placeWithLayer((width - height) / 2, (height - width) / 2) { rotationZ = -90f }
        }
    }
}

package immo.customizer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import immo.controlcentre.PanelSettings
import immo.launcher.LauncherSettings
import immo.onboarding.OnboardingActivity
import immo.onboarding.OnboardingPreferences
import immo.yamada.LockeryApplication
import immo.yamada.R
import immo.yamada.WidgetActivity
import immo.yamada.WidgetSettings
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.window.WindowDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val settingsWrites = Dispatchers.IO.limitedParallelism(1)

open class CustomizerActivity : ComponentActivity() {
    private enum class Page { HOME, GRID, GRID_APPEARANCE, LIQUID_GLASS, LAUNCHER, DISPLAY_THEME }
    private enum class Export(val title: Int, val incomplete: Int, val failed: Int) {
        REPORT(R.string.report_export, R.string.report_logs_unavailable, R.string.report_failed),
        APKS(R.string.apks_export, R.string.apks_incomplete, R.string.apks_failed),
    }
    private enum class Restart(val title: Int, val description: Int, val command: String) {
        SYSTEM_UI(
            R.string.restart_system_ui,
            R.string.restart_system_ui_help,
            "pid=\$(/system/bin/pidof -s ${WidgetSettings.SYSTEM_UI}) && kill -TERM \"\$pid\"",
        ),
        LAUNCHER(
            R.string.restart_launcher,
            R.string.restart_launcher_help,
            "/system/bin/am force-stop --user current ${LauncherSettings.PACKAGE}",
        ),
        WALLPAPERS(
            R.string.restart_wallpapers,
            R.string.restart_wallpapers_help,
            "/system/bin/am force-stop --user current ${WidgetSettings.EDITOR}",
        ),
    }

    private val page by lazy {
        if (this is CustomizerDetailActivity) {
            Page.entries.firstOrNull { it.name == intent.getStringExtra("page") } ?: Page.HOME
        } else Page.HOME
    }

    private var gridEnabled by mutableStateOf(false)
    private var widgetCount by mutableIntStateOf(0)
    private var exporting by mutableStateOf<Export?>(null)
    private var restarting by mutableStateOf<Restart?>(null)
    private var standaloneGrid by mutableStateOf(false)
    private val moduleConnection get() = (application as LockeryApplication).moduleConnected
    private val version by lazy {
        packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            .versionName.orEmpty()
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppAppearance.load(this)
        AppLocale.getSelectedTag(this)
        if (page == Page.HOME && !OnboardingPreferences.isCompleted(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            finish()
            return
        }
        enableEdgeToEdge()
        setContent {
            val appearance by AppAppearance.state.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val colors = remember(systemDark, appearance) {
                SettingsColors.fromAppearance(this@CustomizerActivity, systemDark, appearance)
            }
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !colors.dark
                controller.isAppearanceLightNavigationBars = !colors.dark
            }
            COUITheme(colors = colors.scheme) {
                CustomizerScreen(colors, appearance)
            }
        }
        if (page == Page.HOME && savedInstanceState == null) openWidgetLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openWidgetLink(intent)
    }

    override fun onResume() {
        super.onResume()
        AppAppearance.load(this)
        refreshModules()
    }

    private fun refreshModules() {
        if (page != Page.HOME && page != Page.GRID) return
        lifecycleScope.launch {
            if (page == Page.HOME) {
                widgetCount = withContext(Dispatchers.IO) { WidgetSettings.instances(applicationContext).count { it.active } }
            }
            standaloneGrid = withContext(Dispatchers.IO) { PanelSettings.standaloneInstalled(applicationContext) }
        }
        gridEnabled = PanelSettings.configured(this)
    }

    private fun saveSetting(write: () -> Boolean, restore: () -> Unit) {
        lifecycleScope.launch {
            if (!withContext(settingsWrites + NonCancellable) { write() }) {
                restore()
                toast(R.string.customizer_save_error)
            }
        }
    }

    private fun openWidgetLink(intent: Intent?) {
        if (intent?.action == "immo.yamada.action.EDIT_WIDGETS") openWidgetEditor()
    }

    private fun openWidgetEditor() = startActivity(Intent(this, WidgetActivity::class.java))

    private fun export(kind: Export, includeLogs: Boolean = false) {
        if (exporting != null) return
        exporting = kind
        lifecycleScope.launch {
            try {
                val archive = withContext(Dispatchers.IO) {
                    when (kind) {
                        Export.REPORT -> BugReport.createDiagnostics(application as LockeryApplication, mapOf(
                            "Control centre grid enabled" to PanelSettings.configured(applicationContext).toString(),
                            "Lock screen widgets configured" to WidgetSettings.instances(applicationContext).count { it.active }.toString(),
                            "LSPosed preferences service connected" to moduleConnection.value.toString(),
                        ), includeLogs)
                        Export.APKS -> BugReport.createSystemApks(applicationContext)
                    }
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, archive.uri)
                    clipData = ClipData.newRawUri("AstroResize", archive.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, getString(kind.title)))
                if (archive.incomplete) toast(kind.incomplete)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ActivityNotFoundException) {
                toast(R.string.report_share_unavailable)
            } catch (_: Exception) {
                toast(kind.failed)
            } finally {
                exporting = null
            }
        }
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun restart(target: Restart) {
        if (restarting != null || exporting != null) return
        val wallpapers = if (target == Restart.WALLPAPERS) {
            Intent(Intent.ACTION_SET_WALLPAPER).setPackage(WidgetSettings.EDITOR)
        } else null
        if (wallpapers != null && wallpapers.resolveActivity(packageManager) == null) {
            toast(R.string.restart_wallpapers_unavailable)
            return
        }
        restarting = target
        lifecycleScope.launch {
            try {
                if (!withContext(Dispatchers.IO) { runRootCommand(target.command, 60) }) {
                    toast(R.string.restart_failed)
                } else if (wallpapers != null) {
                    startActivity(wallpapers)
                } else if (target == Restart.LAUNCHER) {
                    toast(R.string.restart_launcher_started)
                } else {
                    toast(R.string.restart_system_ui_started)
                }
            } catch (_: ActivityNotFoundException) {
                toast(R.string.restart_wallpapers_unavailable)
            } catch (_: SecurityException) {
                toast(R.string.restart_wallpapers_unavailable)
            } finally {
                restarting = null
            }
        }
    }

    private fun openDashboardLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            toast(R.string.dashboard_link_error)
        }
    }

    @Composable
    private fun CustomizerScreen(colors: SettingsColors, appearance: UiAppearanceState) {
        var pages by rememberSaveable { mutableStateOf(arrayListOf(page)) }
        val stateHolder = rememberSaveableStateHolder()
        val current = pages.last()
        fun back() {
            if (pages.size > 1) pages = ArrayList(pages.dropLast(1)) else finish()
        }
        BackHandler(enabled = pages.size > 1, onBack = ::back)
        AnimatedContent(
            targetState = current,
            transitionSpec = {
                val direction = if (initialState in pages) 1 else -1
                (fadeIn(tween(105), initialAlpha = .94f) +
                    slideInHorizontally(tween(150)) { direction * it / 20 }) togetherWith
                    (fadeOut(tween(90)) + slideOutHorizontally(tween(150)) { -direction * it / 28 })
            },
            label = "settings pages",
        ) { visible ->
            stateHolder.SaveableStateProvider(visible.name) {
                PageContent(colors, appearance, visible, active = visible == current, openPage = { next ->
                    if (next != pages.last()) pages = ArrayList(pages + next)
                }, onBack = ::back)
            }
        }
    }

    @Composable
    private fun PageContent(
        colors: SettingsColors,
        appearance: UiAppearanceState,
        page: Page,
        active: Boolean,
        openPage: (Page) -> Unit,
        onBack: () -> Unit,
    ) {
        val connected by moduleConnection.collectAsState()
        val back = stringResource(R.string.customizer_back)
        if (page == Page.HOME) {
            YamadaDashboard(colors, appearance, active) { tab, dockSpace, selectTab ->
                SettingsPage(
                    colors,
                    stringResource(tab.label),
                    back,
                    onBack = null,
                    expandedTitle = tab != DashboardTab.HOME,
                    bottomOverlay = dockSpace,
                    headerEffect = if (tab == DashboardTab.HOME) SettingsHeaderEffect.NONE else SettingsHeaderEffect.FROSTED,
                    flowingGlow = tab == DashboardTab.MODULES && appearance.featuresBackgroundGlow,
                    toolbarActions = {
                        if (!appearance.bottomBarMode.visible) {
                            Row(
                                Modifier
                                    .padding(end = 8.dp)
                                    .clip(CircleShape)
                                    .background(colors.card.copy(alpha = 0.9f))
                                    .padding(horizontal = 4.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DashboardTab.entries.forEach { t ->
                                    val isSel = tab == t
                                    Box(
                                        Modifier
                                            .clip(CircleShape)
                                            .background(if (isSel) colors.accent else Color.Transparent)
                                            .clickable { selectTab(t) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = stringResource(t.label),
                                            color = if (isSel) Color.White else colors.primary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) {
                    when (tab) {
                        DashboardTab.HOME -> HomeContent(colors, connected)
                        DashboardTab.MODULES -> ModulesContent(colors, appearance, connected, openPage)
                        DashboardTab.SETTINGS -> SettingsTabContent(colors, appearance, connected, openPage)
                    }
                }
            }
            return
        }

        val title = stringResource(when (page) {
            Page.HOME -> R.string.customizer_home
            Page.GRID -> R.string.control_centre
            Page.GRID_APPEARANCE -> R.string.grid_appearance
            Page.LIQUID_GLASS -> R.string.oshin_sysui_glass_title
            Page.LAUNCHER -> R.string.launcher_title
            Page.DISPLAY_THEME -> R.string.setting_display_theme
        })
        var glassState by remember { mutableStateOf(PanelSettings.liquidGlass(this@CustomizerActivity)) }
        var bgBlurState by remember { mutableStateOf(PanelSettings.backgroundBlur(this@CustomizerActivity)) }
        var launcherState by remember { mutableStateOf(LauncherSettings.read(this@CustomizerActivity)) }
        var showPresetDialog by rememberSaveable { mutableStateOf(false) }

        fun commitGlass(requested: PanelSettings.LiquidGlass) {
            saveSetting({ PanelSettings.setLiquidGlass(applicationContext, requested) }) {
                if (glassState == requested) glassState = PanelSettings.liquidGlass(applicationContext)
            }
        }
        fun commitBgBlur(requested: PanelSettings.BackgroundBlur) {
            saveSetting({ PanelSettings.setBackgroundBlur(applicationContext, requested) }) {
                if (bgBlurState == requested) bgBlurState = PanelSettings.backgroundBlur(applicationContext)
            }
        }
        fun commitLauncher(requested: LauncherSettings.Config) {
            saveSetting({ LauncherSettings.write(applicationContext, requested) }) {
                if (launcherState == requested) launcherState = LauncherSettings.read(applicationContext)
            }
        }

        SettingsPage(
            colors = colors,
            title = title,
            backLabel = back,
            onBack = onBack,
            toolbarActions = {
                if (page == Page.LIQUID_GLASS || page == Page.LAUNCHER) {
                    IconButton(onClick = { showPresetDialog = true }, material = true) {
                        Icon(
                            painterResource(R.drawable.ic_sparkle_presets),
                            contentDescription = stringResource(R.string.oshin_presets_title),
                            modifier = Modifier.size(21.dp),
                            tint = colors.primary,
                        )
                    }
                    IconButton(
                        onClick = {
                            if (restarting == null) {
                                restart(if (page == Page.LAUNCHER) Restart.LAUNCHER else Restart.SYSTEM_UI)
                            }
                        },
                        material = true,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_refresh_restart),
                            contentDescription = stringResource(
                                if (page == Page.LAUNCHER) R.string.restart_launcher else R.string.restart_system_ui,
                            ),
                            modifier = Modifier.size(21.dp),
                            tint = colors.primary.copy(alpha = if (restarting == null) 1f else 0.45f),
                        )
                    }
                }
            },
        ) {
            when (page) {
                Page.HOME -> Unit
                Page.GRID -> ControlCentrePageContent(colors, active, connected, openPage)
                Page.GRID_APPEARANCE -> GridAppearance(colors)
                Page.LIQUID_GLASS -> {
                    LiquidGlassSettingsContent(
                        colors = colors,
                        glass = glassState,
                        bgBlur = bgBlurState,
                        onChange = { glassState = it },
                        onCommit = { commitGlass(glassState) },
                        onImmediate = { next ->
                            glassState = next
                            commitGlass(next)
                        },
                        onBgBlurChange = { bgBlurState = it },
                        onBgBlurCommit = { commitBgBlur(bgBlurState) },
                        onBgBlurImmediate = { next ->
                            bgBlurState = next
                            commitBgBlur(next)
                        },
                        onReset = {
                            val previous = glassState
                            val prevBg = bgBlurState
                            val defaults = PanelSettings.defaultLiquidGlass()
                            val defaultBg = PanelSettings.defaultBackgroundBlur()
                            glassState = defaults
                            bgBlurState = defaultBg
                            saveSetting({
                                PanelSettings.resetLiquidGlass(applicationContext) &&
                                    PanelSettings.resetBackgroundBlur(applicationContext)
                            }) {
                                if (glassState == defaults) glassState = previous
                                if (bgBlurState == defaultBg) bgBlurState = prevBg
                            }
                        },
                    )
                }
                Page.LAUNCHER -> {
                    LauncherSettingsContent(
                        colors = colors,
                        config = launcherState,
                        restarting = restarting == Restart.LAUNCHER,
                        onChange = { launcherState = it },
                        onCommit = { commitLauncher(launcherState) },
                        onImmediate = { next ->
                            launcherState = next
                            commitLauncher(next)
                        },
                        onRestartLauncher = { restart(Restart.LAUNCHER) },
                        onReset = {
                            val previous = launcherState
                            launcherState = LauncherSettings.DEFAULT
                            saveSetting({ LauncherSettings.reset(applicationContext) }) {
                                if (launcherState == LauncherSettings.DEFAULT) launcherState = previous
                            }
                        },
                    )
                }
                Page.DISPLAY_THEME -> {
                    DisplayThemeSettingsContent(
                        colors = colors,
                        state = appearance,
                        onUpdate = { transform -> AppAppearance.update(applicationContext, transform) },
                    )
                }
            }
        }

        if (page == Page.LIQUID_GLASS || page == Page.LAUNCHER) {
            WindowDialog(
                show = showPresetDialog,
                title = stringResource(R.string.oshin_presets_title),
                summary = stringResource(R.string.oshin_presets_summary),
                onDismissRequest = { showPresetDialog = false },
            ) {
                Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        PanelSettings.LiquidGlass.STYLE_SOFT_LIGHT,
                        PanelSettings.LiquidGlass.STYLE_REFRACTION,
                        PanelSettings.LiquidGlass.STYLE_LIQUID,
                        PanelSettings.LiquidGlass.STYLE_CLEAR,
                        PanelSettings.LiquidGlass.STYLE_FROSTED,
                    ).forEach { styleId ->
                        val selected = if (page == Page.LIQUID_GLASS) {
                            glassState.style() == styleId
                        } else {
                            launcherState.glassStyle() == styleId
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) colors.accent.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable {
                                    showPresetDialog = false
                                    if (page == Page.LIQUID_GLASS) {
                                        val next = glassState.withStylePreset(styleId).withEnabled(true)
                                        glassState = next
                                        commitGlass(next)
                                    } else {
                                        val next = launcherState.withGlassStylePreset(styleId).withGlassEnabled(true)
                                        launcherState = next
                                        commitLauncher(next)
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = glassStyleLabel(styleId),
                                color = if (selected) colors.accent else colors.primary,
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            Box(
                                Modifier.size(18.dp).clip(CircleShape).border(
                                    width = if (selected) 5.dp else 1.5.dp,
                                    color = if (selected) colors.accent else colors.secondary,
                                    shape = CircleShape,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ControlCentrePageContent(
        colors: SettingsColors,
        active: Boolean,
        connected: Boolean,
        openPage: (Page) -> Unit,
    ) {
        var cascade by rememberSaveable { mutableIntStateOf(PanelSettings.configuredCascade(this@CustomizerActivity)) }
        var wideFolders by rememberSaveable { mutableStateOf(PanelSettings.configuredWideFolders(this@CustomizerActivity)) }
        SettingsGroup(colors) {
            SettingsToggle(
                stringResource(R.string.enable_grid), stringResource(R.string.enable_grid_help), gridEnabled,
            ) { checked ->
                gridEnabled = checked
                saveSetting({ PanelSettings.setConfigured(applicationContext, checked) }) {
                    if (gridEnabled == checked) gridEnabled = PanelSettings.configured(applicationContext)
                }
            }
        }
        val glassPreview = remember(active) { PanelSettings.liquidGlass(this@CustomizerActivity) }
        val glassValue = if (!glassPreview.enabled()) {
            stringResource(R.string.liquid_glass_off)
        } else {
            glassStyleLabel(glassPreview.style())
        }
        SettingsGroup(colors) {
            SettingsRow(colors, stringResource(R.string.liquid_glass),
                stringResource(R.string.liquid_glass_help),
                value = glassValue,
                onClick = { openPage(Page.LIQUID_GLASS) })
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.grid_appearance),
                stringResource(R.string.grid_appearance_help),
                onClick = { openPage(Page.GRID_APPEARANCE) })
            SettingsDivider(colors)
            SettingsToggle(stringResource(R.string.grid_wide_folders),
                stringResource(R.string.grid_wide_folders_help), wideFolders) { checked ->
                wideFolders = checked
                saveSetting({ PanelSettings.setWideFolders(applicationContext, checked) }) {
                    if (wideFolders == checked) wideFolders = PanelSettings.configuredWideFolders(applicationContext)
                }
            }
        }
        SettingsGroup(colors) {
            SettingsRow(colors, stringResource(R.string.grid_opening_cascade),
                stringResource(R.string.grid_opening_cascade_value, cascade))
            Slider(
                value = cascade.toFloat(),
                onValueChange = { cascade = it.roundToInt() },
                onValueChangeFinished = {
                    val requested = cascade
                    saveSetting({ PanelSettings.setCascade(applicationContext, requested) }) {
                        if (cascade == requested) cascade = PanelSettings.configuredCascade(applicationContext)
                    }
                },
                valueRange = 0f..200f,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }
        var bgBlur by remember { mutableStateOf(PanelSettings.backgroundBlur(this@CustomizerActivity)) }
        fun commitBgBlur(next: PanelSettings.BackgroundBlur) {
            val previous = bgBlur
            bgBlur = next
            saveSetting({ PanelSettings.setBackgroundBlur(applicationContext, next) }) {
                if (bgBlur == next) bgBlur = previous
            }
        }
        SettingsGroup(colors, stringResource(R.string.cc_bg_blur_group)) {
            SettingsToggle(
                stringResource(R.string.cc_bg_blur_enable),
                stringResource(R.string.cc_bg_blur_enable_help),
                bgBlur.enabled(),
            ) { commitBgBlur(bgBlur.withEnabled(it)) }
            if (bgBlur.enabled()) {
                SettingsDivider(colors)
                SettingsRow(colors, stringResource(R.string.cc_bg_blur_intensity),
                    value = stringResource(R.string.grid_scale_percent, bgBlur.blurPercent()))
                Slider(
                    value = bgBlur.blurPercent().toFloat(),
                    valueRange = 0f..200f,
                    onValueChange = { bgBlur = bgBlur.withBlurPercent(it.roundToInt()) },
                    onValueChangeFinished = { commitBgBlur(bgBlur) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
                SettingsDivider(colors)
                SettingsRow(colors, stringResource(R.string.cc_bg_scrim_opacity),
                    value = stringResource(R.string.grid_scale_percent, bgBlur.scrimOpacityPercent()))
                Slider(
                    value = bgBlur.scrimOpacityPercent().toFloat(),
                    valueRange = 0f..150f,
                    onValueChange = { bgBlur = bgBlur.withScrimOpacityPercent(it.roundToInt()) },
                    onValueChangeFinished = { commitBgBlur(bgBlur) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
            }
        }
        var extras by remember { mutableStateOf(PanelSettings.extras(this@CustomizerActivity)) }
        fun saveExtras(next: PanelSettings.Extras) {
            val previous = extras
            extras = next
            saveSetting({ PanelSettings.setExtras(applicationContext, next) }) {
                if (extras == next) extras = previous
            }
        }
        SettingsGroup(colors, stringResource(R.string.cc_extras_group)) {
            SettingsToggle(
                stringResource(R.string.cc_slider_percentage),
                stringResource(R.string.cc_slider_percentage_help),
                extras.sliderPercentage(),
            ) { saveExtras(extras.withSliderPercentage(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.cc_clock_seconds),
                stringResource(R.string.cc_clock_seconds_help),
                extras.clockSeconds(),
            ) { saveExtras(extras.withClockSeconds(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.cc_hide_tile_labels),
                stringResource(R.string.cc_hide_tile_labels_help),
                extras.hideTileLabels(),
            ) { saveExtras(extras.withHideTileLabels(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.cc_hide_settings_btn),
                stringResource(R.string.cc_hide_settings_btn_help),
                extras.hideSettingsBtn(),
            ) { saveExtras(extras.withHideSettingsBtn(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.cc_hide_edit_btn),
                stringResource(R.string.cc_hide_edit_btn_help),
                extras.hideEditBtn(),
            ) { saveExtras(extras.withHideEditBtn(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.cc_hide_more_btn),
                stringResource(R.string.cc_hide_more_btn_help),
                extras.hideMoreBtn(),
            ) { saveExtras(extras.withHideMoreBtn(it)) }
        }
        SettingsGroup(colors, stringResource(R.string.customizer_usage)) {
            SettingsRow(colors, stringResource(R.string.grid_edit_title), stringResource(R.string.grid_edit_help))
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.grid_resize_title), stringResource(R.string.grid_resize_help))
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.grid_pages_title), stringResource(R.string.grid_pages_help))
        }
        if (!connected) SettingsNote(colors, stringResource(R.string.lsposed_help))
        if (standaloneGrid && !gridEnabled) SettingsNote(colors, stringResource(R.string.grid_legacy_help))
    }

    @Composable
    private fun SettingsTabContent(
        colors: SettingsColors,
        appearance: UiAppearanceState,
        connected: Boolean,
        openPage: (Page) -> Unit,
    ) {
        var includeLogs by rememberSaveable { mutableStateOf(true) }
        var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
        val currentLangTag by AppLocale.selectedTag.collectAsState()
        val langLabel = AppLocale.displayName(this, currentLangTag)

        SettingsGroup(colors, stringResource(R.string.settings_personalization)) {
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.setting_display_theme),
                summary = stringResource(R.string.setting_display_theme_summary),
                value = appearance.uiStyle.label,
                onClick = { openPage(Page.DISPLAY_THEME) },
            )
            SettingsDivider(colors)
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.setting_app_language),
                summary = stringResource(R.string.setting_app_language_summary),
                value = langLabel,
                onClick = { showLanguageDialog = true },
            )
        }

        SettingsGroup(colors, stringResource(R.string.customizer_diagnostics)) {
            SettingsRow(
                colors, stringResource(Export.REPORT.title),
                stringResource(if (exporting == Export.REPORT) R.string.report_exporting else R.string.report_contents),
                enabled = exporting == null && restarting == null, onClick = { export(Export.REPORT, includeLogs) },
            )
            SettingsDivider(colors)
            SettingsRow(
                colors, stringResource(Export.APKS.title),
                stringResource(if (exporting == Export.APKS) R.string.report_exporting else R.string.apks_contents),
                enabled = exporting == null && restarting == null, onClick = { export(Export.APKS) },
            )
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.report_include_logs), stringResource(R.string.report_logs_help),
                includeLogs, enabled = exporting == null,
            ) { includeLogs = it }
        }

        RestartSettings(colors)

        SettingsGroup(colors, stringResource(R.string.customizer_about)) {
            SettingsRow(
                colors, "LSPosed",
                summary = if (!connected) stringResource(R.string.lsposed_help) else null,
                value = stringResource(if (connected) R.string.lsposed_connected else R.string.lsposed_disconnected),
            )
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.customizer_version), value = version)
            SettingsDivider(colors)
            SettingsRow(
                colors,
                stringResource(R.string.onboarding_replay),
                stringResource(R.string.onboarding_replay_help),
                onClick = {
                    startActivity(
                        Intent(this@CustomizerActivity, OnboardingActivity::class.java)
                            .putExtra(OnboardingActivity.EXTRA_REPLAY, true),
                    )
                },
            )
        }

        WindowDialog(
            show = showLanguageDialog,
            title = stringResource(R.string.setting_app_language),
            summary = stringResource(R.string.setting_app_language_summary),
            onDismissRequest = { showLanguageDialog = false },
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppLocale.options(this@CustomizerActivity).forEach { opt ->
                    val selected = opt.tag == currentLangTag
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) colors.accent.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable {
                                showLanguageDialog = false
                                if (opt.tag != currentLangTag) {
                                    AppLocale.setSelectedTag(applicationContext, opt.tag)
                                    recreate()
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = opt.nativeName,
                            color = if (selected) colors.accent else colors.primary,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        Box(
                            Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (selected) 5.dp else 1.5.dp,
                                    color = if (selected) colors.accent else colors.secondary,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun GridAppearance(colors: SettingsColors) {
        var appearance by remember { mutableStateOf(PanelSettings.appearance(this)) }
        val numberFormat = remember(resources.configuration.locales[0]) {
            java.text.NumberFormat.getNumberInstance(resources.configuration.locales[0]).apply {
                maximumFractionDigits = 1
            }
        }
        fun save() {
            val requested = appearance
            saveSetting({ PanelSettings.setAppearance(applicationContext, requested) }) {
                if (appearance == requested) appearance = PanelSettings.appearance(applicationContext)
            }
        }
        SettingsGroup(colors, stringResource(R.string.grid_corners)) {
            listOf("1×1", "2×1", "1×2", "2×2", "4×1", "4×2").forEachIndexed { index, size ->
                if (index > 0) SettingsDivider(colors)
                val radius = appearance.radiusPercent(index)
                val value = if (radius < 0) {
                    stringResource(R.string.grid_system_radius)
                } else {
                    stringResource(
                        R.string.grid_radius_percent,
                        numberFormat.format(radius.toDouble()),
                    )
                }
                SettingsRow(colors, size, value = value)
                Slider(
                    value = if (radius < 0) -5f else radius, valueRange = -5f..100f,
                    steps = 20,
                    onValueChange = {
                        appearance = appearance.withRadiusPercent(index, (it / 5).roundToInt() * 5)
                    },
                    onValueChangeFinished = ::save,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                )
            }
        }
        SettingsGroup(colors) {
            SettingsRow(colors, stringResource(R.string.grid_icon_scale),
                value = stringResource(R.string.grid_scale_percent, appearance.iconPercent()))
            Slider(
                value = appearance.iconPercent().toFloat(), valueRange = 75f..150f, steps = 14,
                onValueChange = {
                    appearance = PanelSettings.Appearance(appearance.radii(), (it / 5).roundToInt() * 5)
                },
                onValueChangeFinished = ::save,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }
        SettingsGroup(colors) {
            SettingsRow(colors, stringResource(R.string.grid_reset_appearance), onClick = {
                val previous = appearance
                val defaults = PanelSettings.defaultAppearance()
                appearance = defaults
                saveSetting({ PanelSettings.resetAppearance(applicationContext) }) {
                    if (appearance == defaults) appearance = previous
                }
            })
        }
    }

    @Composable
    private fun RestartSettings(colors: SettingsColors) {
        var target by rememberSaveable { mutableStateOf(Restart.SYSTEM_UI) }
        var confirm by rememberSaveable { mutableStateOf(false) }
        SettingsGroup(colors, stringResource(R.string.restart_group)) {
            Restart.entries.forEachIndexed { index, item ->
                if (index > 0) SettingsDivider(colors)
                SettingsRow(
                    colors, stringResource(item.title),
                    stringResource(if (restarting == item) R.string.restart_in_progress else item.description),
                    enabled = restarting == null && exporting == null,
                    onClick = {
                        target = item
                        confirm = true
                    },
                )
            }
        }
        WindowDialog(
            show = confirm,
            title = stringResource(target.title),
            summary = stringResource(target.description),
            onDismissRequest = { confirm = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(stringResource(android.R.string.cancel)) { confirm = false },
                positive = DialogButtonBarAction(stringResource(R.string.restart_confirm)) {
                    confirm = false
                    restart(target)
                },
            )
        }
    }

    @Composable
    private fun HomeContent(colors: SettingsColors, connected: Boolean) {
        var confirmRestart by rememberSaveable { mutableStateOf(false) }
        YamadaHero(version)
        SettingsGroup(colors) {
            SettingsRow(
                colors, "LSPosed",
                summary = if (!connected) stringResource(R.string.lsposed_help) else null,
                value = stringResource(if (connected) R.string.lsposed_connected else R.string.lsposed_disconnected),
            )
            SettingsDivider(colors)
            val model = Build.MODEL
            val device = if (model.startsWith(Build.MANUFACTURER, ignoreCase = true)) model
                else "${Build.MANUFACTURER} $model"
            SettingsRow(colors, stringResource(R.string.dashboard_device), value = device)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.dashboard_developer), value = "Ashjad")
            SettingsDivider(colors)
            SettingsRow(
                colors,
                stringResource(R.string.dashboard_telegram),
                value = "ASTRO_CreationOfMods",
                onClick = { openDashboardLink("https://t.me/ASTRO_CreationOfMods") },
            )
            SettingsDivider(colors)
            SettingsRow(
                colors,
                stringResource(R.string.restart_system_ui),
                summary = stringResource(
                    if (restarting == Restart.SYSTEM_UI) R.string.restart_in_progress
                    else R.string.restart_system_ui_help,
                ),
                enabled = restarting == null && exporting == null,
                onClick = { confirmRestart = true },
            )
        }
        WindowDialog(
            show = confirmRestart,
            title = stringResource(Restart.SYSTEM_UI.title),
            summary = stringResource(Restart.SYSTEM_UI.description),
            onDismissRequest = { confirmRestart = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(stringResource(android.R.string.cancel)) { confirmRestart = false },
                positive = DialogButtonBarAction(stringResource(R.string.restart_confirm)) {
                    confirmRestart = false
                    restart(Restart.SYSTEM_UI)
                },
            )
        }
    }

    @Composable
    private fun ModulesContent(
        colors: SettingsColors,
        appearance: UiAppearanceState,
        connected: Boolean,
        openPage: (Page) -> Unit,
    ) {
        val glass = PanelSettings.liquidGlass(this)
        val launcherCfg = LauncherSettings.read(this)
        val glassBadge = if (glass.enabled()) glassStyleLabel(glass.style()) else stringResource(R.string.liquid_glass_off)
        val launcherBadge = if (launcherCfg.glassEnabled()) glassStyleLabel(launcherCfg.glassStyle()) else null
        val widgetsDesc = if (widgetCount > 0) {
            pluralStringResource(R.plurals.widgets_configured, widgetCount, widgetCount)
        } else {
            stringResource(R.string.widgets_summary)
        }

        if (appearance.featuresNewStyle) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FeatureGridCard(
                        title = stringResource(R.string.control_centre),
                        subtitle = stringResource(R.string.control_centre_summary),
                        badge = if (gridEnabled) stringResource(R.string.status_on) else stringResource(R.string.liquid_glass_off),
                        iconRes = R.drawable.ic_module_controls,
                        tint = colors.accent,
                        colors = colors,
                        onClick = { openPage(Page.GRID) },
                        modifier = Modifier.weight(1f),
                    )
                    FeatureGridCard(
                        title = stringResource(R.string.liquid_glass),
                        subtitle = stringResource(R.string.liquid_glass_card_summary),
                        badge = glassBadge,
                        iconRes = R.drawable.ic_customizer_mark,
                        tint = Color(0xFF00B8D4),
                        colors = colors,
                        onClick = { openPage(Page.LIQUID_GLASS) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FeatureGridCard(
                        title = stringResource(R.string.launcher_title),
                        subtitle = stringResource(R.string.launcher_summary),
                        badge = launcherBadge,
                        iconRes = R.drawable.ic_tab_home,
                        tint = Color(0xFF24B865),
                        colors = colors,
                        onClick = { openPage(Page.LAUNCHER) },
                        modifier = Modifier.weight(1f),
                    )
                    FeatureGridCard(
                        title = stringResource(R.string.grid_appearance),
                        subtitle = stringResource(R.string.grid_appearance_help),
                        badge = null,
                        iconRes = R.drawable.ic_tab_modules,
                        tint = Color(0xFFFF8F00),
                        colors = colors,
                        onClick = { openPage(Page.GRID_APPEARANCE) },
                        modifier = Modifier.weight(1f),
                    )
                }
                FeatureGridCard(
                    title = stringResource(R.string.lock_screen_widgets),
                    subtitle = widgetsDesc,
                    badge = if (widgetCount > 0) widgetCount.toString() else null,
                    iconRes = R.drawable.ic_module_widgets,
                    tint = colors.scheme.purple,
                    colors = colors,
                    onClick = ::openWidgetEditor,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            SettingsGroup(colors) {
                SettingsRow(
                    colors, stringResource(R.string.control_centre), stringResource(R.string.control_centre_summary),
                    icon = SettingsIcon.GRID, onClick = { openPage(Page.GRID) },
                )
                SettingsDivider(colors)
                SettingsRow(
                    colors, stringResource(R.string.liquid_glass), stringResource(R.string.liquid_glass_help),
                    value = glassBadge, onClick = { openPage(Page.LIQUID_GLASS) },
                )
                SettingsDivider(colors)
                SettingsRow(
                    colors, stringResource(R.string.launcher_title), stringResource(R.string.launcher_summary),
                    value = launcherBadge, onClick = { openPage(Page.LAUNCHER) },
                )
                SettingsDivider(colors)
                SettingsRow(
                    colors, stringResource(R.string.lock_screen_widgets),
                    widgetsDesc,
                    icon = SettingsIcon.WIDGETS, onClick = ::openWidgetEditor,
                )
            }
        }
        if (!connected) SettingsNote(colors, stringResource(R.string.lsposed_help))
    }

    @Composable
    private fun FeatureGridCard(
        title: String,
        subtitle: String,
        badge: String?,
        iconRes: Int,
        tint: Color,
        colors: SettingsColors,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
    ) {
        Column(
            modifier = modifier
                .height(152.dp)
                .clip(SquircleShape(colors.cardCorner))
                .background(colors.card.copy(alpha = if (colors.dark) 0.88f else 0.94f))
                .clickable(onClick = onClick)
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(42.dp).clip(SquircleShape(14.dp)).background(tint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = tint,
                    )
                }
                if (badge != null) {
                    Box(
                        Modifier.clip(CircleShape).background(tint.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(badge, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            Column {
                Text(
                    title,
                    color = colors.primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    color = colors.secondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

class CustomizerDetailActivity : CustomizerActivity()

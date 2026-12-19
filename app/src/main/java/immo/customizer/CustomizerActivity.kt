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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import immo.controlcentre.PanelSettings
import immo.launcher.LauncherSettings
import immo.onboarding.OnboardingActivity
import immo.onboarding.OnboardingPreferences
import astro.resize.LockeryApplication
import astro.resize.R
import astro.resize.WidgetActivity
import astro.resize.WidgetSettings
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.CancelButton
import io.github.suqi8.coui.kmp.basic.DropdownImpl
import io.github.suqi8.coui.kmp.basic.InputField
import io.github.suqi8.coui.kmp.basic.ListPopupColumn
import io.github.suqi8.coui.kmp.basic.PopupPositionProvider
import io.github.suqi8.coui.kmp.basic.SearchBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.LocalDismissState
import io.github.suqi8.coui.kmp.window.WindowDialog
import io.github.suqi8.coui.kmp.window.WindowListPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val settingsWrites = Dispatchers.IO.limitedParallelism(1)

open class CustomizerActivity : ComponentActivity() {
    private enum class Page { HOME, GRID, GRID_APPEARANCE, LIQUID_GLASS, LIQUID_GLASS_TUNING, NOTIFICATIONS, LOCK_SCREEN, LAUNCHER, DISPLAY_THEME, APP_SETTINGS, DEVICE_DETAILS, SOFTWARE_UPDATE }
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
        ALL_SCOPES(
            R.string.feature_restart_all_scope_title,
            R.string.feature_restart_all_scope_confirm_summary,
            "/system/bin/am force-stop --user current ${LauncherSettings.PACKAGE}; " +
                "/system/bin/am force-stop --user current ${WidgetSettings.EDITOR}; " +
                "pid=\$(/system/bin/pidof -s ${WidgetSettings.SYSTEM_UI}) && kill -TERM \"\$pid\"",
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
        if (intent?.action == "astro.resize.action.EDIT_WIDGETS") openWidgetEditor()
    }

    private fun openWallpapersClockEditor() {
        val candidates = listOf(
            "com.oplus.wallpapers" to "com.oplus.wallpapers.home.HomeActivity",
            "com.oplus.wallpapers" to "com.oplus.wallpapers.personal.PersonalActivity",
            "com.oplus.wallpapers" to "com.oplus.wallpapers.inspiration.InspirationTemplatesActivity",
        )
        var opened = false
        for ((pkg, cls) in candidates) {
            opened = runCatching {
                startActivity(Intent().setClassName(pkg, cls))
                true
            }.getOrDefault(false)
            if (opened) break
        }
        if (!opened) {
            runCatching { startActivity(Intent("com.oplus.wallpapers.SET_STATIC_WALLPAPER")) }
                .onFailure {
                    runCatching { startActivity(Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)) }
                }
        }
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
                } else if (target == Restart.ALL_SCOPES) {
                    toast(R.string.feature_restart_scope_done)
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
            var moduleSearchVisible by rememberSaveable { mutableStateOf(false) }
            var moduleSearchQuery by rememberSaveable { mutableStateOf("") }
            var showRestartAllConfirm by rememberSaveable { mutableStateOf(false) }
            YamadaDashboard(
                colors = colors,
                appearance = appearance,
                active = active,
                onModuleSearchClick = {
                    moduleSearchVisible = !moduleSearchVisible
                    if (!moduleSearchVisible) moduleSearchQuery = ""
                },
            ) { tab, dockSpace, selectTab ->
                SettingsPage(
                    colors,
                    stringResource(tab.label),
                    back,
                    onBack = null,
                    expandedTitle = true,
                    bottomOverlay = dockSpace,
                    headerEffect = SettingsHeaderEffect.FROSTED,
                    flowingGlow = tab == DashboardTab.MODULES && appearance.featuresBackgroundGlow,
                    toolbarActions = {
                        if (tab == DashboardTab.MODULES) {
                            IconButton(
                                onClick = { showRestartAllConfirm = true },
                                enabled = restarting == null && exporting == null,
                                material = true,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_refresh_restart),
                                    contentDescription = stringResource(R.string.feature_restart_all_scope_title),
                                    modifier = Modifier.size(21.dp),
                                    tint = colors.primary,
                                )
                            }
                        }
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
                        DashboardTab.HOME -> HomeContent(colors, connected, openPage)
                        DashboardTab.MODULES -> ModulesContent(
                            colors = colors,
                            appearance = appearance,
                            connected = connected,
                            searchVisible = moduleSearchVisible,
                            searchQuery = moduleSearchQuery,
                            onSearchQueryChange = { moduleSearchQuery = it },
                            onCloseSearch = {
                                moduleSearchVisible = false
                                moduleSearchQuery = ""
                            },
                            openPage = openPage,
                        )
                        DashboardTab.ABOUT -> AboutTabContent(colors, openPage)
                    }
                }
            }
            WindowDialog(
                show = showRestartAllConfirm,
                title = stringResource(R.string.feature_restart_all_scope_confirm_title),
                summary = stringResource(R.string.feature_restart_all_scope_confirm_summary),
                onDismissRequest = { showRestartAllConfirm = false },
            ) {
                DialogButtonBar(
                    negative = DialogButtonBarAction(stringResource(android.R.string.cancel)) { showRestartAllConfirm = false },
                    positive = DialogButtonBarAction(stringResource(R.string.restart_confirm), recommended = true) {
                        showRestartAllConfirm = false
                        restart(Restart.ALL_SCOPES)
                    },
                )
            }
            return
        }

        val title = stringResource(when (page) {
            Page.HOME -> R.string.customizer_home
            Page.GRID -> R.string.control_centre
            Page.GRID_APPEARANCE -> R.string.grid_appearance
            Page.LIQUID_GLASS -> R.string.glass_page_title
            Page.LIQUID_GLASS_TUNING -> R.string.liquid_glass_settings_entry
            Page.NOTIFICATIONS -> R.string.notifications_module_title
            Page.LOCK_SCREEN -> R.string.lock_screen_module_title
            Page.LAUNCHER -> R.string.launcher_title
            Page.DISPLAY_THEME -> R.string.setting_display_theme
            Page.APP_SETTINGS -> R.string.customizer_settings
            Page.DEVICE_DETAILS -> R.string.home_device_details
            Page.SOFTWARE_UPDATE -> R.string.about_software_update
        })
        var glassState by remember { mutableStateOf(PanelSettings.liquidGlass(this@CustomizerActivity)) }
        var bgBlurState by remember { mutableStateOf(PanelSettings.backgroundBlur(this@CustomizerActivity)) }
        var notifStackState by remember { mutableStateOf(PanelSettings.notifStack(this@CustomizerActivity)) }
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
        fun commitNotifStack(requested: PanelSettings.NotifStack) {
            saveSetting({ PanelSettings.setNotifStack(applicationContext, requested) }) {
                if (notifStackState == requested) notifStackState = PanelSettings.notifStack(applicationContext)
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
                if (page == Page.LIQUID_GLASS || page == Page.LIQUID_GLASS_TUNING || page == Page.NOTIFICATIONS || page == Page.LAUNCHER || page == Page.GRID) {
                    if (page == Page.LAUNCHER) {
                        val presetIds = remember {
                            listOf(
                                PanelSettings.LiquidGlass.STYLE_COUI_GLASS,
                                PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING,
                                PanelSettings.LiquidGlass.STYLE_LIQUID,
                                PanelSettings.LiquidGlass.STYLE_REFRACTION,
                                PanelSettings.LiquidGlass.STYLE_SOFT_LIGHT,
                                PanelSettings.LiquidGlass.STYLE_CLEAR,
                                PanelSettings.LiquidGlass.STYLE_FROSTED,
                            )
                        }
                        val presetLabels = presetIds.map { glassStyleLabel(it) }
                        Box {
                            IconButton(onClick = { showPresetDialog = true }, material = true) {
                                Icon(
                                    painterResource(R.drawable.ic_sparkle_presets),
                                    contentDescription = stringResource(R.string.oshin_presets_title),
                                    modifier = Modifier.size(21.dp),
                                    tint = colors.primary,
                                )
                            }
                            WindowListPopup(
                                show = showPresetDialog,
                                alignment = PopupPositionProvider.Align.TopEnd,
                                onDismissRequest = { showPresetDialog = false },
                            ) {
                                val dismissState = LocalDismissState.current
                                ListPopupColumn {
                                    presetIds.forEachIndexed { idx, styleId ->
                                        DropdownImpl(
                                            text = presetLabels[idx],
                                            optionSize = presetIds.size,
                                            isSelected = launcherState.glassStyle() == styleId,
                                            index = idx,
                                            onSelectedIndexChange = {
                                                showPresetDialog = false
                                                dismissState?.invoke()
                                                val next = launcherState.withGlassStylePreset(styleId).withGlassEnabled(true)
                                                launcherState = next
                                                commitLauncher(next)
                                            },
                                        )
                                    }
                                }
                            }
                        }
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
                Page.GRID -> ControlCentrePageContent(
                    colors = colors,
                    connected = connected,
                    glass = glassState,
                    bgBlur = bgBlurState,
                    onGlassChange = { glassState = it },
                    onGlassCommit = { commitGlass(glassState) },
                    onGlassImmediate = { next ->
                        glassState = next
                        commitGlass(next)
                    },
                    onBgBlurChange = { bgBlurState = it },
                    onBgBlurCommit = { commitBgBlur(bgBlurState) },
                    onBgBlurImmediate = { next ->
                        bgBlurState = next
                        commitBgBlur(next)
                    },
                    openPage = openPage,
                )
                Page.GRID_APPEARANCE -> GridAppearance(colors)
                Page.LIQUID_GLASS -> {
                    GlassMainSettingsContent(
                        colors = colors,
                        glass = glassState,
                        bgBlur = bgBlurState,
                        onChange = { glassState = it },
                        onCommit = { commitGlass(glassState) },
                        onImmediate = { next ->
                            glassState = next
                            commitGlass(next)
                        },
                        onOpenLiquidGlassSettings = { openPage(Page.LIQUID_GLASS_TUNING) },
                        onOpenLauncher = { openPage(Page.LAUNCHER) },
                        onOpenControlCentreCorners = { openPage(Page.GRID_APPEARANCE) },
                        onOpenNotifications = { openPage(Page.NOTIFICATIONS) },
                        onReset = {
                            val previous = glassState
                            val defaults = PanelSettings.defaultLiquidGlass()
                            glassState = defaults
                            saveSetting({ PanelSettings.resetLiquidGlass(applicationContext) }) {
                                if (glassState == defaults) glassState = previous
                            }
                        },
                    )
                }
                Page.LIQUID_GLASS_TUNING -> {
                    LiquidGlassSubPageContent(
                        colors = colors,
                        glass = glassState,
                        bgBlur = bgBlurState,
                        onChange = { glassState = it },
                        onCommit = { commitGlass(glassState) },
                        onImmediate = { next ->
                            glassState = next
                            commitGlass(next)
                        },
                        onReset = {
                            val previous = glassState
                            val defaults = PanelSettings.defaultLiquidGlass().withEnabled(true).withStylePreset(glassState.style())
                            glassState = defaults
                            commitGlass(defaults)
                            if (previous == defaults) glassState = defaults
                        },
                    )
                }
                Page.NOTIFICATIONS -> {
                    NotificationsAndSystemUiContent(
                        colors = colors,
                        glass = glassState,
                        bgBlur = bgBlurState,
                        notifStack = notifStackState,
                        onChange = { glassState = it },
                        onCommit = { commitGlass(glassState) },
                        onImmediate = { next ->
                            glassState = next
                            commitGlass(next)
                        },
                        onNotifStackChange = { notifStackState = it },
                        onNotifStackCommit = { commitNotifStack(notifStackState) },
                        onNotifStackImmediate = { next ->
                            notifStackState = next
                            commitNotifStack(next)
                        },
                    )
                }
                Page.LOCK_SCREEN -> {
                    LockScreenCustomizationContent(
                        colors = colors,
                        glass = glassState,
                        bgBlur = bgBlurState,
                        notifStack = notifStackState,
                        widgetCount = WidgetSettings.instances(this@CustomizerActivity).count { it.active },
                        onNotifStackImmediate = { next ->
                            notifStackState = next
                            commitNotifStack(next)
                        },
                        onOpenWallpapersClockEditor = { openWallpapersClockEditor() },
                        onOpenLockWidgets = ::openWidgetEditor,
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
                Page.APP_SETTINGS -> {
                    SettingsTabContent(colors, appearance, openPage)
                }
                Page.DEVICE_DETAILS -> {
                    DeviceDetailsPageContent(colors)
                }
                Page.SOFTWARE_UPDATE -> {
                    val updateState by SoftwareUpdateManager.state.collectAsState()
                    LaunchedEffect(Unit) {
                        if (updateState.checkStatus is UpdateCheckStatus.Idle) {
                            SoftwareUpdateManager.checkForUpdates(applicationContext, version, silent = false)
                        }
                    }
                    SoftwareUpdatePageContent(
                        colors = colors,
                        installedVersion = version,
                        state = updateState,
                        onCheckUpdates = {
                            lifecycleScope.launch {
                                SoftwareUpdateManager.checkForUpdates(applicationContext, version, silent = false)
                            }
                        },
                        onDownloadAndInstall = { release ->
                            lifecycleScope.launch {
                                val file = SoftwareUpdateManager.downloadUpdate(applicationContext, release)
                                if (file != null) {
                                    if (!SoftwareUpdateManager.installApk(this@CustomizerActivity, file)) {
                                        toast(R.string.update_install_permission_hint)
                                    }
                                }
                            }
                        },
                        onInstallReadyApk = { file ->
                            if (!SoftwareUpdateManager.installApk(this@CustomizerActivity, file)) {
                                toast(R.string.update_install_permission_hint)
                            }
                        },
                        onOpenReleaseUrl = ::openDashboardLink,
                    )
                }
            }
        }
    }

    @Composable
    private fun ControlCentrePageContent(
        colors: SettingsColors,
        connected: Boolean,
        glass: PanelSettings.LiquidGlass,
        bgBlur: PanelSettings.BackgroundBlur,
        onGlassChange: (PanelSettings.LiquidGlass) -> Unit,
        onGlassCommit: () -> Unit,
        onGlassImmediate: (PanelSettings.LiquidGlass) -> Unit,
        onBgBlurChange: (PanelSettings.BackgroundBlur) -> Unit,
        onBgBlurCommit: () -> Unit,
        onBgBlurImmediate: (PanelSettings.BackgroundBlur) -> Unit,
        openPage: (Page) -> Unit,
    ) {
        var cascade by rememberSaveable { mutableIntStateOf(PanelSettings.configuredCascade(this@CustomizerActivity)) }
        var wideFolders by rememberSaveable { mutableStateOf(PanelSettings.configuredWideFolders(this@CustomizerActivity)) }
        var extras by remember { mutableStateOf(PanelSettings.extras(this@CustomizerActivity)) }

        fun saveExtras(next: PanelSettings.Extras) {
            val previous = extras
            extras = next
            saveSetting({ PanelSettings.setExtras(applicationContext, next) }) {
                if (extras == next) extras = previous
            }
        }

        // BLOCK 1: Master Control Centre Grid Switch
        SettingsGroup(colors) {
            SettingsToggle(
                stringResource(R.string.enable_grid),
                stringResource(R.string.enable_grid_help),
                gridEnabled,
            ) { checked ->
                gridEnabled = checked
                saveSetting({ PanelSettings.setConfigured(applicationContext, checked) }) {
                    if (gridEnabled == checked) gridEnabled = PanelSettings.configured(applicationContext)
                }
            }
        }

        // BLOCK 2: Layout, Corners & Animation
        SettingsGroup(colors, stringResource(R.string.cc_block_layout)) {
            SettingsRow(
                colors,
                stringResource(R.string.grid_appearance),
                stringResource(R.string.grid_appearance_help),
                onClick = { openPage(Page.GRID_APPEARANCE) },
            )
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.oshin_cc_circular_tiles),
                stringResource(R.string.oshin_cc_circular_tiles_help),
                glass.circularTiles(),
            ) { onGlassImmediate(glass.withCircularTiles(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.grid_wide_folders),
                stringResource(R.string.grid_wide_folders_help),
                wideFolders,
            ) { checked ->
                wideFolders = checked
                saveSetting({ PanelSettings.setWideFolders(applicationContext, checked) }) {
                    if (wideFolders == checked) wideFolders = PanelSettings.configuredWideFolders(applicationContext)
                }
            }
            SettingsDivider(colors)
            SettingsRow(
                colors,
                stringResource(R.string.grid_opening_cascade),
                stringResource(R.string.grid_opening_cascade_value, cascade),
            )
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

        // BLOCK 3: Tile Readability, Tint & Media
        SettingsGroup(colors, stringResource(R.string.cc_block_readability)) {
            SettingsToggle(
                stringResource(R.string.oshin_cc_black_ink),
                stringResource(R.string.oshin_cc_black_ink_help),
                glass.blackIconsAndFont(),
            ) { onGlassImmediate(glass.withBlackIconsAndFont(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.oshin_cc_auto_darken),
                stringResource(R.string.oshin_cc_auto_darken_help),
                glass.autoDarkenLightBg(),
            ) { onGlassImmediate(glass.withAutoDarkenLightBg(it)) }
            if (glass.autoDarkenLightBg()) {
                SettingsDivider(colors)
                SettingsRow(
                    colors,
                    stringResource(R.string.oshin_cc_darken_strength),
                    stringResource(R.string.oshin_cc_darken_strength_help),
                    value = stringResource(R.string.grid_scale_percent, glass.darkenStrengthPercent()),
                )
                Slider(
                    value = glass.darkenStrengthPercent().toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onGlassChange(glass.withDarkenStrengthPercent(it.roundToInt())) },
                    onValueChangeFinished = onGlassCommit,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
            }
            SettingsDivider(colors)
            SettingsRow(
                colors,
                stringResource(R.string.oshin_cc_active_tint_opacity),
                stringResource(R.string.oshin_cc_active_tint_opacity_help),
                value = stringResource(R.string.grid_scale_percent, glass.activeTintOpacityPercent()),
            )
            Slider(
                value = glass.activeTintOpacityPercent().toFloat(),
                valueRange = 0f..100f,
                onValueChange = { onGlassChange(glass.withActiveTintOpacityPercent(it.roundToInt())) },
                onValueChangeFinished = onGlassCommit,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
            )
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.liquid_glass_big_media_art),
                stringResource(R.string.liquid_glass_big_media_art_help),
                glass.bigMediaArt(),
            ) { onGlassImmediate(glass.withBigMediaArt(it)) }
            SettingsDivider(colors)
            SettingsToggle(
                stringResource(R.string.oshin_cc_secondary_panels),
                stringResource(R.string.oshin_cc_secondary_panels_help),
                glass.secondaryPanels(),
            ) { onGlassImmediate(glass.withSecondaryPanels(it)) }
        }

        // BLOCK 4: Background Blur & Dim (ONLY here — synced with Notification Panel, zero duplicates!)
        SettingsGroup(colors, stringResource(R.string.cc_bg_blur_group)) {
            SettingsToggle(
                stringResource(R.string.cc_bg_blur_enable),
                stringResource(R.string.oshin_bg_sync_help),
                bgBlur.enabled(),
            ) { onBgBlurImmediate(bgBlur.withEnabled(it)) }
            if (bgBlur.enabled()) {
                SettingsDivider(colors)
                SettingsRow(
                    colors,
                    stringResource(R.string.cc_bg_blur_intensity),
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
                    colors,
                    stringResource(R.string.cc_bg_scrim_opacity),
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

        // BLOCK 5: Header, Sliders & Chrome Extras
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

        // BLOCK 6: Usage Tips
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
    private fun AboutTabContent(
        colors: SettingsColors,
        openPage: (Page) -> Unit,
    ) {
        var showAgreements by rememberSaveable { mutableStateOf(false) }

        // Exact 1000041694.jpg About Hero Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SquircleShape(colors.cardCorner))
                .background(colors.card)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(SquircleShape(20.dp))
                    .background(Color(0xFFF3F4F8))
                    .border(1.dp, colors.divider, SquircleShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_astroresize_background),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(74.dp),
                )
                Image(
                    painter = painterResource(R.drawable.ic_astroresize_foreground),
                    contentDescription = stringResource(R.string.customizer_name),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(68.dp),
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.customizer_name),
                color = colors.primary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.home_version_prefix, version),
                color = colors.secondary,
                fontSize = 13.sp,
            )
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(Color(0xFF28B463))
                    .padding(horizontal = 12.dp, vertical = 3.dp),
            ) {
                Text(
                    text = stringResource(R.string.about_badge_release),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(R.string.about_tagline),
                color = colors.secondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
        }

        val aboutUpdateState by SoftwareUpdateManager.state.collectAsState()
        val aboutNewRelease = aboutUpdateState.availableUpdate
        // Card 1: Software update + Settings (exact 1000041694.jpg!)
        SettingsGroup(colors) {
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.about_software_update),
                summary = if (aboutNewRelease != null) stringResource(R.string.update_about_new_summary, aboutNewRelease.versionLabel) else null,
                value = aboutNewRelease?.versionLabel,
                onClick = { openPage(Page.SOFTWARE_UPDATE) },
            )
            SettingsDivider(colors)
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.customizer_settings),
                onClick = { openPage(Page.APP_SETTINGS) },
            )
        }

        // Card 2: Author + Agreements and references + GitHub repository (NO Contributors, NO duplicates!)
        SettingsGroup(colors) {
            AboutIconRow(
                colors = colors,
                title = "Ashjad (AMaker444)",
                summary = stringResource(R.string.about_author_role),
                leading = {
                    Image(
                        painter = painterResource(R.drawable.ic_author_avatar),
                        contentDescription = "Ashjad (AMaker444)",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .border(1.dp, colors.primary.copy(alpha = 0.18f), CircleShape),
                    )
                },
                onClick = { openDashboardLink("https://github.com/AMaker444") },
            )
            SettingsDivider(colors)
            AboutIconRow(
                colors = colors,
                title = stringResource(R.string.about_agreements),
                summary = stringResource(R.string.about_agreements_summary),
                leading = {
                    Icon(
                        painter = painterResource(R.drawable.ic_about_agreements),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = colors.primary,
                    )
                },
                onClick = { showAgreements = true },
            )
            SettingsDivider(colors)
            AboutIconRow(
                colors = colors,
                title = stringResource(R.string.about_github),
                summary = stringResource(R.string.about_github_summary),
                leading = {
                    Icon(
                        painter = painterResource(R.drawable.ic_about_github),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = colors.primary,
                    )
                },
                onClick = { openDashboardLink("https://github.com/AMaker444/AstroResize") },
            )
        }

        // Card 3: Telegram News + Telegram Chat (NO CI build!)
        SettingsGroup(colors) {
            AboutIconRow(
                colors = colors,
                title = stringResource(R.string.about_telegram_news),
                summary = stringResource(R.string.about_telegram_news_summary),
                leading = {
                    Icon(
                        painter = painterResource(R.drawable.ic_about_telegram),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = colors.primary,
                    )
                },
                onClick = { openDashboardLink("https://t.me/ASTRO_CreationOfMods") },
            )
            SettingsDivider(colors)
            AboutIconRow(
                colors = colors,
                title = stringResource(R.string.about_telegram_chat),
                summary = stringResource(R.string.about_telegram_chat_summary),
                leading = {
                    Icon(
                        painter = painterResource(R.drawable.ic_about_telegram),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = colors.primary,
                    )
                },
                onClick = { openDashboardLink("https://t.me/screenshots_com") },
            )
        }

        WindowDialog(
            show = showAgreements,
            title = stringResource(R.string.about_agreements),
            summary = stringResource(R.string.about_agreements_dialog_body),
            onDismissRequest = { showAgreements = false },
        ) {
            DialogButtonBar(
                negative = null,
                positive = DialogButtonBarAction(stringResource(android.R.string.ok)) { showAgreements = false },
            )
        }
    }

    @Composable
    private fun AboutIconRow(
        colors: SettingsColors,
        title: String,
        summary: String? = null,
        leading: @Composable () -> Unit,
        onClick: () -> Unit,
    ) {
        BasicComponent(
            title = title,
            summary = summary,
            onClick = onClick,
            modifier = Modifier.heightIn(min = 56.dp),
            startAction = leading,
            endActions = {
                Icon(
                    painter = painterResource(R.drawable.coui_btn_next_normal),
                    contentDescription = null,
                    modifier = Modifier.width(12.dp).height(24.dp),
                    tint = colors.chevron,
                )
            },
        )
    }

    @Composable
    private fun SettingsTabContent(
        colors: SettingsColors,
        appearance: UiAppearanceState,
        openPage: (Page) -> Unit,
    ) {
        var includeLogs by rememberSaveable { mutableStateOf(true) }
        var showClearConfigDialog by rememberSaveable { mutableStateOf(false) }
        var configBusy by remember { mutableStateOf(false) }

        val exportConfigLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(ConfigBackup.MIME_TYPE),
        ) { uri ->
            if (uri == null || configBusy) return@rememberLauncherForActivityResult
            configBusy = true
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { ConfigBackup.exportToUri(applicationContext, uri) }
                    toast(R.string.setting_export_config_done)
                } catch (_: Throwable) {
                    toast(R.string.setting_export_config_failed)
                } finally {
                    configBusy = false
                }
            }
        }

        val importConfigLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri == null || configBusy) return@rememberLauncherForActivityResult
            configBusy = true
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { ConfigBackup.importFromUri(applicationContext, uri) }
                    refreshModules()
                    toast(R.string.setting_import_config_done)
                    recreate()
                } catch (_: Throwable) {
                    toast(R.string.setting_import_config_failed)
                } finally {
                    configBusy = false
                }
            }
        }
        val currentLangTag by AppLocale.selectedTag.collectAsState()
        val langOptions = remember(this) { AppLocale.options(this) }
        val langSelectedIdx = langOptions.indexOfFirst { it.tag == currentLangTag }.coerceAtLeast(0)

        SettingsGroup(colors, stringResource(R.string.settings_personalization)) {
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.setting_display_theme),
                summary = stringResource(R.string.setting_display_theme_summary),
                value = appearance.uiStyle.label,
                onClick = { openPage(Page.DISPLAY_THEME) },
            )
            SettingsDivider(colors)
            CouiDropdownRow(
                colors = colors,
                title = stringResource(R.string.setting_app_language),
                summary = stringResource(R.string.setting_app_language_summary),
                items = langOptions.map { it.nativeName },
                selectedIndex = langSelectedIdx,
                onSelectedIndexChange = { idx ->
                    val chosen = langOptions.getOrNull(idx) ?: return@CouiDropdownRow
                    if (chosen.tag != currentLangTag) {
                        AppLocale.setSelectedTag(applicationContext, chosen.tag)
                        recreate()
                    }
                },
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

        SettingsGroup(colors, stringResource(R.string.section_restore_backup)) {
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.setting_export_config),
                summary = stringResource(R.string.setting_export_config_summary),
                enabled = !configBusy,
                onClick = { exportConfigLauncher.launch(ConfigBackup.defaultFileName()) },
            )
            SettingsDivider(colors)
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.setting_import_config),
                summary = stringResource(R.string.setting_import_config_summary),
                enabled = !configBusy,
                onClick = { importConfigLauncher.launch(arrayOf(ConfigBackup.MIME_TYPE, "text/*")) },
            )
            SettingsDivider(colors)
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.setting_clear_config),
                summary = stringResource(R.string.setting_clear_config_summary),
                enabled = !configBusy,
                onClick = { showClearConfigDialog = true },
            )
        }

        WindowDialog(
            show = showClearConfigDialog,
            title = stringResource(R.string.setting_clear_config_confirm_title),
            summary = stringResource(R.string.setting_clear_config_confirm_summary),
            onDismissRequest = { showClearConfigDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(stringResource(android.R.string.cancel)) { showClearConfigDialog = false },
                positive = DialogButtonBarAction(stringResource(R.string.setting_clear_config_action)) {
                    showClearConfigDialog = false
                    if (!configBusy) {
                        configBusy = true
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) { ConfigBackup.clearAll(applicationContext) }
                                refreshModules()
                                toast(R.string.setting_clear_config_done)
                                recreate()
                            } finally {
                                configBusy = false
                            }
                        }
                    }
                },
            )
        }

        SettingsGroup(colors) {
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

    }

    @Composable
    private fun DeviceDetailsPageContent(colors: SettingsColors) {
        val details = remember { SystemInfoHelper.collectDeviceDetails(this) }
        SettingsGroup(colors, stringResource(R.string.device_details_battery)) {
            SettingsRow(colors, stringResource(R.string.device_details_level), value = details.batteryLevel)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.device_details_status), value = details.batteryStatus)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.device_details_temp), value = details.batteryTemp)
        }
        SettingsGroup(colors, stringResource(R.string.device_details_memory_storage)) {
            SettingsRow(colors, stringResource(R.string.device_details_ram_total), value = details.memoryTotal)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.device_details_ram_avail), value = details.memoryAvailable)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.device_details_storage_total), value = details.storageTotal)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.device_details_storage_avail), value = details.storageAvailable)
        }
        SettingsGroup(colors, stringResource(R.string.device_details_display)) {
            SettingsRow(colors, stringResource(R.string.device_details_resolution), value = details.displayResolution)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.device_details_density), value = details.displayDensity)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.device_details_refresh), value = details.displayRefreshRate)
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
    private fun HomeContent(
        colors: SettingsColors,
        connected: Boolean,
        openPage: (Page) -> Unit,
    ) {
        val sysInfo = remember { SystemInfoHelper.collectHomeInfo() }
        val updateState by SoftwareUpdateManager.state.collectAsState()
        var rootStatus by rememberSaveable { mutableStateOf("Checking…") }
        LaunchedEffect(Unit) {
            rootStatus = withContext(Dispatchers.IO) { detectRootStatusBlocking() }
        }
        LaunchedEffect(Unit) {
            SoftwareUpdateManager.checkSilentlyIfNeeded(applicationContext, version)
        }
        val lsposedText = remember(connected) {
            if (connected) {
                (application as? LockeryApplication)?.xposedStatusSummary()
                    ?: getString(R.string.lsposed_connected)
            } else {
                getString(R.string.lsposed_disconnected)
            }
        }

        // Red Flower Artwork Hero Banner (user's custom crimson flower background)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 148.dp)
                .clip(SquircleShape(26.dp)),
        ) {
            Image(
                painter = painterResource(R.drawable.astro_home_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color(0xCC160204),
                            0.55f to Color(0x8A1E0306),
                            1f to Color(0x281A0204),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.customizer_name),
                    color = Color.White,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.home_version_prefix, version),
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = sysInfo.marketName,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 14.sp,
                )
            }
        }

        // Automatic Update Notification Card on Home whenever a newer GitHub release is available
        AnimatedVisibility(
            visible = updateState.showHomeBanner,
            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
        ) {
            updateState.availableUpdate?.let { rel ->
                HomeUpdateNotificationCard(
                    colors = colors,
                    release = rel,
                    onOpenUpdatePage = { openPage(Page.SOFTWARE_UPDATE) },
                    onDismiss = { SoftwareUpdateManager.dismissHomeBanner(applicationContext, rel.tagName) },
                )
            }
        }

        // Exact 1000041692.jpg Side-by-Side Root status & LSPosed status cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 96.dp)
                    .clip(SquircleShape(colors.cardCorner))
                    .background(colors.card)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_root_status),
                    color = colors.primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = rootStatus,
                    color = colors.secondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 96.dp)
                    .clip(SquircleShape(colors.cardCorner))
                    .background(colors.card)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_lsposed_status),
                    color = colors.primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = lsposedText,
                    color = colors.secondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Exact 1000041692.jpg System Details Card (Country/Region -> Kernel version)
        SettingsGroup(colors) {
            BasicComponent(
                title = stringResource(R.string.home_country_region),
                summary = "${sysInfo.countryCode} ${sysInfo.countryName}",
                endActions = {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.canvas)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = sysInfo.countryFlag, fontSize = 18.sp)
                    }
                },
            )
            SettingsDivider(colors)
            BasicComponent(
                title = stringResource(R.string.home_android_api),
                summary = "Android ${sysInfo.androidVersion} / API ${sysInfo.apiLevel}",
                endActions = {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF28B463).copy(alpha = 0.16f))
                            .border(1.dp, Color(0xFF28B463).copy(alpha = 0.55f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = sysInfo.androidVersion,
                            color = Color(0xFF24A058),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
            )
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.home_device_model), sysInfo.deviceModel)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.home_system_version), sysInfo.systemVersion)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.home_system_arch), sysInfo.architecture)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.home_system_fingerprint), sysInfo.fingerprint)
            SettingsDivider(colors)
            SettingsRow(colors, stringResource(R.string.home_kernel_version), sysInfo.kernelVersion)
        }

        // Bottom Device details entry card (exact 1000041692.jpg!)
        SettingsGroup(colors) {
            SettingsRow(
                colors = colors,
                title = stringResource(R.string.home_device_details),
                summary = stringResource(R.string.home_device_details_summary),
                onClick = { openPage(Page.DEVICE_DETAILS) },
            )
        }
    }

    private data class ModuleEntry(
        val title: String,
        val subtitle: String,
        val badge: String?,
        val iconRes: Int,
        val tint: Color,
        val settingsIcon: SettingsIcon?,
        val keywords: String,
        val onClick: () -> Unit,
    )

    @Composable
    private fun ModulesContent(
        colors: SettingsColors,
        appearance: UiAppearanceState,
        connected: Boolean,
        searchVisible: Boolean,
        searchQuery: String,
        onSearchQueryChange: (String) -> Unit,
        onCloseSearch: () -> Unit,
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

        // Official COUI 2.1.0 SearchBar + InputField + CancelButton (metaball spring + auto keyboard!)
        AnimatedVisibility(
            visible = searchVisible,
            enter = fadeIn(tween(160)) + expandVertically(tween(200)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
        ) {
            val keyboardController = LocalSoftwareKeyboardController.current
            SearchBar(
                inputField = {
                    InputField(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        onSearch = { keyboardController?.hide() },
                        expanded = searchVisible,
                        onExpandedChange = { exp ->
                            if (!exp) onCloseSearch()
                        },
                        label = stringResource(R.string.modules_search_hint),
                    )
                },
                outsideEndAction = {
                    CancelButton(
                        text = stringResource(android.R.string.cancel),
                        onClick = {
                            keyboardController?.hide()
                            onCloseSearch()
                        },
                    )
                },
                expanded = searchVisible,
                onExpandedChange = { exp ->
                    if (!exp) onCloseSearch()
                },
                insideMargin = DpSize(0.dp, 4.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            ) {}
        }

        val stackCfg = PanelSettings.notifStack(this)
        val notifBadge = if (stackCfg.enabled()) stringResource(R.string.notif_stack_badge, stackCfg.maxLayers()) else null
        val allModules = listOf(
            ModuleEntry(
                title = stringResource(R.string.control_centre),
                subtitle = stringResource(R.string.control_centre_summary),
                badge = if (gridEnabled) stringResource(R.string.status_on) else stringResource(R.string.liquid_glass_off),
                iconRes = R.drawable.ic_module_controls,
                tint = colors.accent,
                settingsIcon = SettingsIcon.GRID,
                keywords = "control centre qs grid tiles corners slider media brightness blur dim clock extras",
                onClick = { openPage(Page.GRID) },
            ),
            ModuleEntry(
                title = stringResource(R.string.glass_page_title),
                subtitle = stringResource(R.string.glass_module_summary),
                badge = glassBadge,
                iconRes = R.drawable.ic_customizer_mark,
                tint = Color(0xFF00B8D4),
                settingsIcon = null,
                keywords = "glass liquidglass coui edge lighting rim refraction dispersion low performance blur",
                onClick = { openPage(Page.LIQUID_GLASS) },
            ),
            ModuleEntry(
                title = stringResource(R.string.notifications_module_title),
                subtitle = stringResource(R.string.notifications_module_summary),
                badge = notifBadge,
                iconRes = R.drawable.ic_cc_bell,
                tint = Color(0xFFFF8F00),
                settingsIcon = null,
                keywords = "notifications stacked group cards heads up grey mask fluid cloud volume panel",
                onClick = { openPage(Page.NOTIFICATIONS) },
            ),
            ModuleEntry(
                title = stringResource(R.string.launcher_title),
                subtitle = stringResource(R.string.launcher_summary),
                badge = launcherBadge,
                iconRes = R.drawable.ic_tab_home,
                tint = Color(0xFF24B865),
                settingsIcon = null,
                keywords = "launcher dock folder icons desktop cards recents",
                onClick = { openPage(Page.LAUNCHER) },
            ),
            ModuleEntry(
                title = stringResource(R.string.lock_screen_module_title),
                subtitle = stringResource(R.string.lock_screen_module_summary),
                badge = when (stackCfg.lockScreenStyle()) {
                    PanelSettings.NotifStack.LOCK_STYLE_STACK -> stringResource(R.string.lock_notif_style_stack)
                    PanelSettings.NotifStack.LOCK_STYLE_CAPSULE -> stringResource(R.string.lock_notif_style_capsule)
                    else -> if (stackCfg.clockContourGlow()) stringResource(R.string.lock_clock_glow_badge) else if (widgetCount > 0) widgetCount.toString() else null
                },
                iconRes = R.drawable.ic_module_widgets,
                tint = colors.scheme.purple,
                settingsIcon = SettingsIcon.WIDGETS,
                keywords = "lock screen clock resize contour glow notifications stack capsule widgets lockery wallpapers style",
                onClick = { openPage(Page.LOCK_SCREEN) },
            ),
        )

        val q = searchQuery.trim().lowercase()
        val visibleModules = if (q.isEmpty()) allModules else allModules.filter {
            it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q) || it.keywords.contains(q)
        }

        if (visibleModules.isEmpty()) {
            SettingsNote(colors, stringResource(R.string.modules_search_empty))
        } else if (appearance.featuresNewStyle) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val pairs = visibleModules.chunked(2)
                pairs.forEach { rowItems ->
                    if (rowItems.size == 2) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowItems.forEach { item ->
                                FeatureGridCard(
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    badge = item.badge,
                                    iconRes = item.iconRes,
                                    tint = item.tint,
                                    colors = colors,
                                    onClick = item.onClick,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    } else {
                        val item = rowItems[0]
                        FeatureGridCard(
                            title = item.title,
                            subtitle = item.subtitle,
                            badge = item.badge,
                            iconRes = item.iconRes,
                            tint = item.tint,
                            colors = colors,
                            onClick = item.onClick,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else {
            SettingsGroup(colors) {
                visibleModules.forEachIndexed { idx, item ->
                    if (idx > 0) SettingsDivider(colors)
                    SettingsRow(
                        colors = colors,
                        title = item.title,
                        summary = item.subtitle,
                        value = item.badge,
                        icon = item.settingsIcon,
                        onClick = item.onClick,
                    )
                }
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
        val interaction = remember { MutableInteractionSource() }
        Column(
            modifier = modifier
                .couiPressScale(interactionSource = interaction, enabled = true)
                .height(152.dp)
                .clip(SquircleShape(colors.cardCorner))
                .background(colors.card.copy(alpha = if (colors.dark) 0.88f else 0.94f))
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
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

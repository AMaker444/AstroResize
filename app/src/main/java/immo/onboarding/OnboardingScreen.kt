package immo.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import immo.controlcentre.PanelSettings
import immo.customizer.AccentPreset
import immo.customizer.AppAppearance
import immo.customizer.AppLocale
import immo.customizer.AppThemeMode
import immo.customizer.AppUiStyle
import immo.customizer.BottomBarMode
import immo.customizer.DisplayThemeLivePreview
import immo.customizer.UiAppearanceState
import immo.customizer.glassStyleLabel
import immo.customizer.runRootCommand
import astro.resize.LockeryApplication
import astro.resize.R
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Switch
import io.github.suqi8.coui.kmp.basic.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ActivationInk = Color(0xFF17181A)
private val ActivationMutedInk = Color(0xFF62666C)
private val ActivationBlue = Color(0xFF2B76F6)
private val ActivationGreen = Color(0xFF29A86B)
private val ActivationAmber = Color(0xFFE08B1F)

private enum class SetupStep {
    Welcome,
    Language,
    Appearance,
    QuickSetup,
    Environment,
    Complete,
}

private data class ActivationPage(val step: SetupStep)

@Composable
internal fun OnboardingScreen(
    initialStepName: String? = null,
    onLanguageApplied: (String) -> Unit = {},
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as? LockeryApplication
    val lspConnected by (app?.moduleConnected?.collectAsState() ?: remember { mutableStateOf(false) })
    val appearance by AppAppearance.state.collectAsState()
    val currentLanguageTag by AppLocale.selectedTag.collectAsState()

    val startStep = remember(initialStepName) {
        SetupStep.entries.firstOrNull { it.name == initialStepName } ?: SetupStep.Welcome
    }
    var step by rememberSaveable { mutableStateOf(startStep) }
    var welcomeIntroFinished by rememberSaveable { mutableStateOf(startStep != SetupStep.Welcome) }
    var isExiting by remember { mutableStateOf(false) }
    var pageTransitioning by remember { mutableStateOf(false) }
    val exitProgress = remember { Animatable(0f) }

    var gridEnabled by remember { mutableStateOf(PanelSettings.configured(context)) }
    var glassConfig by remember { mutableStateOf(PanelSettings.liquidGlass(context)) }

    var rootChecking by remember { mutableStateOf(false) }
    var rootGranted by remember { mutableStateOf(false) }
    var rootCheckedOnce by remember { mutableStateOf(false) }

    fun checkRootNow() {
        if (rootChecking) return
        rootChecking = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runRootCommand("id", 8) }
            rootGranted = ok
            rootCheckedOnce = true
            rootChecking = false
        }
    }

    LaunchedEffect(step) {
        if (step == SetupStep.Environment && !rootCheckedOnce) {
            checkRootNow()
        }
    }

    val activePage = ActivationPage(step)
    val pageTransition = updateTransition(activePage, label = "c17ActivationPageState")
    LaunchedEffect(pageTransition.currentState, pageTransition.targetState, pageTransition.isRunning, activePage) {
        if (!pageTransition.isRunning && pageTransition.currentState == activePage &&
            pageTransition.targetState == activePage) {
            pageTransitioning = false
        }
    }

    fun moveTo(next: SetupStep) {
        if (pageTransitioning || isExiting || step == next) return
        pageTransitioning = true
        step = next
    }

    BackHandler(enabled = !isExiting) {
        when (step) {
            SetupStep.Welcome -> if (welcomeIntroFinished) {
                OnboardingPreferences.setCompleted(context, true)
                onFinished()
            }
            SetupStep.Language -> moveTo(SetupStep.Welcome)
            SetupStep.Appearance -> moveTo(SetupStep.Language)
            SetupStep.QuickSetup -> moveTo(SetupStep.Appearance)
            SetupStep.Environment -> moveTo(SetupStep.QuickSetup)
            SetupStep.Complete -> moveTo(SetupStep.Environment)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer(alpha = 1f - exitProgress.value * 0.96f),
    ) {
        if (!welcomeIntroFinished && step == SetupStep.Welcome) {
            WelcomeIntro(
                onFinished = { welcomeIntroFinished = true },
            )
        } else {
            Box(Modifier.fillMaxSize()) {
                ActivationBackground()
                pageTransition.AnimatedContent(
                    transitionSpec = { c17ActivationPageTransition() },
                    contentKey = { it.step },
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (page.step) {
                        SetupStep.Welcome -> WelcomeGuidePage(
                            active = !pageTransitioning && !isExiting,
                            onNext = { moveTo(SetupStep.Language) },
                        )

                        SetupStep.Language -> LanguageSetupPage(
                            selectedTag = currentLanguageTag,
                            onSelect = { tag ->
                                if (tag != currentLanguageTag) {
                                    AppLocale.setSelectedTag(context.applicationContext, tag)
                                    onLanguageApplied(SetupStep.Language.name)
                                }
                            },
                            onBack = { moveTo(SetupStep.Welcome) },
                            onNext = { moveTo(SetupStep.Appearance) },
                        )

                        SetupStep.Appearance -> AppearanceSetupPage(
                            state = appearance,
                            onUpdate = { transform -> AppAppearance.update(context.applicationContext, transform) },
                            onBack = { moveTo(SetupStep.Language) },
                            onNext = { moveTo(SetupStep.QuickSetup) },
                        )

                        SetupStep.QuickSetup -> QuickSetupPage(
                            gridEnabled = gridEnabled,
                            glassConfig = glassConfig,
                            onGridToggle = { checked ->
                                gridEnabled = checked
                                scope.launch(Dispatchers.IO) {
                                    PanelSettings.setConfigured(context.applicationContext, checked)
                                }
                            },
                            onGlassToggle = { checked ->
                                val next = glassConfig.withEnabled(checked)
                                glassConfig = next
                                scope.launch(Dispatchers.IO) {
                                    PanelSettings.setLiquidGlass(context.applicationContext, next)
                                }
                            },
                            onGlassStyle = { styleIdx ->
                                val next = glassConfig.withStylePreset(styleIdx).withEnabled(true)
                                glassConfig = next
                                scope.launch(Dispatchers.IO) {
                                    PanelSettings.setLiquidGlass(context.applicationContext, next)
                                }
                            },
                            onKeepWhiteToggle = { checked ->
                                val next = glassConfig.withKeepWhiteActive(checked)
                                glassConfig = next
                                scope.launch(Dispatchers.IO) {
                                    PanelSettings.setLiquidGlass(context.applicationContext, next)
                                }
                            },
                            onBack = { moveTo(SetupStep.Appearance) },
                            onNext = { moveTo(SetupStep.Environment) },
                        )

                        SetupStep.Environment -> EnvironmentPage(
                            rootReady = rootGranted,
                            rootChecking = rootChecking,
                            lspReady = lspConnected,
                            onRecheck = { checkRootNow() },
                            onBack = { moveTo(SetupStep.QuickSetup) },
                            onNext = { moveTo(SetupStep.Complete) },
                        )

                        SetupStep.Complete -> CompletePage(
                            exitProgress = exitProgress.value,
                            isExiting = isExiting,
                            canFinish = !pageTransitioning && !isExiting,
                            onFinish = {
                                if (isExiting) return@CompletePage
                                isExiting = true
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        OnboardingPreferences.setCompleted(context.applicationContext, true)
                                    }
                                    exitProgress.snapTo(0f)
                                    exitProgress.animateTo(
                                        1f,
                                        tween(durationMillis = 820, easing = LinearEasing),
                                    )
                                    withFrameNanos { }
                                    onFinished()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<ActivationPage>.c17ActivationPageTransition(): ContentTransform {
    val easing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
    val forward = targetState.step > initialState.step
    val duration = 350

    if (initialState.step == SetupStep.Welcome || targetState.step == SetupStep.Welcome) {
        val enter: EnterTransition = slideInHorizontally(
            animationSpec = tween(durationMillis = duration, easing = easing),
            initialOffsetX = { width -> if (forward) width else -(width * 0.3f).toInt() },
        )
        val exit: ExitTransition = slideOutHorizontally(
            animationSpec = tween(durationMillis = duration, easing = easing),
            targetOffsetX = { width -> if (forward) -(width * 0.3f).toInt() else width },
        )
        return enter togetherWith exit
    }

    val enter = slideInHorizontally(
        animationSpec = tween(durationMillis = duration, easing = easing),
        initialOffsetX = { width -> if (forward) width else -width },
    ) + scaleIn(
        animationSpec = tween(durationMillis = duration, easing = easing),
        initialScale = 0.9f,
    )
    val exit = slideOutHorizontally(
        animationSpec = tween(durationMillis = duration, easing = easing),
        targetOffsetX = { width -> if (forward) -width else width },
    ) + scaleOut(
        animationSpec = tween(durationMillis = duration, easing = easing),
        targetScale = 0.9f,
    )
    return enter togetherWith exit
}

@Composable
private fun ActivationBackground() {
    Image(
        painter = painterResource(R.drawable.c17_guide_page_image_background),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun WelcomeIntro(onFinished: () -> Unit) {
    val firstTitle = stringResource(R.string.onboarding_welcome_first)
    val secondTitle = stringResource(R.string.onboarding_welcome_second)
    var startupCompleted by remember { mutableStateOf(false) }
    var backgroundFirstFrame by remember { mutableStateOf(false) }
    var slideDownCompleted by remember { mutableStateOf(false) }
    var welcomeTextTyping by remember { mutableStateOf(false) }
    var welcomeDollFinished by remember { mutableStateOf(false) }
    var shownTitle by remember { mutableStateOf("") }
    var secondTitleActive by remember { mutableStateOf(false) }
    val panelOffset = remember { Animatable(0f) }
    val panelCorner = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(1f) }

    LaunchedEffect(startupCompleted) {
        if (!startupCompleted) return@LaunchedEffect
        val slideEasing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
        coroutineScope {
            launch {
                panelCorner.animateTo(32f, tween(durationMillis = 300, easing = slideEasing))
            }
            launch {
                panelOffset.animateTo(72f, tween(durationMillis = 540, easing = slideEasing))
                panelOffset.animateTo(62f, tween(durationMillis = 180, easing = slideEasing))
                panelOffset.animateTo(72f, tween(durationMillis = 180, easing = slideEasing))
            }
        }
        slideDownCompleted = true
    }

    LaunchedEffect(slideDownCompleted, firstTitle, secondTitle) {
        if (!slideDownCompleted) return@LaunchedEffect
        welcomeTextTyping = true
        val secondParts = secondTitle.split('\n', limit = 2)
        val secondLead = secondParts.first() + if (secondParts.size > 1) "\n" else ""
        val characterCount = (firstTitle.length + secondTitle.length).coerceAtLeast(1)
        val intervalMillis = ((4_200L - 900L - 50L - 200L) / characterCount).coerceAtLeast(22L)
        welcomeCharacterEnds(firstTitle).forEach { end ->
            shownTitle = firstTitle.take(end)
            delay(intervalMillis)
        }
        delay(900)
        shownTitle = ""
        secondTitleActive = true
        delay(50)
        welcomeCharacterEnds(secondLead).forEach { end ->
            shownTitle = secondLead.take(end)
            delay(intervalMillis)
        }
        if (secondParts.size > 1) delay(200)
        val tail = secondParts.getOrNull(1).orEmpty()
        welcomeCharacterEnds(tail).forEach { end ->
            shownTitle = secondLead + tail.take(end)
            delay(intervalMillis)
        }
        welcomeTextTyping = false
        delay(100)
        coroutineScope {
            launch {
                panelOffset.animateTo(0f, tween(durationMillis = 600, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)))
            }
            launch {
                titleAlpha.animateTo(0f, tween(durationMillis = 400, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)))
            }
        }
        delay(48)
        onFinished()
    }

    val welcomeDollVisible = welcomeTextTyping && !welcomeDollFinished
    BootregMatteVideoSandwich(
        videoResId = R.raw.c17_guide_little_cloth,
        scaleMode = BootregVideoScaleMode.Stretch,
        playCount = 1,
        autoPlay = welcomeDollVisible,
        layersVisible = welcomeDollVisible,
        layerModifier = Modifier.requiredSize(width = 360.dp, height = 120.dp),
        onCompleted = { welcomeDollFinished = true },
        onError = { welcomeDollFinished = true },
        modifier = Modifier.fillMaxSize().background(Color.Black),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset(y = panelOffset.value.dp)
                .clip(RoundedCornerShape(topStart = panelCorner.value.dp, topEnd = panelCorner.value.dp)),
        ) {
            Image(
                painter = painterResource(R.drawable.c17_guide_page_image_background),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            if (startupCompleted) {
                BootregVideoPlayer(
                    videoResId = R.raw.c17_guide_video_background,
                    playCount = Int.MAX_VALUE,
                    scaleMode = BootregVideoScaleMode.Stretch,
                    backgroundColor = Color.Transparent,
                    onFirstFrame = { backgroundFirstFrame = true },
                    onError = { _, _ -> backgroundFirstFrame = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            WelcomeTypewriter(
                text = shownTitle,
                fullText = if (secondTitleActive) secondTitle else firstTitle,
                gradientStart = if (secondTitleActive) secondTitle.indexOf('\n').let { if (it < 0) 0 else it + 1 } else -1,
                active = slideDownCompleted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 72.dp, start = 32.dp, end = 32.dp)
                    .graphicsLayer(alpha = titleAlpha.value),
            )
        }
        if (!backgroundFirstFrame) {
            BootregVideoPlayer(
                videoResId = R.raw.c17_guide_first_startup,
                hapticResId = R.raw.c17_welcome_startup_haptic,
                playCount = 1,
                scaleMode = BootregVideoScaleMode.Stretch,
                backgroundColor = Color.Black,
                onCompleted = { startupCompleted = true },
                onError = { _, _ -> startupCompleted = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun WelcomeGuidePage(active: Boolean, onNext: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)),
    ) {
        ActivationBackground()
        BootregVideoPlayer(
            videoResId = R.raw.c17_guide_content_animation,
            hapticResId = R.raw.c17_guide_next_morph_haptic,
            playCount = 5,
            scaleMode = BootregVideoScaleMode.Stretch,
            autoPlay = active,
            visible = active,
            backgroundColor = Color.Transparent,
            modifier = Modifier.fillMaxWidth().height(480.dp).align(Alignment.TopCenter),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = 24.dp)
                .offset(y = 92.dp),
        ) {
            Text(
                text = stringResource(R.string.customizer_name),
                color = ActivationInk,
                fontSize = 36.sp,
                lineHeight = 44.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.onboarding_tagline),
                color = ActivationMutedInk,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
        }
        C17MorphArrowButton(
            visible = true,
            enabled = active,
            contentDescription = stringResource(R.string.onboarding_get_started),
            onClick = onNext,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun LanguageSetupPage(
    selectedTag: String,
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val context = LocalContext.current
    val options = remember(context, selectedTag) { AppLocale.options(context) }
    SetupPageFrame(
        title = stringResource(R.string.onboarding_language_title),
        summary = stringResource(R.string.onboarding_language_summary),
        onBack = onBack,
        primaryLabel = stringResource(R.string.onboarding_next),
        primaryEnabled = true,
        onPrimaryAction = onNext,
        scrollContent = true,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White.copy(alpha = 0.78f)),
        ) {
            options.forEachIndexed { index, opt ->
                if (index > 0) {
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(0.6.dp)
                            .background(Color.Black.copy(alpha = 0.08f)),
                    )
                }
                val selected = selectedTag == opt.tag
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(opt.tag) }
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = opt.nativeName,
                        color = ActivationInk,
                        fontSize = 16.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    C17RadioIndicator(selected = selected)
                }
            }
        }
    }
}

@Composable
private fun AppearanceSetupPage(
    state: UiAppearanceState,
    onUpdate: ((UiAppearanceState) -> UiAppearanceState) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    SetupPageFrame(
        title = stringResource(R.string.onboarding_appearance_title),
        summary = stringResource(R.string.onboarding_appearance_summary),
        onBack = onBack,
        primaryLabel = stringResource(R.string.onboarding_next),
        primaryEnabled = true,
        onPrimaryAction = onNext,
        scrollContent = true,
    ) {
        DisplayThemeLivePreview(state = state)
        Spacer(Modifier.height(14.dp))

        // Theme mode + Interface style + Accent card
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White.copy(alpha = 0.78f))
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.setting_theme_mode), color = ActivationInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(AppThemeMode.System, AppThemeMode.Light, AppThemeMode.Dark).forEach { mode ->
                    SetupPillOption(
                        label = stringResource(mode.labelRes),
                        selected = state.themeMode == mode,
                        onClick = { onUpdate { it.copy(themeMode = mode) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(AppThemeMode.MonetSystem, AppThemeMode.MonetLight, AppThemeMode.MonetDark).forEach { mode ->
                    SetupPillOption(
                        label = stringResource(mode.labelRes),
                        selected = state.themeMode == mode,
                        onClick = { onUpdate { it.copy(themeMode = mode) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (!state.themeMode.isMonet) {
                Text(stringResource(R.string.setting_accent_color), color = ActivationInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dark = state.themeMode.resolveDark(systemDark)
                    AccentPreset.entries.forEach { preset ->
                        val swatch = preset.resolve(context, dark, monet = false)
                        val selected = state.accentPreset == preset
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .then(
                                    if (selected) Modifier.border(2.5.dp, ActivationInk, CircleShape)
                                    else Modifier.border(1.dp, Color.Black.copy(alpha = 0.12f), CircleShape)
                                )
                                .clickable { onUpdate { it.copy(accentPreset = preset) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Box(Modifier.size(9.dp).clip(CircleShape).background(Color.White))
                            }
                        }
                    }
                }
            }

            Text(stringResource(R.string.setting_ui_style), color = ActivationInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            SegmentButton(
                items = AppUiStyle.entries.map { it.label },
                selectedIndex = state.uiStyle.ordinal,
                onSelectedIndexChange = { idx -> onUpdate { it.copy(uiStyle = AppUiStyle.entries[idx]) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(12.dp))

        // Navigation pill + Features page style card
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White.copy(alpha = 0.78f))
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.setting_bottom_bar_style), color = ActivationInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BottomBarMode.entries.forEach { mode ->
                    SetupPillOption(
                        label = stringResource(mode.labelRes),
                        selected = state.bottomBarMode == mode,
                        onClick = { onUpdate { it.copy(bottomBarMode = mode) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Text(stringResource(R.string.setting_feature_page_style), color = ActivationInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            SegmentButton(
                items = listOf(
                    stringResource(R.string.feature_style_new_grid),
                    stringResource(R.string.feature_style_classic),
                ),
                selectedIndex = if (state.featuresNewStyle) 0 else 1,
                onSelectedIndexChange = { idx -> onUpdate { it.copy(featuresNewStyle = idx == 0) } },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onUpdate { it.copy(featuresBackgroundGlow = !it.featuresBackgroundGlow) } },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.setting_feature_background), color = ActivationInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(stringResource(R.string.setting_feature_background_help), color = ActivationMutedInk, fontSize = 12.sp)
                }
                Switch(
                    checked = state.featuresBackgroundGlow,
                    onCheckedChange = { checked -> onUpdate { it.copy(featuresBackgroundGlow = checked) } },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun QuickSetupPage(
    gridEnabled: Boolean,
    glassConfig: PanelSettings.LiquidGlass,
    onGridToggle: (Boolean) -> Unit,
    onGlassToggle: (Boolean) -> Unit,
    onGlassStyle: (Int) -> Unit,
    onKeepWhiteToggle: (Boolean) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    SetupPageFrame(
        title = stringResource(R.string.onboarding_quick_title),
        summary = stringResource(R.string.onboarding_quick_summary),
        onBack = onBack,
        primaryLabel = stringResource(R.string.onboarding_next),
        primaryEnabled = true,
        onPrimaryAction = onNext,
        scrollContent = true,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White.copy(alpha = 0.78f))
                .clickable { onGridToggle(!gridEnabled) }
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.enable_grid), color = ActivationInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(stringResource(R.string.onboarding_grid_desc), color = ActivationMutedInk, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Switch(checked = gridEnabled, onCheckedChange = onGridToggle)
        }

        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White.copy(alpha = 0.78f))
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onGlassToggle(!glassConfig.enabled()) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.liquid_glass), color = ActivationInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text(stringResource(R.string.onboarding_glass_desc), color = ActivationMutedInk, fontSize = 13.sp, lineHeight = 18.sp)
                }
                Switch(checked = glassConfig.enabled(), onCheckedChange = onGlassToggle)
            }
            if (glassConfig.enabled()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        PanelSettings.LiquidGlass.STYLE_SOFT_LIGHT,
                        PanelSettings.LiquidGlass.STYLE_REFRACTION,
                        PanelSettings.LiquidGlass.STYLE_LIQUID,
                    ).forEach { styleId ->
                        SetupPillOption(
                            label = glassStyleLabel(styleId),
                            selected = glassConfig.style() == styleId,
                            onClick = { onGlassStyle(styleId) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        PanelSettings.LiquidGlass.STYLE_COUI_GLASS,
                        PanelSettings.LiquidGlass.STYLE_EDGE_LIGHTING,
                        PanelSettings.LiquidGlass.STYLE_FROSTED,
                    ).forEach { styleId ->
                        SetupPillOption(
                            label = glassStyleLabel(styleId),
                            selected = glassConfig.style() == styleId,
                            onClick = { onGlassStyle(styleId) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onKeepWhiteToggle(!glassConfig.keepWhiteActive()) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.liquid_glass_keep_white), color = ActivationInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Switch(checked = glassConfig.keepWhiteActive(), onCheckedChange = onKeepWhiteToggle)
                }
            }
        }
    }
}

@Composable
private fun SetupPillOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) ActivationBlue else Color.Black.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else ActivationInk,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun C17RadioIndicator(selected: Boolean) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) ActivationBlue else Color.Black.copy(alpha = 0.25f),
        animationSpec = tween(200),
        label = "radioColor",
    )
    Box(
        Modifier
            .size(20.dp)
            .clip(CircleShape)
            .border(width = if (selected) 6.dp else 1.8.dp, color = borderColor, shape = CircleShape),
    )
}

@Composable
private fun EnvironmentPage(
    rootReady: Boolean,
    rootChecking: Boolean,
    lspReady: Boolean,
    onRecheck: () -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val allReady = rootReady && lspReady
    SetupPageFrame(
        title = stringResource(R.string.onboarding_env_title),
        summary = stringResource(R.string.onboarding_env_summary),
        onBack = onBack,
        primaryLabel = stringResource(R.string.onboarding_next),
        primaryEnabled = true,
        onPrimaryAction = onNext,
        scrollContent = true,
    ) {
        RuntimePair(rootReady = rootReady, lspReady = lspReady)
        Spacer(Modifier.height(16.dp))
        RuntimeDetailCard(
            title = stringResource(
                when {
                    rootChecking -> R.string.onboarding_env_checking
                    allReady -> R.string.onboarding_env_all_ready
                    lspReady -> R.string.onboarding_env_lsp_ready
                    else -> R.string.onboarding_env_setup_needed
                },
            ),
            detail = stringResource(
                when {
                    allReady -> R.string.onboarding_env_all_ready_desc
                    else -> R.string.onboarding_env_hint_desc
                },
            ),
            color = when {
                allReady -> ActivationGreen
                lspReady || rootReady -> ActivationBlue
                else -> ActivationAmber
            },
            loading = rootChecking,
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.72f))
                .border(1.dp, Color.Black.copy(alpha = 0.08f), CircleShape)
                .clickable(enabled = !rootChecking, onClick = onRecheck)
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(if (rootChecking) R.string.onboarding_env_checking else R.string.onboarding_recheck),
                color = ActivationBlue,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SetupPageFrame(
    title: String,
    summary: String,
    onBack: () -> Unit,
    primaryLabel: String,
    primaryEnabled: Boolean,
    onPrimaryAction: () -> Unit,
    scrollContent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp),
    ) {
        Text(
            text = "‹  ${stringResource(R.string.customizer_back)}",
            color = ActivationInk,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
        Spacer(modifier = Modifier.height(18.dp))
        PageHeading(title = title, summary = summary)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (scrollContent) Modifier.verticalScroll(scrollState) else Modifier)
                .padding(top = 18.dp),
            content = content,
        )
        ActivationCapsuleButton(
            label = primaryLabel,
            visible = true,
            enabled = primaryEnabled,
            onClick = onPrimaryAction,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 12.dp, bottom = 18.dp),
        )
    }
}

@Composable
private fun RuntimePair(rootReady: Boolean, lspReady: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CompactRuntimeCard(
            title = "Root",
            ready = rootReady,
            modifier = Modifier.weight(1f),
        )
        CompactRuntimeCard(
            title = "LSPosed",
            ready = lspReady,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CompactRuntimeCard(
    title: String,
    ready: Boolean,
    modifier: Modifier = Modifier,
) {
    val indicatorColor by animateColorAsState(
        targetValue = if (ready) ActivationGreen else Color(0xFFAAAEB4),
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "runtimeIndicatorColor",
    )
    Column(
        modifier = modifier
            .requiredHeight(90.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.78f))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(indicatorColor))
            Text(
                text = title,
                color = ActivationInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Spacer(modifier = Modifier.height(9.dp))
        AnimatedContent(
            targetState = ready,
            transitionSpec = {
                (fadeIn(tween(240, delayMillis = 60)) +
                    slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 3 })
                    .togetherWith(
                        fadeOut(tween(140)) + slideOutVertically(tween(180)) { -it / 4 },
                    )
            },
            contentKey = { it },
            label = "runtimeCompactStatus",
        ) { targetReady ->
            Text(
                text = stringResource(
                    if (targetReady) R.string.onboarding_runtime_ready
                    else R.string.onboarding_runtime_waiting,
                ),
                color = ActivationMutedInk,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun RuntimeDetailCard(
    title: String,
    detail: String,
    color: Color,
    loading: Boolean,
) {
    val animatedAccent by animateColorAsState(
        targetValue = color,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "runtimeDetailAccent",
    )
    val loadingPulse = rememberInfiniteTransition(label = "runtimeDetailLoading")
    val pulseProgress by loadingPulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "runtimeDetailLoadingPulse",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Color.White.copy(alpha = 0.78f))
            .drawBehind {
                val pulse = if (loading) pulseProgress else 0f
                drawCircle(
                    color = animatedAccent.copy(alpha = 0.14f + pulse * 0.07f),
                    radius = (78.dp + 8.dp * pulse).toPx(),
                    center = Offset(size.width, 0f),
                )
            }
            .padding(20.dp),
    ) {
        Text(
            text = title,
            color = ActivationInk,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = detail,
            color = ActivationMutedInk,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun CompletePage(
    exitProgress: Float,
    isExiting: Boolean,
    canFinish: Boolean,
    onFinish: () -> Unit,
) {
    val logoAlpha = remember { Animatable(0f) }
    var typedTitle by remember { mutableStateOf("") }
    val title = stringResource(R.string.onboarding_complete_title)
    val logoExitProgress = CubicBezierEasing(0.31f, 0f, 0.11f, 0.97f).transform(exitProgress)
    val textExitProgress = CubicBezierEasing(0.31f, 0f, 0.66f, 1f).transform(exitProgress)
    LaunchedEffect(title) {
        delay(300)
        title.forEachIndexed { index, _ ->
            typedTitle = title.take(index + 1)
            delay(95)
        }
    }
    LaunchedEffect(Unit) {
        delay(950)
        logoAlpha.animateTo(1f, tween(durationMillis = 833, easing = LinearEasing))
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.c17_guide_page_image_background),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        BootregMatteVideoSandwich(
            videoResId = R.raw.c17_anim_of_complete_page,
            hapticResId = R.raw.c17_vibration_res_of_complete_page,
            scaleMode = BootregVideoScaleMode.Stretch,
            playCount = 1,
            autoPlay = !isExiting,
            layersVisible = !isExiting,
            fadeInDurationMillis = 0,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-112).dp)
                    .graphicsLayer(
                        alpha = logoAlpha.value,
                        translationY = -202f * logoExitProgress,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.customizer_name),
                    color = ActivationInk,
                    fontSize = 44.sp,
                    lineHeight = 52.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Text(
                text = typedTitle,
                color = ActivationInk,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 254.dp)
                    .graphicsLayer(translationY = -142f * textExitProgress),
            )
            C17FixedArrowButton(
                visible = !isExiting,
                enabled = !isExiting && canFinish,
                contentDescription = stringResource(R.string.onboarding_enter_app),
                onClick = onFinish,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun PageHeading(title: String, summary: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = title,
            color = ActivationInk,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = summary,
            color = ActivationMutedInk,
            fontSize = 14.sp,
            lineHeight = 19.sp,
        )
    }
}

@Composable
private fun C17MorphArrowButton(
    visible: Boolean,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val morphProgress = remember { Animatable(0f) }
    val pressScale = remember { Animatable(1f) }
    LaunchedEffect(visible) {
        if (!visible) {
            morphProgress.snapTo(0f)
        } else {
            morphProgress.snapTo(0f)
            morphProgress.animateTo(1f, tween(durationMillis = 900, easing = LinearEasing))
        }
    }

    val progress = morphProgress.value
    val phase1 = c17SmoothStep((progress / (1f / 3f)).coerceIn(0f, 1f))
    val phase2 = c17SmoothStep(((progress - 1f / 3f) / (1f / 3f)).coerceIn(0f, 1f))
    val phase3Linear = ((progress - 2f / 3f) / (1f / 3f)).coerceIn(0f, 1f)
    val phase3 = CubicBezierEasing(0.25f, 0f, 0.15f, 1f).transform(phase3Linear)
    val width = when {
        progress <= 1f / 3f -> 255f
        progress <= 2f / 3f -> 255f + (200f - 255f) * phase2
        else -> 200f + (160f - 200f) * phase3
    }
    val height = when {
        progress <= 1f / 3f -> 255f
        progress <= 2f / 3f -> 255f + (95f - 255f) * phase2
        else -> 95f + (80f - 95f) * phase3
    }
    val translationY = when {
        progress <= 1f / 3f -> 255f + (206.55f - 255f) * phase1
        progress <= 2f / 3f -> 206.55f * (1f - phase2)
        else -> 0f
    }
    val bottomMargin = if (progress <= 2f / 3f) 0f else 120f * phase3
    val ready = visible && enabled && progress >= 0.999f

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (translationY - bottomMargin).dp)
                .width(width.dp)
                .height(height.dp)
                .graphicsLayer(
                    scaleX = pressScale.value,
                    scaleY = pressScale.value,
                    alpha = if (visible) 1f else 0f,
                )
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.0784f))
                .pointerInput(ready) {
                    if (!ready) return@pointerInput
                    detectTapGestures(
                        onPress = {
                            coroutineScope {
                                val pressJob = launch {
                                    pressScale.animateTo(
                                        0.93f,
                                        tween(durationMillis = 200, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
                                    )
                                }
                                val released = tryAwaitRelease()
                                pressJob.cancel()
                                if (released) onClick()
                                pressScale.animateTo(
                                    1f,
                                    tween(durationMillis = 340, easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)),
                                )
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.c17_arrow_next),
                contentDescription = contentDescription,
                modifier = Modifier.size(32.dp).graphicsLayer(alpha = phase3),
            )
        }
    }
}

@Composable
private fun C17FixedArrowButton(
    visible: Boolean,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressScale = remember { Animatable(1f) }
    val ready = visible && enabled
    Box(
        modifier = modifier
            .offset(y = (-120).dp)
            .width(160.dp)
            .height(80.dp)
            .graphicsLayer(
                alpha = if (visible) 1f else 0f,
                scaleX = pressScale.value,
                scaleY = pressScale.value,
            )
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.0784f))
            .pointerInput(ready) {
                if (!ready) return@pointerInput
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            val pressJob = launch {
                                pressScale.animateTo(
                                    0.93f,
                                    tween(durationMillis = 200, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
                                )
                            }
                            val released = tryAwaitRelease()
                            pressJob.cancel()
                            if (released) onClick()
                            pressScale.animateTo(
                                1f,
                                tween(durationMillis = 340, easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)),
                            )
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.c17_arrow_next),
            contentDescription = contentDescription,
            modifier = Modifier.size(32.dp),
        )
    }
}

private fun c17SmoothStep(value: Float): Float {
    val clamped = value.coerceIn(0f, 1f)
    return clamped * clamped * (3f - 2f * clamped)
}

@Composable
private fun ActivationCapsuleButton(
    label: String,
    visible: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressScale = remember { Animatable(1f) }
    val ready = visible && enabled
    Box(
        modifier = modifier
            .width(220.dp)
            .height(46.dp)
            .graphicsLayer(
                alpha = if (visible) (if (enabled) 1f else 0.45f) else 0f,
                scaleX = pressScale.value,
                scaleY = pressScale.value,
            )
            .clip(CircleShape)
            .background(ActivationBlue)
            .pointerInput(ready) {
                if (!ready) return@pointerInput
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            val pressJob = launch {
                                pressScale.animateTo(0.95f, tween(160, easing = FastOutSlowInEasing))
                            }
                            val released = tryAwaitRelease()
                            pressJob.cancel()
                            if (released) onClick()
                            pressScale.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

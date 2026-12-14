package astro.resize

import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.collectAsState
import immo.customizer.AppAppearance
import immo.customizer.AppLocale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import immo.customizer.SettingsColors
import immo.customizer.SettingsHeaderEffect
import immo.customizer.SettingsScaffold
import androidx.lifecycle.lifecycleScope
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class WidgetActivity : ComponentActivity() {
    private var instances by mutableStateOf(emptyList<WidgetInstance>())
    private var saveError by mutableStateOf(false)
    private var photoTarget: WidgetInstance? = null
    private var collageTarget: WidgetInstance? = null
    private val drafts = mutableMapOf<Int, WidgetDraft>()

    private fun draft(instance: WidgetInstance): WidgetDraft = drafts.getOrPut(instance.type) {
        WidgetDraft(
            WidgetSettings.read(this, instance),
            if (instance.kind == WidgetKind.COLLAGE) WidgetSettings.readCollage(this, instance) else emptyList(),
        )
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val instance = photoTarget.also { photoTarget = null }
        if (uri != null && instance != null) lifecycleScope.launch {
            val draft = draft(instance)
            draft.busy = true
            draft.error = false
            try {
                val removeBackground = draft.settings.photoRemoveBackground
                val (source, photo) = withContext(Dispatchers.IO) {
                    val source = WidgetPhoto.prepareSource(contentResolver, uri)
                    source to WidgetPhoto.render(source, removeBackground)
                }
                save(
                    instance, draft.settings.copy(photoPng = photo, fullImageAlpha = true, photoColorReady = true),
                    photoSource = source,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                draft.error = true
            } finally {
                draft.busy = false
            }
        }
    }

    private val pickCollage = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(PhotoCollage.LIMIT),
    ) { uris ->
        val instance = collageTarget.also { collageTarget = null }
        if (uris.isNotEmpty() && instance != null) lifecycleScope.launch {
            val draft = draft(instance)
            val slots = PhotoCollage.LIMIT - draft.layers.size
            draft.busy = true
            draft.error = false
            try {
                val sources = withContext(Dispatchers.IO) {
                    uris.take(slots).mapNotNull { uri ->
                        runCatching { WidgetPhoto.prepareSource(contentResolver, uri) }.getOrNull()
                    }
                }
                val positions = listOf(.28f, .72f, .5f, .16f, .84f, .62f)
                draft.layers += sources.mapIndexed { index, source ->
                    val layer = CollageLayer(source.png, positions[draft.layers.size + index], original = source.original)
                    if (draft.layers.isEmpty() && sources.size == 1) layer.fillWidget() else layer
                }
                draft.error = sources.size < minOf(uris.size, slots)
            } finally {
                draft.busy = false
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppAppearance.load(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        instances = WidgetSettings.instances(this)
        photoTarget = savedInstanceState?.getInt("photo_target")?.let(WidgetInstance::fromType)
        collageTarget = savedInstanceState?.getInt("collage_target")?.let(WidgetInstance::fromType)
        upgradeCollages()
        setContent {
            val appearance by AppAppearance.state.collectAsState()
            val dark = isSystemInDarkTheme()
            val colors = remember(dark, appearance) { SettingsColors.fromAppearance(this@WidgetActivity, dark, appearance) }
            COUITheme(colors = colors.scheme) {
                WidgetScreen(
                    instances = instances.filter { it.active },
                    colors = colors,
                    onBack = ::finish,
                    saveError = saveError,
                    onAdd = ::add,
                    onRemove = { removed ->
                        updateInstances(instances.map { if (it.type == removed.type) it.copy(active = false) else it })
                    },
                    editor = { instance, onRemove ->
                        WidgetEditor(
                            instance = instance,
                            draft = draft(instance),
                            previewSurface = colors.preview,
                            onRemove = onRemove,
                            onChange = { settings -> lifecycleScope.launch { save(instance, settings) } },
                            onChoosePhoto = {
                                photoTarget = instance
                                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onAddLayers = {
                                collageTarget = instance
                                pickCollage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onRemovePhotoBackground = { remove -> updatePhoto(instance, removeBackground = remove) },
                            onPhotoGrayscale = { grayscale ->
                                if (instance.kind == WidgetKind.COLLAGE) updateCollageColor(instance, grayscale)
                                else updatePhoto(instance, grayscale = grayscale)
                            },
                            onSaveCollage = { saveCollage(instance) },
                        )
                    },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        photoTarget?.let { outState.putInt("photo_target", it.type) }
        collageTarget?.let { outState.putInt("collage_target", it.type) }
        super.onSaveInstanceState(outState)
    }

    private fun add(kind: WidgetKind) {
        val existing = instances.filter { it.kind == kind }
        val original = existing.firstOrNull { it.number == 1 }
        if (original != null && existing.none { it.active }) {
            updateInstances(instances.map { if (it.type == original.type) it.copy(active = true) else it })
            return
        }
        val number = (existing.maxOfOrNull { it.number } ?: 0) + 1
        check(number <= WidgetInstance.MAX_NUMBER)
        updateInstances(instances + WidgetInstance(kind, number))
    }

    private fun updateInstances(next: List<WidgetInstance>) {
        instances = next
        lifecycleScope.launch {
            saveError = !withContext(widgetWrites + NonCancellable) { WidgetSettings.writeInstances(applicationContext, next) }
            if (saveError && instances == next) {
                val saved = withContext(widgetWrites) { WidgetSettings.instances(applicationContext) }
                if (instances == next) instances = saved
            }
        }
    }

    private suspend fun save(instance: WidgetInstance, settings: WidgetSettings.State, photoSource: WidgetPhoto.Source? = null) {
        val draft = draft(instance)
        draft.settings = settings
        saveError = !withContext(widgetWrites + NonCancellable) {
            WidgetSettings.write(applicationContext, instance, settings, photoSource = photoSource)
        }
        if (saveError && draft.settings == settings) {
            val saved = withContext(widgetWrites) { WidgetSettings.read(applicationContext, instance) }
            if (draft.settings == settings) draft.settings = saved
        }
    }

    private fun upgradeCollages() = lifecycleScope.launch {
        for (instance in instances.filter { it.kind == WidgetKind.COLLAGE }) {
            val old = WidgetSettings.read(this@WidgetActivity, instance)
            if (old.fullImageAlpha || old.collagePng.isEmpty()) continue
            val layers = WidgetSettings.readCollage(this@WidgetActivity, instance)
            if (layers.isEmpty()) continue
            val png = withContext(Dispatchers.Default) { runCatching { PhotoCollage.render(layers) }.getOrNull() }
                ?: continue
            val upgraded = withContext(widgetWrites) {
                val latest = WidgetSettings.read(applicationContext, instance)
                if (latest.fullImageAlpha || latest.collagePng != old.collagePng) return@withContext false
                WidgetSettings.write(applicationContext, instance,
                    latest.copy(collagePng = png, fullImageAlpha = true, photoColorReady = true))
            }
            val draft = drafts[instance.type]
            if (upgraded && draft != null && !draft.settings.fullImageAlpha && draft.settings.collagePng == old.collagePng) {
                draft.settings = draft.settings.copy(collagePng = png, fullImageAlpha = true, photoColorReady = true)
            }
        }
    }

    private fun updatePhoto(instance: WidgetInstance, removeBackground: Boolean? = null, grayscale: Boolean? = null) = lifecycleScope.launch {
        val draft = draft(instance)
        if (draft.busy) return@launch
        val current = draft.settings
        val remove = removeBackground ?: current.photoRemoveBackground
        val gray = grayscale ?: current.photoGrayscale
        if (remove == current.photoRemoveBackground && gray == current.photoGrayscale) return@launch
        val settings = current.copy(photoRemoveBackground = remove, photoGrayscale = gray)
        draft.error = false
        if (current.photoPng.isEmpty() || (remove == current.photoRemoveBackground && (gray || current.photoColorReady))) {
            save(instance, settings)
            return@launch
        }
        draft.busy = true
        try {
            val source = WidgetSettings.readPhotoSource(this@WidgetActivity, instance)
            val latest = { draft.settings.copy(photoRemoveBackground = remove, photoGrayscale = gray) }
            if (source.png.isEmpty() || (remove == current.photoRemoveBackground && !source.original)) {
                save(instance, latest())
                return@launch
            }
            val photo = withContext(Dispatchers.Default) { WidgetPhoto.render(source, remove) }
            save(
                instance,
                latest().copy(photoPng = photo, fullImageAlpha = true, photoColorReady = source.original),
                photoSource = source,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            draft.error = true
        } finally {
            draft.busy = false
        }
    }

    private fun updateCollageColor(instance: WidgetInstance, grayscale: Boolean) = lifecycleScope.launch {
        val draft = draft(instance)
        if (draft.busy || draft.settings.photoGrayscale == grayscale) return@launch
        if (grayscale || draft.settings.photoColorReady || draft.savedLayers.isEmpty()) {
            save(instance, draft.settings.copy(photoGrayscale = grayscale))
            return@launch
        }
        draft.busy = true
        draft.error = false
        try {
            val layers = draft.savedLayers
            val png = withContext(Dispatchers.Default) { PhotoCollage.render(layers) }
            save(instance, draft.settings.copy(photoGrayscale = false, photoColorReady = true,
                collagePng = png, fullImageAlpha = true))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            draft.error = true
        } finally {
            draft.busy = false
        }
    }

    private fun saveCollage(instance: WidgetInstance) = lifecycleScope.launch {
        val draft = draft(instance)
        draft.busy = true
        draft.error = false
        val layers = draft.layers
        var pending: WidgetSettings.State? = null
        try {
            val png = withContext(Dispatchers.Default) { PhotoCollage.render(layers) }
            val next = draft.settings.copy(collagePng = png, fullImageAlpha = true, photoColorReady = true)
            pending = next
            draft.settings = next
            check(withContext(widgetWrites + NonCancellable) {
                WidgetSettings.write(applicationContext, instance, next, layers)
            })
            draft.savedLayers = layers
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            draft.error = true
            if (pending == draft.settings) {
                val saved = withContext(widgetWrites) { WidgetSettings.read(applicationContext, instance) }
                if (draft.settings == pending) draft.settings = saved
            }
        } finally {
            draft.busy = false
        }
    }
}

private val widgetWrites = Dispatchers.IO.limitedParallelism(1)

private class WidgetDraft(settings: WidgetSettings.State, layers: List<CollageLayer>) {
    var settings by mutableStateOf(settings)
    var layers by mutableStateOf(layers)
    var savedLayers by mutableStateOf(layers)
    var busy by mutableStateOf(false)
    var error by mutableStateOf(false)
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun WidgetScreen(
    instances: List<WidgetInstance>,
    colors: SettingsColors,
    onBack: () -> Unit,
    saveError: Boolean,
    onAdd: (WidgetKind) -> Unit,
    onRemove: (WidgetInstance) -> Unit,
    editor: @Composable (WidgetInstance, () -> Unit) -> Unit,
) {
    val cache = remember { LazyLayoutCacheWindow(ahead = 180.dp, behind = 1600.dp) }
    val scroll = rememberLazyListState(cacheWindow = cache)
    SettingsScaffold(
        colors, stringResource(R.string.lock_screen_widgets), stringResource(R.string.customizer_back), onBack,
        scrollOffset = {
            if (scroll.firstVisibleItemIndex == 0) scroll.firstVisibleItemScrollOffset.toFloat() else Float.POSITIVE_INFINITY
        },
        headerEffect = SettingsHeaderEffect.BLUR,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(), state = scroll, contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Box(if (instances.isEmpty() && !saveError) Modifier.fillParentMaxHeight() else Modifier) {
                    WidgetCatalogPicker(onAdd)
                }
            }
            if (saveError) item { Text(stringResource(R.string.save_error), fontSize = 14.sp) }
            items(instances, key = { it.type }, contentType = { it.kind }) { instance ->
                editor(instance) { onRemove(instance) }
            }
        }
    }
}

@Composable
private fun WidgetEditor(
    instance: WidgetInstance,
    draft: WidgetDraft,
    previewSurface: Color,
    onRemove: () -> Unit,
    onChange: (WidgetSettings.State) -> Unit,
    onChoosePhoto: () -> Unit,
    onAddLayers: () -> Unit,
    onRemovePhotoBackground: (Boolean) -> Unit,
    onPhotoGrayscale: (Boolean) -> Unit,
    onSaveCollage: () -> Unit,
) {
    val kind = instance.kind
    val state = draft.settings
    var opacity by rememberSaveable(state.opacity) { mutableIntStateOf(state.opacity) }
    var photoScale by rememberSaveable(state.photoScale) { mutableIntStateOf(state.photoScale) }
    var iconScale by rememberSaveable(state.iconScale) { mutableIntStateOf(state.iconScale) }
    var text by rememberSaveable { mutableStateOf(state.text) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val label = instance.label(stringResource(kind.label))
            val removeLabel = stringResource(R.string.remove_widget_label, label)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                Button(onClick = onRemove, modifier = Modifier.semantics { contentDescription = removeLabel }) {
                    Text(stringResource(R.string.remove_widget))
                }
            }
            if (kind == WidgetKind.COLLAGE) {
                CollageEditor(
                    layers = draft.layers,
                    previewSurface = previewSurface,
                    opacity = opacity,
                    grayscale = state.photoGrayscale,
                    busy = draft.busy,
                    changed = draft.layers != draft.savedLayers,
                    error = draft.error,
                    onLayersChange = { transform -> draft.layers = transform(draft.layers) },
                    onAdd = onAddLayers,
                    onSave = onSaveCollage,
                )
            } else {
                Box(
                    Modifier.fillMaxWidth().height(100.dp).clip(SquircleShape(18.dp)).background(previewSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    AndroidView(
                        factory = { WidgetCardView(it, kind) },
                        update = { it.render(state.copy(opacity = opacity, photoScale = photoScale, iconScale = iconScale, text = text)) },
                        modifier = Modifier.size(if (kind.wide) 168.dp else 72.dp, 72.dp),
                    )
                }
            }
            when (kind) {
                WidgetKind.PHOTO -> {
                    Button(onClick = onChoosePhoto, modifier = Modifier.fillMaxWidth(), enabled = !draft.busy) {
                        val action = when {
                            draft.busy -> R.string.loading_photo
                            state.photoPng.isNotEmpty() -> R.string.change_photo
                            else -> R.string.choose_photo
                        }
                        Text(stringResource(action))
                    }
                    if (draft.error) Text(stringResource(R.string.photo_error), fontSize = 14.sp)
                    PhotoColorSelector(state.photoGrayscale, draft.busy, onPhotoGrayscale)
                    if (!state.photoGrayscale && !state.photoColorReady && state.photoPng.isNotEmpty()) {
                        Text(stringResource(R.string.photo_pick_color_source), fontSize = 14.sp)
                    }
                    PhotoBackgroundToggle(state.photoRemoveBackground, enabled = !draft.busy, onChange = onRemovePhotoBackground)
                    PercentageSlider(
                        stringResource(R.string.photo_scale, photoScale),
                        photoScale, WidgetSettings.PHOTO_SCALE_MIN..WidgetSettings.PHOTO_SCALE_MAX,
                        { photoScale = it }, { onChange(draft.settings.copy(photoScale = photoScale)) },
                    )
                    WidgetAppPicker(state.app) { onChange(state.copy(app = it)) }
                }
                WidgetKind.COLLAGE -> {
                    PhotoColorSelector(state.photoGrayscale, draft.busy, onPhotoGrayscale)
                    if (!state.photoGrayscale && (draft.layers.any { !it.original } ||
                            !state.photoColorReady && state.collagePng.isNotEmpty() && draft.savedLayers.isEmpty())) {
                        Text(stringResource(R.string.collage_pick_color_source), fontSize = 14.sp)
                    }
                    WidgetAppPicker(state.app) { onChange(draft.settings.copy(app = it)) }
                }
                WidgetKind.APP_SHORTCUT -> {
                    WidgetAppPicker(state.app) { onChange(state.copy(app = it)) }
                    SegmentButton(
                        items = listOf(stringResource(R.string.icon_color), stringResource(R.string.icon_monochrome)),
                        selectedIndex = if (state.monochromeIcon) 1 else 0,
                        onSelectedIndexChange = { onChange(state.copy(monochromeIcon = it == 1)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PercentageSlider(
                        stringResource(R.string.icon_scale, iconScale),
                        iconScale, WidgetSettings.ICON_SCALE_MIN..WidgetSettings.ICON_SCALE_MAX,
                        { iconScale = it }, { onChange(draft.settings.copy(iconScale = iconScale)) },
                    )
                }
                WidgetKind.CALENDAR -> {
                    val fonts = CalendarFont.entries
                    SegmentButton(
                        items = fonts.map { stringResource(it.label) },
                        selectedIndex = state.calendarFont.ordinal,
                        onSelectedIndexChange = { onChange(state.copy(calendarFont = fonts[it])) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                WidgetKind.TEXT -> {
                    TextField(
                        value = text,
                        onValueChange = { text = WidgetSettings.limitText(it) },
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.widget_text),
                        useLabelAsPlaceholder = true,
                        maxLines = 2,
                    )
                    Button(
                        onClick = { onChange(state.copy(text = text)) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = text != state.text,
                    ) { Text(stringResource(R.string.save_text)) }
                }
            }
            if (kind != WidgetKind.APP_SHORTCUT) BackgroundSelector(state.background) { onChange(state.copy(background = it)) }
            PercentageSlider(
                stringResource(R.string.widget_opacity, opacity), opacity, 0..100,
                { opacity = it }, { onChange(draft.settings.copy(opacity = opacity)) },
            )
        }
    }
}

@Composable
private fun PercentageSlider(label: String, value: Int, limits: IntRange, onMove: (Int) -> Unit, onStop: () -> Unit) {
    Text(label, fontSize = 16.sp)
    Slider(
        value = value.toFloat(),
        onValueChange = { onMove(it.roundToInt()) },
        onValueChangeFinished = onStop,
        valueRange = limits.first.toFloat()..limits.last.toFloat(),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
    )
}

@Composable
private fun BackgroundSelector(mode: WidgetBackground, onChange: (WidgetBackground) -> Unit) {
    Text(stringResource(R.string.widget_background), fontSize = 16.sp)
    val modes = WidgetBackground.entries
    SegmentButton(
        items = modes.map { stringResource(it.label) },
        selectedIndex = mode.ordinal,
        onSelectedIndexChange = { onChange(modes[it]) },
        modifier = Modifier.fillMaxWidth(),
    )
}

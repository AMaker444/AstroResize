package immo.customizer

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import astro.resize.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppUiStyle(val label: String) {
    ColorOs17("ColorOS 17"),
    ColorOs16("ColorOS 16");

    companion object {
        fun fromName(name: String?): AppUiStyle = entries.firstOrNull { it.name == name } ?: ColorOs17
    }
}

enum class AppThemeMode(@StringRes val labelRes: Int) {
    System(R.string.theme_mode_system),
    Light(R.string.theme_mode_light),
    Dark(R.string.theme_mode_dark),
    MonetSystem(R.string.theme_mode_monet_system),
    MonetLight(R.string.theme_mode_monet_light),
    MonetDark(R.string.theme_mode_monet_dark);

    val isMonet: Boolean
        get() = this == MonetSystem || this == MonetLight || this == MonetDark

    fun resolveDark(systemDark: Boolean): Boolean = when (this) {
        Light, MonetLight -> false
        Dark, MonetDark -> true
        System, MonetSystem -> systemDark
    }

    companion object {
        fun fromName(name: String?): AppThemeMode = entries.firstOrNull { it.name == name } ?: System
    }
}

enum class AccentPreset(
    @StringRes val labelRes: Int,
    val lightColor: Color,
    val darkColor: Color,
) {
    System(R.string.theme_mode_system, Color(0xFF0080FF), Color(0xFF1A8CFF)),
    Blue(R.string.accent_blue, Color(0xFF0080FF), Color(0xFF1A8CFF)),
    Green(R.string.accent_green, Color(0xFF00B843), Color(0xFF24C85E)),
    Purple(R.string.accent_purple, Color(0xFF8E2DF2), Color(0xFFA955FF)),
    Red(R.string.accent_red, Color(0xFFEB3B2F), Color(0xFFFF5A4E)),
    Orange(R.string.accent_orange, Color(0xFFFF7700), Color(0xFFFF922E)),
    Yellow(R.string.accent_yellow, Color(0xFFE5A100), Color(0xFFFFBE26));

    fun resolve(context: Context, dark: Boolean, monet: Boolean): Color {
        if (monet || this == System) {
            val dynamic = systemDynamicAccent(context, dark)
            if (dynamic != null) return dynamic
        }
        return if (dark) darkColor else lightColor
    }

    companion object {
        fun fromName(name: String?): AccentPreset = entries.firstOrNull { it.name == name } ?: System

        private fun systemDynamicAccent(context: Context, dark: Boolean): Color? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
            return runCatching {
                val resId = if (dark) android.R.color.system_accent1_300 else android.R.color.system_accent1_600
                Color(context.getColor(resId))
            }.getOrNull()
        }
    }
}

enum class BottomBarMode(val prefValue: String, @StringRes val labelRes: Int) {
    Coui("coui", R.string.bottom_bar_coui),
    LiquidGlass("liquid_glass", R.string.bottom_bar_liquid_glass),
    Standard("standard", R.string.bottom_bar_standard),
    Off("off", R.string.bottom_bar_off);

    val visible: Boolean get() = this != Off

    companion object {
        fun fromValue(value: String?): BottomBarMode = entries.firstOrNull { it.prefValue == value } ?: Coui
    }
}

data class UiAppearanceState(
    val uiStyle: AppUiStyle = AppUiStyle.ColorOs17,
    val smootherCardCorners: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.System,
    val accentPreset: AccentPreset = AccentPreset.System,
    val bottomBarMode: BottomBarMode = BottomBarMode.Coui,
    val bottomBarHideLabels: Boolean = false,
    val featuresNewStyle: Boolean = true,
    val featuresBackgroundGlow: Boolean = true,
) {
    val cardCornerDp: Int
        get() = when {
            uiStyle == AppUiStyle.ColorOs17 && smootherCardCorners -> 24
            uiStyle == AppUiStyle.ColorOs17 -> 20
            else -> 16
        }
}

object AppAppearance {
    private const val PREFS_NAME = "astroresize_ui_prefs"
    private const val KEY_UI_STYLE = "app_ui_style"
    private const val KEY_SMOOTHER_CORNERS = "app_smoother_corners"
    private const val KEY_THEME_MODE = "app_theme_mode"
    private const val KEY_ACCENT_PRESET = "app_accent_preset"
    private const val KEY_BOTTOM_BAR_MODE = "floating_bottom_bar_mode"
    private const val KEY_BOTTOM_BAR_HIDE_LABELS = "bottom_bar_hide_labels"
    private const val KEY_FEATURES_NEW_STYLE = "feature_page_new_style"
    private const val KEY_FEATURES_BG_GLOW = "feature_background_glow"

    private val _state = MutableStateFlow(UiAppearanceState())
    val state: StateFlow<UiAppearanceState> = _state.asStateFlow()

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): UiAppearanceState {
        val p = prefs(context)
        val loaded = UiAppearanceState(
            uiStyle = AppUiStyle.fromName(p.getString(KEY_UI_STYLE, null)),
            smootherCardCorners = p.getBoolean(KEY_SMOOTHER_CORNERS, true),
            themeMode = AppThemeMode.fromName(p.getString(KEY_THEME_MODE, null)),
            accentPreset = AccentPreset.fromName(p.getString(KEY_ACCENT_PRESET, null)),
            bottomBarMode = BottomBarMode.fromValue(p.getString(KEY_BOTTOM_BAR_MODE, null)),
            bottomBarHideLabels = p.getBoolean(KEY_BOTTOM_BAR_HIDE_LABELS, false),
            featuresNewStyle = p.getBoolean(KEY_FEATURES_NEW_STYLE, true),
            featuresBackgroundGlow = p.getBoolean(KEY_FEATURES_BG_GLOW, true),
        )
        _state.value = loaded
        return loaded
    }

    fun update(context: Context, transform: (UiAppearanceState) -> UiAppearanceState): UiAppearanceState {
        val next = transform(_state.value)
        _state.value = next
        prefs(context).edit()
            .putString(KEY_UI_STYLE, next.uiStyle.name)
            .putBoolean(KEY_SMOOTHER_CORNERS, next.smootherCardCorners)
            .putString(KEY_THEME_MODE, next.themeMode.name)
            .putString(KEY_ACCENT_PRESET, next.accentPreset.name)
            .putString(KEY_BOTTOM_BAR_MODE, next.bottomBarMode.prefValue)
            .putBoolean(KEY_BOTTOM_BAR_HIDE_LABELS, next.bottomBarHideLabels)
            .putBoolean(KEY_FEATURES_NEW_STYLE, next.featuresNewStyle)
            .putBoolean(KEY_FEATURES_BG_GLOW, next.featuresBackgroundGlow)
            .apply()
        return next
    }
}

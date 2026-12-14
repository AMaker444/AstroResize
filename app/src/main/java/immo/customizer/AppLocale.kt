package immo.customizer

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import astro.resize.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

object AppLocale {
    const val LANGUAGE_SYSTEM = ""
    const val LANGUAGE_EN = "en"
    const val LANGUAGE_HI = "hi"
    const val LANGUAGE_RU = "ru"
    const val LANGUAGE_ZH_CN = "zh-CN"

    private const val PREFS_NAME = "astroresize_ui_prefs"
    private const val KEY_LANGUAGE = "app_language"

    data class LanguageOption(val tag: String, val nativeName: String)

    val languages = listOf(
        LanguageOption(LANGUAGE_EN, "English"),
        LanguageOption(LANGUAGE_HI, "हिन्दी"),
        LanguageOption(LANGUAGE_RU, "Русский"),
        LanguageOption(LANGUAGE_ZH_CN, "简体中文"),
    )

    private val supportedTags = setOf(LANGUAGE_SYSTEM, LANGUAGE_EN, LANGUAGE_HI, LANGUAGE_RU, LANGUAGE_ZH_CN)

    private val _selectedTag = MutableStateFlow(LANGUAGE_SYSTEM)
    val selectedTag: StateFlow<String> = _selectedTag.asStateFlow()

    fun options(context: Context): List<LanguageOption> =
        listOf(LanguageOption(LANGUAGE_SYSTEM, context.getString(R.string.language_system))) + languages

    fun displayName(context: Context, tag: String): String =
        options(context).firstOrNull { it.tag == tag }?.nativeName
            ?: context.getString(R.string.language_system)

    fun getSelectedTag(context: Context): String {
        val raw = context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, LANGUAGE_SYSTEM)
            .orEmpty()
        val normalized = if (raw in supportedTags) raw else LANGUAGE_SYSTEM
        _selectedTag.value = normalized
        return normalized
    }

    fun setSelectedTag(context: Context, tag: String) {
        val normalized = if (tag in supportedTags) tag else LANGUAGE_SYSTEM
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, normalized)
            .commit()
        val locale = resolveLocale(normalized)
        Locale.setDefault(locale)
        _selectedTag.value = normalized
    }

    fun resolveLocale(tag: String): Locale {
        if (tag.isBlank()) {
            return Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()
        }
        return Locale.forLanguageTag(tag)
    }

    fun wrapContext(base: Context): Context {
        val tag = getSelectedTag(base)
        val locale = resolveLocale(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}

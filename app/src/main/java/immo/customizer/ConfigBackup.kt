package immo.customizer

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import immo.controlcentre.PanelSettings
import immo.launcher.LauncherSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object ConfigBackup {
    private const val BACKUP_VERSION = 1
    const val MIME_TYPE = "application/json"
    private const val MAX_BACKUP_BYTES = 1_048_576
    private const val UI_PREFS_NAME = "astroresize_ui_prefs"

    private const val TYPE_BOOLEAN = "boolean"
    private const val TYPE_INT = "int"
    private const val TYPE_LONG = "long"
    private const val TYPE_FLOAT = "float"
    private const val TYPE_STRING = "string"
    private const val TYPE_STRING_SET = "string_set"

    private val supportedPrefs = listOf(
        PanelSettings.PREFERENCES,
        LauncherSettings.PREFERENCES,
        UI_PREFS_NAME,
    )

    fun defaultFileName(): String {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "astroresize_config_$ts.json"
    }

    private fun devicePrefs(context: Context, name: String): SharedPreferences =
        context.createDeviceProtectedStorageContext().getSharedPreferences(name, Context.MODE_PRIVATE)

    fun exportToUri(context: Context, uri: Uri) {
        val bytes = exportToJson(context).toByteArray(StandardCharsets.UTF_8)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
        } ?: error("Cannot open output stream")
    }

    fun importFromUri(context: Context, uri: Uri) {
        val jsonText = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                require(out.size() + n <= MAX_BACKUP_BYTES) { "Backup file too large" }
                out.write(buf, 0, n)
            }
            out.toString(StandardCharsets.UTF_8.name())
        } ?: error("Cannot open input stream")
        importFromJson(context, jsonText)
    }

    fun exportToJson(context: Context): String {
        val prefsObj = JSONObject()
        supportedPrefs.forEach { name ->
            prefsObj.put(name, prefsToJson(devicePrefs(context, name)))
        }
        return JSONObject()
            .put("app", "AstroResize")
            .put("version", BACKUP_VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put("preferences", prefsObj)
            .toString(2)
    }

    fun importFromJson(context: Context, jsonText: String) {
        val root = JSONObject(jsonText)
        val prefsObj = root.optJSONObject("preferences") ?: error("Invalid backup format")
        supportedPrefs.forEach { name ->
            val bucket = prefsObj.optJSONObject(name) ?: return@forEach
            applyJsonToPrefs(devicePrefs(context, name), bucket)
        }
        syncAllToLsp(context)
    }

    fun clearAll(context: Context) {
        val app = context.applicationContext
        PanelSettings.setConfigured(app, false)
        PanelSettings.resetAppearance(app)
        PanelSettings.setCascade(app, 100)
        PanelSettings.setWideFolders(app, false)
        PanelSettings.resetLiquidGlass(app)
        PanelSettings.resetBackgroundBlur(app)
        PanelSettings.resetNotifStack(app)
        PanelSettings.setExtras(app, PanelSettings.defaultExtras())
        LauncherSettings.reset(app)
        devicePrefs(app, UI_PREFS_NAME).edit().clear().commit()
        AppAppearance.load(app)
        AppLocale.setSelectedTag(app, AppLocale.LANGUAGE_SYSTEM)
    }

    private fun syncAllToLsp(context: Context) {
        val app = context.applicationContext
        // Re-commit parsed settings through setters so LSPosed remote prefs sync immediately!
        PanelSettings.setConfigured(app, PanelSettings.configured(app))
        PanelSettings.setAppearance(app, PanelSettings.appearance(app))
        PanelSettings.setCascade(app, PanelSettings.configuredCascade(app))
        PanelSettings.setWideFolders(app, PanelSettings.configuredWideFolders(app))
        PanelSettings.setLiquidGlass(app, PanelSettings.liquidGlass(app))
        PanelSettings.setBackgroundBlur(app, PanelSettings.backgroundBlur(app))
        PanelSettings.setNotifStack(app, PanelSettings.notifStack(app))
        PanelSettings.setExtras(app, PanelSettings.extras(app))
        LauncherSettings.write(app, LauncherSettings.read(app))
        AppAppearance.load(app)
        AppLocale.getSelectedTag(app)
    }

    private fun prefsToJson(prefs: SharedPreferences): JSONObject {
        val out = JSONObject()
        for ((key, value) in prefs.all) {
            val entry = when (value) {
                is Boolean -> JSONObject().put("type", TYPE_BOOLEAN).put("value", value)
                is Int -> JSONObject().put("type", TYPE_INT).put("value", value)
                is Long -> JSONObject().put("type", TYPE_LONG).put("value", value)
                is Float -> JSONObject().put("type", TYPE_FLOAT).put("value", value.toDouble())
                is String -> JSONObject().put("type", TYPE_STRING).put("value", value)
                is Set<*> -> {
                    val arr = JSONArray()
                    value.filterIsInstance<String>().forEach(arr::put)
                    JSONObject().put("type", TYPE_STRING_SET).put("value", arr)
                }
                else -> null
            }
            if (entry != null) out.put(key, entry)
        }
        return out
    }

    private fun applyJsonToPrefs(prefs: SharedPreferences, bucket: JSONObject) {
        val editor = prefs.edit().clear()
        val keys = bucket.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val entry = bucket.optJSONObject(key) ?: continue
            when (entry.optString("type")) {
                TYPE_BOOLEAN -> editor.putBoolean(key, entry.optBoolean("value"))
                TYPE_INT -> editor.putInt(key, entry.optInt("value"))
                TYPE_LONG -> editor.putLong(key, entry.optLong("value"))
                TYPE_FLOAT -> editor.putFloat(key, entry.optDouble("value").toFloat())
                TYPE_STRING -> editor.putString(key, entry.optString("value"))
                TYPE_STRING_SET -> {
                    val arr = entry.optJSONArray("value") ?: continue
                    val set = linkedSetOf<String>()
                    for (i in 0 until arr.length()) {
                        set.add(arr.optString(i))
                    }
                    editor.putStringSet(key, set)
                }
            }
        }
        editor.commit()
    }
}

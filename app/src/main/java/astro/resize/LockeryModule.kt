package astro.resize

import android.content.Context
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import io.github.libxposed.api.XposedModule
import java.util.WeakHashMap

/**
 * Lockery Lock-Screen Widget bridge.
 *
 * Pre-Release 3 Boot Safety Fix:
 *  - NEVER hooks android.app.ContextImpl.createPackageContextAsUser during boot or in
 *    com.android.systemui / com.oplus.wallpapers unless the user has explicitly configured
 *    active Lock Screen widgets! This completely avoids bootclasspath ART deopt and
 *    wallpaper/network stalls on OxygenOS 15 + FolkPatch/LSPosed.
 */
class LockeryModule {
    private val bridges = WeakHashMap<ClassLoader, ColorOsWidgets>()
    @Volatile private var retiring = false
    @Volatile private var hookInstalled = false

    fun install(module: XposedModule, host: String) {
        if (host !in setOf(WidgetSettings.SYSTEM_UI, WidgetSettings.EDITOR)) return
        // Do not install bootclasspath hooks during early boot unless lock screen widgets are actually enabled.
        if (!hasActiveWidgetsSafe(module)) {
            module.log(Log.INFO, TAG, "No active lock screen widgets; skipping ContextImpl hook in $host")
            return
        }
        installPluginHook(module, host)
    }

    @Synchronized
    private fun installPluginHook(module: XposedModule, host: String) {
        if (hookInstalled || retiring) return
        runCatching {
            val createPluginContext = Class.forName("android.app.ContextImpl").getDeclaredMethod(
                "createPackageContextAsUser", String::class.java, Int::class.javaPrimitiveType, UserHandle::class.java,
            )
            module.hook(createPluginContext).intercept { chain ->
                val original = chain.proceed()
                runCatching {
                    val pkg = chain.getArg(0)
                    val flags = (chain.getArg(1) as? Int) ?: 0
                    if (pkg == WIDGET_PLUGIN && flags and Context.CONTEXT_INCLUDE_CODE != 0) {
                        val hostContext = chain.thisObject as? Context
                        val pluginContext = original as? Context
                        if (hostContext != null && pluginContext != null && isUserUnlocked(hostContext)) {
                            bridge(module, pluginContext, host, hostContext)
                        }
                    }
                }.onFailure { logFailure(module, "Ignored Lockery hook error in $host", it) }
                original
            }
            hookInstalled = true
            module.log(Log.INFO, TAG, "Waiting for the widget plugin in $host")
        }.onFailure { logFailure(module, "Could not observe the widget plugin in $host", it) }
    }

    private fun isUserUnlocked(context: Context): Boolean = runCatching {
        val um = context.getSystemService(UserManager::class.java)
        um == null || um.isUserUnlocked
    }.getOrDefault(false)

    private fun hasActiveWidgetsSafe(module: XposedModule): Boolean = runCatching {
        val prefs = module.getRemotePreferences(WidgetSettings.PREFERENCES)
        WidgetSettings.instances(prefs).any { it.active }
    }.getOrDefault(false)

    @Synchronized
    private fun bridge(module: XposedModule, pluginContext: Context, host: String, context: Context): ColorOsWidgets? {
        if (retiring) return null
        val loader = pluginContext.classLoader
        return bridges[loader] ?: runCatching {
            ColorOsWidgets(pluginContext, host, context.applicationContext ?: context)
                .also { it.install(module) }
        }.onSuccess {
            bridges[loader] = it
            module.log(Log.INFO, TAG, "Lockery widget bridge installed in $host")
        }.onFailure {
            logFailure(module, "Unsupported widget plugin in $host", it)
        }.getOrNull()
    }

    @Synchronized
    fun snapshot(): List<Array<Any>> = bridges.values.map { it.snapshot() }

    @Synchronized
    fun close() {
        retiring = true
        bridges.values.forEach { it.close() }
        bridges.clear()
    }

    fun restore(module: XposedModule, host: String, snapshots: List<*>) {
        for (saved in snapshots) {
            val state = saved as Array<*>
            bridge(module, state[0] as Context, host, state[1] as Context)?.restore(state)
        }
    }

    private fun logFailure(module: XposedModule, message: String, failure: Throwable) {
        module.log(Log.WARN, TAG, "$message: $failure")
        Log.w(TAG, message, failure)
    }

    private companion object {
        const val TAG = "Lockery"
        const val WIDGET_PLUGIN = "com.oplus.keyguard.style.widgets"
    }
}

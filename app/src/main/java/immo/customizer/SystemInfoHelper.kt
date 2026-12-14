package immo.customizer

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

internal data class HomeSystemInfo(
    val marketName: String,
    val countryCode: String,
    val countryName: String,
    val countryFlag: String,
    val androidVersion: String,
    val apiLevel: Int,
    val deviceModel: String,
    val systemVersion: String,
    val architecture: String,
    val fingerprint: String,
    val kernelVersion: String,
)

internal data class DeviceDetailsInfo(
    val batteryLevel: String,
    val batteryStatus: String,
    val batteryTemp: String,
    val memoryTotal: String,
    val memoryAvailable: String,
    val storageTotal: String,
    val storageAvailable: String,
    val displayResolution: String,
    val displayDensity: String,
    val displayRefreshRate: String,
)

internal object SystemInfoHelper {
    private fun systemProperty(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.trim().orEmpty()
    }.getOrDefault("")

    private fun countryCodeToFlag(code: String): String {
        val upper = code.uppercase(Locale.US)
        if (upper.length != 2 || upper[0] !in 'A'..'Z' || upper[1] !in 'A'..'Z') return "🌐"
        val first = Character.toChars(0x1F1E6 + (upper[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (upper[1] - 'A'))
        return String(first) + String(second)
    }

    private fun readKernelVersion(): String {
        val osVer = System.getProperty("os.version")?.trim().orEmpty()
        if (osVer.isNotEmpty()) return osVer
        return runCatching {
            val raw = File("/proc/version").readText().trim()
            val parts = raw.split(Regex("\\s+"))
            if (parts.size >= 3) parts[2] else raw.take(64)
        }.getOrDefault("Unknown")
    }

    fun collectHomeInfo(): HomeSystemInfo {
        val market = listOf(
            "ro.vendor.oplus.market.name",
            "ro.oplus.market.name",
            "ro.product.marketname",
        ).firstNotNullOfOrNull { systemProperty(it).takeIf(String::isNotEmpty) }
            ?: run {
                val m = Build.MODEL
                if (m.startsWith(Build.MANUFACTURER, ignoreCase = true)) m else "${Build.MANUFACTURER} $m"
            }

        val locale = Locale.getDefault()
        val regionProp = systemProperty("persist.sys.oplus.region").ifEmpty {
            systemProperty("ro.oplus.regionmark")
        }
        val code = (locale.country.takeIf { it.length == 2 } ?: regionProp.take(2)).uppercase(Locale.US).ifEmpty { "IN" }
        val countryDisplay = Locale("", code).getDisplayCountry(locale).ifEmpty { code }

        val sysVer = listOf(
            "ro.build.display.ota",
            "ro.rom.different.version",
            "ro.build.display.id",
        ).firstNotNullOfOrNull { systemProperty(it).takeIf(String::isNotEmpty) } ?: Build.DISPLAY

        val abis = Build.SUPPORTED_ABIS.joinToString(" / ").ifEmpty { "arm64-v8a" }

        return HomeSystemInfo(
            marketName = market,
            countryCode = code,
            countryName = countryDisplay,
            countryFlag = countryCodeToFlag(code),
            androidVersion = Build.VERSION.RELEASE,
            apiLevel = Build.VERSION.SDK_INT,
            deviceModel = Build.MODEL,
            systemVersion = sysVer,
            architecture = abis,
            fingerprint = Build.FINGERPRINT,
            kernelVersion = readKernelVersion(),
        )
    }

    fun collectDeviceDetails(context: Context): DeviceDetailsInfo {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) "${(level * 100f / scale).roundToInt()}%" else "—"
        val statusInt = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val status = when (statusInt) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            else -> "Normal"
        }
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val temp = if (tempTenths > 0) String.format(Locale.US, "%.1f °C", tempTenths / 10f) else "—"

        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val stat = StatFs(Environment.getDataDirectory().path)
        val dm = context.resources.displayMetrics
        val hz = runCatching {
            "${(context.display?.refreshRate ?: 60f).roundToInt()} Hz"
        }.getOrDefault("60 Hz")

        return DeviceDetailsInfo(
            batteryLevel = pct,
            batteryStatus = status,
            batteryTemp = temp,
            memoryTotal = formatBytes(memInfo.totalMem),
            memoryAvailable = formatBytes(memInfo.availMem),
            storageTotal = formatBytes(stat.totalBytes),
            storageAvailable = formatBytes(stat.availableBytes),
            displayResolution = "${dm.widthPixels} × ${dm.heightPixels} px",
            displayDensity = "${dm.densityDpi} dpi (${String.format(Locale.US, "%.2fx", dm.density)})",
            displayRefreshRate = hz,
        )
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}

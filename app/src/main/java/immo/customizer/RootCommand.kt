package immo.customizer

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

internal suspend fun runRootCommand(command: String, timeoutSeconds: Long, output: File = File("/dev/null")): Boolean {
    val process = try {
        ProcessBuilder("su", "-c", command)
            .redirectOutput(output)
            .redirectError(File("/dev/null"))
            .start()
    } catch (_: IOException) {
        return false
    } catch (_: SecurityException) {
        return false
    }

    try {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
        do {
            currentCoroutineContext().ensureActive()
            if (process.waitFor(250, TimeUnit.MILLISECONDS)) return process.exitValue() == 0
        } while (System.nanoTime() < deadline)
        return false
    } finally {
        if (process.isAlive) process.destroyForcibly()
    }
}

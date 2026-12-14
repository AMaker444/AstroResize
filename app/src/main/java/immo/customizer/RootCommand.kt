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

internal fun detectRootStatusBlocking(): String {
    val attempts = listOf(
        listOf("su", "-v"),
        listOf("su", "-V"),
        listOf("su", "-c", "su -v"),
    )
    var nameOut = ""
    var codeOut = ""
    for (cmd in attempts) {
        try {
            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            if (p.waitFor(1200, TimeUnit.MILLISECONDS)) {
                val text = p.inputStream.bufferedReader().readText().trim()
                if (p.exitValue() == 0 && text.isNotEmpty()) {
                    if (cmd.contains("-V")) {
                        if (codeOut.isEmpty()) codeOut = text.lineSequence().firstOrNull()?.trim().orEmpty()
                    } else if (nameOut.isEmpty()) {
                        nameOut = text.lineSequence().firstOrNull()?.trim().orEmpty()
                    }
                }
            } else {
                p.destroyForcibly()
            }
        } catch (_: Throwable) {
        }
    }
    return when {
        nameOut.isNotEmpty() && codeOut.isNotEmpty() && !nameOut.contains(codeOut) -> "$nameOut ($codeOut)"
        nameOut.isNotEmpty() -> nameOut
        codeOut.isNotEmpty() -> "Root ($codeOut)"
        else -> "Not detected"
    }
}

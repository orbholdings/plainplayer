package app.tubehaus.android

import android.content.Context
import android.os.SystemClock
import java.io.File

/** Local and opt-in to share. No exception messages, account data, links, or playback history. */
object NativeStartupReport {
    @Volatile private var stage = ""
    @Volatile private var whenMs = -60_000L

    @JvmStatic fun mark(name: String) {
        stage = name
        whenMs = SystemClock.elapsedRealtime()
    }

    @JvmStatic fun read(context: Context): String? =
        runCatching { reportFile(context).takeIf { it.isFile }?.readText() }.getOrNull()

    internal fun install(context: Context) {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler() ?: return
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val recent = SystemClock.elapsedRealtime() - whenMs < 30_000L &&
                SystemClock.elapsedRealtime() >= whenMs
            if (recent || generateSequence(error) { it.cause?.takeUnless { cause -> cause === it } }
                    .take(4).any { e -> e.stackTrace.any { it.className.startsWith("app.tubehaus.") } }) {
                runCatching { reportFile(context).writeText(summarize(if (recent) stage else "TubeHaus", error)) }
            }
            previousHandler.uncaughtException(thread, error)
        }
    }

    internal fun capture(context: Context, at: String, error: Throwable) {
        runCatching { reportFile(context).writeText(summarize(at, error)) }
    }

    internal fun summarize(at: String, error: Throwable): String = buildString {
        appendLine("PlainPlayer + TubeHaus Preview 4")
        appendLine("Stage: " + at)
        generateSequence(error) { it.cause?.takeUnless { cause -> cause === it } }.take(4).forEach { cause ->
            appendLine(cause.javaClass.name)
            cause.stackTrace.take(10).forEach { frame ->
                appendLine("  " + frame.className + "." + frame.methodName + ":" + frame.lineNumber)
            }
        }
    }

    private fun reportFile(context: Context) = File(context.noBackupFilesDir, "tubehaus-preview-crash.txt")
}

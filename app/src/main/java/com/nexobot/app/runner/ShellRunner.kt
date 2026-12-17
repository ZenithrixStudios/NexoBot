package com.nexobot.app.runner

import com.nexobot.app.model.ToolStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class ShellRunResult(
    val status: ToolStatus,
    val exitCode: Int?,
    val output: String,
    val fullOutput: String,
    val truncated: Boolean,
    val durationMs: Long
)

/** Pure-Kotlin output capping helper (unit-testable). */
object OutputLimiter {
    fun preview(fullText: String, maxChars: Int, maxLines: Int): Pair<String, Boolean> {
        val lines = fullText.split("\n")
        val exceedsLines = lines.size > maxLines
        val exceedsChars = fullText.length > maxChars
        if (!exceedsLines && !exceedsChars) return fullText to false

        var text = fullText
        if (lines.size > maxLines) {
            text = lines.take(maxLines).joinToString("\n")
        }
        if (text.length > maxChars) {
            text = text.take(maxChars)
        }
        return "$text\n... [output truncated]" to true
    }
}

class ShellRunner(
    private val shellPath: String = defaultShellPath(),
    private val maxFullOutputChars: Int = 1_000_000
) {
    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var cancelRequested = false

    fun cancelActive() {
        cancelRequested = true
        killProcessTree(activeProcess)
    }

    suspend fun run(
        command: String,
        workingDir: String?,
        timeoutMs: Long,
        maxOutputChars: Int,
        maxOutputLines: Int,
        onChunk: (String) -> Unit = {}
    ): ShellRunResult = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        cancelRequested = false
        var timedOut = false
        var cancelled = false
        var exitCode: Int? = null
        val full = StringBuilder()
        var totalChars = 0L
        var totalLines = 1L
        var fullTruncated = false
        var readerJob: kotlinx.coroutines.Job? = null
        var proc: Process? = null
        var launchError = false

        try {
            val pb = ProcessBuilder(shellPath, "-c", command)
            pb.redirectErrorStream(true)
            if (!workingDir.isNullOrBlank()) {
                val dir = File(workingDir)
                if (dir.isDirectory) pb.directory(dir)
            }
            val started = pb.start()
            proc = started
            activeProcess = started

            readerJob = launch(Dispatchers.IO) {
                val buffer = ByteArray(4096)
                try {
                    started.inputStream.use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            val chunk = String(buffer, 0, read, Charsets.UTF_8)
                            totalChars += chunk.length
                            totalLines += chunk.count { it == '\n' }
                            if (full.length < maxFullOutputChars) {
                                val remaining = maxFullOutputChars - full.length
                                if (chunk.length <= remaining) {
                                    full.append(chunk)
                                } else {
                                    full.append(chunk, 0, remaining)
                                    fullTruncated = true
                                }
                            } else {
                                fullTruncated = true
                            }
                            try {
                                onChunk(chunk)
                            } catch (_: Throwable) {
                                // never let a UI callback break output draining
                            }
                        }
                    }
                } catch (_: Throwable) {
                    // process closed stream
                }
            }

            val finishedProcess = withTimeoutOrNull(timeoutMs.coerceAtLeast(1000L)) {
                while (started.isAlive) {
                    kotlinx.coroutines.delay(50L)
                }
                true
            }
            if (finishedProcess == null) {
                timedOut = true
                killProcessTree(started)
            }
            if (cancelRequested) cancelled = true

            if (started.isAlive) {
                killProcessTree(started)
            }
            val code = try {
                started.exitValue()
            } catch (_: Throwable) {
                null
            }
            exitCode = code

            // Give the reader a moment to drain remaining output after process exit.
            try {
                withTimeoutOrNull(1500L) { readerJob.join() }
            } catch (_: Throwable) {
            }
        } catch (e: CancellationException) {
            cancelled = true
            killProcessTree(proc)
            throw e
        } catch (e: Throwable) {
            launchError = true
            full.append(e.message ?: e.javaClass.simpleName)
        } finally {
            if (proc?.isAlive == true) killProcessTree(proc)
            if (activeProcess === proc) activeProcess = null
        }

        val fullText = if (fullTruncated) {
            "${full}\n... [full log truncated at $maxFullOutputChars chars]"
        } else {
            full.toString()
        }
        val (preview, truncatedByLimits) = OutputLimiter.preview(full.toString(), maxOutputChars, maxOutputLines)
        val truncated = truncatedByLimits || fullTruncated

        val status = when {
            cancelled -> ToolStatus.CANCELLED
            timedOut -> ToolStatus.TIMED_OUT
            launchError -> ToolStatus.FAILED
            exitCode == 0 -> ToolStatus.COMPLETED
            else -> ToolStatus.FAILED
        }

        ShellRunResult(
            status = status,
            exitCode = exitCode,
            output = preview,
            fullOutput = fullText,
            truncated = truncated,
            durationMs = System.currentTimeMillis() - startedAt
        )
    }

    private fun killProcessTree(process: Process?) {
        if (process == null) return
        try {
            val pid = pidOf(process)
            if (pid != null) {
                val descendants = collectDescendants(pid)
                if (descendants.isNotEmpty()) {
                    try {
                        val cmd = "kill -9 ${descendants.joinToString(" ")} 2>/dev/null"
                        ProcessBuilder(shellPath, "-c", cmd).start().waitFor()
                    } catch (_: Throwable) {
                    }
                }
            }
            process.destroyForcibly()
        } catch (_: Throwable) {
            try {
                process.destroyForcibly()
            } catch (_: Throwable) {
            }
        }
    }

    /** Process.pid() is not part of Android's public API; use reflection best-effort. */
    private fun pidOf(process: Process): Long? {
        try {
            val method = process.javaClass.getMethod("pid")
            val value = method.invoke(process)
            if (value is Number) return value.toLong()
        } catch (_: Throwable) {
        }
        try {
            val field = process.javaClass.getDeclaredField("pid")
            field.isAccessible = true
            val value = field.get(process)
            if (value is Number) return value.toLong()
        } catch (_: Throwable) {
        }
        return null
    }

    private fun collectDescendants(pid: Long): List<Long> {
        val result = mutableListOf<Long>()
        fun visit(parent: Long) {
            try {
                val file = File("/proc/$parent/task/$parent/children")
                if (!file.exists()) return
                val children = file.readText().trim().split(Regex("\\s+"))
                    .mapNotNull { it.toLongOrNull() }
                for (child in children) {
                    visit(child)
                    result += child
                }
            } catch (_: Throwable) {
            }
        }
        visit(pid)
        return result
    }

    companion object {
        fun defaultShellPath(): String {
            val candidates = listOf("/system/bin/sh", "/bin/sh", "/usr/bin/sh")
            return candidates.firstOrNull { File(it).exists() } ?: "/system/bin/sh"
        }
    }
}

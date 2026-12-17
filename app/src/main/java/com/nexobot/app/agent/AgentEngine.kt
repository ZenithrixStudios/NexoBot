package com.nexobot.app.agent

import android.os.Build
import android.os.Environment
import com.nexobot.app.data.AppDatabase
import com.nexobot.app.data.SettingsStore
import com.nexobot.app.llm.LlmClient
import com.nexobot.app.llm.LlmMessage
import com.nexobot.app.llm.LlmResponse
import com.nexobot.app.llm.LlmToolCall
import com.nexobot.app.model.AppSettings
import com.nexobot.app.model.AuditEntry
import com.nexobot.app.model.ChatMessage
import com.nexobot.app.model.CommandApprovalRequest
import com.nexobot.app.model.PolicyDecision
import com.nexobot.app.model.RiskLevel
import com.nexobot.app.model.RuntimeStatus
import com.nexobot.app.model.ToolExecutionEntry
import com.nexobot.app.model.ToolStatus
import com.nexobot.app.model.newId
import com.nexobot.app.policy.CommandPolicy
import com.nexobot.app.runner.ShellRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

enum class ApprovalAction { DENY, APPROVE_ONCE, APPROVE_AND_RUN }

data class ApprovalDecision(val action: ApprovalAction, val command: String? = null)

private data class ToolResult(
    val toolName: String,
    val commandLabel: String,
    val statusLabel: String,
    val contentForLlm: String,
    val pauseAfter: Boolean = false
)

class AgentEngine(
    private val db: AppDatabase,
    private val settingsStore: SettingsStore,
    private val llmClient: LlmClient = LlmClient(),
    private val runner: ShellRunner = ShellRunner()
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private val _runtimeStatus = MutableStateFlow(RuntimeStatus.IDLE)
    val runtimeStatus: StateFlow<RuntimeStatus> = _runtimeStatus

    private val _pendingApproval = MutableStateFlow<CommandApprovalRequest?>(null)
    val pendingApproval: StateFlow<CommandApprovalRequest?> = _pendingApproval

    private val _liveOutput = MutableStateFlow("")
    val liveOutput: StateFlow<String> = _liveOutput

    private val _activeExecutionId = MutableStateFlow<String?>(null)
    val activeExecutionId: StateFlow<String?> = _activeExecutionId

    @Volatile
    private var approvalDeferred: CompletableDeferred<ApprovalDecision>? = null

    fun submitApproval(action: ApprovalAction, editedCommand: String?) {
        _pendingApproval.value = null
        approvalDeferred?.complete(ApprovalDecision(action, editedCommand))
    }

    fun cancelPendingApproval() {
        _pendingApproval.value = null
        approvalDeferred?.complete(ApprovalDecision(ApprovalAction.DENY))
    }

    fun cancelActiveProcess() {
        runner.cancelActive()
    }

    fun resetIdle() {
        _runtimeStatus.value = RuntimeStatus.IDLE
        _pendingApproval.value = null
    }

    suspend fun runTurn(
        sessionId: String,
        userMessage: ChatMessage,
        priorMessages: List<ChatMessage>,
        onMessage: (ChatMessage) -> Unit
    ) {
        val settings = settingsStore.settings.value
        _liveOutput.value = ""
        _activeExecutionId.value = null
        _runtimeStatus.value = RuntimeStatus.THINKING

        try {
            if (settings.provider != "openai" || settings.baseUrl.isBlank() || settings.model.isBlank()) {
                runOffline(sessionId, userMessage, settings, onMessage)
            } else {
                runOnline(sessionId, userMessage, priorMessages, settings, onMessage)
            }
            if (_runtimeStatus.value != RuntimeStatus.ERROR) {
                _runtimeStatus.value = RuntimeStatus.IDLE
            }
        } catch (e: CancellationException) {
            _pendingApproval.value = null
            _runtimeStatus.value = RuntimeStatus.IDLE
            throw e
        } catch (e: Throwable) {
            publishSystem(sessionId, "Agent error: ${e.message ?: e.javaClass.simpleName}", onMessage)
            _runtimeStatus.value = RuntimeStatus.ERROR
        }
    }

    private suspend fun runOffline(
        sessionId: String,
        userMessage: ChatMessage,
        settings: AppSettings,
        onMessage: (ChatMessage) -> Unit
    ) {
        when (val plan = OfflineInterpreter.plan(userMessage.content)) {
            is OfflinePlan.Text -> {
                publishAssistant(sessionId, plan.content, onMessage)
            }
            is OfflinePlan.Tool -> {
                val result = handleToolCall(plan.request.toLlmToolCall(), sessionId, settings, onMessage)
                if (result != null) {
                    val summary = OfflineInterpreter.summarize(
                        result.toolName, result.statusLabel, result.commandLabel, result.contentForLlm
                    )
                    publishAssistant(sessionId, summary, onMessage)
                }
            }
        }
    }

    private suspend fun runOnline(
        sessionId: String,
        userMessage: ChatMessage,
        priorMessages: List<ChatMessage>,
        settings: AppSettings,
        onMessage: (ChatMessage) -> Unit
    ) {
        val history = mutableListOf<LlmMessage>()
        history += LlmMessage(role = "system", content = SYSTEM_PROMPT)
        priorMessages.takeLast(16).forEach { m ->
            when {
                m.toolExecution != null -> {
                    val t = m.toolExecution
                    history += LlmMessage(
                        role = "assistant",
                        content = "[Tool `${t.command}` finished with status ${t.status}: ${t.outputPreview.take(500)}]"
                    )
                }
                m.role == "user" || m.role == "assistant" || m.role == "system" -> {
                    history += LlmMessage(role = m.role, content = m.content)
                }
            }
        }
        history += LlmMessage(role = "user", content = userMessage.content)

        var steps = 0
        while (true) {
            if (steps >= settings.maxSteps) {
                publishAssistant(
                    sessionId,
                    "Stopped: reached the maximum of ${settings.maxSteps} tool steps for one prompt.",
                    onMessage
                )
                return
            }
            _runtimeStatus.value = RuntimeStatus.THINKING
            val response = try {
                llmClient.chat(settings, history)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                publishSystem(
                    sessionId,
                    "Model request failed: ${e.message ?: e.javaClass.simpleName}",
                    onMessage
                )
                _runtimeStatus.value = RuntimeStatus.ERROR
                return
            }

            when (response) {
                is LlmResponse.Text -> {
                    publishAssistant(sessionId, response.content.ifBlank { "(empty response)" }, onMessage)
                    return
                }
                is LlmResponse.ToolCalls -> {
                    history += LlmMessage(role = "assistant", content = null, toolCalls = response.calls)
                    for (call in response.calls) {
                        if (steps >= settings.maxSteps) {
                            publishAssistant(
                                sessionId,
                                "Stopped: reached the maximum of ${settings.maxSteps} tool steps for one prompt.",
                                onMessage
                            )
                            return
                        }
                        steps++
                        val result = handleToolCall(call, sessionId, settings, onMessage)
                        val content = result?.contentForLlm ?: "Tool returned no result."
                        history += LlmMessage(
                            role = "tool",
                            content = content,
                            toolCallId = call.id,
                            name = call.function.name
                        )
                        if (result?.pauseAfter == true) {
                            publishAssistant(
                                sessionId,
                                "Command finished. Review the result above; send a follow-up to continue.",
                                onMessage
                            )
                            return
                        }
                    }
                }
            }
        }
    }

    private suspend fun handleToolCall(
        call: LlmToolCall,
        sessionId: String,
        settings: AppSettings,
        onMessage: (ChatMessage) -> Unit
    ): ToolResult? {
        val args = parseArgs(call.function.arguments)
        return when (call.function.name) {
            "run_shell_command" -> {
                val command = args["command"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val requestedDir = args["working_dir"]?.jsonPrimitive?.contentOrNull?.trim()
                val workingDir = resolveWorkingDir(requestedDir, settings)
                handleShellCommand(command, workingDir, sessionId, settings, onMessage)
            }
            "read_file" -> {
                val path = args["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                handleReadFile(path, sessionId, settings, onMessage)
            }
            "list_directory" -> {
                val path = args["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { "." }
                handleListDirectory(path, sessionId, settings, onMessage)
            }
            "get_device_info" -> handleDeviceInfo(sessionId, settings, onMessage)
            "list_tasks" -> handleListTasks(sessionId, settings, onMessage)
            else -> ToolResult(
                toolName = call.function.name,
                commandLabel = call.function.name,
                statusLabel = "Unknown tool",
                contentForLlm = "Unknown tool: ${call.function.name}"
            )
        }
    }

    private suspend fun handleShellCommand(
        originalCommand: String,
        workingDir: String,
        sessionId: String,
        settings: AppSettings,
        onMessage: (ChatMessage) -> Unit
    ): ToolResult {
        if (originalCommand.isBlank()) {
            val msg = publishToolCard(
                sessionId,
                ToolExecutionEntry(
                    id = newId("exec"),
                    command = originalCommand,
                    status = ToolStatus.BLOCKED,
                    outputPreview = "Blocked by NexoBot safety policy: Empty command",
                    reasons = listOf("Empty command"),
                    riskLevel = RiskLevel.BLOCKED,
                    workingDir = workingDir
                ),
                onMessage
            )
            return ToolResult(
                toolName = "run_shell_command",
                commandLabel = "(empty)",
                statusLabel = "Blocked",
                contentForLlm = "Blocked by NexoBot safety policy: Empty command",
                pauseAfter = true
            )
        }

        val basePolicy = CommandPolicy.evaluateCommand(originalCommand, settings.autoRunSafe)
        val execId = newId("exec")
        val msgId = newId("msg")
        val msgTimestamp = System.currentTimeMillis()
        var entry = ToolExecutionEntry(
            id = execId,
            command = originalCommand,
            status = ToolStatus.QUEUED,
            workingDir = workingDir,
            riskLevel = basePolicy.riskLevel,
            reasons = basePolicy.reasons,
            targetPaths = basePolicy.targetPaths
        )

        fun publish(updated: ToolExecutionEntry, approval: CommandApprovalRequest? = null) {
            entry = updated
            db.saveExecution(sessionId, updated)
            val message = ChatMessage(
                id = msgId,
                role = "assistant",
                content = "",
                timestamp = msgTimestamp,
                toolExecution = updated,
                approvalRequest = approval
            )
            db.saveMessage(sessionId, message)
            onMessage(message)
        }

        publish(entry)

        if (!basePolicy.allowed) {
            val blocked = entry.copy(
                status = ToolStatus.BLOCKED,
                outputPreview = "Blocked by NexoBot safety policy: ${basePolicy.reasons.joinToString("; ")}"
            )
            publish(blocked)
            db.addAudit(
                AuditEntry(
                    sessionId = sessionId,
                    command = originalCommand,
                    riskLevel = RiskLevel.BLOCKED,
                    decision = "blocked",
                    executed = false,
                    reasons = basePolicy.reasons
                )
            )
            return ToolResult(
                toolName = "run_shell_command",
                commandLabel = originalCommand,
                statusLabel = "Blocked by safety policy",
                contentForLlm = "Blocked by NexoBot safety policy: ${basePolicy.reasons.joinToString("; ")}",
                pauseAfter = true
            )
        }

        var effectiveCommand = originalCommand
        var effectivePolicy: PolicyDecision = basePolicy
        var pauseAfter = false
        var approvedByUser = false

        if (basePolicy.requiresApproval) {
            entry = entry.copy(status = ToolStatus.PENDING_APPROVAL)
            val request = CommandApprovalRequest(
                requestId = "appr_${execId}",
                sessionId = sessionId,
                command = originalCommand,
                workingDir = workingDir,
                riskLevel = basePolicy.riskLevel,
                reasons = basePolicy.reasons,
                createdAt = System.currentTimeMillis(),
                targetPaths = basePolicy.targetPaths
            )
            publish(entry, request)
            _pendingApproval.value = request
            _runtimeStatus.value = RuntimeStatus.AWAITING_APPROVAL

            val deferred = CompletableDeferred<ApprovalDecision>()
            approvalDeferred = deferred
            val decision = try {
                deferred.await()
            } finally {
                approvalDeferred = null
                _pendingApproval.value = null
            }

            if (decision.action == ApprovalAction.DENY) {
                val denied = entry.copy(
                    status = ToolStatus.DENIED,
                    outputPreview = "Command execution declined by user."
                )
                publish(denied)
                db.addAudit(
                    AuditEntry(
                        sessionId = sessionId,
                        command = originalCommand,
                        riskLevel = basePolicy.riskLevel,
                        decision = "denied",
                        executed = false,
                        reasons = basePolicy.reasons
                    )
                )
                _runtimeStatus.value = RuntimeStatus.THINKING
                return ToolResult(
                    toolName = "run_shell_command",
                    commandLabel = originalCommand,
                    statusLabel = "Denied by user",
                    contentForLlm = "Command execution declined by user."
                )
            }

            approvedByUser = true
            pauseAfter = decision.action == ApprovalAction.APPROVE_ONCE
            effectiveCommand = decision.command?.trim()?.takeIf { it.isNotEmpty() } ?: originalCommand

            if (effectiveCommand != originalCommand) {
                effectivePolicy = CommandPolicy.evaluateCommand(effectiveCommand, settings.autoRunSafe)
                if (!effectivePolicy.allowed) {
                    val blocked = entry.copy(
                        command = effectiveCommand,
                        status = ToolStatus.BLOCKED,
                        riskLevel = RiskLevel.BLOCKED,
                        reasons = effectivePolicy.reasons,
                        targetPaths = effectivePolicy.targetPaths,
                        outputPreview = "Blocked by NexoBot safety policy: ${effectivePolicy.reasons.joinToString("; ")}"
                    )
                    publish(blocked)
                    db.addAudit(
                        AuditEntry(
                            sessionId = sessionId,
                            command = effectiveCommand,
                            riskLevel = RiskLevel.BLOCKED,
                            decision = "blocked",
                            executed = false,
                            reasons = effectivePolicy.reasons
                        )
                    )
                    _runtimeStatus.value = RuntimeStatus.THINKING
                    return ToolResult(
                        toolName = "run_shell_command",
                        commandLabel = effectiveCommand,
                        statusLabel = "Edited command blocked by safety policy",
                        contentForLlm = "Edited command blocked by NexoBot safety policy: ${effectivePolicy.reasons.joinToString("; ")}",
                        pauseAfter = true
                    )
                }
            }
        }

        entry = entry.copy(
            command = effectiveCommand,
            status = ToolStatus.RUNNING,
            riskLevel = effectivePolicy.riskLevel,
            reasons = effectivePolicy.reasons,
            targetPaths = effectivePolicy.targetPaths
        )
        publish(entry)
        _runtimeStatus.value = RuntimeStatus.RUNNING_COMMAND
        _liveOutput.value = ""
        _activeExecutionId.value = execId

        val runResult = try {
            runner.run(
                command = effectiveCommand,
                workingDir = workingDir,
                timeoutMs = settings.timeoutMs.coerceAtLeast(1000L),
                maxOutputChars = settings.maxOutputChars.coerceAtLeast(256),
                maxOutputLines = settings.maxOutputLines.coerceAtLeast(1),
                onChunk = { chunk -> appendLive(chunk) }
            )
        } catch (e: CancellationException) {
            val cancelled = entry.copy(
                status = ToolStatus.CANCELLED,
                outputPreview = "Command cancelled by user."
            )
            publish(cancelled)
            db.addAudit(
                AuditEntry(
                    sessionId = sessionId,
                    command = effectiveCommand,
                    riskLevel = effectivePolicy.riskLevel,
                    decision = if (approvedByUser) "approved" else "auto_allowed",
                    executed = true,
                    reasons = effectivePolicy.reasons
                )
            )
            _activeExecutionId.value = null
            throw e
        }

        _activeExecutionId.value = null
        val finished = entry.copy(
            status = runResult.status,
            exitCode = runResult.exitCode,
            outputPreview = runResult.output.ifEmpty { "(no output)" },
            fullOutput = runResult.fullOutput,
            truncated = runResult.truncated,
            durationMs = runResult.durationMs
        )
        publish(finished)
        db.addAudit(
            AuditEntry(
                sessionId = sessionId,
                command = effectiveCommand,
                riskLevel = effectivePolicy.riskLevel,
                decision = if (approvedByUser) "approved" else "auto_allowed",
                executed = runResult.status != ToolStatus.BLOCKED && runResult.status != ToolStatus.DENIED,
                exitCode = runResult.exitCode,
                durationMs = runResult.durationMs,
                reasons = effectivePolicy.reasons
            )
        )
        _runtimeStatus.value = RuntimeStatus.THINKING

        val content = buildString {
            append("status=").append(runResult.status.name.lowercase())
            append(" exitCode=").append(runResult.exitCode ?: "null")
            append(" durationMs=").append(runResult.durationMs)
            if (runResult.truncated) append(" truncated=true")
            append("\n").append(runResult.output.take(4000))
        }
        val statusLabel = when (runResult.status) {
            ToolStatus.COMPLETED -> "Completed"
            ToolStatus.TIMED_OUT -> "Timed out"
            ToolStatus.CANCELLED -> "Cancelled"
            ToolStatus.FAILED -> "Failed"
            else -> runResult.status.name.lowercase()
        }
        return ToolResult(
            toolName = "run_shell_command",
            commandLabel = effectiveCommand,
            statusLabel = statusLabel,
            contentForLlm = content,
            pauseAfter = pauseAfter || runResult.status == ToolStatus.CANCELLED
        )
    }

    private fun handleReadFile(
        path: String,
        sessionId: String,
        settings: AppSettings,
        onMessage: (ChatMessage) -> Unit
    ): ToolResult {
        val label = "read_file($path)"
        return try {
            val file = resolveAllowedPath(path, settings)
            if (!file.exists() || !file.isFile) throw IllegalStateException("File not found: $path")
            val text = file.readText().take(65_536)
            val full = "[read_file] $path\n$text"
            publishToolCard(
                sessionId,
                ToolExecutionEntry(
                    id = newId("exec"),
                    command = label,
                    status = ToolStatus.COMPLETED,
                    exitCode = 0,
                    outputPreview = text.ifEmpty { "(empty file)" },
                    fullOutput = full,
                    workingDir = settingsStore.resolvedWorkingDir(settings)
                ),
                onMessage
            )
            ToolResult(
                toolName = "read_file",
                commandLabel = label,
                statusLabel = "File read",
                contentForLlm = "status=completed\n$full".take(8000)
            )
        } catch (e: Throwable) {
            val error = e.message ?: "Failed to read file"
            publishToolCard(
                sessionId,
                ToolExecutionEntry(
                    id = newId("exec"),
                    command = label,
                    status = ToolStatus.FAILED,
                    outputPreview = error
                ),
                onMessage
            )
            ToolResult(
                toolName = "read_file",
                commandLabel = label,
                statusLabel = "Failed",
                contentForLlm = "Error: $error"
            )
        }
    }

    private fun handleListDirectory(
        path: String,
        sessionId: String,
        settings: AppSettings,
        onMessage: (ChatMessage) -> Unit
    ): ToolResult {
        val label = "list_directory($path)"
        return try {
            val dir = resolveAllowedPath(path, settings)
            if (!dir.exists() || !dir.isDirectory) throw IllegalStateException("Directory not found: $path")
            val entries = dir.listFiles()?.sortedWith(
                compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
            )?.take(200) ?: emptyList()
            val text = entries.joinToString("\n") { f ->
                if (f.isDirectory) "${f.name}/" else f.name
            }.ifEmpty { "(empty directory)" }
            publishToolCard(
                sessionId,
                ToolExecutionEntry(
                    id = newId("exec"),
                    command = label,
                    status = ToolStatus.COMPLETED,
                    exitCode = 0,
                    outputPreview = text,
                    fullOutput = text,
                    workingDir = dir.absolutePath
                ),
                onMessage
            )
            ToolResult(
                toolName = "list_directory",
                commandLabel = label,
                statusLabel = "Directory listed",
                contentForLlm = "status=completed\n$text".take(8000)
            )
        } catch (e: Throwable) {
            val error = e.message ?: "Failed to list directory"
            publishToolCard(
                sessionId,
                ToolExecutionEntry(
                    id = newId("exec"),
                    command = label,
                    status = ToolStatus.FAILED,
                    outputPreview = error
                ),
                onMessage
            )
            ToolResult(
                toolName = "list_directory",
                commandLabel = label,
                statusLabel = "Failed",
                contentForLlm = "Error: $error"
            )
        }
    }

    private fun handleDeviceInfo(
        sessionId: String,
        settings: AppSettings,
        onMessage: (ChatMessage) -> Unit
    ): ToolResult {
        val workspace = settingsStore.resolvedWorkingDir(settings)
        val text = buildString {
            append("Android ").append(Build.VERSION.RELEASE)
            append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
            append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n")
            append("Workspace: ").append(workspace).append("\n")
            append("Provider: ").append(if (settings.provider == "openai") "OpenAI-compatible (${settings.model})" else "Offline")
        }
        publishToolCard(
            sessionId,
            ToolExecutionEntry(
                id = newId("exec"),
                command = "get_device_info()",
                status = ToolStatus.COMPLETED,
                exitCode = 0,
                outputPreview = text,
                fullOutput = text,
                workingDir = workspace
            ),
            onMessage
        )
        return ToolResult(
            toolName = "get_device_info",
            commandLabel = "get_device_info()",
            statusLabel = "Device info collected",
            contentForLlm = "status=completed\n$text"
        )
    }

    private fun handleListTasks(
        sessionId: String,
        settings: AppSettings,
        onMessage: (ChatMessage) -> Unit
    ): ToolResult {
        val routines = db.loadRoutines()
        val text = if (routines.isEmpty()) {
            "No saved routines yet. Add one in Routines & Settings."
        } else {
            routines.joinToString("\n") { r ->
                val schedule = if (r.intervalMinutes > 0) {
                    if (r.enabled) "every ${r.intervalMinutes} min (enabled)" else "every ${r.intervalMinutes} min (paused)"
                } else "manual"
                "• ${r.name} — $schedule — prompt: ${r.prompt.take(120)}"
            }
        }
        publishToolCard(
            sessionId,
            ToolExecutionEntry(
                id = newId("exec"),
                command = "list_tasks()",
                status = ToolStatus.COMPLETED,
                exitCode = 0,
                outputPreview = text,
                fullOutput = text,
                workingDir = settingsStore.resolvedWorkingDir(settings)
            ),
            onMessage
        )
        return ToolResult(
            toolName = "list_tasks",
            commandLabel = "list_tasks()",
            statusLabel = "Tasks listed",
            contentForLlm = "status=completed\n$text"
        )
    }

    private fun publishToolCard(
        sessionId: String,
        entry: ToolExecutionEntry,
        onMessage: (ChatMessage) -> Unit
    ): ChatMessage {
        db.saveExecution(sessionId, entry)
        val message = ChatMessage(
            id = newId("msg"),
            role = "assistant",
            content = "",
            timestamp = System.currentTimeMillis(),
            toolExecution = entry
        )
        db.saveMessage(sessionId, message)
        onMessage(message)
        return message
    }

    private fun publishAssistant(
        sessionId: String,
        content: String,
        onMessage: (ChatMessage) -> Unit
    ) {
        val message = ChatMessage(
            id = newId("msg"),
            role = "assistant",
            content = content,
            timestamp = System.currentTimeMillis()
        )
        db.saveMessage(sessionId, message)
        onMessage(message)
    }

    private fun publishSystem(
        sessionId: String,
        content: String,
        onMessage: (ChatMessage) -> Unit
    ) {
        val message = ChatMessage(
            id = newId("msg"),
            role = "system",
            content = content,
            timestamp = System.currentTimeMillis()
        )
        db.saveMessage(sessionId, message)
        onMessage(message)
    }

    private fun appendLive(chunk: String) {
        val combined = _liveOutput.value + chunk
        _liveOutput.value = if (combined.length > 65_536) combined.takeLast(65_536) else combined
    }

    private fun parseArgs(raw: String): JsonObject {
        if (raw.isBlank()) return JsonObject(emptyMap())
        return try {
            json.parseToJsonElement(raw).jsonObject
        } catch (_: Throwable) {
            JsonObject(emptyMap())
        }
    }

    private fun resolveWorkingDir(requested: String?, settings: AppSettings): String {
        if (!requested.isNullOrBlank()) {
            val dir = File(requested)
            if (dir.isDirectory) return dir.absolutePath
        }
        return settingsStore.resolvedWorkingDir(settings)
    }

    private fun resolveAllowedPath(path: String, settings: AppSettings): File {
        val root = File(settingsStore.resolvedWorkingDir(settings)).canonicalFile
        val candidate = File(path).let { f ->
            if (f.isAbsolute) f else File(root, path)
        }.canonicalFile

        val roots = mutableListOf(root, File(settingsStore.defaultWorkspace).canonicalFile)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val granted = try {
                Environment.isExternalStorageManager()
            } catch (_: Throwable) {
                false
            }
            if (granted) {
                roots += File("/sdcard").canonicalFile
            }
        }
        val allowed = roots.any { r ->
            candidate.path == r.path || candidate.path.startsWith(r.path + File.separator)
        }
        if (!allowed) {
            throw SecurityException(
                "Path '$path' is outside the allowed workspace (${root.path}). " +
                    "Change the workspace in Settings or grant All-files access."
            )
        }
        return candidate
    }

    companion object {
        private const val SYSTEM_PROMPT = """You are NexoBot, a concise on-device Android agent.
You can inspect the workspace with read_file, list_directory, get_device_info and list_tasks, and you can propose shell commands with run_shell_command.
Every shell command passes through a deterministic safety guard on the device; risky commands are blocked or require explicit user approval, so never try to bypass the guard.
Prefer read-only inspection commands, keep commands focused, and explain results briefly. If a command is denied or blocked, respect that decision.
The device shell is Android /system/bin/sh (toybox), not a full Linux distribution."""
    }
}

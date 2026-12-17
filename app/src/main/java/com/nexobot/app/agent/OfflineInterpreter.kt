package com.nexobot.app.agent

import com.nexobot.app.llm.LlmFunctionCall
import com.nexobot.app.llm.LlmToolCall
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

data class OfflineToolRequest(
    val name: String,
    val arguments: String,
    val id: String = "call_${UUID.randomUUID().toString().take(8)}"
) {
    fun toLlmToolCall(): LlmToolCall = LlmToolCall(id = id, function = LlmFunctionCall(name = name, arguments = arguments))
}

sealed class OfflinePlan {
    data class Text(val content: String) : OfflinePlan()
    data class Tool(val request: OfflineToolRequest) : OfflinePlan()
}

/**
 * Deterministic offline fallback so NexoBot is usable without any model credentials.
 * Explicit "run:" commands still go through the same policy guard and approval sheet.
 */
object OfflineInterpreter {
    fun plan(userText: String): OfflinePlan {
        val text = userText.trim()
        val lower = text.lowercase()

        val explicitRun = when {
            lower.startsWith("run:") -> text.substringAfter(":").trim()
            lower.startsWith("/run ") -> text.substring(5).trim()
            else -> null
        }
        if (explicitRun != null) {
            if (explicitRun.isEmpty()) {
                return OfflinePlan.Text("Usage: run: <shell command> — for example `run: uname -a`.")
            }
            return OfflinePlan.Tool(shellRequest(explicitRun))
        }

        if (lower == "ls" || lower.startsWith("list files") || lower.contains("list files")) {
            val path = if (lower.contains(" in ")) text.substringAfterLast(" in ").trim().ifEmpty { "." } else "."
            return OfflinePlan.Tool(request("list_directory", buildJsonObject { put("path", path) }))
        }

        if (lower == "list tasks" || lower == "list routines" || lower.contains("list tasks")) {
            return OfflinePlan.Tool(request("list_tasks", buildJsonObject { }))
        }

        if (lower.contains("device info") || lower.contains("system info")) {
            return OfflinePlan.Tool(request("get_device_info", buildJsonObject { }))
        }

        if (lower == "pwd") {
            return OfflinePlan.Tool(shellRequest("pwd"))
        }

        if (lower.startsWith("read ") || lower.startsWith("inspect ")) {
            val path = text.substringAfter(' ').trim().trim('`', '"', '\'')
            if (path.isNotEmpty()) {
                return OfflinePlan.Tool(request("read_file", buildJsonObject { put("path", path) }))
            }
        }

        return OfflinePlan.Text(
            "I'm running in **Offline mode** right now, so I can execute a few local actions without a model:\n" +
                "• `run: <command>` — propose a shell command (goes through the safety guard + approval sheet)\n" +
                "• `list files` — list the workspace\n" +
                "• `read <path>` — inspect a workspace file\n" +
                "• `device info` — show device/workspace info\n" +
                "• `list tasks` — show saved routines\n\n" +
                "To chat freely with tool-calling, open **Routines & Settings → Model & Provider**, pick an OpenAI-compatible provider (cloud or a local endpoint) and enter your endpoint/model/key."
        )
    }

    fun summarize(
        toolName: String,
        statusLabel: String,
        commandLabel: String,
        outputForLlm: String
    ): String {
        val lines = outputForLlm.lines()
        val body = if (lines.firstOrNull()?.startsWith("status=") == true) {
            lines.drop(1).joinToString("\n")
        } else {
            outputForLlm
        }
        val snippet = body.trim().take(600)
        return when {
            toolName == "run_shell_command" -> buildString {
                append("Command `").append(commandLabel).append("` — ").append(statusLabel).append(".")
                if (snippet.isNotBlank()) append("\n\n```\n").append(snippet).append("\n```")
            }
            toolName == "read_file" || toolName == "list_directory" -> buildString {
                append(statusLabel).append(" `").append(commandLabel).append("`.")
                if (snippet.isNotBlank()) append("\n\n```\n").append(snippet).append("\n```")
            }
            else -> buildString {
                append(statusLabel).append(".")
                if (snippet.isNotBlank()) append("\n\n```\n").append(snippet).append("\n```")
            }
        }
    }

    private fun shellRequest(command: String): OfflineToolRequest =
        request("run_shell_command", buildJsonObject { put("command", command) })

    private fun request(name: String, args: JsonObject): OfflineToolRequest =
        OfflineToolRequest(name = name, arguments = args.toString())
}

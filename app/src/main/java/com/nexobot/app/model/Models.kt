package com.nexobot.app.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class RuntimeStatus {
    @SerialName("idle") IDLE,
    @SerialName("thinking") THINKING,
    @SerialName("awaiting_approval") AWAITING_APPROVAL,
    @SerialName("running_command") RUNNING_COMMAND,
    @SerialName("error") ERROR
}

@Serializable
enum class RiskLevel {
    @SerialName("low") LOW,
    @SerialName("medium") MEDIUM,
    @SerialName("high") HIGH,
    @SerialName("blocked") BLOCKED
}

@Serializable
enum class ToolStatus {
    @SerialName("queued") QUEUED,
    @SerialName("pending_approval") PENDING_APPROVAL,
    @SerialName("running") RUNNING,
    @SerialName("completed") COMPLETED,
    @SerialName("denied") DENIED,
    @SerialName("blocked") BLOCKED,
    @SerialName("timed_out") TIMED_OUT,
    @SerialName("failed") FAILED,
    @SerialName("cancelled") CANCELLED
}

@Serializable
data class CommandApprovalRequest(
    val requestId: String,
    val sessionId: String,
    val command: String,
    val workingDir: String? = null,
    val riskLevel: RiskLevel,
    val reasons: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val targetPaths: List<String> = emptyList()
)

@Serializable
data class ToolExecutionEntry(
    val id: String,
    val command: String,
    val status: ToolStatus,
    val exitCode: Int? = null,
    val outputPreview: String = "",
    val truncated: Boolean = false,
    val durationMs: Long? = null,
    val workingDir: String? = null,
    val riskLevel: RiskLevel? = null,
    val reasons: List<String> = emptyList(),
    val targetPaths: List<String> = emptyList(),
    val fullOutput: String? = null
)

@Serializable
data class ChatMessage(
    val id: String,
    val role: String, // "user" | "assistant" | "system"
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val toolExecution: ToolExecutionEntry? = null,
    val approvalRequest: CommandApprovalRequest? = null
)

@Serializable
data class PolicyDecision(
    val allowed: Boolean,
    val requiresApproval: Boolean,
    val riskLevel: RiskLevel,
    val reasons: List<String> = emptyList(),
    val targetPaths: List<String> = emptyList()
)

@Serializable
data class AppSettings(
    val provider: String = "offline", // "offline" | "openai"
    val baseUrl: String = "https://api.openai.com/v1",
    val model: String = "gpt-4o-mini",
    val apiKey: String = "",
    val timeoutMs: Long = 30_000L,
    val maxOutputLines: Int = 500,
    val maxOutputChars: Int = 65_536,
    val maxSteps: Int = 8,
    val autoRunSafe: Boolean = false,
    val workingDir: String = ""
)

@Serializable
data class Routine(
    val id: String = newId("rtn"),
    val name: String,
    val prompt: String,
    val intervalMinutes: Int = 0, // 0 = manual only
    val enabled: Boolean = false,
    val lastRun: Long? = null,
    val nextRun: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class AuditEntry(
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val sessionId: String,
    val command: String,
    val riskLevel: RiskLevel,
    val decision: String, // blocked | denied | approved | auto_allowed
    val executed: Boolean,
    val exitCode: Int? = null,
    val durationMs: Long? = null,
    val reasons: List<String> = emptyList()
)

fun newId(prefix: String): String =
    "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"

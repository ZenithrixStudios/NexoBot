package com.nexobot.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.nexobot.app.model.AuditEntry
import com.nexobot.app.model.ChatMessage
import com.nexobot.app.model.CommandApprovalRequest
import com.nexobot.app.model.RiskLevel
import com.nexobot.app.model.Routine
import com.nexobot.app.model.ToolExecutionEntry
import com.nexobot.app.model.ToolStatus
import com.nexobot.app.model.newId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AppDatabase(context: Context) : SQLiteOpenHelper(context, "nexobot.db", null, 1) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sessions (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id TEXT PRIMARY KEY,
                session_id TEXT NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                extra_json TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE tool_executions (
                id TEXT PRIMARY KEY,
                session_id TEXT NOT NULL,
                command TEXT NOT NULL,
                working_dir TEXT,
                status TEXT NOT NULL,
                exit_code INTEGER,
                output_preview TEXT NOT NULL,
                full_output TEXT,
                truncated INTEGER NOT NULL,
                duration_ms INTEGER,
                risk_level TEXT,
                reasons_json TEXT,
                target_paths_json TEXT,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE audit_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp INTEGER NOT NULL,
                session_id TEXT NOT NULL,
                command TEXT NOT NULL,
                risk_level TEXT NOT NULL,
                decision TEXT NOT NULL,
                executed INTEGER NOT NULL,
                exit_code INTEGER,
                duration_ms INTEGER,
                reasons_json TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE routines (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                prompt TEXT NOT NULL,
                interval_minutes INTEGER NOT NULL,
                enabled INTEGER NOT NULL,
                last_run INTEGER,
                next_run INTEGER,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 baseline. Future migrations go here.
    }

    // ---------- Sessions ----------

    fun getOrCreateSession(): String {
        val db = readableDatabase
        db.query(
            "sessions", arrayOf("id"), null, null, null, null,
            "updated_at DESC", "1"
        ).use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        val id = newId("ses")
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("id", id)
            put("title", "NexoBot Chat")
            put("created_at", now)
            put("updated_at", now)
        }
        writableDatabase.insertWithOnConflict("sessions", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        return id
    }

    // ---------- Messages ----------

    fun saveMessage(sessionId: String, message: ChatMessage) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("id", message.id)
            put("session_id", sessionId)
            put("role", message.role)
            put("content", message.content)
            put("timestamp", message.timestamp)
            put("extra_json", json.encodeToString(message))
        }
        db.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        val sessionValues = ContentValues().apply {
            put("updated_at", System.currentTimeMillis())
        }
        db.update("sessions", sessionValues, "id = ?", arrayOf(sessionId))
    }

    fun loadMessages(sessionId: String): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        readableDatabase.query(
            "messages", arrayOf("extra_json"), "session_id = ?", arrayOf(sessionId),
            null, null, "timestamp ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val raw = c.getString(0) ?: continue
                try {
                    result += json.decodeFromString<ChatMessage>(raw)
                } catch (_: Throwable) {
                }
            }
        }
        return result
    }

    // ---------- Tool executions ----------

    fun saveExecution(sessionId: String, entry: ToolExecutionEntry) {
        val values = ContentValues().apply {
            put("id", entry.id)
            put("session_id", sessionId)
            put("command", entry.command)
            put("working_dir", entry.workingDir)
            put("status", entry.status.name)
            put("exit_code", entry.exitCode)
            put("output_preview", entry.outputPreview)
            put("full_output", entry.fullOutput)
            put("truncated", if (entry.truncated) 1 else 0)
            put("duration_ms", entry.durationMs)
            put("risk_level", entry.riskLevel?.name)
            put("reasons_json", json.encodeToString(entry.reasons))
            put("target_paths_json", json.encodeToString(entry.targetPaths))
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("tool_executions", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun loadExecutions(limit: Int = 200): List<ToolExecutionEntry> {
        val result = mutableListOf<ToolExecutionEntry>()
        readableDatabase.query(
            "tool_executions", null, null, null, null, null,
            "updated_at DESC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) {
                try {
                    result += ToolExecutionEntry(
                        id = c.getStringOrNull("id") ?: continue,
                        command = c.getStringOrNull("command") ?: "",
                        status = parseToolStatus(c.getStringOrNull("status")),
                        exitCode = c.getIntOrNull("exit_code"),
                        outputPreview = c.getStringOrNull("output_preview") ?: "",
                        truncated = c.getIntOrNull("truncated") == 1,
                        durationMs = c.getLongOrNull("duration_ms"),
                        workingDir = c.getStringOrNull("working_dir"),
                        riskLevel = c.getStringOrNull("risk_level")?.let { runCatching { RiskLevel.valueOf(it) }.getOrNull() },
                        reasons = c.getStringOrNull("reasons_json")?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList()) } ?: emptyList(),
                        targetPaths = c.getStringOrNull("target_paths_json")?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList()) } ?: emptyList(),
                        fullOutput = c.getStringOrNull("full_output")
                    )
                } catch (_: Throwable) {
                }
            }
        }
        return result
    }

    // ---------- Audit ----------

    fun addAudit(entry: AuditEntry) {
        val values = ContentValues().apply {
            put("timestamp", entry.timestamp)
            put("session_id", entry.sessionId)
            put("command", entry.command)
            put("risk_level", entry.riskLevel.name)
            put("decision", entry.decision)
            put("executed", if (entry.executed) 1 else 0)
            put("exit_code", entry.exitCode)
            put("duration_ms", entry.durationMs)
            put("reasons_json", json.encodeToString(entry.reasons))
        }
        writableDatabase.insert("audit_log", null, values)
    }

    fun loadAudit(limit: Int = 100): List<AuditEntry> {
        val result = mutableListOf<AuditEntry>()
        readableDatabase.query(
            "audit_log", null, null, null, null, null,
            "timestamp DESC, id DESC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) {
                result += AuditEntry(
                    id = c.getLongOrNull("id") ?: 0L,
                    timestamp = c.getLongOrNull("timestamp") ?: 0L,
                    sessionId = c.getStringOrNull("session_id") ?: "",
                    command = c.getStringOrNull("command") ?: "",
                    riskLevel = c.getStringOrNull("risk_level")?.let { runCatching { RiskLevel.valueOf(it) }.getOrNull() } ?: RiskLevel.MEDIUM,
                    decision = c.getStringOrNull("decision") ?: "",
                    executed = c.getIntOrNull("executed") == 1,
                    exitCode = c.getIntOrNull("exit_code"),
                    durationMs = c.getLongOrNull("duration_ms"),
                    reasons = c.getStringOrNull("reasons_json")?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList()) } ?: emptyList()
                )
            }
        }
        return result
    }

    // ---------- Routines ----------

    fun saveRoutine(routine: Routine) {
        val values = ContentValues().apply {
            put("id", routine.id)
            put("name", routine.name)
            put("prompt", routine.prompt)
            put("interval_minutes", routine.intervalMinutes)
            put("enabled", if (routine.enabled) 1 else 0)
            put("last_run", routine.lastRun)
            put("next_run", routine.nextRun)
            put("created_at", routine.createdAt)
        }
        writableDatabase.insertWithOnConflict("routines", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun loadRoutines(): List<Routine> {
        val result = mutableListOf<Routine>()
        readableDatabase.query(
            "routines", null, null, null, null, null, "created_at ASC"
        ).use { c ->
            while (c.moveToNext()) {
                result += Routine(
                    id = c.getStringOrNull("id") ?: continue,
                    name = c.getStringOrNull("name") ?: "",
                    prompt = c.getStringOrNull("prompt") ?: "",
                    intervalMinutes = c.getIntOrNull("interval_minutes") ?: 0,
                    enabled = c.getIntOrNull("enabled") == 1,
                    lastRun = c.getLongOrNull("last_run"),
                    nextRun = c.getLongOrNull("next_run"),
                    createdAt = c.getLongOrNull("created_at") ?: 0L
                )
            }
        }
        return result
    }

    fun deleteRoutine(id: String) {
        writableDatabase.delete("routines", "id = ?", arrayOf(id))
    }

    // ---------- Cursor helpers ----------

    private fun Cursor.getStringOrNull(name: String): String? {
        val idx = getColumnIndex(name)
        if (idx < 0 || isNull(idx)) return null
        return getString(idx)
    }

    private fun Cursor.getIntOrNull(name: String): Int? {
        val idx = getColumnIndex(name)
        if (idx < 0 || isNull(idx)) return null
        return getInt(idx)
    }

    private fun Cursor.getLongOrNull(name: String): Long? {
        val idx = getColumnIndex(name)
        if (idx < 0 || isNull(idx)) return null
        return getLong(idx)
    }

    private fun parseToolStatus(raw: String?): ToolStatus {
        return raw?.let { runCatching { ToolStatus.valueOf(it) }.getOrNull() } ?: ToolStatus.FAILED
    }
}

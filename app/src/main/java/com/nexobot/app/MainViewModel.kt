package com.nexobot.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexobot.app.agent.AgentEngine
import com.nexobot.app.agent.ApprovalAction
import com.nexobot.app.data.AppDatabase
import com.nexobot.app.data.SettingsStore
import com.nexobot.app.model.AppSettings
import com.nexobot.app.model.AuditEntry
import com.nexobot.app.model.ChatMessage
import com.nexobot.app.model.Routine
import com.nexobot.app.model.RuntimeStatus
import com.nexobot.app.model.ToolExecutionEntry
import com.nexobot.app.model.newId
import com.nexobot.app.routines.RoutineScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase(application)
    private val settingsStore = SettingsStore(application)
    private val engine = AgentEngine(db, settingsStore)
    private val scheduler = RoutineScheduler(db) { routine -> handleRoutineDue(routine) }

    val settings: StateFlow<AppSettings> = settingsStore.settings
    val defaultWorkspace: String = settingsStore.defaultWorkspace
    val runtimeStatus: StateFlow<RuntimeStatus> = engine.runtimeStatus
    val pendingApproval = engine.pendingApproval
    val liveOutput: StateFlow<String> = engine.liveOutput
    val activeExecutionId: StateFlow<String?> = engine.activeExecutionId

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages

    private val _executions = MutableStateFlow<List<ToolExecutionEntry>>(emptyList())
    val executions: StateFlow<List<ToolExecutionEntry>> = _executions

    private val _audit = MutableStateFlow<List<AuditEntry>>(emptyList())
    val audit: StateFlow<List<AuditEntry>> = _audit

    private val _routines = MutableStateFlow<List<Routine>>(emptyList())
    val routines: StateFlow<List<Routine>> = _routines

    private val sessionId: String = db.getOrCreateSession()
    private var turnJob: Job? = null

    init {
        _messages.value = db.loadMessages(sessionId)
        refreshLists()
        scheduler.start(viewModelScope)
    }

    fun sendMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || isBusy()) return
        val prior = _messages.value
        val userMessage = ChatMessage(
            id = newId("msg"),
            role = "user",
            content = trimmed,
            timestamp = System.currentTimeMillis()
        )
        db.saveMessage(sessionId, userMessage)
        _messages.update { it + userMessage }

        turnJob = viewModelScope.launch {
            try {
                engine.runTurn(sessionId, userMessage, prior) { message ->
                    upsertMessage(message)
                    refreshLists()
                }
            } finally {
                refreshLists()
            }
        }
    }

    private fun upsertMessage(message: ChatMessage) {
        _messages.update { list ->
            val idx = list.indexOfFirst { it.id == message.id }
            if (idx >= 0) {
                val mutable = list.toMutableList()
                mutable[idx] = message
                mutable
            } else {
                list + message
            }
        }
    }

    fun submitApproval(action: ApprovalAction, editedCommand: String?) {
        engine.submitApproval(action, editedCommand)
    }

    fun stop() {
        engine.cancelPendingApproval()
        engine.cancelActiveProcess()
        turnJob?.cancel()
        engine.resetIdle()
    }

    fun isBusy(): Boolean {
        val status = runtimeStatus.value
        return status == RuntimeStatus.THINKING ||
            status == RuntimeStatus.AWAITING_APPROVAL ||
            status == RuntimeStatus.RUNNING_COMMAND
    }

    fun saveSettings(newSettings: AppSettings) {
        settingsStore.save(newSettings)
    }

    fun addRoutine(name: String, prompt: String, intervalMinutes: Int) {
        val now = System.currentTimeMillis()
        val interval = intervalMinutes.coerceAtLeast(0)
        val enabled = interval > 0
        val routine = Routine(
            id = newId("rtn"),
            name = name.trim(),
            prompt = prompt.trim(),
            intervalMinutes = interval,
            enabled = enabled,
            lastRun = null,
            nextRun = if (enabled) now + interval * 60_000L else null,
            createdAt = now
        )
        viewModelScope.launch(Dispatchers.IO) {
            db.saveRoutine(routine)
            loadRoutines()
        }
    }

    fun setRoutineEnabled(routine: Routine, enabled: Boolean) {
        val now = System.currentTimeMillis()
        val updated = routine.copy(
            enabled = enabled && routine.intervalMinutes > 0,
            nextRun = if (enabled && routine.intervalMinutes > 0) now + routine.intervalMinutes * 60_000L else null
        )
        viewModelScope.launch(Dispatchers.IO) {
            db.saveRoutine(updated)
            loadRoutines()
        }
    }

    fun deleteRoutine(routine: Routine) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteRoutine(routine.id)
            loadRoutines()
        }
    }

    fun runRoutineNow(routine: Routine) {
        if (isBusy()) return
        sendMessage(routine.prompt)
    }

    private fun handleRoutineDue(routine: Routine) {
        if (isBusy()) return
        sendMessage(routine.prompt)
    }

    private fun refreshLists() {
        viewModelScope.launch(Dispatchers.IO) {
            loadRoutines()
            try {
                _executions.value = db.loadExecutions()
                _audit.value = db.loadAudit()
            } catch (_: Throwable) {
            }
        }
    }

    private fun loadRoutines() {
        try {
            _routines.value = db.loadRoutines()
        } catch (_: Throwable) {
        }
    }
}

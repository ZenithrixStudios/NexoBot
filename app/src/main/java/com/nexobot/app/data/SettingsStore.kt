package com.nexobot.app.data

import android.content.Context
import com.nexobot.app.model.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

class SettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("nexobot_settings", Context.MODE_PRIVATE)

    val defaultWorkspace: String = (
        File(context.getExternalFilesDir(null) ?: context.filesDir, "workspace")
        ).apply { mkdirs() }.absolutePath

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings

    private fun load(): AppSettings {
        return AppSettings(
            provider = prefs.getString("provider", "offline") ?: "offline",
            baseUrl = prefs.getString("baseUrl", "https://api.openai.com/v1") ?: "https://api.openai.com/v1",
            model = prefs.getString("model", "gpt-4o-mini") ?: "gpt-4o-mini",
            apiKey = prefs.getString("apiKey", "") ?: "",
            timeoutMs = prefs.getLong("timeoutMs", 30_000L),
            maxOutputLines = prefs.getInt("maxOutputLines", 500),
            maxOutputChars = prefs.getInt("maxOutputChars", 65_536),
            maxSteps = prefs.getInt("maxSteps", 8),
            autoRunSafe = prefs.getBoolean("autoRunSafe", false),
            workingDir = prefs.getString("workingDir", "") ?: ""
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString("provider", settings.provider)
            .putString("baseUrl", settings.baseUrl)
            .putString("model", settings.model)
            .putString("apiKey", settings.apiKey)
            .putLong("timeoutMs", settings.timeoutMs)
            .putInt("maxOutputLines", settings.maxOutputLines)
            .putInt("maxOutputChars", settings.maxOutputChars)
            .putInt("maxSteps", settings.maxSteps)
            .putBoolean("autoRunSafe", settings.autoRunSafe)
            .putString("workingDir", settings.workingDir)
            .apply()
        _settings.value = settings
    }

    fun resolvedWorkingDir(settings: AppSettings = _settings.value): String {
        val custom = settings.workingDir.trim()
        if (custom.isNotEmpty()) {
            val dir = File(custom)
            if (dir.isDirectory) return dir.absolutePath
            if (dir.mkdirs()) return dir.absolutePath
        }
        return defaultWorkspace
    }
}

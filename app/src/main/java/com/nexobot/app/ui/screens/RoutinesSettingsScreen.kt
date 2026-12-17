package com.nexobot.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexobot.app.model.AppSettings
import com.nexobot.app.model.AuditEntry
import com.nexobot.app.model.Routine
import com.nexobot.app.ui.components.PillChip
import com.nexobot.app.ui.components.RiskBadge
import com.nexobot.app.ui.components.SectionCard
import com.nexobot.app.ui.theme.NexoColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RoutinesSettingsScreen(
    settings: AppSettings,
    defaultWorkspace: String,
    routines: List<Routine>,
    audit: List<AuditEntry>,
    onSaveSettings: (AppSettings) -> Unit,
    onAddRoutine: (String, String, Int) -> Unit,
    onToggleRoutine: (Routine, Boolean) -> Unit,
    onDeleteRoutine: (Routine) -> Unit,
    onRunRoutine: (Routine) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var allFilesGranted by remember { mutableStateOf(hasAllFilesAccess()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                allFilesGranted = hasAllFilesAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var provider by remember(settings) { mutableStateOf(settings.provider) }
    var baseUrl by remember(settings) { mutableStateOf(settings.baseUrl) }
    var model by remember(settings) { mutableStateOf(settings.model) }
    var apiKey by remember(settings) { mutableStateOf(settings.apiKey) }
    var timeoutMs by remember(settings) { mutableStateOf(settings.timeoutMs.toString()) }
    var maxOutputLines by remember(settings) { mutableStateOf(settings.maxOutputLines.toString()) }
    var maxOutputChars by remember(settings) { mutableStateOf(settings.maxOutputChars.toString()) }
    var maxSteps by remember(settings) { mutableStateOf(settings.maxSteps.toString()) }
    var autoRunSafe by remember(settings) { mutableStateOf(settings.autoRunSafe) }
    var workingDir by remember(settings) { mutableStateOf(settings.workingDir) }

    var routineName by rememberSaveable { mutableStateOf("") }
    var routinePrompt by rememberSaveable { mutableStateOf("") }
    var routineInterval by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Routines & Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = NexoColors.TextPrimary
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Quick routines, model endpoints, guardrail limits, permissions and safety audit history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NexoColors.TextSecondary
                )
            }
        }

        // ---------------- Routines ----------------
        item {
            SectionCard {
                SectionTitle("ROUTINES")
                Spacer(Modifier.height(6.dp))
                if (routines.isEmpty()) {
                    Text(
                        text = "No saved routines yet. Add a quick prompt below.",
                        color = NexoColors.TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    routines.forEach { routine ->
                        RoutineRow(
                            routine = routine,
                            onToggle = { enabled -> onToggleRoutine(routine, enabled) },
                            onRun = { onRunRoutine(routine) },
                            onDelete = { onDeleteRoutine(routine) }
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                NexoField(
                    value = routineName,
                    onValueChange = { routineName = it },
                    label = "Routine name"
                )
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = routinePrompt,
                    onValueChange = { routinePrompt = it },
                    label = "Prompt (e.g. run: uname -a or list files)"
                )
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = routineInterval,
                    onValueChange = { routineInterval = it.filter { ch -> ch.isDigit() } },
                    label = "Interval in minutes (0 = manual only)",
                    keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (routineName.isNotBlank() && routinePrompt.isNotBlank()) {
                            onAddRoutine(
                                routineName,
                                routinePrompt,
                                routineInterval.toIntOrNull() ?: 0
                            )
                            routineName = ""
                            routinePrompt = ""
                            routineInterval = ""
                        }
                    },
                    enabled = routineName.isNotBlank() && routinePrompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NexoColors.Emerald,
                        contentColor = Color(0xFF04140F)
                    )
                ) {
                    Text("Add routine", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Scheduled routines run while NexoBot is active and always go through the approval gate.",
                    color = NexoColors.TextMuted,
                    fontSize = 10.sp
                )
            }
        }

        // ---------------- Model & Provider ----------------
        item {
            SectionCard {
                SectionTitle("MODEL & PROVIDER")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillChip(
                        text = "Offline",
                        selected = provider == "offline",
                        onClick = { provider = "offline" }
                    )
                    PillChip(
                        text = "OpenAI-compatible",
                        selected = provider == "openai",
                        onClick = { provider = "openai" }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (provider == "offline") {
                        "Offline mode runs local quick actions without any model or credentials."
                    } else {
                        "Any OpenAI-compatible API works, including cloud providers and local endpoints (Ollama, vLLM, LM Studio)."
                    },
                    color = NexoColors.TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
                Spacer(Modifier.height(10.dp))
                NexoField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = "Base URL (e.g. https://api.openai.com/v1)"
                )
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = model,
                    onValueChange = { model = it },
                    label = "Model"
                )
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = "API key (stored locally only)",
                    password = true
                )
            }
        }

        // ---------------- Guardrails ----------------
        item {
            SectionCard {
                SectionTitle("GUARDRAILS")
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = timeoutMs,
                    onValueChange = { timeoutMs = it.filter { ch -> ch.isDigit() } },
                    label = "Default command timeout (ms)",
                    keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = maxOutputLines,
                    onValueChange = { maxOutputLines = it.filter { ch -> ch.isDigit() } },
                    label = "Max output lines",
                    keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = maxOutputChars,
                    onValueChange = { maxOutputChars = it.filter { ch -> ch.isDigit() } },
                    label = "Max output characters",
                    keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = maxSteps,
                    onValueChange = { maxSteps = it.filter { ch -> ch.isDigit() } },
                    label = "Max agent tool steps per prompt",
                    keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-run safe read-only commands", color = NexoColors.TextPrimary, fontSize = 13.sp)
                        Text(
                            "When off (default), even read-only commands ask for confirmation.",
                            color = NexoColors.TextMuted,
                            fontSize = 10.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = autoRunSafe,
                        onCheckedChange = { autoRunSafe = it },
                        colors = nexoSwitchColors()
                    )
                }
            }
        }

        // ---------------- Workspace & Permissions ----------------
        item {
            SectionCard {
                SectionTitle("WORKSPACE & PERMISSIONS")
                Spacer(Modifier.height(8.dp))
                NexoField(
                    value = workingDir,
                    onValueChange = { workingDir = it },
                    label = "Working directory (blank = default workspace)"
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Default workspace: $defaultWorkspace",
                    color = NexoColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("All-files access (optional)", color = NexoColors.TextPrimary, fontSize = 13.sp)
                        Text(
                            text = if (allFilesGranted) "Granted — shared-storage paths can be used when selected." else "Not granted — NexoBot stays in its workspace unless you allow it.",
                            color = NexoColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (!allFilesGranted) {
                        OutlinedButton(
                            onClick = { requestAllFilesAccess(context) },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Grant", fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Permissions: INTERNET (model API) · storage access is optional and never forced.",
                    color = NexoColors.TextMuted,
                    fontSize = 10.sp
                )
            }
        }

        // ---------------- Save ----------------
        item {
            Button(
                onClick = {
                    onSaveSettings(
                        AppSettings(
                            provider = provider,
                            baseUrl = baseUrl.trim().ifEmpty { "https://api.openai.com/v1" },
                            model = model.trim().ifEmpty { "gpt-4o-mini" },
                            apiKey = apiKey.trim(),
                            timeoutMs = (timeoutMs.toLongOrNull() ?: 30_000L).coerceAtLeast(1_000L),
                            maxOutputLines = (maxOutputLines.toIntOrNull() ?: 500).coerceAtLeast(1),
                            maxOutputChars = (maxOutputChars.toIntOrNull() ?: 65_536).coerceAtLeast(256),
                            maxSteps = (maxSteps.toIntOrNull() ?: 8).coerceIn(1, 32),
                            autoRunSafe = autoRunSafe,
                            workingDir = workingDir.trim()
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NexoColors.Emerald,
                    contentColor = Color(0xFF04140F)
                )
            ) {
                Text("Save settings", fontWeight = FontWeight.Bold)
            }
        }

        // ---------------- Audit ----------------
        item {
            SectionCard {
                SectionTitle("SAFETY AUDIT HISTORY")
                Spacer(Modifier.height(8.dp))
                if (audit.isEmpty()) {
                    Text(
                        text = "No audit entries yet. Every blocked, denied or executed shell command is recorded here.",
                        color = NexoColors.TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    audit.take(50).forEach { entry ->
                        AuditRow(entry)
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = NexoColors.Mint,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun RoutineRow(
    routine: Routine,
    onToggle: (Boolean) -> Unit,
    onRun: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(routine.name, color = NexoColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(
                    routine.prompt,
                    color = NexoColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 2
                )
                val schedule = when {
                    routine.intervalMinutes <= 0 -> "Manual only"
                    routine.enabled -> "Every ${routine.intervalMinutes} min" +
                        (routine.nextRun?.let { " · next ${timeLabel(it)}" } ?: "")
                    else -> "Every ${routine.intervalMinutes} min · paused"
                }
                Text(schedule, color = NexoColors.TextMuted, fontSize = 10.sp)
            }
            if (routine.intervalMinutes > 0) {
                Switch(
                    checked = routine.enabled,
                    onCheckedChange = onToggle,
                    colors = nexoSwitchColors()
                )
            }
            IconButton(onClick = onRun, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Run now", tint = NexoColors.Mint)
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete routine", tint = NexoColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun AuditRow(entry: AuditEntry) {
    val decisionColor = when (entry.decision) {
        "blocked", "denied" -> NexoColors.Coral
        "approved", "auto_allowed" -> NexoColors.Emerald
        else -> NexoColors.Amber
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.decision.replace('_', ' ').uppercase(Locale.getDefault()),
                color = decisionColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(8.dp))
            RiskBadge(entry.riskLevel)
            Spacer(Modifier.weight(1f))
            Text(timeLabel(entry.timestamp), color = NexoColors.TextMuted, fontSize = 10.sp)
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = "$ ${entry.command}",
            color = NexoColors.TextPrimary,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp
        )
        val meta = buildString {
            if (entry.exitCode != null) append("exit ${entry.exitCode} · ")
            if (entry.durationMs != null) append("${entry.durationMs}ms · ")
            append(if (entry.executed) "executed" else "not executed")
        }
        Text(meta, color = NexoColors.TextSecondary, fontSize = 10.sp)
        if (entry.reasons.isNotEmpty()) {
            Text(
                text = entry.reasons.joinToString(" • "),
                color = NexoColors.TextMuted,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun NexoField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        textStyle = androidx.compose.ui.text.TextStyle(color = NexoColors.TextPrimary, fontSize = 13.sp),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NexoColors.Mint,
            unfocusedBorderColor = NexoColors.Border,
            focusedLabelColor = NexoColors.Mint,
            unfocusedLabelColor = NexoColors.TextSecondary,
            focusedContainerColor = NexoColors.SurfaceElevated,
            unfocusedContainerColor = NexoColors.SurfaceElevated,
            cursorColor = NexoColors.Mint
        )
    )
}

@Composable
private fun nexoSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color(0xFF04140F),
    checkedTrackColor = NexoColors.Emerald,
    uncheckedThumbColor = NexoColors.TextSecondary,
    uncheckedTrackColor = NexoColors.SurfaceElevated,
    uncheckedBorderColor = NexoColors.Border
)

private fun hasAllFilesAccess(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    return try {
        Environment.isExternalStorageManager()
    } catch (_: Throwable) {
        false
    }
}

private fun requestAllFilesAccess(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    try {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    } catch (_: Throwable) {
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        } catch (_: Throwable) {
        }
    }
}

private fun timeLabel(timestamp: Long): String =
    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestamp))

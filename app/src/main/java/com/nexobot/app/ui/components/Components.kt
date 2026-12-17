package com.nexobot.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexobot.app.model.RiskLevel
import com.nexobot.app.model.RuntimeStatus
import com.nexobot.app.model.ToolExecutionEntry
import com.nexobot.app.model.ToolStatus
import com.nexobot.app.ui.theme.NexoColors

fun statusLabel(status: RuntimeStatus): String = when (status) {
    RuntimeStatus.IDLE -> "Ready"
    RuntimeStatus.THINKING -> "Thinking"
    RuntimeStatus.AWAITING_APPROVAL -> "Waiting Approval"
    RuntimeStatus.RUNNING_COMMAND -> "Running"
    RuntimeStatus.ERROR -> "Error"
}

fun statusColor(status: RuntimeStatus): Color = when (status) {
    RuntimeStatus.IDLE -> NexoColors.Emerald
    RuntimeStatus.THINKING -> NexoColors.Mint
    RuntimeStatus.AWAITING_APPROVAL -> NexoColors.Amber
    RuntimeStatus.RUNNING_COMMAND -> NexoColors.Mint
    RuntimeStatus.ERROR -> NexoColors.Coral
}

fun toolStatusLabel(status: ToolStatus): String = when (status) {
    ToolStatus.QUEUED -> "Queued"
    ToolStatus.PENDING_APPROVAL -> "Pending approval"
    ToolStatus.RUNNING -> "Running"
    ToolStatus.COMPLETED -> "Completed"
    ToolStatus.DENIED -> "Denied"
    ToolStatus.BLOCKED -> "Blocked"
    ToolStatus.TIMED_OUT -> "Timed out"
    ToolStatus.FAILED -> "Failed"
    ToolStatus.CANCELLED -> "Cancelled"
}

fun toolStatusColor(status: ToolStatus): Color = when (status) {
    ToolStatus.QUEUED, ToolStatus.PENDING_APPROVAL, ToolStatus.RUNNING -> NexoColors.Amber
    ToolStatus.COMPLETED -> NexoColors.Emerald
    ToolStatus.DENIED, ToolStatus.BLOCKED -> NexoColors.Coral
    ToolStatus.TIMED_OUT -> NexoColors.Amber
    ToolStatus.FAILED, ToolStatus.CANCELLED -> NexoColors.Coral
}

fun riskLabel(level: RiskLevel): String = when (level) {
    RiskLevel.LOW -> "LOW RISK"
    RiskLevel.MEDIUM -> "MEDIUM RISK"
    RiskLevel.HIGH -> "HIGH RISK"
    RiskLevel.BLOCKED -> "BLOCKED"
}

fun riskColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> NexoColors.Emerald
    RiskLevel.MEDIUM -> NexoColors.Amber
    RiskLevel.HIGH -> NexoColors.Amber
    RiskLevel.BLOCKED -> NexoColors.Coral
}

fun formatDuration(ms: Long?): String {
    if (ms == null) return "—"
    return if (ms < 1000) "${ms}ms" else String.format("%.1fs", ms / 1000.0)
}

@Composable
fun StatusPill(status: RuntimeStatus, modifier: Modifier = Modifier) {
    val color = statusColor(status)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = statusLabel(status),
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun RiskBadge(level: RiskLevel, modifier: Modifier = Modifier) {
    val color = riskColor(level)
    Text(
        text = riskLabel(level),
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = NexoColors.Surface,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, NexoColors.Border)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
fun ToolExecutionCard(
    entry: ToolExecutionEntry,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    showFullOutput: Boolean = false
) {
    var expanded by remember(entry.id) { mutableStateOf(initiallyExpanded) }
    val color = toolStatusColor(entry.status)
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NexoColors.Surface)
            .border(1.dp, NexoColors.Border, shape)
            .clickable { expanded = !expanded }
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "TOOL · ${toolStatusLabel(entry.status)}",
                color = color,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            if (entry.exitCode != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "exit ${entry.exitCode}",
                    color = NexoColors.TextSecondary,
                    fontSize = 10.sp
                )
            }
            if (entry.durationMs != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatDuration(entry.durationMs),
                    color = NexoColors.TextSecondary,
                    fontSize = 10.sp
                )
            }
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = NexoColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.height(7.dp))
        SelectionContainer {
            Text(
                text = "$ ${entry.command}",
                color = NexoColors.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                maxLines = if (expanded) 8 else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (entry.reasons.isNotEmpty() && entry.status == ToolStatus.BLOCKED) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = entry.reasons.joinToString(" • "),
                color = NexoColors.Coral,
                fontSize = 11.sp
            )
        }
        if (expanded) {
            val output = if (showFullOutput) {
                (entry.fullOutput ?: entry.outputPreview).ifBlank { "(no output)" }
            } else {
                entry.outputPreview.ifBlank {
                    if (entry.status == ToolStatus.RUNNING || entry.status == ToolStatus.QUEUED) "Waiting for output…" else "(no output)"
                }
            }
            Spacer(Modifier.height(9.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NexoColors.CodeBackground)
                    .border(1.dp, NexoColors.Border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = output,
                        color = if (entry.status == ToolStatus.BLOCKED) NexoColors.Coral else Color(0xFFCFE8DD),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
            if (entry.truncated) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Output truncated for readability · full log preserved",
                    color = NexoColors.Amber,
                    fontSize = 10.sp
                )
            }
            if (entry.targetPaths.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Targets: ${entry.targetPaths.joinToString(", ")}",
                    color = NexoColors.TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PillChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false
) {
    val bg = if (selected) NexoColors.Emerald.copy(alpha = 0.18f) else NexoColors.SurfaceElevated
    val borderColor = if (selected) NexoColors.Emerald else NexoColors.Border
    val textColor = if (selected) NexoColors.Mint else NexoColors.TextPrimary
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(text = text, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

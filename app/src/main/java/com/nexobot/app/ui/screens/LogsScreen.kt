package com.nexobot.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexobot.app.model.RuntimeStatus
import com.nexobot.app.model.ToolExecutionEntry
import com.nexobot.app.ui.components.MascotMood
import com.nexobot.app.ui.components.NexoMascot
import com.nexobot.app.ui.components.ToolExecutionCard
import com.nexobot.app.ui.theme.NexoColors

@Composable
fun LogsScreen(
    executions: List<ToolExecutionEntry>,
    liveOutput: String,
    runtimeStatus: RuntimeStatus
) {
    val active = runtimeStatus == RuntimeStatus.RUNNING_COMMAND
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NexoColors.Canvas),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Execution & Tool Log",
                    style = MaterialTheme.typography.headlineSmall,
                    color = NexoColors.TextPrimary
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Live stdout/stderr, exit codes, elapsed runtime and preserved full logs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NexoColors.TextSecondary
                )
            }
        }

        if (active || liveOutput.isNotEmpty()) {
            item(key = "live") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NexoColors.Surface)
                        .border(1.dp, NexoColors.Mint.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NexoMascot(MascotMood.THINKING, Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (active) "ACTIVE PROCESS · STREAMING" else "LAST LIVE OUTPUT",
                            color = NexoColors.Mint,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(NexoColors.CodeBackground)
                            .padding(10.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = liveOutput.ifBlank { "Starting process…" },
                                color = Color(0xFFCFE8DD),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }

        if (executions.isEmpty()) {
            item(key = "empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    NexoMascot(MascotMood.IDLE, Modifier.size(92.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "No commands yet",
                        color = NexoColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Proposed commands, approvals and outputs will appear here.",
                        color = NexoColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            items(executions, key = { it.id }) { entry ->
                ToolExecutionCard(
                    entry = entry,
                    showFullOutput = true
                )
            }
        }
    }
}

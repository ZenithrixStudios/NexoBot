package com.nexobot.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexobot.app.model.ChatMessage
import com.nexobot.app.model.RuntimeStatus
import com.nexobot.app.model.ToolStatus
import com.nexobot.app.ui.components.NexoMascot
import com.nexobot.app.ui.components.PillChip
import com.nexobot.app.ui.components.ToolExecutionCard
import com.nexobot.app.ui.theme.NexoColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    runtimeStatus: RuntimeStatus,
    liveOutput: String,
    onSend: (String) -> Unit,
    onStop: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val busy = runtimeStatus == RuntimeStatus.THINKING ||
        runtimeStatus == RuntimeStatus.AWAITING_APPROVAL ||
        runtimeStatus == RuntimeStatus.RUNNING_COMMAND
    val showLive = runtimeStatus == RuntimeStatus.RUNNING_COMMAND
    val totalItems = messages.size + (if (showLive) 1 else 0)

    LaunchedEffect(totalItems, messages.lastOrNull()?.id, liveOutput.length) {
        if (totalItems > 0) {
            try {
                listState.scrollToItem(totalItems - 1)
            } catch (_: Throwable) {
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .background(NexoColors.Canvas)
    ) {
        if (messages.isEmpty() && !showLive) {
            EmptyChatState(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                onQuickPrompt = { prompt ->
                    if (prompt == "run:") {
                        input = "run: "
                    } else {
                        onSend(prompt)
                    }
                }
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    MessageItem(message)
                }
                if (showLive) {
                    item(key = "live_output") {
                        LiveOutputCard(liveOutput)
                    }
                }
            }
        }

        Composer(
            input = input,
            onInputChange = { input = it },
            busy = busy,
            onSend = {
                val text = input.trim()
                if (text.isNotEmpty()) {
                    onSend(text)
                    input = ""
                }
            },
            onStop = onStop,
            onQuickAction = { action ->
                if (action == "run:") {
                    input = "run: "
                } else if (!busy) {
                    onSend(action)
                }
            }
        )
    }
}

@Composable
private fun EmptyChatState(
    modifier: Modifier = Modifier,
    onQuickPrompt: (String) -> Unit
) {
    Column(
        modifier = modifier.padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        NexoMascot(mood = com.nexobot.app.ui.components.MascotMood.IDLE, modifier = Modifier.size(128.dp))
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Hey, I'm NexoBot",
            style = MaterialTheme.typography.headlineSmall,
            color = NexoColors.TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Your on-device agent with a safety-first shell runner. Every command is checked and requires your approval.",
            style = MaterialTheme.typography.bodySmall,
            color = NexoColors.TextSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        val prompts = listOf(
            "List files in my workspace",
            "Show device info",
            "Run: uname -a",
            "List tasks",
            "run:"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            prompts.forEach { prompt ->
                val label = if (prompt == "run:") "Run command" else prompt
                PillChip(text = label, onClick = { onQuickPrompt(prompt) })
            }
        }
    }
}

@Composable
private fun MessageItem(message: ChatMessage) {
    when {
        message.toolExecution != null -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 18.dp)
            ) {
                ToolExecutionCard(entry = message.toolExecution)
            }
        }
        message.role == "user" -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 310.dp)
                        .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                        .background(NexoColors.UserBubble)
                        .border(1.dp, NexoColors.Emerald.copy(alpha = 0.35f), RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    SelectionContainer {
                        Text(
                            text = message.content,
                            color = NexoColors.TextPrimary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = timeLabel(message.timestamp),
                        color = NexoColors.TextMuted,
                        fontSize = 9.sp,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }
        }
        message.role == "system" -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NexoColors.SurfaceElevated)
                    .border(1.dp, NexoColors.Border, RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = message.content,
                        color = if (message.content.startsWith("Agent error") || message.content.startsWith("Model request failed")) {
                            NexoColors.Coral
                        } else {
                            NexoColors.TextSecondary
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }
        else -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                NexoMascot(
                    mood = com.nexobot.app.ui.components.MascotMood.IDLE,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp))
                        .background(NexoColors.Surface)
                        .border(1.dp, NexoColors.Border, RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    SelectionContainer {
                        Text(
                            text = message.content,
                            color = NexoColors.TextPrimary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "NexoBot · ${timeLabel(message.timestamp)}",
                        color = NexoColors.TextMuted,
                        fontSize = 9.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveOutputCard(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NexoColors.Surface)
            .border(1.dp, NexoColors.Mint.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NexoMascot(
                mood = com.nexobot.app.ui.components.MascotMood.THINKING,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "LIVE OUTPUT",
                color = NexoColors.Mint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(8.dp))
        SelectionContainer {
            Text(
                text = text.ifBlank { "Starting process…" },
                color = Color(0xFFCFE8DD),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun Composer(
    input: String,
    onInputChange: (String) -> Unit,
    busy: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onQuickAction: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NexoColors.Surface)
            .border(1.dp, NexoColors.Border)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            PillChip(text = "Inspect files", onClick = { onQuickAction("list files") })
            PillChip(text = "Run command", onClick = { onQuickAction("run:") })
            PillChip(text = "List tasks", onClick = { onQuickAction("list tasks") })
            PillChip(text = "Device info", onClick = { onQuickAction("device info") })
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        text = if (busy) "NexoBot is working…" else "Message NexoBot…",
                        color = NexoColors.TextMuted,
                        fontSize = 14.sp
                    )
                },
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = NexoColors.TextPrimary,
                    fontSize = 14.sp
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NexoColors.Emerald,
                    unfocusedBorderColor = NexoColors.Border,
                    focusedContainerColor = NexoColors.SurfaceElevated,
                    unfocusedContainerColor = NexoColors.SurfaceElevated,
                    cursorColor = NexoColors.Mint
                )
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { if (busy) onStop() else onSend() },
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (busy) NexoColors.Coral else NexoColors.Emerald,
                    contentColor = if (busy) Color.White else Color(0xFF04140F)
                )
            ) {
                Icon(
                    imageVector = if (busy) Icons.Rounded.Stop else Icons.Rounded.Send,
                    contentDescription = if (busy) "Stop" else "Send"
                )
            }
        }
    }
}

private fun timeLabel(timestamp: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))

package com.nexobot.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexobot.app.model.AppSettings
import com.nexobot.app.model.RuntimeStatus
import com.nexobot.app.ui.components.MascotMood
import com.nexobot.app.ui.components.NexoMascot
import com.nexobot.app.ui.components.StatusPill
import com.nexobot.app.ui.screens.ApprovalSheet
import com.nexobot.app.ui.screens.ChatScreen
import com.nexobot.app.ui.screens.LogsScreen
import com.nexobot.app.ui.screens.RoutinesSettingsScreen
import com.nexobot.app.ui.theme.NexoBotTheme
import com.nexobot.app.ui.theme.NexoColors

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            NexoBotTheme {
                NexoBotApp(viewModel)
            }
        }
    }
}

@Composable
private fun NexoBotApp(viewModel: MainViewModel) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val executions by viewModel.executions.collectAsStateWithLifecycle()
    val runtimeStatus by viewModel.runtimeStatus.collectAsStateWithLifecycle()
    val pendingApproval by viewModel.pendingApproval.collectAsStateWithLifecycle()
    val liveOutput by viewModel.liveOutput.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val audit by viewModel.audit.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        containerColor = NexoColors.Canvas,
        topBar = {
            NexoTopBar(
                settings = settings,
                runtimeStatus = runtimeStatus,
                onStop = { viewModel.stop() }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = NexoColors.Surface) {
                val items = listOf(
                    Triple("Chat", Icons.Rounded.ChatBubbleOutline, 0),
                    Triple("Logs", Icons.Rounded.Terminal, 1),
                    Triple("Routines", Icons.Rounded.Tune, 2)
                )
                items.forEach { (label, icon, index) ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NexoColors.Mint,
                            selectedTextColor = NexoColors.Mint,
                            indicatorColor = NexoColors.Emerald.copy(alpha = 0.16f),
                            unselectedIconColor = NexoColors.TextSecondary,
                            unselectedTextColor = NexoColors.TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(NexoColors.Canvas)
        ) {
            when (selectedTab) {
                0 -> ChatScreen(
                    messages = messages,
                    runtimeStatus = runtimeStatus,
                    liveOutput = liveOutput,
                    onSend = { viewModel.sendMessage(it) },
                    onStop = { viewModel.stop() }
                )
                1 -> LogsScreen(
                    executions = executions,
                    liveOutput = liveOutput,
                    runtimeStatus = runtimeStatus
                )
                else -> RoutinesSettingsScreen(
                    settings = settings,
                    defaultWorkspace = viewModel.defaultWorkspace,
                    routines = routines,
                    audit = audit,
                    onSaveSettings = { viewModel.saveSettings(it) },
                    onAddRoutine = { name, prompt, interval -> viewModel.addRoutine(name, prompt, interval) },
                    onToggleRoutine = { routine, enabled -> viewModel.setRoutineEnabled(routine, enabled) },
                    onDeleteRoutine = { viewModel.deleteRoutine(it) },
                    onRunRoutine = { viewModel.runRoutineNow(it) }
                )
            }
        }
    }

    ApprovalSheet(
        request = pendingApproval,
        onDecision = { action, edited -> viewModel.submitApproval(action, edited) }
    )
}

@Composable
private fun NexoTopBar(
    settings: AppSettings,
    runtimeStatus: RuntimeStatus,
    onStop: () -> Unit
) {
    val busy = runtimeStatus == RuntimeStatus.THINKING ||
        runtimeStatus == RuntimeStatus.AWAITING_APPROVAL ||
        runtimeStatus == RuntimeStatus.RUNNING_COMMAND
    val mood = when (runtimeStatus) {
        RuntimeStatus.AWAITING_APPROVAL, RuntimeStatus.ERROR -> MascotMood.ALERT
        RuntimeStatus.THINKING, RuntimeStatus.RUNNING_COMMAND -> MascotMood.THINKING
        RuntimeStatus.IDLE -> MascotMood.IDLE
    }
    val providerLabel = if (settings.provider == "openai") {
        "${settings.model.ifBlank { "model" }} · API"
    } else {
        "Offline · no model"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NexoColors.Surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(NexoColors.SurfaceElevated)
                    .border(1.dp, NexoColors.Border, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                NexoMascot(mood = mood, modifier = Modifier.size(38.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "NexoBot",
                    color = NexoColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = providerLabel,
                    color = NexoColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                StatusPill(status = runtimeStatus)
                if (busy) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NexoColors.Coral.copy(alpha = 0.16f))
                            .border(1.dp, NexoColors.Coral.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .clickable { onStop() }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop",
                            tint = NexoColors.Coral,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "Stop / Kill",
                            color = NexoColors.Coral,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = NexoColors.Border)
    }
}

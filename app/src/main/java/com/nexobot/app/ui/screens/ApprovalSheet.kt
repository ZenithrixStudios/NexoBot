package com.nexobot.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexobot.app.agent.ApprovalAction
import com.nexobot.app.model.CommandApprovalRequest
import com.nexobot.app.ui.components.MascotMood
import com.nexobot.app.ui.components.NexoMascot
import com.nexobot.app.ui.components.RiskBadge
import com.nexobot.app.ui.theme.NexoColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApprovalSheet(
    request: CommandApprovalRequest?,
    onDecision: (ApprovalAction, String?) -> Unit
) {
    if (request == null) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editedCommand by remember(request.requestId) { mutableStateOf(request.command) }

    ModalBottomSheet(
        onDismissRequest = { /* Guardrail modal: user must explicitly decide */ },
        sheetState = sheetState,
        containerColor = NexoColors.Surface,
        contentColor = NexoColors.TextPrimary,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NexoMascot(MascotMood.ALERT, Modifier.size(50.dp))
                Spacer(Modifier.size(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Command approval required",
                        style = MaterialTheme.typography.titleMedium,
                        color = NexoColors.TextPrimary
                    )
                    Text(
                        text = "NexoBot wants to run a shell command on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NexoColors.TextSecondary
                    )
                }
                RiskBadge(request.riskLevel)
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "EXACT COMMAND · EDITABLE",
                color = NexoColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(5.dp))
            OutlinedTextField(
                value = editedCommand,
                onValueChange = { editedCommand = it },
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(
                    color = NexoColors.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                ),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NexoColors.Mint,
                    unfocusedBorderColor = NexoColors.Border,
                    focusedContainerColor = NexoColors.CodeBackground,
                    unfocusedContainerColor = NexoColors.CodeBackground,
                    cursorColor = NexoColors.Mint
                )
            )

            if (!request.workingDir.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Working directory: ${request.workingDir}",
                    color = NexoColors.TextSecondary,
                    fontSize = 11.sp
                )
            }

            if (request.targetPaths.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "TARGET PATHS",
                    color = NexoColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                request.targetPaths.forEach { path ->
                    Text(
                        text = "• $path",
                        color = NexoColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "RISK LEVEL & REASON",
                color = NexoColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            request.reasons.forEach { reason ->
                Text(
                    text = "• $reason",
                    color = if (request.riskLevel == com.nexobot.app.model.RiskLevel.HIGH) NexoColors.Amber else NexoColors.TextPrimary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onDecision(ApprovalAction.DENY, null) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexoColors.Coral)
                ) {
                    Text("Deny", fontWeight = FontWeight.SemiBold)
                }
                FilledTonalButton(
                    onClick = { onDecision(ApprovalAction.APPROVE_ONCE, editedCommand) },
                    modifier = Modifier.weight(1.2f)
                ) {
                    Text("Approve Once", fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onDecision(ApprovalAction.APPROVE_AND_RUN, editedCommand) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NexoColors.Emerald,
                    contentColor = Color(0xFF04140F)
                )
            ) {
                Text("Approve & Run", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Approve Once runs this command then pauses the loop · Approve & Run continues the agent loop (new commands ask again).",
                color = NexoColors.TextMuted,
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
        }
    }
}

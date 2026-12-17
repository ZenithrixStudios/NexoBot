package com.nexobot.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.nexobot.app.ui.theme.NexoColors
import kotlin.math.sin

enum class MascotMood { IDLE, THINKING, ALERT }

/** Original fluffy emerald NexoBot mascot with soft mint glow. */
@Composable
fun NexoMascot(
    mood: MascotMood,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "mascot")
    val animated by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val moodPhase: Float = when (mood) {
        MascotMood.IDLE -> 0.35f
        MascotMood.THINKING -> animated
        MascotMood.ALERT -> 0.55f + 0.45f * animated
    }

    Canvas(modifier = modifier) {
        val w = size.minDimension
        val cx = size.width / 2f
        val cy = size.height / 2f
        val bob = if (mood == MascotMood.THINKING) (sin(animated * 6.283f) * w * 0.008f) else 0f
        val bodyCy = cy + w * 0.06f + bob
        val glow = if (mood == MascotMood.ALERT) NexoColors.Amber else NexoColors.Mint
        val bodyColor = if (mood == MascotMood.ALERT) Color(0xFF13A875) else NexoColors.Emerald
        val highlight = if (mood == MascotMood.ALERT) Color(0xFFFBBF24) else NexoColors.Mint

        // soft glow
        drawCircle(
            color = glow.copy(alpha = 0.07f + 0.11f * moodPhase),
            radius = w * 0.47f,
            center = Offset(cx, bodyCy)
        )
        drawCircle(
            color = glow.copy(alpha = 0.06f + 0.08f * moodPhase),
            radius = w * 0.38f,
            center = Offset(cx, bodyCy)
        )

        // feet
        drawOval(
            color = NexoColors.EmeraldDark,
            topLeft = Offset(cx - w * 0.23f, bodyCy + w * 0.24f),
            size = Size(w * 0.17f, w * 0.095f)
        )
        drawOval(
            color = NexoColors.EmeraldDark,
            topLeft = Offset(cx + w * 0.06f, bodyCy + w * 0.24f),
            size = Size(w * 0.17f, w * 0.095f)
        )

        // fluffy puffs
        val puffs = listOf(
            Triple(-0.22f, 0.02f, 0.16f),
            Triple(0.22f, 0.02f, 0.16f),
            Triple(-0.18f, -0.18f, 0.16f),
            Triple(0.18f, -0.18f, 0.16f),
            Triple(-0.19f, 0.19f, 0.15f),
            Triple(0.19f, 0.19f, 0.15f),
            Triple(0.0f, -0.25f, 0.17f),
            Triple(0.0f, 0.24f, 0.15f)
        )
        puffs.forEachIndexed { index, (dx, dy, r) ->
            drawCircle(
                color = if (index == 3 || index == 6) highlight.copy(alpha = 0.92f) else bodyColor,
                radius = w * r,
                center = Offset(cx + w * dx, bodyCy + w * dy)
            )
        }
        drawCircle(
            color = bodyColor,
            radius = w * 0.27f,
            center = Offset(cx, bodyCy)
        )

        // antenna
        drawLine(
            color = highlight,
            start = Offset(cx, bodyCy - w * 0.28f),
            end = Offset(cx, bodyCy - w * 0.42f),
            strokeWidth = w * 0.032f,
            cap = StrokeCap.Round
        )
        val orbPulse = if (mood == MascotMood.THINKING) 1f + animated * 0.35f else 1f
        drawCircle(
            color = glow.copy(alpha = 0.25f),
            radius = w * 0.085f * orbPulse,
            center = Offset(cx, bodyCy - w * 0.45f)
        )
        drawCircle(
            color = highlight,
            radius = w * 0.05f,
            center = Offset(cx, bodyCy - w * 0.45f)
        )

        // face plate
        drawOval(
            color = NexoColors.Canvas,
            topLeft = Offset(cx - w * 0.21f, bodyCy - w * 0.02f),
            size = Size(w * 0.42f, w * 0.32f)
        )

        // eyes
        val eyeColor = if (mood == MascotMood.ALERT) NexoColors.Amber else Color(0xFFECFDF5)
        val eyeRadius = w * 0.047f
        val thinkingShift = if (mood == MascotMood.THINKING) (animated - 0.5f) * w * 0.025f else 0f
        drawCircle(eyeColor, eyeRadius, Offset(cx - w * 0.095f + thinkingShift, bodyCy + w * 0.095f))
        drawCircle(eyeColor, eyeRadius, Offset(cx + w * 0.095f + thinkingShift, bodyCy + w * 0.095f))

        // smile
        drawArc(
            color = highlight,
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(cx - w * 0.085f, bodyCy + w * 0.11f),
            size = Size(w * 0.17f, w * 0.12f),
            style = Stroke(width = w * 0.026f, cap = StrokeCap.Round)
        )

        // alert exclamation spark
        if (mood == MascotMood.ALERT) {
            drawCircle(
                color = NexoColors.Amber,
                radius = w * 0.045f,
                center = Offset(cx + w * 0.35f, bodyCy - w * 0.32f)
            )
        }
    }
}

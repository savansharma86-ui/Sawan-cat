package com.sawan.cutiee

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

/**
 * Animated cute, grumpy, fluffy grey-white cat mascot with a pink bow and golden bell.
 */
@Composable
fun CutieeMascot(
    status: AssistantStatus,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "cutiee_anim")
    val bob by infinite.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse),
        label = "bob"
    )
    val tailAngle by infinite.animateFloat(
        initialValue = -10f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse),
        label = "tail"
    )
    val speakMouth by infinite.animateFloat(
        initialValue = 2f,
        targetValue = 14f,
        animationSpec = infiniteRepeatable(tween(180, easing = LinearEasing), RepeatMode.Reverse),
        label = "speak"
    )

    val isSleeping = status == AssistantStatus.SLEEPING || status == AssistantStatus.PAUSED_BY_USER
    val isSpeaking = status == AssistantStatus.SPEAKING
    val isListening = status == AssistantStatus.WAKE_DETECTED || status == AssistantStatus.ACTIVE_LISTENING

    val pink = Color(0xFFFF4FA3)
    val softPink = Color(0xFFFF9ACA)
    val furGrey = Color(0xFFB7BCC8)
    val furDark = Color(0xFF7D8292)
    val furWhite = Color(0xFFF3F1F5)
    val bellGold = Color(0xFFFFD166)

    Box(modifier = modifier.size(210.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f + bob

            // Subtle neon pink halo when actively listening or speaking
            if (isListening || isSpeaking) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(pink.copy(alpha = 0.28f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = size.minDimension * 0.50f
                    ),
                    radius = size.minDimension * 0.50f,
                    center = Offset(cx, cy)
                )
            }

            // Fluffy tail
            rotate(degrees = if (isSleeping) 0f else tailAngle, pivot = Offset(cx + 58f, cy + 52f)) {
                val tail = Path().apply {
                    moveTo(cx + 42f, cy + 56f)
                    cubicTo(cx + 98f, cy + 40f, cx + 102f, cy - 8f, cx + 76f, cy - 12f)
                }
                drawPath(tail, color = furGrey, style = Stroke(width = 24f, cap = StrokeCap.Round))
                drawPath(tail, color = furWhite.copy(alpha = 0.55f), style = Stroke(width = 8f, cap = StrokeCap.Round))
            }

            // Fluffy body
            drawOval(
                color = furGrey,
                topLeft = Offset(cx - 58f, cy + 16f),
                size = Size(116f, 84f)
            )
            // White chest fluff
            drawOval(
                color = furWhite,
                topLeft = Offset(cx - 32f, cy + 28f),
                size = Size(64f, 60f)
            )

            // Left & right ears
            val leftEar = Path().apply {
                moveTo(cx - 56f, cy - 18f)
                lineTo(cx - 72f, cy - 72f)
                lineTo(cx - 20f, cy - 46f)
                close()
            }
            val rightEar = Path().apply {
                moveTo(cx + 56f, cy - 18f)
                lineTo(cx + 72f, cy - 72f)
                lineTo(cx + 20f, cy - 46f)
                close()
            }
            drawPath(leftEar, color = furGrey)
            drawPath(rightEar, color = furGrey)

            // Inner pink ear triangles
            val leftInner = Path().apply {
                moveTo(cx - 50f, cy - 26f)
                lineTo(cx - 61f, cy - 58f)
                lineTo(cx - 29f, cy - 42f)
                close()
            }
            val rightInner = Path().apply {
                moveTo(cx + 50f, cy - 26f)
                lineTo(cx + 61f, cy - 58f)
                lineTo(cx + 29f, cy - 42f)
                close()
            }
            drawPath(leftInner, color = softPink.copy(alpha = 0.6f))
            drawPath(rightInner, color = softPink.copy(alpha = 0.6f))

            // Fluffy grey-white head
            drawOval(
                color = furGrey,
                topLeft = Offset(cx - 68f, cy - 54f),
                size = Size(136f, 100f)
            )
            // White lower cheeks / muzzle fluff
            drawOval(
                color = furWhite,
                topLeft = Offset(cx - 54f, cy - 10f),
                size = Size(108f, 54f)
            )

            // Forehead tabby stripes
            drawLine(furDark, Offset(cx, cy - 52f), Offset(cx, cy - 34f), strokeWidth = 5f, cap = StrokeCap.Round)
            drawLine(furDark, Offset(cx - 16f, cy - 49f), Offset(cx - 11f, cy - 35f), strokeWidth = 4f, cap = StrokeCap.Round)
            drawLine(furDark, Offset(cx + 16f, cy - 49f), Offset(cx + 11f, cy - 35f), strokeWidth = 4f, cap = StrokeCap.Round)

            // Cute pink bow on left ear
            val bowCenter = Offset(cx - 42f, cy - 48f)
            drawOval(pink, Offset(bowCenter.x - 24f, bowCenter.y - 12f), Size(22f, 20f))
            drawOval(pink, Offset(bowCenter.x + 2f, bowCenter.y - 12f), Size(22f, 20f))
            drawCircle(Color(0xFFFFB6DB), radius = 7f, center = bowCenter)

            // Eyes & grumpy brows
            if (isSleeping) {
                drawArc(
                    color = Color(0xFF231C2A),
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(cx - 42f, cy - 12f),
                    size = Size(28f, 14f),
                    style = Stroke(width = 5f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = Color(0xFF231C2A),
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(cx + 14f, cy - 12f),
                    size = Size(28f, 14f),
                    style = Stroke(width = 5f, cap = StrokeCap.Round)
                )
            } else {
                drawCircle(Color(0xFF1F1824), radius = 12f, center = Offset(cx - 28f, cy - 6f))
                drawCircle(Color(0xFF1F1824), radius = 12f, center = Offset(cx + 28f, cy - 6f))
                drawCircle(Color.White, radius = 4f, center = Offset(cx - 32f, cy - 10f))
                drawCircle(Color.White, radius = 4f, center = Offset(cx + 24f, cy - 10f))

                // Signature grumpy furrowed eyebrows
                drawLine(Color(0xFF2F2838), Offset(cx - 46f, cy - 22f), Offset(cx - 12f, cy - 13f), strokeWidth = 5.5f, cap = StrokeCap.Round)
                drawLine(Color(0xFF2F2838), Offset(cx + 46f, cy - 22f), Offset(cx + 12f, cy - 13f), strokeWidth = 5.5f, cap = StrokeCap.Round)
            }

            // Little pink nose
            val nose = Path().apply {
                moveTo(cx - 7f, cy + 8f)
                lineTo(cx + 7f, cy + 8f)
                lineTo(cx, cy + 16f)
                close()
            }
            drawPath(nose, color = pink)

            // Grumpy pout or animated speaking mouth
            if (isSpeaking) {
                drawOval(
                    color = Color(0xFF3E192D),
                    topLeft = Offset(cx - 10f, cy + 18f),
                    size = Size(20f, speakMouth)
                )
            } else {
                drawLine(Color(0xFF322A3B), Offset(cx, cy + 16f), Offset(cx - 10f, cy + 24f), strokeWidth = 3.5f, cap = StrokeCap.Round)
                drawLine(Color(0xFF322A3B), Offset(cx, cy + 16f), Offset(cx + 10f, cy + 24f), strokeWidth = 3.5f, cap = StrokeCap.Round)
            }

            // Whiskers
            drawLine(Color(0xFF5D5768), Offset(cx - 46f, cy + 10f), Offset(cx - 76f, cy + 5f), strokeWidth = 2.5f, cap = StrokeCap.Round)
            drawLine(Color(0xFF5D5768), Offset(cx - 46f, cy + 19f), Offset(cx - 76f, cy + 22f), strokeWidth = 2.5f, cap = StrokeCap.Round)
            drawLine(Color(0xFF5D5768), Offset(cx + 46f, cy + 10f), Offset(cx + 76f, cy + 5f), strokeWidth = 2.5f, cap = StrokeCap.Round)
            drawLine(Color(0xFF5D5768), Offset(cx + 46f, cy + 19f), Offset(cx + 76f, cy + 22f), strokeWidth = 2.5f, cap = StrokeCap.Round)

            // Pink collar + golden bell
            drawRoundRect(
                color = pink,
                topLeft = Offset(cx - 38f, cy + 38f),
                size = Size(76f, 12f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawCircle(bellGold, radius = 11f, center = Offset(cx, cy + 54f))
            drawCircle(Color(0xFF7B5710), radius = 2.8f, center = Offset(cx, cy + 56f))
            drawLine(Color(0xFF7B5710), Offset(cx, cy + 56f), Offset(cx, cy + 63f), strokeWidth = 2.5f)
        }
    }
}

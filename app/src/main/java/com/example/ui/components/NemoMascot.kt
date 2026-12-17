package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.NemoMood
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun NemoMascot(
    mood: NemoMood,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    onTap: (() -> Unit)? = null
) {
    var bounceCount by remember { mutableIntStateOf(0) }
    var isBlinking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(3200L)
            isBlinking = true
            delay(140L)
            isBlinking = false
        }
    }

    val tapScale by animateFloatAsState(
        targetValue = if (bounceCount % 2 == 1) 1.14f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "mascotTapScale"
    )
    LaunchedEffect(bounceCount) {
        if (bounceCount % 2 == 1) {
            delay(180L)
            bounceCount++
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "mascotSwim")
    val swimBob by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "swimBob"
    )
    val finAngle by infiniteTransition.animateFloat(
        initialValue = -10f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (mood == NemoMood.CELEBRATING) 420 else 900,
                easing = EaseInOutSine
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "finAngle"
    )
    val bubblePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600),
            repeatMode = RepeatMode.Restart
        ),
        label = "bubblePhase"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val coralMain = Color(0xFFFF6B4A)
    val coralDeep = Color(0xFFE04826)
    val aquaGlow = Color(0xFF4BE0E5)

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                translationY = swimBob
                scaleX = tapScale
                scaleY = tapScale
            }
            .semantics { contentDescription = "Nemo AI companion in ${mood.name.lowercase()} mood" }
            .then(
                if (onTap != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button
                    ) {
                        bounceCount++
                        onTap()
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.52f
            val cy = h * 0.54f

            val haloColor = when (mood) {
                NemoMood.ALERT -> Color(0xFFF59E0B).copy(alpha = 0.22f)
                NemoMood.CELEBRATING -> Color(0xFF10B981).copy(alpha = 0.24f)
                NemoMood.THINKING -> aquaGlow.copy(alpha = 0.26f)
                else -> aquaGlow.copy(alpha = 0.16f)
            }
            drawCircle(
                brush = Brush.radialGradient(listOf(haloColor, Color.Transparent)),
                radius = w * 0.48f,
                center = Offset(cx, cy)
            )

            if (mood == NemoMood.THINKING) {
                for (i in 0 until 3) {
                    val angle = (bubblePhase * 360f + i * 120f) * (Math.PI / 180.0)
                    val sx = cx + (w * 0.36f) * cos(angle).toFloat()
                    val sy = cy * 0.72f + (h * 0.14f) * sin(angle).toFloat()
                    drawCircle(
                        color = aquaGlow.copy(alpha = 0.85f),
                        radius = w * 0.036f,
                        center = Offset(sx, sy)
                    )
                }
            } else {
                val b1Y = h * (0.28f - bubblePhase * 0.22f)
                val b2Y = h * (0.36f - ((bubblePhase + 0.5f) % 1f) * 0.24f)
                drawCircle(
                    color = aquaGlow.copy(alpha = (1f - bubblePhase) * 0.65f),
                    radius = w * 0.04f,
                    center = Offset(w * 0.82f, b1Y)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.55f),
                    radius = w * 0.025f,
                    center = Offset(w * 0.74f, b2Y)
                )
            }

            rotate(degrees = finAngle, pivot = Offset(w * 0.28f, cy)) {
                val tailPath = Path().apply {
                    moveTo(w * 0.30f, cy)
                    quadraticTo(w * 0.10f, cy - h * 0.22f, w * 0.12f, cy - h * 0.02f)
                    quadraticTo(w * 0.10f, cy + h * 0.22f, w * 0.30f, cy)
                    close()
                }
                drawPath(path = tailPath, color = coralDeep)
                drawPath(
                    path = tailPath,
                    color = Color.White.copy(alpha = 0.85f),
                    style = Stroke(width = w * 0.022f)
                )
            }

            val dorsalPath = Path().apply {
                moveTo(w * 0.40f, cy - h * 0.18f)
                quadraticTo(w * 0.52f, cy - h * 0.36f, w * 0.63f, cy - h * 0.17f)
                close()
            }
            drawPath(dorsalPath, color = coralDeep)

            drawRoundRect(
                brush = Brush.verticalGradient(listOf(coralMain, coralDeep)),
                topLeft = Offset(w * 0.26f, cy - h * 0.22f),
                size = Size(w * 0.54f, h * 0.44f),
                cornerRadius = CornerRadius(w * 0.26f, h * 0.22f)
            )

            drawRoundRect(
                color = Color.White.copy(alpha = 0.94f),
                topLeft = Offset(w * 0.46f, cy - h * 0.20f),
                size = Size(w * 0.075f, h * 0.40f),
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.90f),
                topLeft = Offset(w * 0.33f, cy - h * 0.16f),
                size = Size(w * 0.055f, h * 0.32f),
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
            )

            val pectoralSwing =
                if (mood == NemoMood.WAVING || mood == NemoMood.CELEBRATING) finAngle * 1.6f else finAngle * 0.6f
            rotate(degrees = pectoralSwing, pivot = Offset(w * 0.54f, cy + h * 0.06f)) {
                val pecPath = Path().apply {
                    moveTo(w * 0.53f, cy + h * 0.04f)
                    quadraticTo(w * 0.43f, cy + h * 0.28f, w * 0.61f, cy + h * 0.22f)
                    close()
                }
                drawPath(pecPath, color = Color(0xFFFF8F73))
            }

            val eyeCenter = Offset(w * 0.68f, cy - h * 0.04f)
            if (isBlinking) {
                drawLine(
                    color = Color(0xFF0F2426),
                    start = Offset(eyeCenter.x - w * 0.04f, eyeCenter.y),
                    end = Offset(eyeCenter.x + w * 0.04f, eyeCenter.y),
                    strokeWidth = w * 0.025f,
                    cap = StrokeCap.Round
                )
            } else {
                drawCircle(color = Color.White, radius = w * 0.065f, center = eyeCenter)
                val pupilOffset =
                    if (mood == NemoMood.THINKING) Offset(w * 0.015f, -h * 0.015f) else Offset(w * 0.01f, 0f)
                drawCircle(color = Color(0xFF0F2426), radius = w * 0.036f, center = eyeCenter + pupilOffset)
                drawCircle(
                    color = Color.White,
                    radius = w * 0.014f,
                    center = eyeCenter + pupilOffset + Offset(-w * 0.012f, -h * 0.012f)
                )
            }

            if (mood == NemoMood.ALERT) {
                drawLine(
                    color = Color(0xFF471104),
                    start = Offset(eyeCenter.x - w * 0.06f, eyeCenter.y - h * 0.08f),
                    end = Offset(eyeCenter.x + w * 0.05f, eyeCenter.y - h * 0.05f),
                    strokeWidth = w * 0.022f,
                    cap = StrokeCap.Round
                )
            }

            val smilePath = Path().apply {
                val mouthY = cy + h * 0.06f
                moveTo(w * 0.67f, mouthY)
                if (mood == NemoMood.ALERT) {
                    quadraticTo(w * 0.72f, mouthY - h * 0.02f, w * 0.76f, mouthY + h * 0.015f)
                } else {
                    quadraticTo(w * 0.72f, mouthY + h * 0.045f, w * 0.77f, mouthY - h * 0.01f)
                }
            }
            drawPath(
                path = smilePath,
                color = Color(0xFF471104),
                style = Stroke(width = w * 0.022f, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun NemoCompanionBanner(
    mood: NemoMood,
    message: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    onMascotTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NemoMascot(
                mood = mood,
                size = 72.dp,
                onTap = onMascotTap
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "NEMO AI",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Text(
                        text = when (mood) {
                            NemoMood.THINKING -> "Analyzing..."
                            NemoMood.CELEBRATING -> "Cheering you on"
                            NemoMood.ALERT -> "Heads up"
                            NemoMood.WAVING -> "Tap me!"
                            NemoMood.HAPPY -> "Ready to help"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AnimatedContent(targetState = message, label = "nemoBubbleText") { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (actionLabel != null && onActionClick != null) {
                    Surface(
                        onClick = onActionClick,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

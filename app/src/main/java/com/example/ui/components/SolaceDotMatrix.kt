package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AssistantPhase
import com.example.model.MatrixDensity
import com.example.ui.theme.SolaceBlack
import com.example.ui.theme.SolaceCyan
import com.example.ui.theme.SolaceDimGrey
import com.example.ui.theme.SolaceHairline
import com.example.ui.theme.SolaceIceCyan
import com.example.ui.theme.SolaceObsidian
import com.example.ui.theme.SolaceSilver
import com.example.ui.theme.SolaceWhite
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * Futuristic reactive dot-matrix acoustic visualizer for SOLACE.
 * Dynamically displaces, scales, and illuminates a geometric grid of dots in real time
 * when SOLACE speaks, listens, or synthesizes a response.
 */
@Composable
fun SolaceDotMatrix(
    phase: AssistantPhase,
    voiceEnergy: Float,
    density: MatrixDensity,
    liveCaption: String,
    onMatrixTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Continuous 60fps clock for seamless fluid wave propagation
    var elapsedSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsedSeconds += deltaSec
                }
                lastNanos = frameNanos
            }
        }
    }

    val smoothEnergy by animateFloatAsState(
        targetValue = when (phase) {
            AssistantPhase.SPEAKING -> voiceEnergy.coerceIn(0.28f, 1f)
            AssistantPhase.LISTENING -> voiceEnergy.coerceIn(0.20f, 1f)
            AssistantPhase.THINKING -> 0.45f
            AssistantPhase.IDLE -> 0.08f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "dot_matrix_energy"
    )

    val activeBorderColor = when (phase) {
        AssistantPhase.SPEAKING, AssistantPhase.LISTENING -> SolaceCyan.copy(alpha = 0.45f)
        AssistantPhase.THINKING -> SolaceIceCyan.copy(alpha = 0.30f)
        AssistantPhase.IDLE -> SolaceHairline.copy(alpha = 0.75f)
    }

    val matrixDescription = stringResource(R.string.cd_dot_matrix)
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        SolaceObsidian,
                        SolaceBlack
                    )
                )
            )
            .border(
                width = 1.dp,
                color = activeBorderColor,
                shape = RoundedCornerShape(24.dp)
            )
            .semantics {
                contentDescription = matrixDescription
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = SolaceCyan.copy(alpha = 0.25f)),
                role = Role.Button,
                onClick = onMatrixTap
            )
            .testTag("solace_dot_matrix")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val center = Offset(w / 2f, h * 0.46f)

            // 1. Subtle radial cyan atmospheric glow behind active dots
            val glowRadius = (minOf(w, h) * (0.55f + smoothEnergy * 0.35f)).coerceAtLeast(1f)
            val glowAlpha = when (phase) {
                AssistantPhase.SPEAKING -> 0.14f + smoothEnergy * 0.14f
                AssistantPhase.LISTENING -> 0.10f + smoothEnergy * 0.12f
                AssistantPhase.THINKING -> 0.10f
                AssistantPhase.IDLE -> 0.04f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        SolaceCyan.copy(alpha = glowAlpha),
                        SolaceCyan.copy(alpha = glowAlpha * 0.25f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = center
            )

            // 2. Precision minimalist corner HUD reticles
            val reticleLen = 12.dp.toPx()
            val reticleStroke = 1.25.dp.toPx()
            val reticleColor = if (phase == AssistantPhase.IDLE) {
                SolaceDimGrey.copy(alpha = 0.7f)
            } else {
                SolaceCyan.copy(alpha = 0.7f)
            }
            // Top-left
            drawLine(reticleColor, Offset(0f, 0f), Offset(reticleLen, 0f), reticleStroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(0f, 0f), Offset(0f, reticleLen), reticleStroke, StrokeCap.Round)
            // Top-right
            drawLine(reticleColor, Offset(w, 0f), Offset(w - reticleLen, 0f), reticleStroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(w, 0f), Offset(w, reticleLen), reticleStroke, StrokeCap.Round)
            // Bottom-left
            drawLine(reticleColor, Offset(0f, h), Offset(reticleLen, h), reticleStroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(0f, h), Offset(0f, h - reticleLen), reticleStroke, StrokeCap.Round)
            // Bottom-right
            drawLine(reticleColor, Offset(w, h), Offset(w - reticleLen, h), reticleStroke, StrokeCap.Round)
            drawLine(reticleColor, Offset(w, h), Offset(w, h - reticleLen), reticleStroke, StrokeCap.Round)

            // 3. Reactive Dot-Matrix Grid
            val cols = density.columns
            val rows = density.rows
            val padX = w * 0.08f
            val padTop = h * 0.12f
            val padBottom = h * 0.24f
            val gridW = (w - padX * 2f).coerceAtLeast(1f)
            val gridH = (h - padTop - padBottom).coerceAtLeast(1f)
            val stepX = if (cols > 1) gridW / (cols - 1) else 0f
            val stepY = if (rows > 1) gridH / (rows - 1) else 0f

            val baseDotRadius = (minOf(stepX, stepY) * 0.16f).coerceIn(1.8.dp.toPx(), 4.2.dp.toPx())
            val maxVerticalTravel = (stepY * 0.95f).coerceAtMost(h * 0.15f)
            val t = elapsedSeconds

            for (row in 0 until rows) {
                val ny = if (rows > 1) (row.toFloat() / (rows - 1)) * 2f - 1f else 0f
                for (col in 0 until cols) {
                    val nx = if (cols > 1) (col.toFloat() / (cols - 1)) * 2f - 1f else 0f
                    val radialDist = hypot(nx * 0.85f, ny)
                    val centerEnvelope = exp(-(nx * nx * 0.85f + ny * ny * 1.15f))

                    var dx = 0f
                    var dy = 0f
                    var intensity: Float

                    when (phase) {
                        AssistantPhase.IDLE -> {
                            val gentleWave = sin(nx * 2.6f - t * 1.35f + ny * 1.2f)
                            dy = gentleWave * stepY * 0.10f * (0.4f + centerEnvelope * 0.6f)
                            intensity = (0.14f + (gentleWave * 0.5f + 0.5f) * 0.20f * centerEnvelope)
                                .coerceIn(0.08f, 0.42f)
                        }

                        AssistantPhase.LISTENING -> {
                            val ringWave = sin(radialDist * 7.2f - t * 5.8f)
                            val pulse = (ringWave * 0.5f + 0.5f).pow(1.4f)
                            val radialPush = ringWave * smoothEnergy * stepY * 0.28f
                            dx = nx * radialPush * 0.45f
                            dy = ny * radialPush * 0.45f
                            intensity = (0.20f + pulse * smoothEnergy * 0.85f * (0.35f + centerEnvelope * 0.65f))
                                .coerceIn(0.15f, 1.0f)
                        }

                        AssistantPhase.THINKING -> {
                            val sweepCenter = sin(t * 2.3f) * 0.95f
                            val distFromSweep = kotlin.math.abs(nx - sweepCenter)
                            val bandGlow = exp(-(distFromSweep * distFromSweep * 5.5f))
                            val ripple = cos(ny * 3.2f - t * 4.5f)
                            dy = ripple * bandGlow * stepY * 0.34f
                            intensity = (0.16f + bandGlow * 0.78f).coerceIn(0.12f, 0.96f)
                        }

                        AssistantPhase.SPEAKING -> {
                            // Multi-harmonic fluid speech wave field driven by live vocal cadence
                            val wave1 = sin(nx * 4.2f - t * 6.4f)
                            val wave2 = sin(nx * 7.5f + t * 4.9f + ny * 2.1f) * 0.52f
                            val wave3 = cos(radialDist * 5.2f - t * 7.8f) * 0.36f
                            val combined = (wave1 + wave2 + wave3) / 1.88f

                            val horizontalProfile = exp(-(nx * nx * 0.65f))
                            val verticalProfile = exp(-(ny * ny * 1.25f))
                            val acousticEnvelope = (0.28f + 0.72f * horizontalProfile * (0.45f + 0.55f * verticalProfile))

                            dy = combined * maxVerticalTravel * smoothEnergy * acousticEnvelope
                            dx = sin(ny * 3.0f + t * 3.8f) * stepX * 0.08f * smoothEnergy * centerEnvelope

                            val waveMagnitude = kotlin.math.abs(combined)
                            intensity = (
                                0.18f +
                                    (waveMagnitude * 0.75f + centerEnvelope * 0.38f) * smoothEnergy
                                ).coerceIn(0.16f, 1.0f)
                        }
                    }

                    val dotX = padX + col * stepX + dx
                    val dotY = padTop + row * stepY + dy
                    val dotRadius = baseDotRadius * (0.72f + intensity * 0.88f)

                    val dotColor = when {
                        intensity < 0.32f -> lerp(
                            SolaceDimGrey,
                            SolaceSilver,
                            ((intensity - 0.08f) / 0.24f).coerceIn(0f, 1f)
                        )
                        intensity < 0.74f -> lerp(
                            SolaceSilver,
                            SolaceCyan,
                            ((intensity - 0.32f) / 0.42f).coerceIn(0f, 1f)
                        )
                        else -> lerp(
                            SolaceCyan,
                            SolaceWhite,
                            ((intensity - 0.74f) / 0.26f).coerceIn(0f, 1f)
                        )
                    }

                    // Soft cyan halo for energized dots when talking or listening
                    if (intensity > 0.52f && phase != AssistantPhase.IDLE) {
                        val haloAlpha = ((intensity - 0.52f) * 0.48f).coerceIn(0f, 0.30f)
                        drawCircle(
                            color = SolaceCyan.copy(alpha = haloAlpha),
                            radius = dotRadius * 2.5f,
                            center = Offset(dotX, dotY)
                        )
                    }

                    drawCircle(
                        color = dotColor,
                        radius = dotRadius,
                        center = Offset(dotX, dotY)
                    )
                }
            }
        }

        // Bottom live acoustic status & caption strip inside the HUD
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            val statusDotColor = when (phase) {
                AssistantPhase.SPEAKING, AssistantPhase.LISTENING -> SolaceCyan
                AssistantPhase.THINKING -> SolaceIceCyan
                AssistantPhase.IDLE -> SolaceDimGrey
            }
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(statusDotColor)
            )
            Text(
                text = liveCaption,
                style = MaterialTheme.typography.labelSmall,
                color = if (phase == AssistantPhase.IDLE) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

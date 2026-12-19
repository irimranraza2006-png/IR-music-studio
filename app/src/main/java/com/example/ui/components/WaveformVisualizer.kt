package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioPurple

@Composable
fun WaveformVisualizer(
    waveform: List<Float>,
    progressRatio: Float,
    onSeekRatio: (Float) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 104.dp,
    trimStartRatio: Float? = null,
    trimEndRatio: Float? = null,
    invertCutHighlight: Boolean = false,
    accentGradient: List<Color> = listOf(StudioCyan, ElectricBlue, StudioPurple)
) {
    val safeBars = if (waveform.isEmpty()) List(80) { 0.18f } else waveform
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val trimOverlay = StudioPurple.copy(alpha = 0.16f)
    val playheadColor = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(surfaceBg)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekRatio(ratio)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekRatio(ratio)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centerY = h / 2f

            // Optional Trim / Cut range highlight
            if (trimStartRatio != null && trimEndRatio != null) {
                val x1 = trimStartRatio.coerceIn(0f, 1f) * w
                val x2 = trimEndRatio.coerceIn(0f, 1f) * w
                if (!invertCutHighlight) {
                    drawRect(
                        color = trimOverlay,
                        topLeft = Offset(x1, 0f),
                        size = Size((x2 - x1).coerceAtLeast(2f), h)
                    )
                } else {
                    drawRect(
                        color = Color(0xFFEF4444).copy(alpha = 0.22f),
                        topLeft = Offset(x1, 0f),
                        size = Size((x2 - x1).coerceAtLeast(2f), h)
                    )
                }
                drawLine(StudioCyan, Offset(x1, 0f), Offset(x1, h), strokeWidth = 3f)
                drawLine(StudioPurple, Offset(x2, 0f), Offset(x2, h), strokeWidth = 3f)
            }

            val count = safeBars.size
            val step = w / count.toFloat()
            val barWidth = (step * 0.62f).coerceAtLeast(2f)
            val activeBrush = Brush.horizontalGradient(accentGradient)

            for (i in 0 until count) {
                val ratio = i.toFloat() / count.toFloat()
                val amp = safeBars[i].coerceIn(0.06f, 1.0f)
                val barH = amp * (h * 0.80f)
                val x = i * step + (step - barWidth) / 2f
                val y = centerY - barH / 2f
                if (ratio <= progressRatio) {
                    drawRoundRect(
                        brush = activeBrush,
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barH),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                } else {
                    drawRoundRect(
                        color = inactiveColor,
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barH),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }

            // Playhead line
            val px = (progressRatio.coerceIn(0f, 1f) * w)
            drawLine(
                color = playheadColor,
                start = Offset(px, 6f),
                end = Offset(px, h - 6f),
                strokeWidth = 3f
            )
            drawCircle(
                color = StudioCyan,
                radius = 6f,
                center = Offset(px, 10f)
            )
        }
    }
}

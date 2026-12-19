package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioNavyElevated
import com.example.ui.theme.StudioPurple

@Composable
fun IrStudioLogoMark(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val gradient = Brush.linearGradient(listOf(StudioCyan, ElectricBlue, StudioPurple))
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(StudioNavyElevated),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.68f)) {
            val w = this.size.width
            val h = this.size.height
            val strokeW = w * 0.12f

            // Minimal 'I' bar + dot
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(w * 0.08f, h * 0.12f),
                size = Size(strokeW * 1.1f, strokeW * 1.1f),
                cornerRadius = CornerRadius(4f, 4f)
            )
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(w * 0.08f, h * 0.30f),
                size = Size(strokeW * 1.1f, h * 0.58f),
                cornerRadius = CornerRadius(4f, 4f)
            )

            // Minimal 'R' path fused with equalizer wave bars
            val rPath = Path().apply {
                moveTo(w * 0.34f, h * 0.88f)
                lineTo(w * 0.34f, h * 0.16f)
                lineTo(w * 0.68f, h * 0.16f)
                cubicTo(
                    w * 0.92f, h * 0.16f,
                    w * 0.92f, h * 0.54f,
                    w * 0.64f, h * 0.54f
                )
                lineTo(w * 0.34f, h * 0.54f)
                moveTo(w * 0.56f, h * 0.54f)
                lineTo(w * 0.88f, h * 0.88f)
            }
            drawPath(
                path = rPath,
                brush = gradient,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Equalizer accents inside R loop
            val barX = listOf(w * 0.50f, w * 0.62f, w * 0.74f)
            val barTop = listOf(h * 0.28f, h * 0.24f, h * 0.31f)
            val barBot = listOf(h * 0.42f, h * 0.44f, h * 0.41f)
            barX.indices.forEach { idx ->
                drawLine(
                    color = StudioCyan,
                    start = Offset(barX[idx], barTop[idx]),
                    end = Offset(barX[idx], barBot[idx]),
                    strokeWidth = strokeW * 0.55f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

fun formatTimeMs(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSec = safe / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

@Composable
fun rememberAudioPickerLauncher(onPicked: (Uri) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPicked(uri)
    }
    return {
        launcher.launch(
            arrayOf(
                "audio/*",
                "audio/mpeg",
                "audio/wav",
                "audio/x-wav",
                "audio/mp4",
                "audio/aac",
                "audio/flac",
                "audio/ogg",
                "application/ogg"
            )
        )
    }
}

@Composable
fun rememberMicPermissionLauncher(
    onGranted: () -> Unit,
    onDenied: () -> Unit
): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onGranted() else onDenied()
    }
    return {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onGranted()
        } else {
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

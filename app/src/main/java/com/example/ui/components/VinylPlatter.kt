package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.MopioGold
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interactive Virtual DJ Turntable Platter with vinyl grooves, strobe ring, rotating position
 * marker, Mopio Hitz 35 center label, and real-time angular touch scratching.
 */
@Composable
fun VinylPlatter(
    angleDeg: Float,
    accentColor: Color,
    isPlaying: Boolean,
    onScratchStart: () -> Unit,
    onScratchDelta: (Float) -> Unit,
    onScratchEnd: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 160.dp,
    testTagName: String = "vinyl_platter"
) {
    val curOnStart by rememberUpdatedState(onScratchStart)
    val curOnDelta by rememberUpdatedState(onScratchDelta)
    val curOnEnd by rememberUpdatedState(onScratchEnd)
    var lastTouchAngle by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .size(size)
            .testTag(testTagName)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val cx = this.size.width / 2f
                        val cy = this.size.height / 2f
                        lastTouchAngle = atan2(offset.y - cy, offset.x - cx) * (180f / PI.toFloat())
                        curOnStart()
                    },
                    onDragEnd = { curOnEnd() },
                    onDragCancel = { curOnEnd() },
                    onDrag = { change, _ ->
                        change.consume()
                        val cx = this.size.width / 2f
                        val cy = this.size.height / 2f
                        val pos = change.position
                        val newAngle = atan2(pos.y - cy, pos.x - cx) * (180f / PI.toFloat())
                        var delta = newAngle - lastTouchAngle
                        if (delta > 180f) delta -= 360f
                        if (delta < -180f) delta += 360f
                        lastTouchAngle = newAngle
                        curOnDelta(delta)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f

            // Outer glowing ring
            drawCircle(
                color = if (isPlaying) accentColor else accentColor.copy(alpha = 0.42f),
                radius = r - 2.dp.toPx(),
                style = Stroke(width = 3.dp.toPx())
            )

            // Vinyl disc base
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1F2430), Color(0xFF0A0C11), Color(0xFF151924)),
                    center = center,
                    radius = r - 5.dp.toPx()
                ),
                radius = r - 5.dp.toPx()
            )

            // Concentric vinyl grooves
            val grooveRadii = listOf(0.88f, 0.80f, 0.72f, 0.64f, 0.56f, 0.48f)
            for (gr in grooveRadii) {
                drawCircle(
                    color = Color(0xFF283044).copy(alpha = 0.55f),
                    radius = r * gr,
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }

            // Strobe dots around platter rim
            val dots = 24
            for (d in 0 until dots) {
                val a = ((d * (360f / dots) + angleDeg) * PI / 180.0).toFloat()
                val dotPos = Offset(
                    center.x + cos(a) * (r * 0.92f),
                    center.y + sin(a) * (r * 0.92f)
                )
                drawCircle(
                    color = if (d % 4 == 0) accentColor else Color(0xFF6B758E),
                    radius = if (d % 4 == 0) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    center = dotPos
                )
            }

            // Rotating vinyl marker needle
            val markerRad = ((angleDeg - 90f) * PI / 180.0).toFloat()
            val innerPt = Offset(
                center.x + cos(markerRad) * (r * 0.36f),
                center.y + sin(markerRad) * (r * 0.36f)
            )
            val outerPt = Offset(
                center.x + cos(markerRad) * (r * 0.87f),
                center.y + sin(markerRad) * (r * 0.87f)
            )
            drawLine(
                color = accentColor,
                start = innerPt,
                end = outerPt,
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Center Mopio Hitz 35 spinning label
        Image(
            painter = painterResource(id = R.drawable.mopio_logo),
            contentDescription = "Label piringan Mopio Hitz 35",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size * 0.36f)
                .graphicsLayer { rotationZ = angleDeg }
                .clip(CircleShape)
                .border(2.dp, MopioGold, CircleShape)
        )
    }
}

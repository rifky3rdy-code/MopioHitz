package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBCrimson
import com.example.ui.theme.MopioGold
import com.example.ui.theme.StudioPanelBorder
import com.example.ui.theme.StudioRecessed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VuAmber
import com.example.ui.theme.VuGreen
import com.example.ui.theme.VuRed
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Hardware-style Rotary Potentiometer Knob with vertical drag adjustment and double-tap reset.
 */
@Composable
fun RotaryKnob(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    defaultValue: Float,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    bipolar: Boolean = true,
    knobSize: Dp = 48.dp,
    valueFormatter: (Float) -> String = { "${(it * 100).roundToInt()}%" },
    testTagName: String = "knob_$label"
) {
    val currentVal by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val normalized = ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .semantics { contentDescription = "$label ${valueFormatter(value)}" }
            .testTag(testTagName),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .size(knobSize)
                .pointerInput(minValue, maxValue, defaultValue) {
                    detectTapGestures(
                        onDoubleTap = { currentOnChange(defaultValue) }
                    )
                }
                .pointerInput(minValue, maxValue) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaNorm = -dragAmount / 180f
                        val curNorm = ((currentVal - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
                        val nextNorm = (curNorm + deltaNorm).coerceIn(0f, 1f)
                        currentOnChange(minValue + nextNorm * (maxValue - minValue))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = size.minDimension * 0.11f
                val arcRadius = size.minDimension * 0.42f
                val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

                // Background track arc (135 deg to 405 deg = 270 deg sweep)
                drawArc(
                    color = Color(0xFF232938),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )

                // Active glow arc
                if (bipolar) {
                    val centerNorm = ((defaultValue - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
                    val startAngle = 135f + centerNorm * 270f
                    val sweep = (normalized - centerNorm) * 270f
                    if (kotlin.math.abs(sweep) > 1.5f) {
                        drawArc(
                            color = accentColor,
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                } else {
                    val sweep = normalized * 270f
                    if (sweep > 1.5f) {
                        drawArc(
                            color = accentColor,
                            startAngle = 135f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                }

                // Brushed metallic knob cap
                val capRadius = size.minDimension * 0.30f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF394256), Color(0xFF181C26)),
                        center = Offset(center.x - capRadius * 0.25f, center.y - capRadius * 0.25f),
                        radius = capRadius * 1.4f
                    ),
                    radius = capRadius,
                    center = center
                )
                drawCircle(
                    color = Color(0xFF0A0D13),
                    radius = capRadius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Indicator pointer line
                val angleRad = ((135f + normalized * 270f) * PI / 180.0).toFloat()
                val pStart = Offset(
                    center.x + cos(angleRad) * (capRadius * 0.25f),
                    center.y + sin(angleRad) * (capRadius * 0.25f)
                )
                val pEnd = Offset(
                    center.x + cos(angleRad) * (capRadius * 0.90f),
                    center.y + sin(angleRad) * (capRadius * 0.90f)
                )
                drawLine(
                    color = if (kotlin.math.abs(value - defaultValue) < 0.03f) TextPrimary else accentColor,
                    start = pStart,
                    end = pEnd,
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Text(
            text = valueFormatter(value),
            style = MaterialTheme.typography.labelSmall,
            color = if (kotlin.math.abs(value - defaultValue) < 0.03f) TextSecondary else accentColor
        )
    }
}

/**
 * Hardware Vertical Fader (Potentiometer Slider) for Channel Volume, Vocal/Instrument Stems, and Pitch.
 */
@Composable
fun VerticalFader(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    defaultValue: Float,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    faderHeight: Dp = 112.dp,
    valueText: String? = null,
    testTagName: String = "fader_$label"
) {
    val currentVal by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val normalized = ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)

    Column(
        modifier = modifier.testTag(testTagName),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(faderHeight)
                .pointerInput(minValue, maxValue, defaultValue) {
                    detectTapGestures(
                        onDoubleTap = { currentOnChange(defaultValue) }
                    )
                }
                .pointerInput(minValue, maxValue) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val travelPx = (size.height - 24f).coerceAtLeast(40f)
                        val deltaNorm = -dragAmount / travelPx
                        val curNorm = ((currentVal - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
                        val nextNorm = (curNorm + deltaNorm).coerceIn(0f, 1f)
                        currentOnChange(minValue + nextNorm * (maxValue - minValue))
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackX = center.x
                val padY = 12.dp.toPx()
                val usableH = (size.height - padY * 2f).coerceAtLeast(20f)

                // Recessed fader slot
                drawRoundRect(
                    color = StudioRecessed,
                    topLeft = Offset(trackX - 4.dp.toPx(), padY),
                    size = Size(8.dp.toPx(), usableH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )

                // Tick marks
                for (t in 0..8) {
                    val ty = padY + (usableH * (t / 8f))
                    val tickW = if (t == 4) 13.dp.toPx() else 9.dp.toPx()
                    drawLine(
                        color = if (t == 4) accentColor.copy(alpha = 0.6f) else Color(0xFF333B4F),
                        start = Offset(trackX - tickW, ty),
                        end = Offset(trackX - 5.dp.toPx(), ty),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = if (t == 4) accentColor.copy(alpha = 0.6f) else Color(0xFF333B4F),
                        start = Offset(trackX + 5.dp.toPx(), ty),
                        end = Offset(trackX + tickW, ty),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Active LED fill
                val thumbY = padY + (1f - normalized) * usableH
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.85f),
                    topLeft = Offset(trackX - 2.5.dp.toPx(), thumbY),
                    size = Size(5.dp.toPx(), (padY + usableH - thumbY).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                )

                // Metallic DJ Fader Cap
                val capW = 30.dp.toPx()
                val capH = 16.dp.toPx()
                val capLeft = trackX - capW / 2f
                val capTop = thumbY - capH / 2f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF535D75), Color(0xFF202634), Color(0xFF3B4357)),
                        startY = capTop,
                        endY = capTop + capH
                    ),
                    topLeft = Offset(capLeft, capTop),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                // Center white/accent line on fader cap
                drawLine(
                    color = accentColor,
                    start = Offset(capLeft + 3.dp.toPx(), thumbY),
                    end = Offset(capLeft + capW - 3.dp.toPx(), thumbY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Text(
            text = valueText ?: "${(value * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary
        )
    }
}

/**
 * Hardware Horizontal Crossfader (Deck A <---> Deck B) with center detent and snap zones.
 */
@Composable
fun CrossfaderBar(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentVal by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioRecessed, RoundedCornerShape(10.dp))
            .border(1.dp, StudioPanelBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DECK A",
                style = MaterialTheme.typography.labelSmall,
                color = DeckACyan,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .pointerInput(Unit) { detectTapGestures { currentOnChange(0f) } }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
            Text(
                text = "CROSSFADER",
                style = MaterialTheme.typography.labelSmall,
                color = MopioGold,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .pointerInput(Unit) { detectTapGestures { currentOnChange(0.5f) } }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Text(
                text = "DECK B",
                style = MaterialTheme.typography.labelSmall,
                color = DeckBCrimson,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .pointerInput(Unit) { detectTapGestures { currentOnChange(1f) } }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("crossfader_slider")
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { currentOnChange(0.5f) },
                        onTap = { offset ->
                            val pad = 20f
                            val w = (size.width - pad * 2f).coerceAtLeast(1f)
                            currentOnChange(((offset.x - pad) / w).coerceIn(0f, 1f))
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val w = (size.width - 40f).coerceAtLeast(40f)
                        currentOnChange((currentVal + dragAmount / w).coerceIn(0f, 1f))
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padX = 18.dp.toPx()
                val usableW = (size.width - padX * 2f).coerceAtLeast(20f)
                val cy = center.y

                // Scale ticks
                for (i in 0..10) {
                    val tx = padX + usableW * (i / 10f)
                    val isCenter = i == 5
                    drawLine(
                        color = if (isCenter) MopioGold else Color(0xFF30384D),
                        start = Offset(tx, cy - if (isCenter) 14.dp.toPx() else 9.dp.toPx()),
                        end = Offset(tx, cy + if (isCenter) 14.dp.toPx() else 9.dp.toPx()),
                        strokeWidth = if (isCenter) 2.dp.toPx() else 1.dp.toPx()
                    )
                }

                // Slot groove
                drawRoundRect(
                    color = Color(0xFF040508),
                    topLeft = Offset(padX, cy - 3.5.dp.toPx()),
                    size = Size(usableW, 7.dp.toPx()),
                    cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
                )

                // Active Cyan/Crimson indicator gradient
                val thumbX = padX + value.coerceIn(0f, 1f) * usableW
                drawLine(
                    color = DeckACyan.copy(alpha = 0.7f),
                    start = Offset(padX, cy),
                    end = Offset(thumbX, cy),
                    strokeWidth = 3.dp.toPx()
                )
                drawLine(
                    color = DeckBCrimson.copy(alpha = 0.7f),
                    start = Offset(thumbX, cy),
                    end = Offset(padX + usableW, cy),
                    strokeWidth = 3.dp.toPx()
                )

                // Crossfader Cap
                val capW = 24.dp.toPx()
                val capH = 30.dp.toPx()
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFF4F586E), Color(0xFF212633), Color(0xFF4F586E)),
                        startX = thumbX - capW / 2f,
                        endX = thumbX + capW / 2f
                    ),
                    topLeft = Offset(thumbX - capW / 2f, cy - capH / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawLine(
                    color = MopioGold,
                    start = Offset(thumbX, cy - capH / 2f + 3.dp.toPx()),
                    end = Offset(thumbX, cy + capH / 2f - 3.dp.toPx()),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * 10-segment hardware LED VU meter (vertical).
 */
@Composable
fun VerticalVuMeter(
    level: Float,
    modifier: Modifier = Modifier,
    segments: Int = 10
) {
    Column(
        modifier = modifier
            .width(10.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(StudioRecessed)
            .padding(1.5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val litCount = (level.coerceIn(0f, 1f) * segments).roundToInt()
        for (i in segments - 1 downTo 0) {
            val isLit = i < litCount
            val segColor = when {
                i >= segments - 2 -> VuRed
                i >= segments - 4 -> VuAmber
                else -> VuGreen
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(
                        if (isLit) segColor else segColor.copy(alpha = 0.14f),
                        RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

/**
 * Compact horizontal Master VU bar for the top console header.
 */
@Composable
fun HorizontalMasterVu(
    level: Float,
    modifier: Modifier = Modifier,
    segments: Int = 14
) {
    Row(
        modifier = modifier
            .height(10.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(StudioRecessed)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val lit = (level.coerceIn(0f, 1f) * segments).roundToInt()
        for (i in 0 until segments) {
            val color = when {
                i >= segments - 2 -> VuRed
                i >= segments - 5 -> VuAmber
                else -> VuGreen
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        if (i < lit) color else color.copy(alpha = 0.15f),
                        RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

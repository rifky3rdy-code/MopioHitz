package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.DeckSourceType
import com.example.audio.DeckUiState
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBCrimson
import com.example.ui.theme.MopioGold
import com.example.ui.theme.StudioPanelBorder
import com.example.ui.theme.StudioRecessed
import com.example.ui.theme.TextSecondary

/**
 * Dual-Deck Stacked Live Waveform Strip (VirtualDJ PC top overview) with tap/drag seeking,
 * hot-cue markers, and real-time playhead needle.
 */
@Composable
fun DualWaveformStrip(
    deckA: DeckUiState,
    deckB: DeckUiState,
    onSeekA: (Long) -> Unit,
    onSeekB: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioRecessed)
            .border(1.dp, StudioPanelBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        SingleWaveformRow(
            label = "A",
            deck = deckA,
            accentColor = DeckACyan,
            onSeek = onSeekA,
            modifier = Modifier.testTag("waveform_deck_a")
        )
        SingleWaveformRow(
            label = "B",
            deck = deckB,
            accentColor = DeckBCrimson,
            onSeek = onSeekB,
            modifier = Modifier.testTag("waveform_deck_b")
        )
    }
}

@Composable
private fun SingleWaveformRow(
    label: String,
    deck: DeckUiState,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val curDuration by rememberUpdatedState(deck.durationMs)
    val curOnSeek by rememberUpdatedState(onSeek)
    val peaks = deck.track?.waveformPeaks ?: emptyList()
    val progress = if (deck.durationMs > 0L) {
        (deck.positionMs.toFloat() / deck.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = accentColor,
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF0D1018))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (curDuration > 0L) {
                            val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            curOnSeek((ratio * curDuration).toLong())
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        if (curDuration > 0L) {
                            val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            curOnSeek((ratio * curDuration).toLong())
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cy = h / 2f

                // Played tint background
                drawRect(
                    color = accentColor.copy(alpha = 0.08f),
                    topLeft = Offset.Zero,
                    size = Size(w * progress, h)
                )

                if (peaks.isNotEmpty()) {
                    val count = peaks.size
                    val barStep = w / count
                    val barW = (barStep * 0.68f).coerceAtLeast(1.2f)
                    for (i in 0 until count) {
                        val p = peaks[i]
                        val barH = (p * h * 0.88f).coerceAtLeast(2f)
                        val x = i * barStep
                        val isPast = (i.toFloat() / count) <= progress
                        drawRect(
                            color = if (isPast) accentColor else accentColor.copy(alpha = 0.36f),
                            topLeft = Offset(x, cy - barH / 2f),
                            size = Size(barW, barH)
                        )
                    }
                }

                // Hot cue ticks
                if (deck.durationMs > 0L) {
                    deck.hotCuesMs.forEach { cue ->
                        if (cue != null) {
                            val cx = (cue.toFloat() / deck.durationMs) * w
                            drawLine(
                                color = MopioGold,
                                start = Offset(cx, 0f),
                                end = Offset(cx, h),
                                strokeWidth = 1.6.dp.toPx()
                            )
                        }
                    }
                }

                // Playhead needle
                val headX = (w * progress).coerceIn(1f, w - 1f)
                drawLine(
                    color = Color.White,
                    start = Offset(headX, 0f),
                    end = Offset(headX, h),
                    strokeWidth = 2.dp.toPx()
                )
            }

            if (deck.track?.sourceType == DeckSourceType.YOUTUBE_STREAM) {
                Text(
                    text = "YOUTUBE LIVE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MopioGold,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                )
            }
        }
        Text(
            text = formatTimeMs(deck.positionMs),
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%02d:%02d".format(min, sec)
}

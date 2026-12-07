package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.DeckId
import com.example.audio.DeckUiState
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBCrimson
import com.example.ui.theme.MopioGold
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanelBorder
import com.example.ui.theme.StudioRecessed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeckPanel(
    deck: DeckUiState,
    compact: Boolean,
    onTogglePlay: () -> Unit,
    onCue: () -> Unit,
    onSync: () -> Unit,
    onPitchChange: (Float) -> Unit,
    onScratchStart: () -> Unit,
    onScratchDelta: (Float) -> Unit,
    onScratchEnd: () -> Unit,
    onHotCueClick: (Int) -> Unit,
    onHotCueClear: (Int) -> Unit,
    onToggleLoop: (Int) -> Unit,
    onPickLocalAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isA = deck.deckId == DeckId.DECK_A
    val accent = if (isA) DeckACyan else DeckBCrimson
    val deckTag = if (isA) "a" else "b"
    val track = deck.track

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(StudioPanel)
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(if (compact) 8.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        // Deck Header: Badge + Track Title + BPM + Time
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(accent, RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (isA) "DECK A" else "DECK B",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isA) Color.Black else Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track?.title ?: "Belum ada lagu",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track?.artist ?: "Pilih File Audio",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${"%.1f".format(deck.effectiveBpm)} BPM",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${formatTimeMs(deck.positionMs)} / ${formatTimeMs(deck.durationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }

        if (deck.isLoading) {
            LinearProgressIndicator(
                progress = { deck.loadProgress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = accent,
                trackColor = StudioRecessed
            )
        }

        // Turntable Platter + Pitch/Tempo Fader
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center
            ) {
                VinylPlatter(
                    angleDeg = deck.platterAngleDeg,
                    accentColor = accent,
                    isPlaying = deck.isPlaying,
                    onScratchStart = onScratchStart,
                    onScratchDelta = onScratchDelta,
                    onScratchEnd = onScratchEnd,
                    size = if (compact) 118.dp else 156.dp,
                    testTagName = "platter_$deckTag"
                )
            }

            Spacer(Modifier.width(6.dp))

            val pitchPct = ((deck.mixer.pitchRate - 1f) * 100f).roundToInt()
            val pitchSign = if (pitchPct > 0) "+$pitchPct%" else "$pitchPct%"
            VerticalFader(
                label = "TEMPO",
                value = deck.mixer.pitchRate,
                minValue = 0.75f,
                maxValue = 1.25f,
                defaultValue = 1.0f,
                accentColor = accent,
                onValueChange = onPitchChange,
                faderHeight = if (compact) 94.dp else 124.dp,
                valueText = pitchSign,
                testTagName = "pitch_fader_$deckTag"
            )
        }

        // Transport Buttons: PLAY/PAUSE | CUE | SYNC | AUDIO | YOUTUBE
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onTogglePlay,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (deck.isPlaying) accent else Color(0xFF232A3B),
                    contentColor = if (deck.isPlaying && isA) Color.Black else Color.White
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1.3f)
                    .height(48.dp)
                    .testTag("play_button_$deckTag")
            ) {
                Icon(
                    imageVector = if (deck.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (deck.isPlaying) "Jeda" else "Putar",
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = if (deck.isPlaying) "PAUSE" else "PLAY",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }

            OutlinedButton(
                onClick = onCue,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, MopioGold.copy(alpha = 0.7f)),
                modifier = Modifier
                    .weight(0.9f)
                    .height(48.dp)
                    .testTag("cue_button_$deckTag")
            ) {
                Text("CUE", style = MaterialTheme.typography.labelLarge, color = MopioGold, maxLines = 1)
            }

            OutlinedButton(
                onClick = onSync,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                modifier = Modifier
                    .weight(0.9f)
                    .height(48.dp)
                    .testTag("sync_button_$deckTag")
            ) {
                Text("SYNC", style = MaterialTheme.typography.labelLarge, color = accent, maxLines = 1)
            }
        }

        // Performance Pads (Hot Cues + Auto Loop) & Quick Load Row
        if (!compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (slot in 0 until 4) {
                    val isSet = deck.hotCuesMs.getOrNull(slot) != null
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSet) accent.copy(alpha = 0.25f) else StudioRecessed)
                            .border(
                                1.dp,
                                if (isSet) accent else StudioPanelBorder,
                                RoundedCornerShape(6.dp)
                            )
                            .combinedClickable(
                                onClick = { onHotCueClick(slot) },
                                onLongClick = { onHotCueClear(slot) }
                            )
                            .testTag("hot_cue_${deckTag}_$slot"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "HC ${slot + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSet) accent else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                listOf(2, 4, 8).forEach { beats ->
                    val active = deck.loopActive && deck.loopBeats == beats
                    Box(
                        modifier = Modifier
                            .weight(0.85f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) MopioGold.copy(alpha = 0.25f) else StudioRecessed)
                            .border(
                                1.dp,
                                if (active) MopioGold else StudioPanelBorder,
                                RoundedCornerShape(6.dp)
                            )
                            .combinedClickable(onClick = { onToggleLoop(beats) })
                            .testTag("loop_${deckTag}_$beats"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${beats}B",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) MopioGold else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Source Load Button (Local Audio File)
        OutlinedButton(
            onClick = onPickLocalAudio,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioPanelBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .testTag("pick_audio_btn_$deckTag")
        ) {
            Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextPrimary)
            Spacer(Modifier.width(6.dp))
            Text("Pilih File Audio", style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
        }
    }
}

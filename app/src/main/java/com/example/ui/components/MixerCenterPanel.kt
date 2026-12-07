package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.audio.ChannelMixerParams
import com.example.audio.DeckUiState
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBCrimson
import com.example.ui.theme.InstEmerald
import com.example.ui.theme.MopioGold
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanelBorder
import com.example.ui.theme.StudioRecessed
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VocalViolet
import kotlin.math.roundToInt

/**
 * 2-Channel Pro DJ Mixer with:
 * - Dedicated Real-Time VOCAL & INSTRUMEN Stem Faders + instant Vocal Kill / Acapella buttons
 * - 3-Band EQ (HIGH / MID / LOW) & Color Filter rotary potentiometers per channel
 * - Channel Volume Faders + Stereo LED VU Meters
 * - Horizontal Crossfader
 */
@Composable
fun MixerCenterPanel(
    deckA: DeckUiState,
    deckB: DeckUiState,
    crossfader: Float,
    onCrossfaderChange: (Float) -> Unit,
    onUpdateMixerA: ((ChannelMixerParams) -> ChannelMixerParams) -> Unit,
    onUpdateMixerB: ((ChannelMixerParams) -> ChannelMixerParams) -> Unit,
    onToggleVocalKillA: () -> Unit,
    onToggleVocalKillB: () -> Unit,
    onToggleAcapellaA: () -> Unit,
    onToggleAcapellaB: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(StudioPanel)
            .border(1.dp, StudioPanelBorder, RoundedCornerShape(12.dp))
            .padding(if (compact) 8.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Section 1: Dedicated VOCAL & INSTRUMEN Stem Controls (Highlight Feature)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StudioRecessed)
                .border(1.dp, VocalViolet.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "STEM A",
                    style = MaterialTheme.typography.labelSmall,
                    color = DeckACyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "VOKAL & INSTRUMEN",
                    style = MaterialTheme.typography.labelSmall,
                    color = MopioGold,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "STEM B",
                    style = MaterialTheme.typography.labelSmall,
                    color = DeckBCrimson,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Deck A Vocal & Instrument Faders
                VerticalFader(
                    label = "VOKAL A",
                    value = deckA.mixer.vocalLevel,
                    minValue = 0f,
                    maxValue = 1.5f,
                    defaultValue = 1.0f,
                    accentColor = VocalViolet,
                    onValueChange = { v -> onUpdateMixerA { it.copy(vocalLevel = v) } },
                    faderHeight = if (compact) 84.dp else 94.dp,
                    testTagName = "vocal_fader_a"
                )
                VerticalFader(
                    label = "INST A",
                    value = deckA.mixer.instLevel,
                    minValue = 0f,
                    maxValue = 1.5f,
                    defaultValue = 1.0f,
                    accentColor = InstEmerald,
                    onValueChange = { v -> onUpdateMixerA { it.copy(instLevel = v) } },
                    faderHeight = if (compact) 84.dp else 94.dp,
                    testTagName = "inst_fader_a"
                )

                // Center Kill/Isolate Quick Buttons
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val killA = deckA.mixer.vocalLevel <= 0.05f
                    val killB = deckB.mixer.vocalLevel <= 0.05f
                    val soloA = deckA.mixer.instLevel <= 0.05f
                    val soloB = deckB.mixer.instLevel <= 0.05f

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        StemToggleChip(
                            text = "NO VOC A",
                            active = killA,
                            activeColor = VocalViolet,
                            onClick = onToggleVocalKillA,
                            testTag = "kill_vocal_a"
                        )
                        StemToggleChip(
                            text = "NO VOC B",
                            active = killB,
                            activeColor = VocalViolet,
                            onClick = onToggleVocalKillB,
                            testTag = "kill_vocal_b"
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        StemToggleChip(
                            text = "VOC A",
                            active = soloA,
                            activeColor = InstEmerald,
                            onClick = onToggleAcapellaA,
                            testTag = "acapella_a"
                        )
                        StemToggleChip(
                            text = "VOC B",
                            active = soloB,
                            activeColor = InstEmerald,
                            onClick = onToggleAcapellaB,
                            testTag = "acapella_b"
                        )
                    }
                }

                // Deck B Vocal & Instrument Faders
                VerticalFader(
                    label = "INST B",
                    value = deckB.mixer.instLevel,
                    minValue = 0f,
                    maxValue = 1.5f,
                    defaultValue = 1.0f,
                    accentColor = InstEmerald,
                    onValueChange = { v -> onUpdateMixerB { it.copy(instLevel = v) } },
                    faderHeight = if (compact) 84.dp else 94.dp,
                    testTagName = "inst_fader_b"
                )
                VerticalFader(
                    label = "VOKAL B",
                    value = deckB.mixer.vocalLevel,
                    minValue = 0f,
                    maxValue = 1.5f,
                    defaultValue = 1.0f,
                    accentColor = VocalViolet,
                    onValueChange = { v -> onUpdateMixerB { it.copy(vocalLevel = v) } },
                    faderHeight = if (compact) 84.dp else 94.dp,
                    testTagName = "vocal_fader_b"
                )
            }
        }

        // Section 2: 3-Band EQ Knobs + Channel Volume Faders + VU Meters
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Channel A EQ Knobs
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RotaryKnob(
                        label = "HIGH",
                        value = deckA.mixer.eqHigh,
                        minValue = 0f,
                        maxValue = 2f,
                        defaultValue = 1f,
                        accentColor = DeckACyan,
                        onValueChange = { v -> onUpdateMixerA { it.copy(eqHigh = v) } },
                        knobSize = if (compact) 38.dp else 42.dp,
                        testTagName = "eq_high_a"
                    )
                    RotaryKnob(
                        label = "MID",
                        value = deckA.mixer.eqMid,
                        minValue = 0f,
                        maxValue = 2f,
                        defaultValue = 1f,
                        accentColor = DeckACyan,
                        onValueChange = { v -> onUpdateMixerA { it.copy(eqMid = v) } },
                        knobSize = if (compact) 38.dp else 42.dp,
                        testTagName = "eq_mid_a"
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RotaryKnob(
                        label = "LOW",
                        value = deckA.mixer.eqLow,
                        minValue = 0f,
                        maxValue = 2f,
                        defaultValue = 1f,
                        accentColor = DeckACyan,
                        onValueChange = { v -> onUpdateMixerA { it.copy(eqLow = v) } },
                        knobSize = if (compact) 38.dp else 42.dp,
                        testTagName = "eq_low_a"
                    )
                    RotaryKnob(
                        label = "FILTER",
                        value = deckA.mixer.filterSweep,
                        minValue = -1f,
                        maxValue = 1f,
                        defaultValue = 0f,
                        accentColor = MopioGold,
                        onValueChange = { v -> onUpdateMixerA { it.copy(filterSweep = v) } },
                        knobSize = if (compact) 38.dp else 42.dp,
                        valueFormatter = { f ->
                            when {
                                f < -0.05f -> "LP ${(f * 100).roundToInt()}"
                                f > 0.05f -> "HP +${(f * 100).roundToInt()}"
                                else -> "OFF"
                            }
                        },
                        testTagName = "filter_a"
                    )
                }
            }

            // Center Channel Volume Faders + VU Meters
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                VerticalFader(
                    label = "CH A",
                    value = deckA.mixer.volume,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.85f,
                    accentColor = DeckACyan,
                    onValueChange = { v -> onUpdateMixerA { it.copy(volume = v) } },
                    faderHeight = if (compact) 92.dp else 108.dp,
                    testTagName = "ch_fader_a"
                )
                VerticalVuMeter(
                    level = deckA.vuLevel,
                    modifier = Modifier.height(if (compact) 86.dp else 102.dp)
                )
                Spacer(Modifier.width(2.dp))
                VerticalVuMeter(
                    level = deckB.vuLevel,
                    modifier = Modifier.height(if (compact) 86.dp else 102.dp)
                )
                VerticalFader(
                    label = "CH B",
                    value = deckB.mixer.volume,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.85f,
                    accentColor = DeckBCrimson,
                    onValueChange = { v -> onUpdateMixerB { it.copy(volume = v) } },
                    faderHeight = if (compact) 92.dp else 108.dp,
                    testTagName = "ch_fader_b"
                )
            }

            // Channel B EQ Knobs
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RotaryKnob(
                        label = "HIGH",
                        value = deckB.mixer.eqHigh,
                        minValue = 0f,
                        maxValue = 2f,
                        defaultValue = 1f,
                        accentColor = DeckBCrimson,
                        onValueChange = { v -> onUpdateMixerB { it.copy(eqHigh = v) } },
                        knobSize = if (compact) 38.dp else 42.dp,
                        testTagName = "eq_high_b"
                    )
                    RotaryKnob(
                        label = "MID",
                        value = deckB.mixer.eqMid,
                        minValue = 0f,
                        maxValue = 2f,
                        defaultValue = 1f,
                        accentColor = DeckBCrimson,
                        onValueChange = { v -> onUpdateMixerB { it.copy(eqMid = v) } },
                        knobSize = if (compact) 38.dp else 42.dp,
                        testTagName = "eq_mid_b"
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RotaryKnob(
                        label = "LOW",
                        value = deckB.mixer.eqLow,
                        minValue = 0f,
                        maxValue = 2f,
                        defaultValue = 1f,
                        accentColor = DeckBCrimson,
                        onValueChange = { v -> onUpdateMixerB { it.copy(eqLow = v) } },
                        knobSize = if (compact) 38.dp else 42.dp,
                        testTagName = "eq_low_b"
                    )
                    RotaryKnob(
                        label = "FILTER",
                        value = deckB.mixer.filterSweep,
                        minValue = -1f,
                        maxValue = 1f,
                        defaultValue = 0f,
                        accentColor = MopioGold,
                        onValueChange = { v -> onUpdateMixerB { it.copy(filterSweep = v) } },
                        knobSize = if (compact) 38.dp else 42.dp,
                        valueFormatter = { f ->
                            when {
                                f < -0.05f -> "LP ${(f * 100).roundToInt()}"
                                f > 0.05f -> "HP +${(f * 100).roundToInt()}"
                                else -> "OFF"
                            }
                        },
                        testTagName = "filter_b"
                    )
                }
            }
        }

        // Section 3: Crossfader
        CrossfaderBar(
            value = crossfader,
            onValueChange = onCrossfaderChange
        )
    }
}

@Composable
private fun StemToggleChip(
    text: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .width(56.dp)
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) activeColor else Color(0xFF1D2333))
            .border(1.dp, if (active) activeColor else StudioPanelBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) Color.Black else TextSecondary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.example.audio.DeckTrack
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBCrimson
import com.example.ui.theme.MopioGold
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanelBorder
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun LibraryPanel(
    tracks: List<DeckTrack>,
    onPickLocalFile: (DeckId) -> Unit,
    onLoadTrack: (DeckId, DeckTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(StudioSurface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "MUAT LAGU DARI PERANGKAT (MP3 / WAV / M4A)",
                style = MaterialTheme.typography.labelLarge,
                color = MopioGold
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onPickLocalFile(DeckId.DECK_A) },
                    colors = ButtonDefaults.buttonColors(containerColor = DeckACyan, contentColor = Color.Black),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("lib_pick_a")
                ) {
                    Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pilih File -> DECK A", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onPickLocalFile(DeckId.DECK_B) },
                    colors = ButtonDefaults.buttonColors(containerColor = DeckBCrimson, contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("lib_pick_b")
                ) {
                    Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pilih File -> DECK B", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "PUSTAKA TRACK DSP (STEM VOKAL & INSTRUMEN)",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary
            )
        }

        items(tracks, key = { it.id }) { track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioPanel)
                    .border(1.dp, StudioPanelBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = MopioGold, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} • ${track.bpm.toInt()} BPM • ${formatTimeMs(track.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
                Button(
                    onClick = { onLoadTrack(DeckId.DECK_A, track) },
                    colors = ButtonDefaults.buttonColors(containerColor = DeckACyan, contentColor = Color.Black),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("A", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onLoadTrack(DeckId.DECK_B, track) },
                    colors = ButtonDefaults.buttonColors(containerColor = DeckBCrimson, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("B", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

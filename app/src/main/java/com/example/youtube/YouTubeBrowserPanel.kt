package com.example.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.audio.YouTubeBookmark
import com.example.audio.YouTubeStreamUiState
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.InstEmerald
import com.example.ui.theme.MopioGold
import com.example.ui.theme.MopioRed
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanelBorder
import com.example.ui.theme.StudioRecessed
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VocalViolet
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class YouTubeCategoryChip(
    val label: String,
    val query: String? // null = Trending Music
)

private val goTubeCategories = listOf(
    YouTubeCategoryChip("Trending", null),
    YouTubeCategoryChip("DJ Remix", "dj remix full bass music"),
    YouTubeCategoryChip("Karaoke", "karaoke lagu indonesia no vocal"),
    YouTubeCategoryChip("EDM Club", "edm club house mix"),
    YouTubeCategoryChip("Lofi Chill", "lofi beats chill mix"),
    YouTubeCategoryChip("Dangdut", "dangdut koplo live music")
)

/**
 * GoTube-style Open-Source Native YouTube Explorer (100% Jetpack Compose, NO WebView browser).
 * Plays selected streams inline or in Floating Pop-Up mode with Vocal & Instrument controls,
 * completely independent of Mixer Deck A / Deck B.
 */
@Composable
fun YouTubeBrowserPanel(
    bookmarks: List<YouTubeBookmark>,
    youtubeStream: YouTubeStreamUiState,
    isPopupActive: Boolean,
    playerController: NativeYouTubePlayerController,
    onPlayVideo: (videoId: String, title: String) -> Unit,
    onPlayInPopup: (videoId: String, title: String) -> Unit,
    onRetryVideo: () -> Unit,
    onTogglePopup: () -> Unit,
    onCloseVideo: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onVocalChange: (Float) -> Unit,
    onInstChange: (Float) -> Unit,
    onToggleVocalKill: () -> Unit,
    onToggleAcapella: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    var queryText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(goTubeCategories.first()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<YouTubeSearchResult>>(emptyList()) }

    val directVideoId = remember(queryText) { YouTubeUrlParser.extractVideoId(queryText) }

    fun executeLoad(query: String?) {
        scope.launch {
            isLoading = true
            errorMsg = null
            val res = if (query == null) {
                OpenSourceYouTubeRepository.fetchTrendingMusic()
            } else {
                OpenSourceYouTubeRepository.search(query)
            }
            res.onSuccess { list ->
                results = list
                if (list.isEmpty()) errorMsg = "Tidak ada video ditemukan untuk pencarian ini"
            }.onFailure { err ->
                errorMsg = err.localizedMessage ?: "Gagal terhubung ke server YouTube"
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        executeLoad(selectedCategory.query)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StudioSurface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // GoTube-style Native Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MopioRed),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.SmartDisplay,
                    contentDescription = "GoTube Mode",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "MOPIO TUBE (OPEN SOURCE)",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "Streaming Native ala GoTube • Kontrol Vokal & Instrumen",
                    style = MaterialTheme.typography.labelSmall,
                    color = MopioGold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { executeLoad(queryText.ifBlank { selectedCategory.query }) },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Segarkan feed", tint = TextPrimary)
            }
        }

        // Inline GoTube Video Player + Vocal & Instrument Controls (when a video is active)
        val activeVid = youtubeStream.videoId
        if (activeVid != null) {
            GoTubeInlinePlayerCard(
                stream = youtubeStream,
                isPopupActive = isPopupActive,
                playerController = playerController,
                onRetryVideo = onRetryVideo,
                onTogglePopup = onTogglePopup,
                onCloseVideo = onCloseVideo,
                onTogglePlayPause = onTogglePlayPause,
                onVocalChange = onVocalChange,
                onInstChange = onInstChange,
                onToggleVocalKill = onToggleVocalKill,
                onToggleAcapella = onToggleAcapella
            )
        }

        // Search Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = queryText,
                onValueChange = { queryText = it },
                placeholder = {
                    Text(
                        "Cari musik, karaoke, remix, atau tempel link YT…",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                singleLine = true,
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = MopioGold)
                },
                trailingIcon = {
                    if (queryText.isNotEmpty()) {
                        IconButton(onClick = { queryText = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Hapus", tint = TextSecondary)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboard?.hide()
                        if (directVideoId != null) {
                            onPlayVideo(directVideoId, "YouTube ($directVideoId)")
                        } else {
                            executeLoad(queryText.ifBlank { selectedCategory.query })
                        }
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MopioGold,
                    unfocusedBorderColor = StudioPanelBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = StudioRecessed,
                    unfocusedContainerColor = StudioRecessed
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("gotube_search_input")
            )

            Button(
                onClick = {
                    keyboard?.hide()
                    if (directVideoId != null) {
                        onPlayVideo(directVideoId, "YouTube ($directVideoId)")
                    } else {
                        executeLoad(queryText.ifBlank { selectedCategory.query })
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MopioGold, contentColor = Color.Black),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("gotube_search_btn")
            ) {
                Text(if (directVideoId != null) "PUTAR" else "CARI", fontWeight = FontWeight.Bold)
            }
        }

        // Direct URL Match Card (plays inline or in Pop-Up — never syncs to Mixer)
        if (directVideoId != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioPanel)
                    .border(1.dp, MopioGold, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Link YouTube Terdeteksi",
                        style = MaterialTheme.typography.labelLarge,
                        color = MopioGold
                    )
                    Text(
                        text = "ID: $directVideoId",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Button(
                    onClick = { onPlayVideo(directVideoId, "YT: $directVideoId") },
                    colors = ButtonDefaults.buttonColors(containerColor = MopioGold, contentColor = Color.Black),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("PUTAR", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = { onPlayInPopup(directVideoId, "YT: $directVideoId") },
                    border = androidx.compose.foundation.BorderStroke(1.dp, DeckACyan),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("POP-UP", color = DeckACyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Category Filter Chips (GoTube style)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(goTubeCategories) { chip ->
                val selected = selectedCategory == chip && queryText.isBlank()
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (selected) MopioGold else StudioPanel)
                        .border(
                            1.dp,
                            if (selected) MopioGold else StudioPanelBorder,
                            RoundedCornerShape(20.dp)
                        )
                        .clickable {
                            selectedCategory = chip
                            queryText = ""
                            executeLoad(chip.query)
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = chip.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) Color.Black else TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Main Feed Content
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = MopioGold)
                        Text(
                            text = "Memuat video YouTube…",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                results.isEmpty() -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(StudioPanel)
                                    .border(1.dp, StudioPanelBorder, RoundedCornerShape(12.dp))
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = errorMsg ?: "Feed YouTube belum tersedia",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                                Button(
                                    onClick = { executeLoad(queryText.ifBlank { selectedCategory.query }) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MopioGold, contentColor = Color.Black)
                                ) {
                                    Text("Coba Lagi", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        item {
                            Text(
                                text = "KOLEKSI STREAM CEPAT",
                                style = MaterialTheme.typography.labelLarge,
                                color = MopioGold,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(bookmarks, key = { it.videoId }) { bm ->
                            GoTubeVideoCard(
                                item = YouTubeSearchResult(
                                    videoId = bm.videoId,
                                    title = bm.title,
                                    channel = bm.channel,
                                    durationText = "STREAM",
                                    viewsText = "Tersimpan",
                                    thumbnailUrl = "https://i.ytimg.com/vi/${bm.videoId}/hqdefault.jpg"
                                ),
                                onPlayInline = { onPlayVideo(bm.videoId, bm.title) },
                                onLoadPopup = { onPlayInPopup(bm.videoId, bm.title) }
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("gotube_results_list"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(results, key = { it.videoId }) { video ->
                            GoTubeVideoCard(
                                item = video,
                                onPlayInline = { onPlayVideo(video.videoId, video.title) },
                                onLoadPopup = { onPlayInPopup(video.videoId, video.title) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoTubeInlinePlayerCard(
    stream: YouTubeStreamUiState,
    isPopupActive: Boolean,
    playerController: NativeYouTubePlayerController,
    onRetryVideo: () -> Unit,
    onTogglePopup: () -> Unit,
    onCloseVideo: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onVocalChange: (Float) -> Unit,
    onInstChange: (Float) -> Unit,
    onToggleVocalKill: () -> Unit,
    onToggleAcapella: () -> Unit
) {
    val videoId = stream.videoId ?: return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioPanel)
            .border(1.dp, MopioGold.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Video Viewport (yields to Floating Pop-Up when Pop-Up is active)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
        ) {
            if (isPopupActive) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureInPictureAlt,
                        contentDescription = null,
                        tint = MopioGold,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Diputar di Jendela Pop-Up",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = onTogglePopup,
                        colors = ButtonDefaults.buttonColors(containerColor = MopioGold, contentColor = Color.Black),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Tampilkan di Sini", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                YouTubeDeckPlayerView(
                    videoId = videoId,
                    isReady = stream.isReady,
                    error = stream.error,
                    playerController = playerController,
                    onRetry = onRetryVideo,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Title & Transport Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MopioGold)
            ) {
                Icon(
                    imageVector = if (stream.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (stream.isPlaying) "Jeda Video" else "Putar Video",
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stream.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (stream.dspActive) "Audio Stem HW Aktif" else "Kontrol Vokal & Instrumen",
                    style = MaterialTheme.typography.labelSmall,
                    color = MopioGold,
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = onTogglePopup,
                border = androidx.compose.foundation.BorderStroke(1.dp, DeckACyan),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PictureInPictureAlt,
                    contentDescription = null,
                    tint = DeckACyan,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isPopupActive) "TUTUP POP-UP" else "POP-UP",
                    style = MaterialTheme.typography.labelSmall,
                    color = DeckACyan,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = onCloseVideo,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Tutup pemutar", tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }

        // Compact Vocal & Instrument Controls right inside GoTube Player
        val vocKilled = stream.vocalLevel <= 0.05f
        val instKilled = stream.instLevel <= 0.05f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioRecessed)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "VOKAL ${(stream.vocalLevel * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = VocalViolet,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (vocKilled) VocalViolet else Color(0xFF232938))
                            .clickable(onClick = onToggleVocalKill)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "NO VOCAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (vocKilled) Color.Black else VocalViolet,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Slider(
                    value = stream.vocalLevel,
                    onValueChange = onVocalChange,
                    valueRange = 0f..1.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = VocalViolet,
                        activeTrackColor = VocalViolet,
                        inactiveTrackColor = Color(0xFF272E40)
                    ),
                    modifier = Modifier.height(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "INST ${(stream.instLevel * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = InstEmerald,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (instKilled) InstEmerald else Color(0xFF232938))
                            .clickable(onClick = onToggleAcapella)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "VOCAL ONLY",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (instKilled) Color.Black else InstEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Slider(
                    value = stream.instLevel,
                    onValueChange = onInstChange,
                    valueRange = 0f..1.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = InstEmerald,
                        activeTrackColor = InstEmerald,
                        inactiveTrackColor = Color(0xFF272E40)
                    ),
                    modifier = Modifier.height(24.dp)
                )
            }
        }
    }
}

@Composable
private fun GoTubeVideoCard(
    item: YouTubeSearchResult,
    onPlayInline: () -> Unit,
    onLoadPopup: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioPanel)
            .border(1.dp, StudioPanelBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onPlayInline)
    ) {
        // 16:9 Thumbnail with Duration Badge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black)
        ) {
            val context = LocalContext.current
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(item.thumbnailUrl)
                    .allowHardware(false)
                    .build(),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Duration badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(Color(0xDD080A0F), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = item.durationText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
            // Play center badge
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xAA080A0F))
                    .border(1.5.dp, MopioGold, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Putar ${item.title}",
                    tint = MopioGold,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(item.channel)
                    if (item.viewsText.isNotBlank()) {
                        append(" • ")
                        append(item.viewsText)
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPlayInline,
                    colors = ButtonDefaults.buttonColors(containerColor = MopioGold, contentColor = Color.Black),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("PUTAR VIDEO", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onLoadPopup,
                    border = androidx.compose.foundation.BorderStroke(1.dp, DeckACyan),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureInPictureAlt,
                        contentDescription = null,
                        tint = DeckACyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("POP-UP", style = MaterialTheme.typography.labelSmall, color = DeckACyan, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

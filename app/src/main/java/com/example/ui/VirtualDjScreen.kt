package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.audio.ConsoleTab
import com.example.audio.DeckId
import com.example.dj.DjViewModel
import com.example.overlay.FloatingDjOverlayService
import com.example.ui.components.DeckPanel
import com.example.ui.components.DualWaveformStrip
import com.example.ui.components.HorizontalMasterVu
import com.example.ui.components.LibraryPanel
import com.example.ui.components.MixerCenterPanel
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckBCrimson
import com.example.ui.theme.MopioGold
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanelBorder
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.youtube.YouTubeBrowserPanel

@Composable
fun VirtualDjScreen(
    djViewModel: DjViewModel = viewModel()
) {
    val deckA by djViewModel.deckA.collectAsStateWithLifecycle()
    val deckB by djViewModel.deckB.collectAsStateWithLifecycle()
    val crossfader by djViewModel.crossfader.collectAsStateWithLifecycle()
    val masterVolume by djViewModel.masterVolume.collectAsStateWithLifecycle()
    val masterVu by djViewModel.masterVu.collectAsStateWithLifecycle()
    val activeTab by djViewModel.activeTab.collectAsStateWithLifecycle()
    val libraryTracks by djViewModel.libraryTracks.collectAsStateWithLifecycle()
    val youtubeBookmarks by djViewModel.youtubeBookmarks.collectAsStateWithLifecycle()
    val youtubeStream by djViewModel.youtubeStream.collectAsStateWithLifecycle()
    val statusBanner by djViewModel.statusBanner.collectAsStateWithLifecycle()
    val isPopupActive by djViewModel.isPopupActive.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showOverlayPermissionDialog by remember { mutableStateOf(false) }
    var awaitingOverlayPermission by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { _ ->
            if (Settings.canDrawOverlays(context)) {
                FloatingDjOverlayService.startOverlay(context)
            }
        }
    )

    val launchPopupOverlay: () -> Unit = {
        if (isPopupActive) {
            FloatingDjOverlayService.stopOverlay(context)
        } else if (!Settings.canDrawOverlays(context)) {
            showOverlayPermissionDialog = true
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            FloatingDjOverlayService.startOverlay(context)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingOverlayPermission) {
                awaitingOverlayPermission = false
                if (Settings.canDrawOverlays(context)) {
                    FloatingDjOverlayService.startOverlay(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var pendingPickDeck by remember { mutableStateOf(DeckId.DECK_A) }
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                djViewModel.loadLocalAudioUri(pendingPickDeck, uri)
            }
        }
    )

    val launchAudioPicker: (DeckId) -> Unit = { deckId ->
        pendingPickDeck = deckId
        audioPickerLauncher.launch(arrayOf("audio/*"))
    }

    if (showOverlayPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showOverlayPermissionDialog = false },
            containerColor = StudioSurface,
            title = {
                Text(
                    text = stringResource(R.string.popup_permission_title),
                    color = MopioGold,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.popup_permission_body),
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOverlayPermissionDialog = false
                        awaitingOverlayPermission = true
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MopioGold, contentColor = Color.Black),
                    modifier = Modifier.testTag("grant_overlay_btn")
                ) {
                    Text(stringResource(R.string.popup_permission_grant), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayPermissionDialog = false }) {
                    Text(stringResource(R.string.popup_permission_cancel), color = TextSecondary)
                }
            }
        )
    }

    // Handle back button when in secondary tabs
    BackHandler(enabled = activeTab != ConsoleTab.MIXER_DUAL) {
        djViewModel.setActiveTab(ConsoleTab.MIXER_DUAL)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1. Top Studio Header Toolbar (with Mopio Branding + Master + Pop-Up + Deck A / Deck B Toolbar)
        ConsoleHeaderBar(
            masterVolume = masterVolume,
            masterVu = masterVu,
            activeTab = activeTab,
            isPopupActive = isPopupActive,
            onMasterVolumeChange = djViewModel::setMasterVolume,
            onSelectTab = djViewModel::setActiveTab,
            onTogglePopup = launchPopupOverlay
        )

        // Status notification pill
        AnimatedVisibility(visible = statusBanner != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioPanel)
                    .border(1.dp, MopioGold.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusBanner ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MopioGold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = djViewModel::dismissBanner, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Tutup pesan", tint = TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        // 2. Dual Stacked Live Waveforms (VirtualDJ PC Overview)
        DualWaveformStrip(
            deckA = deckA,
            deckB = deckB,
            onSeekA = { ms -> djViewModel.seekTo(DeckId.DECK_A, ms) },
            onSeekB = { ms -> djViewModel.seekTo(DeckId.DECK_B, ms) }
        )

        // 3. Responsive Main Workspace
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val isWideConsole = maxWidth >= 680.dp

            when (activeTab) {
                ConsoleTab.YOUTUBE_BROWSER -> {
                    YouTubeBrowserPanel(
                        bookmarks = youtubeBookmarks,
                        youtubeStream = youtubeStream,
                        isPopupActive = isPopupActive,
                        playerController = djViewModel.youtubePlayer,
                        onPlayVideo = { vid, title ->
                            djViewModel.playYouTubeVideo(vid, title)
                        },
                        onPlayInPopup = { vid, title ->
                            djViewModel.playYouTubeVideo(vid, title)
                            if (!isPopupActive) {
                                launchPopupOverlay()
                            }
                        },
                        onRetryVideo = djViewModel::retryYouTubeStream,
                        onTogglePopup = launchPopupOverlay,
                        onCloseVideo = djViewModel::closeYouTubeStream,
                        onTogglePlayPause = djViewModel::toggleYouTubePlayPause,
                        onVocalChange = djViewModel::updateYouTubeVocal,
                        onInstChange = djViewModel::updateYouTubeInst,
                        onToggleVocalKill = djViewModel::toggleYouTubeVocalKill,
                        onToggleAcapella = djViewModel::toggleYouTubeAcapella
                    )
                }

                ConsoleTab.LIBRARY -> {
                    LibraryPanel(
                        tracks = libraryTracks,
                        onPickLocalFile = launchAudioPicker,
                        onLoadTrack = djViewModel::loadLibraryTrack
                    )
                }

                ConsoleTab.DECK_A_FOCUS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DeckPanel(
                            deck = deckA,
                            compact = false,
                            onTogglePlay = { djViewModel.togglePlayPause(DeckId.DECK_A) },
                            onCue = { djViewModel.onCuePressed(DeckId.DECK_A) },
                            onSync = { djViewModel.syncBpmToOtherDeck(DeckId.DECK_A) },
                            onPitchChange = { r -> djViewModel.updateMixer(DeckId.DECK_A) { it.copy(pitchRate = r) } },
                            onScratchStart = { djViewModel.onJogScratchStart(DeckId.DECK_A) },
                            onScratchDelta = { d -> djViewModel.onJogScratchDelta(DeckId.DECK_A, d) },
                            onScratchEnd = { djViewModel.onJogScratchEnd(DeckId.DECK_A) },
                            onHotCueClick = { idx -> djViewModel.triggerHotCue(DeckId.DECK_A, idx) },
                            onHotCueClear = { idx -> djViewModel.clearHotCue(DeckId.DECK_A, idx) },
                            onToggleLoop = { beats -> djViewModel.toggleAutoLoop(DeckId.DECK_A, beats) },
                            onPickLocalAudio = { launchAudioPicker(DeckId.DECK_A) }
                        )
                    }
                }

                ConsoleTab.DECK_B_FOCUS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DeckPanel(
                            deck = deckB,
                            compact = false,
                            onTogglePlay = { djViewModel.togglePlayPause(DeckId.DECK_B) },
                            onCue = { djViewModel.onCuePressed(DeckId.DECK_B) },
                            onSync = { djViewModel.syncBpmToOtherDeck(DeckId.DECK_B) },
                            onPitchChange = { r -> djViewModel.updateMixer(DeckId.DECK_B) { it.copy(pitchRate = r) } },
                            onScratchStart = { djViewModel.onJogScratchStart(DeckId.DECK_B) },
                            onScratchDelta = { d -> djViewModel.onJogScratchDelta(DeckId.DECK_B, d) },
                            onScratchEnd = { djViewModel.onJogScratchEnd(DeckId.DECK_B) },
                            onHotCueClick = { idx -> djViewModel.triggerHotCue(DeckId.DECK_B, idx) },
                            onHotCueClear = { idx -> djViewModel.clearHotCue(DeckId.DECK_B, idx) },
                            onToggleLoop = { beats -> djViewModel.toggleAutoLoop(DeckId.DECK_B, beats) },
                            onPickLocalAudio = { launchAudioPicker(DeckId.DECK_B) }
                        )
                    }
                }

                ConsoleTab.MIXER_DUAL -> {
                    if (isWideConsole) {
                        // Authentic PC Virtual DJ 3-Column Console (Deck A | Mixer & Stems | Deck B)
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DeckPanel(
                                deck = deckA,
                                compact = false,
                                onTogglePlay = { djViewModel.togglePlayPause(DeckId.DECK_A) },
                                onCue = { djViewModel.onCuePressed(DeckId.DECK_A) },
                                onSync = { djViewModel.syncBpmToOtherDeck(DeckId.DECK_A) },
                                onPitchChange = { r -> djViewModel.updateMixer(DeckId.DECK_A) { it.copy(pitchRate = r) } },
                                onScratchStart = { djViewModel.onJogScratchStart(DeckId.DECK_A) },
                                onScratchDelta = { d -> djViewModel.onJogScratchDelta(DeckId.DECK_A, d) },
                                onScratchEnd = { djViewModel.onJogScratchEnd(DeckId.DECK_A) },
                                onHotCueClick = { idx -> djViewModel.triggerHotCue(DeckId.DECK_A, idx) },
                                onHotCueClear = { idx -> djViewModel.clearHotCue(DeckId.DECK_A, idx) },
                                onToggleLoop = { beats -> djViewModel.toggleAutoLoop(DeckId.DECK_A, beats) },
                                onPickLocalAudio = { launchAudioPicker(DeckId.DECK_A) },
                                modifier = Modifier
                                    .weight(1.05f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                            )

                            MixerCenterPanel(
                                deckA = deckA,
                                deckB = deckB,
                                crossfader = crossfader,
                                onCrossfaderChange = djViewModel::setCrossfader,
                                onUpdateMixerA = { fn -> djViewModel.updateMixer(DeckId.DECK_A, fn) },
                                onUpdateMixerB = { fn -> djViewModel.updateMixer(DeckId.DECK_B, fn) },
                                onToggleVocalKillA = { djViewModel.toggleVocalKill(DeckId.DECK_A) },
                                onToggleVocalKillB = { djViewModel.toggleVocalKill(DeckId.DECK_B) },
                                onToggleAcapellaA = { djViewModel.toggleAcapella(DeckId.DECK_A) },
                                onToggleAcapellaB = { djViewModel.toggleAcapella(DeckId.DECK_B) },
                                compact = false,
                                modifier = Modifier
                                    .weight(1.1f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                            )

                            DeckPanel(
                                deck = deckB,
                                compact = false,
                                onTogglePlay = { djViewModel.togglePlayPause(DeckId.DECK_B) },
                                onCue = { djViewModel.onCuePressed(DeckId.DECK_B) },
                                onSync = { djViewModel.syncBpmToOtherDeck(DeckId.DECK_B) },
                                onPitchChange = { r -> djViewModel.updateMixer(DeckId.DECK_B) { it.copy(pitchRate = r) } },
                                onScratchStart = { djViewModel.onJogScratchStart(DeckId.DECK_B) },
                                onScratchDelta = { d -> djViewModel.onJogScratchDelta(DeckId.DECK_B, d) },
                                onScratchEnd = { djViewModel.onJogScratchEnd(DeckId.DECK_B) },
                                onHotCueClick = { idx -> djViewModel.triggerHotCue(DeckId.DECK_B, idx) },
                                onHotCueClear = { idx -> djViewModel.clearHotCue(DeckId.DECK_B, idx) },
                                onToggleLoop = { beats -> djViewModel.toggleAutoLoop(DeckId.DECK_B, beats) },
                                onPickLocalAudio = { launchAudioPicker(DeckId.DECK_B) },
                                modifier = Modifier
                                    .weight(1.05f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                            )
                        }
                    } else {
                        // Portrait Ergonomic Dual Console: Compact Side-by-Side Decks + Full Mixer Below
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DeckPanel(
                                    deck = deckA,
                                    compact = true,
                                    onTogglePlay = { djViewModel.togglePlayPause(DeckId.DECK_A) },
                                    onCue = { djViewModel.onCuePressed(DeckId.DECK_A) },
                                    onSync = { djViewModel.syncBpmToOtherDeck(DeckId.DECK_A) },
                                    onPitchChange = { r -> djViewModel.updateMixer(DeckId.DECK_A) { it.copy(pitchRate = r) } },
                                    onScratchStart = { djViewModel.onJogScratchStart(DeckId.DECK_A) },
                                    onScratchDelta = { d -> djViewModel.onJogScratchDelta(DeckId.DECK_A, d) },
                                    onScratchEnd = { djViewModel.onJogScratchEnd(DeckId.DECK_A) },
                                    onHotCueClick = { idx -> djViewModel.triggerHotCue(DeckId.DECK_A, idx) },
                                    onHotCueClear = { idx -> djViewModel.clearHotCue(DeckId.DECK_A, idx) },
                                    onToggleLoop = { beats -> djViewModel.toggleAutoLoop(DeckId.DECK_A, beats) },
                                    onPickLocalAudio = { launchAudioPicker(DeckId.DECK_A) },
                                    modifier = Modifier.weight(1f)
                                )
                                DeckPanel(
                                    deck = deckB,
                                    compact = true,
                                    onTogglePlay = { djViewModel.togglePlayPause(DeckId.DECK_B) },
                                    onCue = { djViewModel.onCuePressed(DeckId.DECK_B) },
                                    onSync = { djViewModel.syncBpmToOtherDeck(DeckId.DECK_B) },
                                    onPitchChange = { r -> djViewModel.updateMixer(DeckId.DECK_B) { it.copy(pitchRate = r) } },
                                    onScratchStart = { djViewModel.onJogScratchStart(DeckId.DECK_B) },
                                    onScratchDelta = { d -> djViewModel.onJogScratchDelta(DeckId.DECK_B, d) },
                                    onScratchEnd = { djViewModel.onJogScratchEnd(DeckId.DECK_B) },
                                    onHotCueClick = { idx -> djViewModel.triggerHotCue(DeckId.DECK_B, idx) },
                                    onHotCueClear = { idx -> djViewModel.clearHotCue(DeckId.DECK_B, idx) },
                                    onToggleLoop = { beats -> djViewModel.toggleAutoLoop(DeckId.DECK_B, beats) },
                                    onPickLocalAudio = { launchAudioPicker(DeckId.DECK_B) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            MixerCenterPanel(
                                deckA = deckA,
                                deckB = deckB,
                                crossfader = crossfader,
                                onCrossfaderChange = djViewModel::setCrossfader,
                                onUpdateMixerA = { fn -> djViewModel.updateMixer(DeckId.DECK_A, fn) },
                                onUpdateMixerB = { fn -> djViewModel.updateMixer(DeckId.DECK_B, fn) },
                                onToggleVocalKillA = { djViewModel.toggleVocalKill(DeckId.DECK_A) },
                                onToggleVocalKillB = { djViewModel.toggleVocalKill(DeckId.DECK_B) },
                                onToggleAcapellaA = { djViewModel.toggleAcapella(DeckId.DECK_A) },
                                onToggleAcapellaB = { djViewModel.toggleAcapella(DeckId.DECK_B) },
                                compact = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        // 4. Bottom Footer Console Switcher Toolbar (MIXER A+B | DECK A | DECK B | YOUTUBE | PUSTAKA)
        ConsoleNavRow(
            activeTab = activeTab,
            onSelectTab = djViewModel::setActiveTab
        )
    }
}

@Composable
private fun ConsoleHeaderBar(
    masterVolume: Float,
    masterVu: Float,
    activeTab: ConsoleTab,
    isPopupActive: Boolean,
    onMasterVolumeChange: (Float) -> Unit,
    onSelectTab: (ConsoleTab) -> Unit,
    onTogglePopup: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioSurface)
            .border(1.dp, StudioPanelBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.mopio_logo),
                contentDescription = "Logo Mopio Hitz 350",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, MopioGold, CircleShape)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "MOPIO DJ PRO",
                    style = MaterialTheme.typography.titleSmall,
                    color = MopioGold,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "MOPIO HITZ 350",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1
                )
            }

            // Master VU & Volume
            Column(
                modifier = Modifier.width(96.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                HorizontalMasterVu(level = masterVu, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MST", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(Modifier.width(3.dp))
                    Slider(
                        value = masterVolume,
                        onValueChange = onMasterVolumeChange,
                        colors = SliderDefaults.colors(
                            thumbColor = MopioGold,
                            activeTrackColor = MopioGold,
                            inactiveTrackColor = Color(0xFF272E40)
                        ),
                        modifier = Modifier
                            .height(18.dp)
                            .testTag("master_volume_slider")
                    )
                }
            }

            // Pop-Up Floating Overlay Toggle ("Di Atas Aplikasi")
            Row(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isPopupActive) DeckACyan else StudioPanel)
                    .border(
                        1.dp,
                        if (isPopupActive) DeckACyan else DeckACyan.copy(alpha = 0.55f),
                        RoundedCornerShape(8.dp)
                    )
                    .clickable(onClick = onTogglePopup)
                    .padding(horizontal = 8.dp)
                    .testTag("header_popup_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.Default.PictureInPictureAlt,
                    contentDescription = "Pop-up di atas aplikasi",
                    tint = if (isPopupActive) Color.Black else DeckACyan,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "POP-UP",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPopupActive) Color.Black else DeckACyan,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        // Header Deck Toolbar: MIXER A+B | DECK A | DECK B
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioPanel)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            NavPill(
                label = "MIXER A+B",
                selected = activeTab == ConsoleTab.MIXER_DUAL,
                accent = MopioGold,
                onClick = { onSelectTab(ConsoleTab.MIXER_DUAL) },
                icon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(14.dp)) },
                pillHeight = 36.dp,
                modifier = Modifier
                    .weight(1.2f)
                    .testTag("header_tab_mixer")
            )
            NavPill(
                label = "DECK A",
                selected = activeTab == ConsoleTab.DECK_A_FOCUS,
                accent = DeckACyan,
                onClick = { onSelectTab(ConsoleTab.DECK_A_FOCUS) },
                pillHeight = 36.dp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("header_tab_deck_a")
            )
            NavPill(
                label = "DECK B",
                selected = activeTab == ConsoleTab.DECK_B_FOCUS,
                accent = DeckBCrimson,
                onClick = { onSelectTab(ConsoleTab.DECK_B_FOCUS) },
                pillHeight = 36.dp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("header_tab_deck_b")
            )
        }
    }
}

@Composable
private fun ConsoleNavRow(
    activeTab: ConsoleTab,
    onSelectTab: (ConsoleTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioSurface)
            .border(1.dp, StudioPanelBorder, RoundedCornerShape(10.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        NavPill(
            label = "MIXER A+B",
            selected = activeTab == ConsoleTab.MIXER_DUAL,
            accent = MopioGold,
            onClick = { onSelectTab(ConsoleTab.MIXER_DUAL) },
            icon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(14.dp)) },
            modifier = Modifier
                .weight(1.2f)
                .testTag("tab_mixer")
        )
        NavPill(
            label = "DECK A",
            selected = activeTab == ConsoleTab.DECK_A_FOCUS,
            accent = DeckACyan,
            onClick = { onSelectTab(ConsoleTab.DECK_A_FOCUS) },
            modifier = Modifier
                .weight(0.85f)
                .testTag("tab_deck_a")
        )
        NavPill(
            label = "DECK B",
            selected = activeTab == ConsoleTab.DECK_B_FOCUS,
            accent = DeckBCrimson,
            onClick = { onSelectTab(ConsoleTab.DECK_B_FOCUS) },
            modifier = Modifier
                .weight(0.85f)
                .testTag("tab_deck_b")
        )
        NavPill(
            label = "YOUTUBE",
            selected = activeTab == ConsoleTab.YOUTUBE_BROWSER,
            accent = MopioGold,
            onClick = { onSelectTab(ConsoleTab.YOUTUBE_BROWSER) },
            icon = { Icon(Icons.Default.SmartDisplay, contentDescription = null, modifier = Modifier.size(14.dp)) },
            modifier = Modifier
                .weight(1.0f)
                .testTag("tab_youtube")
        )
        NavPill(
            label = "PUSTAKA",
            selected = activeTab == ConsoleTab.LIBRARY,
            accent = TextPrimary,
            onClick = { onSelectTab(ConsoleTab.LIBRARY) },
            icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null, modifier = Modifier.size(14.dp)) },
            modifier = Modifier
                .weight(1.0f)
                .testTag("tab_library")
        )
    }
}

@Composable
private fun NavPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pillHeight: androidx.compose.ui.unit.Dp = 42.dp,
    icon: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .height(pillHeight)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
            .border(
                1.dp,
                if (selected) accent else Color.Transparent,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(3.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accent else TextSecondary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
    }
}

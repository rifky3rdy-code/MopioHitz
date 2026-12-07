package com.example.dj

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import com.example.audio.ChannelMixerParams
import com.example.audio.ConsoleTab
import com.example.audio.DeckId
import com.example.audio.DeckTrack
import com.example.audio.DeckUiState
import com.example.audio.YouTubeBookmark
import com.example.audio.YouTubeStreamUiState
import kotlinx.coroutines.flow.StateFlow

class DjViewModel(application: Application) : AndroidViewModel(application) {

    private val session = DjSessionManager.getInstance(application)

    val deckA: StateFlow<DeckUiState> = session.deckA
    val deckB: StateFlow<DeckUiState> = session.deckB
    val crossfader: StateFlow<Float> = session.crossfader
    val masterVolume: StateFlow<Float> = session.masterVolume
    val masterVu: StateFlow<Float> = session.masterVu
    val activeTab: StateFlow<ConsoleTab> = session.activeTab
    val libraryTracks: StateFlow<List<DeckTrack>> = session.libraryTracks
    val youtubeBookmarks: StateFlow<List<YouTubeBookmark>> = session.youtubeBookmarks
    val youtubeStream: StateFlow<YouTubeStreamUiState> = session.youtubeStream
    val statusBanner: StateFlow<String?> = session.statusBanner
    val isPopupActive: StateFlow<Boolean> = session.isPopupActive
    val youtubePlayer = session.youtubePlayer

    fun setActiveTab(tab: ConsoleTab) = session.setActiveTab(tab)
    fun dismissBanner() = session.dismissBanner()
    fun loadBuiltInTrack(deckId: DeckId, trackId: String) = session.loadBuiltInTrack(deckId, trackId)
    fun loadLocalAudioUri(deckId: DeckId, uri: Uri) = session.loadLocalAudioUri(deckId, uri)
    fun loadLibraryTrack(deckId: DeckId, track: DeckTrack) = session.loadLibraryTrack(deckId, track)

    // Independent YouTube GoTube / Pop-Up controls
    fun playYouTubeVideo(videoId: String, title: String) = session.playYouTubeVideo(videoId, title)
    fun retryYouTubeStream() = session.retryYouTubeStream()
    fun closeYouTubeStream() = session.closeYouTubeStream()
    fun toggleYouTubePlayPause() = session.toggleYouTubePlayPause()
    fun updateYouTubeVocal(level: Float) = session.updateYouTubeVocal(level)
    fun updateYouTubeInst(level: Float) = session.updateYouTubeInst(level)
    fun toggleYouTubeVocalKill() = session.toggleYouTubeVocalKill()
    fun toggleYouTubeAcapella() = session.toggleYouTubeAcapella()
    fun seekYouTube(positionMs: Long) = session.seekYouTube(positionMs)
    fun onYouTubeStreamReady() = session.onYouTubeStreamReady()
    fun onYouTubeStreamPlayStateChanged(playing: Boolean) = session.onYouTubeStreamPlayStateChanged(playing)
    fun onYouTubeStreamProgress(posMs: Long, durMs: Long) = session.onYouTubeStreamProgress(posMs, durMs)
    fun onYouTubeStreamError(message: String) = session.onYouTubeStreamError(message)
    fun consumeYouTubeStreamSeek() = session.consumeYouTubeStreamSeek()
    fun effectiveYouTubeStreamVolume(): Float = session.effectiveYouTubeStreamVolume()

    // Mixer Deck A & B controls
    fun togglePlayPause(deckId: DeckId) = session.togglePlayPause(deckId)
    fun onCuePressed(deckId: DeckId) = session.onCuePressed(deckId)
    fun triggerHotCue(deckId: DeckId, slotIndex: Int) = session.triggerHotCue(deckId, slotIndex)
    fun clearHotCue(deckId: DeckId, slotIndex: Int) = session.clearHotCue(deckId, slotIndex)
    fun seekTo(deckId: DeckId, positionMs: Long) = session.seekTo(deckId, positionMs)
    fun onJogScratchStart(deckId: DeckId) = session.onJogScratchStart(deckId)
    fun onJogScratchDelta(deckId: DeckId, deltaAngleDeg: Float) =
        session.onJogScratchDelta(deckId, deltaAngleDeg)

    fun onJogScratchEnd(deckId: DeckId) = session.onJogScratchEnd(deckId)
    fun toggleAutoLoop(deckId: DeckId, beats: Int) = session.toggleAutoLoop(deckId, beats)
    fun syncBpmToOtherDeck(deckId: DeckId) = session.syncBpmToOtherDeck(deckId)
    fun updateMixer(deckId: DeckId, transform: (ChannelMixerParams) -> ChannelMixerParams) =
        session.updateMixer(deckId, transform)

    fun toggleVocalKill(deckId: DeckId) = session.toggleVocalKill(deckId)
    fun toggleAcapella(deckId: DeckId) = session.toggleAcapella(deckId)
    fun setCrossfader(value: Float) = session.setCrossfader(value)
    fun setMasterVolume(value: Float) = session.setMasterVolume(value)
}

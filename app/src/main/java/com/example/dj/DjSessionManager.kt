package com.example.dj

import android.content.Context
import android.net.Uri
import com.example.audio.AudioDecoder
import com.example.audio.BuiltInTrackSynth
import com.example.audio.ChannelMixerParams
import com.example.audio.ConsoleTab
import com.example.audio.DeckId
import com.example.audio.DeckSourceType
import com.example.audio.DeckTrack
import com.example.audio.DeckUiState
import com.example.audio.DjAudioEngine
import com.example.audio.YouTubeBookmark
import com.example.audio.YouTubeStreamUiState
import com.example.youtube.NativeYouTubePlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Shared Application-scoped DJ Session holding the real-time AudioTrack DSP engine
 * for Mixer Deck A/B and an independent YouTube Stream state (with hardware Stem EQ)
 * for the GoTube native explorer and Floating Pop-Up Overlay.
 */
class DjSessionManager private constructor(private val appContext: Context) {

    companion object {
        @Volatile
        private var INSTANCE: DjSessionManager? = null

        fun getInstance(context: Context): DjSessionManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: DjSessionManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _deckA = MutableStateFlow(DeckUiState(deckId = DeckId.DECK_A))
    val deckA: StateFlow<DeckUiState> = _deckA.asStateFlow()

    private val _deckB = MutableStateFlow(DeckUiState(deckId = DeckId.DECK_B))
    val deckB: StateFlow<DeckUiState> = _deckB.asStateFlow()

    private val _crossfader = MutableStateFlow(0.5f)
    val crossfader: StateFlow<Float> = _crossfader.asStateFlow()

    private val _masterVolume = MutableStateFlow(0.90f)
    val masterVolume: StateFlow<Float> = _masterVolume.asStateFlow()

    private val _masterVu = MutableStateFlow(0f)
    val masterVu: StateFlow<Float> = _masterVu.asStateFlow()

    private val _activeTab = MutableStateFlow(ConsoleTab.MIXER_DUAL)
    val activeTab: StateFlow<ConsoleTab> = _activeTab.asStateFlow()

    private val _libraryTracks = MutableStateFlow<List<DeckTrack>>(BuiltInTrackSynth.catalogSpecs())
    val libraryTracks: StateFlow<List<DeckTrack>> = _libraryTracks.asStateFlow()

    private val _youtubeBookmarks = MutableStateFlow(
        listOf(
            YouTubeBookmark("5qap5aO4i9A", "Lofi Beats Stream", "Chillhop / DJ Study", 92f),
            YouTubeBookmark("jfKfPfyJRdk", "Lofi Girl Live Radio", "Lofi Hip-Hop", 90f),
            YouTubeBookmark("M7lc1UVf-VE", "YouTube Developers Demo", "YouTube Official", 120f)
        )
    )
    val youtubeBookmarks: StateFlow<List<YouTubeBookmark>> = _youtubeBookmarks.asStateFlow()

    private val _youtubeStream = MutableStateFlow(YouTubeStreamUiState())
    val youtubeStream: StateFlow<YouTubeStreamUiState> = _youtubeStream.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isPopupActive = MutableStateFlow(false)
    val isPopupActive: StateFlow<Boolean> = _isPopupActive.asStateFlow()

    private val decodedCache = mutableMapOf<String, Pair<DeckTrack, ShortArray>>()

    val youtubePlayer: NativeYouTubePlayerController by lazy {
        NativeYouTubePlayerController(
            appContext = appContext,
            onReady = { onYouTubeStreamReady() },
            onPlayStateChanged = { playing -> onYouTubeStreamPlayStateChanged(playing) },
            onProgress = { posMs, durMs -> onYouTubeStreamProgress(posMs, durMs) },
            onError = { msg -> onYouTubeStreamError(msg) }
        )
    }

    private val audioEngine = DjAudioEngine { posMsA, posMsB, vuA, vuB, vuM, endedA, endedB ->
        _deckA.update { cur ->
            if (cur.track?.sourceType == DeckSourceType.AUDIO_DSP) {
                val deltaDeg = if (cur.isPlaying) (cur.mixer.pitchRate * 7.2f) else 0f
                cur.copy(
                    positionMs = posMsA,
                    vuLevel = vuA,
                    isPlaying = if (endedA) false else cur.isPlaying,
                    platterAngleDeg = (cur.platterAngleDeg + deltaDeg) % 360f
                )
            } else cur
        }
        _deckB.update { cur ->
            if (cur.track?.sourceType == DeckSourceType.AUDIO_DSP) {
                val deltaDeg = if (cur.isPlaying) (cur.mixer.pitchRate * 7.2f) else 0f
                cur.copy(
                    positionMs = posMsB,
                    vuLevel = vuB,
                    isPlaying = if (endedB) false else cur.isPlaying,
                    platterAngleDeg = (cur.platterAngleDeg + deltaDeg) % 360f
                )
            } else cur
        }
        _masterVu.value = vuM
    }

    init {
        audioEngine.start()
        loadBuiltInTrack(DeckId.DECK_A, "builtin_mopio_anthem")
        loadBuiltInTrack(DeckId.DECK_B, "builtin_midnight_bass")
    }

    private fun stateFlowFor(id: DeckId): MutableStateFlow<DeckUiState> =
        if (id == DeckId.DECK_A) _deckA else _deckB

    fun setPopupActive(active: Boolean) {
        _isPopupActive.value = active
    }

    fun setActiveTab(tab: ConsoleTab) {
        _activeTab.value = tab
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun loadBuiltInTrack(deckId: DeckId, trackId: String) {
        val flow = stateFlowFor(deckId)
        flow.update { it.copy(isLoading = true, loadProgress = 0.2f, youtubeError = null) }

        scope.launch(Dispatchers.Default) {
            val cached = decodedCache[trackId]
            val result = cached ?: run {
                val synth = BuiltInTrackSynth.synthesize(trackId)
                val pair = synth.track to synth.stereoPcm
                decodedCache[trackId] = pair
                pair
            }
            val (track, pcm) = result
            audioEngine.loadPcm(deckId, pcm, track.bpm)
            flow.update {
                it.copy(
                    track = track,
                    isPlaying = false,
                    isLoading = false,
                    loadProgress = 1f,
                    positionMs = 0L,
                    durationMs = track.durationMs,
                    effectiveBpm = track.bpm * it.mixer.pitchRate,
                    cueMs = 0L,
                    hotCuesMs = listOf(null, null, null, null),
                    loopActive = false,
                    youtubeReady = false,
                    youtubeError = null
                )
            }
        }
    }

    fun loadLocalAudioUri(deckId: DeckId, uri: Uri) {
        val flow = stateFlowFor(deckId)
        flow.update { it.copy(isLoading = true, loadProgress = 0.05f, youtubeError = null) }

        scope.launch {
            val decodedRes = AudioDecoder.decodeUri(appContext, uri) { progress ->
                flow.update { it.copy(loadProgress = progress) }
            }
            decodedRes.onSuccess { decoded ->
                val trackId = "local_${uri.hashCode()}"
                val track = DeckTrack(
                    id = trackId,
                    title = decoded.title,
                    artist = "File Lokal Perangkat",
                    sourceType = DeckSourceType.AUDIO_DSP,
                    bpm = decoded.bpm,
                    durationMs = decoded.durationMs,
                    waveformPeaks = decoded.waveformPeaks,
                    isBuiltIn = false
                )
                decodedCache[trackId] = track to decoded.stereoPcm
                _libraryTracks.update { existing ->
                    if (existing.any { it.id == trackId }) existing else listOf(track) + existing
                }
                audioEngine.loadPcm(deckId, decoded.stereoPcm, track.bpm)
                flow.update {
                    it.copy(
                        track = track,
                        isPlaying = false,
                        isLoading = false,
                        loadProgress = 1f,
                        positionMs = 0L,
                        durationMs = track.durationMs,
                        effectiveBpm = track.bpm * it.mixer.pitchRate,
                        cueMs = 0L,
                        hotCuesMs = listOf(null, null, null, null),
                        loopActive = false
                    )
                }
                _statusBanner.value = "${track.title} dimuat ke ${if (deckId == DeckId.DECK_A) "Deck A" else "Deck B"}"
            }.onFailure { err ->
                flow.update { it.copy(isLoading = false, loadProgress = 0f) }
                _statusBanner.value = "Gagal dekode audio: ${err.localizedMessage ?: "Format tidak didukung"}"
            }
        }
    }

    fun loadLibraryTrack(deckId: DeckId, track: DeckTrack) {
        val cached = decodedCache[track.id]
        if (cached != null) {
            val (t, pcm) = cached
            audioEngine.loadPcm(deckId, pcm, t.bpm)
            stateFlowFor(deckId).update {
                it.copy(
                    track = t,
                    isPlaying = false,
                    isLoading = false,
                    positionMs = 0L,
                    durationMs = t.durationMs,
                    effectiveBpm = t.bpm * it.mixer.pitchRate,
                    cueMs = 0L,
                    hotCuesMs = listOf(null, null, null, null),
                    loopActive = false
                )
            }
        } else {
            loadBuiltInTrack(deckId, track.id)
        }
        _activeTab.value = ConsoleTab.MIXER_DUAL
    }

    // --- Independent Native ExoPlayer YouTube Stream (Zero WebView; GoTube Screen & Pop-Up) ---

    fun playYouTubeVideo(videoId: String, title: String, forceRefresh: Boolean = false) {
        val cleanTitle = title.ifBlank { "YouTube ($videoId)" }
        _youtubeBookmarks.update { list ->
            if (list.any { it.videoId == videoId }) list
            else listOf(YouTubeBookmark(videoId, cleanTitle, "YouTube Stream")) + list
        }
        val prev = _youtubeStream.value
        val resumeMs = if (prev.videoId == videoId) prev.positionMs else 0L
        _youtubeStream.update { cur ->
            cur.copy(
                videoId = videoId,
                title = cleanTitle,
                isPlaying = true,
                isReady = false,
                positionMs = resumeMs,
                durationMs = if (cur.videoId == videoId) cur.durationMs else 0L,
                seekCommandMs = null,
                error = null,
                dspActive = true
            )
        }
        syncSystemAudioStemFx()
        youtubePlayer.setVolume(effectiveYouTubeStreamVolume())
        youtubePlayer.loadAndPlay(videoId, resumePositionMs = resumeMs, forceRefresh = forceRefresh)
    }

    fun retryYouTubeStream() {
        val cur = _youtubeStream.value
        val vid = cur.videoId ?: return
        playYouTubeVideo(vid, cur.title, forceRefresh = true)
    }

    fun closeYouTubeStream() {
        youtubePlayer.stopAndClear()
        _youtubeStream.update {
            YouTubeStreamUiState(
                vocalLevel = it.vocalLevel,
                instLevel = it.instLevel,
                volume = it.volume
            )
        }
        syncSystemAudioStemFx()
    }

    fun toggleYouTubePlayPause() {
        var nextPlaying = false
        _youtubeStream.update { cur ->
            if (cur.videoId == null) cur else {
                nextPlaying = !cur.isPlaying
                cur.copy(isPlaying = nextPlaying)
            }
        }
        if (_youtubeStream.value.videoId != null) {
            youtubePlayer.setPlayWhenReady(nextPlaying)
        }
    }

    fun updateYouTubeVocal(level: Float) {
        val clamped = level.coerceIn(0f, 1.5f)
        _youtubeStream.update { it.copy(vocalLevel = clamped) }
        syncSystemAudioStemFx()
    }

    fun updateYouTubeInst(level: Float) {
        val clamped = level.coerceIn(0f, 1.5f)
        _youtubeStream.update { it.copy(instLevel = clamped) }
        syncSystemAudioStemFx()
    }

    fun toggleYouTubeVocalKill() {
        _youtubeStream.update { cur ->
            val next = if (cur.vocalLevel > 0.05f) 0f else 1.0f
            cur.copy(vocalLevel = next)
        }
        syncSystemAudioStemFx()
    }

    fun toggleYouTubeAcapella() {
        _youtubeStream.update { cur ->
            if (cur.instLevel > 0.05f) cur.copy(instLevel = 0f, vocalLevel = 1.15f)
            else cur.copy(instLevel = 1.0f, vocalLevel = 1.0f)
        }
        syncSystemAudioStemFx()
    }

    fun setYouTubeVolume(volume: Float) {
        _youtubeStream.update { it.copy(volume = volume.coerceIn(0f, 1f)) }
        youtubePlayer.setVolume(effectiveYouTubeStreamVolume())
    }

    fun seekYouTube(positionMs: Long) {
        val cur = _youtubeStream.value
        val maxDur = cur.durationMs.coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, maxDur)
        _youtubeStream.update { it.copy(positionMs = clamped, seekCommandMs = null) }
        youtubePlayer.seekTo(clamped)
    }

    fun onYouTubeStreamReady() {
        _youtubeStream.update { it.copy(isReady = true, error = null, dspActive = true) }
    }

    fun onYouTubeStreamPlayStateChanged(playing: Boolean) {
        _youtubeStream.update { it.copy(isPlaying = playing) }
    }

    fun onYouTubeStreamProgress(posMs: Long, durMs: Long) {
        _youtubeStream.update { cur ->
            cur.copy(
                positionMs = posMs,
                durationMs = if (durMs > 0L) durMs else cur.durationMs
            )
        }
    }

    fun onYouTubeStreamError(message: String) {
        _youtubeStream.update { it.copy(error = message, isPlaying = false, isReady = false) }
        _statusBanner.value = message
    }

    fun consumeYouTubeStreamSeek() {
        _youtubeStream.update { it.copy(seekCommandMs = null) }
    }

    fun effectiveYouTubeStreamVolume(): Float {
        val state = _youtubeStream.value
        val bothMuted = state.vocalLevel <= 0.02f && state.instLevel <= 0.02f
        return if (bothMuted) 0f else (state.volume * _masterVolume.value).coerceIn(0f, 1f)
    }

    // --- Mixer Deck A & Deck B DSP Controls ---

    fun togglePlayPause(deckId: DeckId) {
        val flow = stateFlowFor(deckId)
        val cur = flow.value
        val nextPlaying = !cur.isPlaying
        if (cur.track?.sourceType == DeckSourceType.AUDIO_DSP) {
            audioEngine.setPlaying(deckId, nextPlaying)
        }
        flow.update { it.copy(isPlaying = nextPlaying) }
    }

    fun onCuePressed(deckId: DeckId) {
        val flow = stateFlowFor(deckId)
        val cur = flow.value
        if (!cur.isPlaying) {
            flow.update { it.copy(cueMs = cur.positionMs) }
        } else {
            if (cur.track?.sourceType == DeckSourceType.AUDIO_DSP) {
                audioEngine.setPlaying(deckId, false)
                audioEngine.seekMs(deckId, cur.cueMs)
            }
            flow.update {
                it.copy(isPlaying = false, positionMs = cur.cueMs)
            }
        }
    }

    fun triggerHotCue(deckId: DeckId, slotIndex: Int) {
        val flow = stateFlowFor(deckId)
        val cur = flow.value
        val existing = cur.hotCuesMs.getOrNull(slotIndex)
        if (existing == null) {
            val updated = cur.hotCuesMs.toMutableList().apply { set(slotIndex, cur.positionMs) }
            flow.update { it.copy(hotCuesMs = updated) }
        } else {
            seekTo(deckId, existing)
        }
    }

    fun clearHotCue(deckId: DeckId, slotIndex: Int) {
        val flow = stateFlowFor(deckId)
        val updated = flow.value.hotCuesMs.toMutableList().apply { set(slotIndex, null) }
        flow.update { it.copy(hotCuesMs = updated) }
    }

    fun seekTo(deckId: DeckId, positionMs: Long) {
        val flow = stateFlowFor(deckId)
        val cur = flow.value
        val clamped = positionMs.coerceIn(0L, cur.durationMs.coerceAtLeast(1L))
        if (cur.track?.sourceType == DeckSourceType.AUDIO_DSP) {
            audioEngine.seekMs(deckId, clamped)
            flow.update { it.copy(positionMs = clamped) }
        }
    }

    fun onJogScratchStart(deckId: DeckId) {
        val cur = stateFlowFor(deckId).value
        if (cur.track?.sourceType == DeckSourceType.AUDIO_DSP) {
            audioEngine.setScratch(deckId, scratching = true, velocity = 0f)
        }
    }

    fun onJogScratchDelta(deckId: DeckId, deltaAngleDeg: Float) {
        val flow = stateFlowFor(deckId)
        val cur = flow.value
        if (cur.track?.sourceType == DeckSourceType.AUDIO_DSP) {
            val velocity = (deltaAngleDeg * 0.28f).coerceIn(-4.5f, 4.5f)
            audioEngine.setScratch(deckId, scratching = true, velocity = velocity)
            flow.update { it.copy(platterAngleDeg = (it.platterAngleDeg + deltaAngleDeg + 360f) % 360f) }
        }
    }

    fun onJogScratchEnd(deckId: DeckId) {
        val cur = stateFlowFor(deckId).value
        if (cur.track?.sourceType == DeckSourceType.AUDIO_DSP) {
            audioEngine.setScratch(deckId, scratching = false, velocity = 0f)
        }
    }

    fun toggleAutoLoop(deckId: DeckId, beats: Int) {
        val flow = stateFlowFor(deckId)
        val cur = flow.value
        val track = cur.track ?: return
        if (track.sourceType != DeckSourceType.AUDIO_DSP) {
            _statusBanner.value = "Auto-Loop presisi tersedia untuk track audio DSP"
            return
        }
        val turningOn = !(cur.loopActive && cur.loopBeats == beats)
        if (turningOn) {
            val beatMs = (60_000.0 / track.bpm.coerceAtLeast(60f))
            val loopLenMs = (beatMs * beats).toLong()
            val startMs = cur.positionMs
            val endMs = (startMs + loopLenMs).coerceAtMost(cur.durationMs)
            audioEngine.setLoop(deckId, true, startMs, endMs)
            flow.update { it.copy(loopActive = true, loopBeats = beats) }
        } else {
            audioEngine.setLoop(deckId, false, 0L, 0L)
            flow.update { it.copy(loopActive = false) }
        }
    }

    fun syncBpmToOtherDeck(deckId: DeckId) {
        val targetFlow = stateFlowFor(deckId)
        val otherState = if (deckId == DeckId.DECK_A) _deckB.value else _deckA.value
        val myTrack = targetFlow.value.track ?: return
        val otherTrack = otherState.track ?: return
        val targetBpm = otherTrack.bpm * otherState.mixer.pitchRate
        val newRate = (targetBpm / myTrack.bpm).coerceIn(0.65f, 1.35f)
        updateMixer(deckId) { it.copy(pitchRate = newRate) }
    }

    fun updateMixer(deckId: DeckId, transform: (ChannelMixerParams) -> ChannelMixerParams) {
        val flow = stateFlowFor(deckId)
        val updatedParams = transform(flow.value.mixer)
        audioEngine.updateMixerParams(deckId, updatedParams)
        flow.update { cur ->
            val bpm = (cur.track?.bpm ?: 124f) * updatedParams.pitchRate
            cur.copy(mixer = updatedParams, effectiveBpm = bpm)
        }
    }

    fun toggleVocalKill(deckId: DeckId) {
        updateMixer(deckId) { p ->
            if (p.vocalLevel > 0.05f) p.copy(vocalLevel = 0f) else p.copy(vocalLevel = 1.0f)
        }
    }

    fun toggleAcapella(deckId: DeckId) {
        updateMixer(deckId) { p ->
            if (p.instLevel > 0.05f) p.copy(instLevel = 0f, vocalLevel = 1.15f)
            else p.copy(instLevel = 1.0f, vocalLevel = 1.0f)
        }
    }

    fun setCrossfader(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _crossfader.value = clamped
        audioEngine.setCrossfader(clamped)
    }

    fun setMasterVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _masterVolume.value = clamped
        audioEngine.setMasterVolume(clamped)
        youtubePlayer.setVolume(effectiveYouTubeStreamVolume())
    }

    private fun syncSystemAudioStemFx() {
        val yt = _youtubeStream.value
        youtubePlayer.setStemLevels(yt.vocalLevel, yt.instLevel)
        youtubePlayer.setVolume(effectiveYouTubeStreamVolume())
    }
}

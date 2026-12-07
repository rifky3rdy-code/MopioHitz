package com.example.audio

enum class DeckId {
    DECK_A,
    DECK_B
}

enum class DeckSourceType {
    AUDIO_DSP,
    YOUTUBE_STREAM
}

data class DeckTrack(
    val id: String,
    val title: String,
    val artist: String,
    val sourceType: DeckSourceType,
    val bpm: Float,
    val durationMs: Long,
    val youtubeVideoId: String? = null,
    val waveformPeaks: List<Float> = emptyList(),
    val isBuiltIn: Boolean = false
)

data class ChannelMixerParams(
    val volume: Float = 0.85f,       // 0f..1f
    val eqHigh: Float = 1.0f,        // 0f..2f (1f = 0dB)
    val eqMid: Float = 1.0f,         // 0f..2f
    val eqLow: Float = 1.0f,         // 0f..2f
    val vocalLevel: Float = 1.0f,    // 0f..1.5f (0f = Vocal Removed, 1f = Original, 1.5f = Boost)
    val instLevel: Float = 1.0f,     // 0f..1.5f (0f = Instruments Muted / Vocal Only)
    val pitchRate: Float = 1.0f,     // 0.75f..1.25f (or 0.5f..1.5f)
    val filterSweep: Float = 0.0f    // -1f (LPF) .. 0f (Off) .. +1f (HPF)
)

data class DeckUiState(
    val deckId: DeckId,
    val track: DeckTrack? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val loadProgress: Float = 0f,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val effectiveBpm: Float = 124f,
    val mixer: ChannelMixerParams = ChannelMixerParams(),
    val cueMs: Long = 0L,
    val hotCuesMs: List<Long?> = listOf(null, null, null, null),
    val loopActive: Boolean = false,
    val loopBeats: Int = 4,
    val vuLevel: Float = 0f,
    val platterAngleDeg: Float = 0f,
    val youtubeReady: Boolean = false,
    val youtubeError: String? = null,
    val youtubeSeekCommandMs: Long? = null,
    val youtubeDspActive: Boolean = false
)

data class YouTubeBookmark(
    val videoId: String,
    val title: String,
    val channel: String,
    val bpmHint: Float = 120f
)

data class YouTubeStreamUiState(
    val videoId: String? = null,
    val title: String = "",
    val isPlaying: Boolean = false,
    val isReady: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1.0f,
    val vocalLevel: Float = 1.0f,
    val instLevel: Float = 1.0f,
    val pitchRate: Float = 1.0f,
    val seekCommandMs: Long? = null,
    val error: String? = null,
    val dspActive: Boolean = false
)

enum class ConsoleTab {
    MIXER_DUAL,
    DECK_A_FOCUS,
    DECK_B_FOCUS,
    YOUTUBE_BROWSER,
    LIBRARY
}

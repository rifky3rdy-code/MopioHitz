package com.example.youtube

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Native Media3 ExoPlayer controller for GoTube & Floating Pop-Up video playback.
 * Completely eliminates Chromium WebView (no aw_browser_terminator renderer crashes)
 * and processes decoded stereo audio through [YouTubeStemAudioProcessor].
 */
@OptIn(UnstableApi::class)
class NativeYouTubePlayerController(
    private val appContext: Context,
    private val onReady: () -> Unit,
    private val onPlayStateChanged: (Boolean) -> Unit,
    private val onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val stemProcessor = YouTubeStemAudioProcessor()

    private var player: ExoPlayer? = null
    private var attachedTextureView: TextureView? = null
    private var currentVideoId: String? = null
    private var resolveJob: Job? = null
    private var pendingResumeMs: Long = 0L
    private var desiredPlaying: Boolean = false
    private var desiredVolume: Float = 1.0f
    private var desiredRate: Float = 1.0f

    private val streamCache = HashMap<String, YouTubePlayableStream>()

    private val progressTicker = object : Runnable {
        override fun run() {
            val p = player ?: return
            val pos = p.currentPosition.coerceAtLeast(0L)
            val dur = p.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
            onProgress(pos, dur)
            if (p.isPlaying) {
                mainHandler.postDelayed(this, 250L)
            }
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }

        val renderersFactory = object : DefaultRenderersFactory(appContext) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(stemProcessor))
                    .setEnableFloatOutput(false)
                    .build()
            }
        }.setEnableDecoderFallback(true)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exo = ExoPlayer.Builder(appContext, renderersFactory)
            .setAudioAttributes(audioAttrs, false)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        val dur = exo.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                        val pos = exo.currentPosition.coerceAtLeast(0L)
                        onProgress(pos, dur)
                        onReady()
                    }
                    Player.STATE_ENDED -> {
                        onPlayStateChanged(false)
                        mainHandler.removeCallbacks(progressTicker)
                    }
                    else -> Unit
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onPlayStateChanged(isPlaying)
                mainHandler.removeCallbacks(progressTicker)
                if (isPlaying) {
                    mainHandler.post(progressTicker)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                mainHandler.removeCallbacks(progressTicker)
                currentVideoId?.let { streamCache.remove(it) }
                val msg = when {
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Stream ditolak server YouTube, coba ketuk Muat Ulang"
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                        "Koneksi jaringan gagal saat memuat video"
                    else ->
                        "Gagal memutar stream native (${error.errorCodeName})"
                }
                onError(msg)
            }
        })

        attachedTextureView?.let { exo.setVideoTextureView(it) }
        exo.volume = desiredVolume
        exo.playbackParameters = PlaybackParameters(desiredRate)
        player = exo
        return exo
    }

    fun attachTextureView(textureView: TextureView) {
        if (attachedTextureView === textureView) {
            player?.setVideoTextureView(textureView)
            return
        }
        attachedTextureView?.let { old -> player?.clearVideoTextureView(old) }
        attachedTextureView = textureView
        player?.setVideoTextureView(textureView)
    }

    fun detachTextureView(textureView: TextureView) {
        if (attachedTextureView === textureView) {
            player?.clearVideoTextureView(textureView)
            attachedTextureView = null
        }
    }

    fun loadAndPlay(videoId: String, resumePositionMs: Long = 0L, forceRefresh: Boolean = false) {
        if (forceRefresh) {
            streamCache.remove(videoId)
        }
        val alreadyLoaded = currentVideoId == videoId && player != null && !forceRefresh
        if (alreadyLoaded) {
            setPlayWhenReady(true)
            return
        }

        currentVideoId = videoId
        pendingResumeMs = resumePositionMs.coerceAtLeast(0L)
        desiredPlaying = true

        resolveJob?.cancel()
        resolveJob = scope.launch {
            val cached = if (!forceRefresh) streamCache[videoId] else null
            val result = if (cached != null) {
                Result.success(cached)
            } else {
                OpenSourceYouTubeRepository.resolvePlayableStream(videoId)
            }

            if (currentVideoId != videoId) return@launch

            result.onSuccess { stream ->
                streamCache[videoId] = stream
                startExoPlayback(stream)
            }.onFailure { err ->
                onError(err.localizedMessage ?: "Tidak dapat mengambil stream langsung YouTube")
            }
        }
    }

    private fun startExoPlayback(stream: YouTubePlayableStream) {
        val exo = ensurePlayer()
        val ua = stream.userAgent
            ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"

        val dsFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)

        val mediaSource = when {
            stream.isHls -> {
                HlsMediaSource.Factory(dsFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(MediaItem.fromUri(stream.videoUrl))
            }
            !stream.audioUrl.isNullOrBlank() -> {
                val videoSrc = ProgressiveMediaSource.Factory(dsFactory)
                    .createMediaSource(MediaItem.fromUri(stream.videoUrl))
                val audioSrc = ProgressiveMediaSource.Factory(dsFactory)
                    .createMediaSource(MediaItem.fromUri(stream.audioUrl))
                MergingMediaSource(true, videoSrc, audioSrc)
            }
            else -> {
                ProgressiveMediaSource.Factory(dsFactory)
                    .createMediaSource(MediaItem.fromUri(stream.videoUrl))
            }
        }

        exo.setMediaSource(mediaSource)
        if (pendingResumeMs > 1500L) {
            exo.seekTo(pendingResumeMs)
            pendingResumeMs = 0L
        }
        exo.volume = desiredVolume
        exo.playbackParameters = PlaybackParameters(desiredRate)
        exo.playWhenReady = desiredPlaying
        exo.prepare()
    }

    fun setPlayWhenReady(play: Boolean) {
        desiredPlaying = play
        player?.playWhenReady = play
    }

    fun setVolume(vol01: Float) {
        val clamped = vol01.coerceIn(0f, 1f)
        desiredVolume = clamped
        player?.volume = clamped
    }

    fun setPlaybackRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        desiredRate = clamped
        player?.playbackParameters = PlaybackParameters(clamped)
    }

    fun setStemLevels(vocalLevel: Float, instLevel: Float) {
        stemProcessor.updateStemLevels(vocalLevel, instLevel)
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        pendingResumeMs = clamped
        player?.seekTo(clamped)
    }

    fun stopAndClear() {
        resolveJob?.cancel()
        mainHandler.removeCallbacks(progressTicker)
        currentVideoId = null
        desiredPlaying = false
        player?.stop()
        player?.clearMediaItems()
    }

    fun release() {
        resolveJob?.cancel()
        mainHandler.removeCallbacks(progressTicker)
        attachedTextureView?.let { player?.clearVideoTextureView(it) }
        attachedTextureView = null
        player?.release()
        player = null
    }
}

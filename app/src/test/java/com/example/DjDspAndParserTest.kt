package com.example

import com.example.audio.ChannelDspProcessor
import com.example.audio.ChannelMixerParams
import com.example.youtube.YouTubeUrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class DjDspAndParserTest {

    @Test
    fun `vocal kill attenuates center vocal while preserving bass and stereo instruments`() {
        val sampleRate = 44100
        val dsp = ChannelDspProcessor(sampleRate)
        val vocalCutParams = ChannelMixerParams(vocalLevel = 0f, instLevel = 1f)

        // 1. Feed center-panned 1000Hz vocal signal (L == R)
        var centerEnergy = 0.0
        for (i in 0 until 4000) {
            val s = sin(2.0 * PI * 1000.0 * i / sampleRate).toFloat()
            dsp.processSample(s, s, vocalCutParams, sampleRate)
            if (i > 1500) {
                centerEnergy += abs(dsp.outL) + abs(dsp.outR)
            }
        }
        val avgCenter = centerEnergy / 2500.0
        assertTrue("Center vocal should be strongly attenuated, got $avgCenter", avgCenter < 0.08)

        // 2. Feed center 80Hz bass kick (L == R, low frequency < 200Hz) -> must remain intact!
        dsp.reset()
        var bassEnergy = 0.0
        for (i in 0 until 4000) {
            val b = sin(2.0 * PI * 80.0 * i / sampleRate).toFloat()
            dsp.processSample(b, b, vocalCutParams, sampleRate)
            if (i > 1500) {
                bassEnergy += abs(dsp.outL) + abs(dsp.outR)
            }
        }
        val avgBass = bassEnergy / 2500.0
        assertTrue("Low bass should remain intact when vocal is cut, got $avgBass", avgBass > 0.70)

        // 3. Feed stereo side instrument at 1000Hz (L = +s, R = -s) -> must remain intact!
        dsp.reset()
        var sideEnergy = 0.0
        for (i in 0 until 4000) {
            val inst = sin(2.0 * PI * 1000.0 * i / sampleRate).toFloat()
            dsp.processSample(inst, -inst, vocalCutParams, sampleRate)
            if (i > 1500) {
                sideEnergy += abs(dsp.outL) + abs(dsp.outR)
            }
        }
        val avgSide = sideEnergy / 2500.0
        assertTrue("Stereo instruments should remain full when vocal is cut, got $avgSide", avgSide > 0.90)
    }

    @Test
    fun `youtube url parser extracts ids from all formats`() {
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://youtu.be/dQw4w9WgXcQ?t=12"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://m.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("dQw4w9WgXcQ"))
        assertNull(YouTubeUrlParser.extractVideoId("not a video"))
    }

    @Test
    fun `native stream selector prefers hls then muxed mp4 then paired adaptive streams`() {
        val hlsSelected = com.example.youtube.selectBestPlayableStream(
            videoId = "abc12345678",
            hlsUrl = "https://manifest.example.com/playlist.m3u8",
            candidates = listOf(
                com.example.youtube.StreamFormatCandidate(
                    url = "https://cdn.example.com/muxed.mp4",
                    mimeType = "video/mp4",
                    hasVideo = true,
                    hasAudio = true,
                    width = 360,
                    bitrate = 500_000
                )
            )
        )
        assertTrue(hlsSelected?.isHls == true)
        assertEquals("https://manifest.example.com/playlist.m3u8", hlsSelected?.videoUrl)

        val muxedSelected = com.example.youtube.selectBestPlayableStream(
            videoId = "abc12345678",
            hlsUrl = null,
            candidates = listOf(
                com.example.youtube.StreamFormatCandidate(
                    url = "https://cdn.example.com/video_only.mp4",
                    mimeType = "video/mp4",
                    hasVideo = true,
                    hasAudio = false,
                    width = 720,
                    bitrate = 1_800_000
                ),
                com.example.youtube.StreamFormatCandidate(
                    url = "https://cdn.example.com/muxed.mp4",
                    mimeType = "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
                    hasVideo = true,
                    hasAudio = true,
                    width = 360,
                    bitrate = 600_000
                )
            )
        )
        assertTrue(muxedSelected?.isHls == false)
        assertEquals("https://cdn.example.com/muxed.mp4", muxedSelected?.videoUrl)
        assertNull(muxedSelected?.audioUrl)

        val pairedSelected = com.example.youtube.selectBestPlayableStream(
            videoId = "abc12345678",
            hlsUrl = null,
            candidates = listOf(
                com.example.youtube.StreamFormatCandidate(
                    url = "https://cdn.example.com/v_720.mp4",
                    mimeType = "video/mp4",
                    hasVideo = true,
                    hasAudio = false,
                    width = 720,
                    bitrate = 1_500_000
                ),
                com.example.youtube.StreamFormatCandidate(
                    url = "https://cdn.example.com/a_128.m4a",
                    mimeType = "audio/mp4",
                    hasVideo = false,
                    hasAudio = true,
                    width = 0,
                    bitrate = 128_000
                )
            )
        )
        assertEquals("https://cdn.example.com/v_720.mp4", pairedSelected?.videoUrl)
        assertEquals("https://cdn.example.com/a_128.m4a", pairedSelected?.audioUrl)
    }
}

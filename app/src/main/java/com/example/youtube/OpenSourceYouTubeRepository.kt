package com.example.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class YouTubeSearchResult(
    val videoId: String,
    val title: String,
    val channel: String,
    val durationText: String,
    val viewsText: String,
    val thumbnailUrl: String
)

data class YouTubePlayableStream(
    val videoId: String,
    val videoUrl: String,
    val audioUrl: String? = null,
    val isHls: Boolean = false,
    val userAgent: String? = null,
    val title: String? = null,
    val durationMs: Long = 0L
)

internal data class StreamFormatCandidate(
    val url: String,
    val mimeType: String,
    val hasVideo: Boolean,
    val hasAudio: Boolean,
    val width: Int = 0,
    val bitrate: Int = 0
)

internal fun selectBestPlayableStream(
    videoId: String,
    hlsUrl: String?,
    candidates: List<StreamFormatCandidate>,
    userAgent: String? = null,
    title: String? = null,
    durationMs: Long = 0L
): YouTubePlayableStream? {
    val cleanHls = hlsUrl?.trim().orEmpty()
    if (cleanHls.startsWith("http")) {
        return YouTubePlayableStream(
            videoId = videoId,
            videoUrl = cleanHls,
            audioUrl = null,
            isHls = true,
            userAgent = userAgent,
            title = title,
            durationMs = durationMs
        )
    }

    // 1. Prefer muxed MP4 stream (contains both video & audio cleanly without MergingMediaSource latency)
    val muxedMp4 = candidates
        .filter { it.url.startsWith("http") && it.hasVideo && it.hasAudio }
        .sortedWith(
            compareByDescending<StreamFormatCandidate> {
                it.mimeType.contains("mp4", ignoreCase = true)
            }.thenByDescending { it.width in 360..720 }
                .thenByDescending { it.bitrate }
        )
        .firstOrNull()

    if (muxedMp4 != null) {
        return YouTubePlayableStream(
            videoId = videoId,
            videoUrl = muxedMp4.url,
            audioUrl = null,
            isHls = false,
            userAgent = userAgent,
            title = title,
            durationMs = durationMs
        )
    }

    // 2. Pair adaptive video + adaptive audio stream (favor H.264/MP4 + M4A/MP4 audio for hardware codec compat)
    val bestVideo = candidates
        .filter { it.url.startsWith("http") && it.hasVideo && !it.hasAudio }
        .sortedWith(
            compareByDescending<StreamFormatCandidate> {
                it.mimeType.contains("mp4", ignoreCase = true) ||
                    it.mimeType.contains("avc", ignoreCase = true)
            }.thenByDescending { it.width in 360..720 }
                .thenByDescending { it.bitrate }
        )
        .firstOrNull()

    val bestAudio = candidates
        .filter { it.url.startsWith("http") && !it.hasVideo && it.hasAudio }
        .sortedWith(
            compareByDescending<StreamFormatCandidate> {
                it.mimeType.contains("mp4", ignoreCase = true) ||
                    it.mimeType.contains("m4a", ignoreCase = true)
            }.thenByDescending { it.bitrate }
        )
        .firstOrNull()

    if (bestVideo != null && bestAudio != null) {
        return YouTubePlayableStream(
            videoId = videoId,
            videoUrl = bestVideo.url,
            audioUrl = bestAudio.url,
            isHls = false,
            userAgent = userAgent,
            title = title,
            durationMs = durationMs
        )
    }

    // 3. Last resort: audio-only stream if video-only unavailable
    if (bestAudio != null) {
        return YouTubePlayableStream(
            videoId = videoId,
            videoUrl = bestAudio.url,
            audioUrl = null,
            isHls = false,
            userAgent = userAgent,
            title = title,
            durationMs = durationMs
        )
    }

    return null
}

/**
 * Open-source style YouTube client data source (like GoTube / NewPipe / Piped)
 * using YouTube InnerTube JSON API with public Piped API fallback.
 * Fetches structured video feeds and direct media streams natively with zero WebView.
 */
object OpenSourceYouTubeRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private const val INNERTUBE_SEARCH_URL = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val INNERTUBE_BROWSE_URL = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val INNERTUBE_PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"

    private val pipedMirrors = listOf(
        "https://pipedapi.kavin.rocks",
        "https://api.piped.private.coffee",
        "https://pipedapi.tokhmi.xyz",
        "https://pipedapi.moomoo.me"
    )

    suspend fun resolvePlayableStream(videoId: String): Result<YouTubePlayableStream> = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("ID video kosong"))
        }

        // 1. Try InnerTube ANDROID_VR (direct unencrypted MP4 / adaptive formats)
        val vrRes = runCatching { queryInnerTubePlayerVr(cleanId) }
        vrRes.getOrNull()?.let { return@withContext Result.success(it) }

        // 2. Try InnerTube IOS (HLS manifest + direct streams)
        val iosRes = runCatching { queryInnerTubePlayerIos(cleanId) }
        iosRes.getOrNull()?.let { return@withContext Result.success(it) }

        // 3. Try open-source Piped API mirrors (/streams/{videoId})
        for (mirror in pipedMirrors) {
            val pipedRes = runCatching { queryPipedStream(mirror, cleanId) }
            pipedRes.getOrNull()?.let { return@withContext Result.success(it) }
        }

        // 4. Fallback InnerTube ANDROID / TVHTML5_SIMPLY_EMBEDDED_PLAYER
        val androidRes = runCatching { queryInnerTubePlayerAndroid(cleanId) }
        androidRes.getOrNull()?.let { return@withContext Result.success(it) }

        Result.failure(
            vrRes.exceptionOrNull()
                ?: iosRes.exceptionOrNull()
                ?: androidRes.exceptionOrNull()
                ?: IllegalStateException("Stream video langsung tidak tersedia")
        )
    }

    suspend fun search(query: String): Result<List<YouTubeSearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext fetchTrendingMusic()

        // 1. Try YouTube InnerTube JSON API directly
        val innerTubeRes = runCatching { queryInnerTubeSearch(trimmed) }
        val list = innerTubeRes.getOrNull()
        if (!list.isNullOrEmpty()) {
            return@withContext Result.success(list)
        }

        // 2. Fallback to open-source Piped API mirrors
        for (mirror in pipedMirrors) {
            val pipedRes = runCatching { queryPipedSearch(mirror, trimmed) }
            val pList = pipedRes.getOrNull()
            if (!pList.isNullOrEmpty()) {
                return@withContext Result.success(pList)
            }
        }

        Result.failure(
            innerTubeRes.exceptionOrNull() ?: IllegalStateException("Tidak dapat memuat hasil YouTube")
        )
    }

    suspend fun fetchTrendingMusic(): Result<List<YouTubeSearchResult>> = withContext(Dispatchers.IO) {
        val innerTubeRes = runCatching { queryInnerTubeMusicTrending() }
        val list = innerTubeRes.getOrNull()
        if (!list.isNullOrEmpty()) {
            return@withContext Result.success(list)
        }

        // Fallback search for popular DJ / music streams if browse returns empty
        val fallbackSearch = runCatching { queryInnerTubeSearch("DJ remix full bass music video") }
        val sList = fallbackSearch.getOrNull()
        if (!sList.isNullOrEmpty()) {
            return@withContext Result.success(sList)
        }

        for (mirror in pipedMirrors) {
            val pipedRes = runCatching { queryPipedTrending(mirror) }
            val pList = pipedRes.getOrNull()
            if (!pList.isNullOrEmpty()) {
                return@withContext Result.success(pList)
            }
        }

        Result.failure(
            innerTubeRes.exceptionOrNull() ?: IllegalStateException("Gagal memuat feed YouTube")
        )
    }

    private fun buildWebContext(): JSONObject = JSONObject().apply {
        put(
            "client",
            JSONObject().apply {
                put("clientName", "WEB")
                put("clientVersion", "2.20241126.01.00")
                put("hl", "id")
                put("gl", "ID")
            }
        )
    }

    private fun queryInnerTubeSearch(query: String): List<YouTubeSearchResult> {
        val payload = JSONObject().apply {
            put("context", buildWebContext())
            put("query", query)
            // Filter to videos only ("EgIQAQ==")
            put("params", "EgIQAQ%3D%3D")
        }
        val req = Request.Builder()
            .url(INNERTUBE_SEARCH_URL)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
            .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            val root = JSONObject(body)
            val collected = LinkedHashMap<String, YouTubeSearchResult>()
            collectVideoRenderers(root, collected)
            return collected.values.toList()
        }
    }

    private fun queryInnerTubeMusicTrending(): List<YouTubeSearchResult> {
        val payload = JSONObject().apply {
            put("context", buildWebContext())
            put("browseId", "FEtrending")
            put("params", "4gINGgt5dG1hX2NoYXJ0cw%3D%3D")
        }
        val req = Request.Builder()
            .url(INNERTUBE_BROWSE_URL)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
            .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            val root = JSONObject(body)
            val collected = LinkedHashMap<String, YouTubeSearchResult>()
            collectVideoRenderers(root, collected)
            return collected.values.toList()
        }
    }

    private fun collectVideoRenderers(
        node: Any?,
        out: MutableMap<String, YouTubeSearchResult>
    ) {
        if (out.size >= 30) return
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                    ?: node.optJSONObject("compactVideoRenderer")
                    ?: node.optJSONObject("gridVideoRenderer")
                if (renderer != null) {
                    parseVideoRenderer(renderer)?.let { item ->
                        out.putIfAbsent(item.videoId, item)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == "videoRenderer" || k == "compactVideoRenderer" || k == "gridVideoRenderer") continue
                    collectVideoRenderers(node.opt(k), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderers(node.opt(i), out)
                }
            }
        }
    }

    internal fun parseVideoRenderer(obj: JSONObject): YouTubeSearchResult? {
        val videoId = obj.optString("videoId").trim()
        if (videoId.length != 11) return null

        val title = extractText(obj.optJSONObject("title")).ifBlank { return null }
        val channel = extractText(obj.optJSONObject("ownerText"))
            .ifBlank { extractText(obj.optJSONObject("longBylineText")) }
            .ifBlank { extractText(obj.optJSONObject("shortBylineText")) }
            .ifBlank { "YouTube Channel" }

        val duration = extractText(obj.optJSONObject("lengthText"))
            .ifBlank { "LIVE" }

        val views = extractText(obj.optJSONObject("shortViewCountText"))
            .ifBlank { extractText(obj.optJSONObject("viewCountText")) }
            .ifBlank { "" }

        val thumbs = obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumbUrl = if (thumbs != null && thumbs.length() > 0) {
            thumbs.getJSONObject(thumbs.length() - 1).optString("url")
                .ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
        } else {
            "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        }

        return YouTubeSearchResult(
            videoId = videoId,
            title = title,
            channel = channel,
            durationText = duration,
            viewsText = views,
            thumbnailUrl = thumbUrl
        )
    }

    private fun extractText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun queryPipedSearch(baseUrl: String, query: String): List<YouTubeSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("$baseUrl/search?q=$encoded&filter=videos")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = JSONObject(resp.body?.string().orEmpty())
            val items = root.optJSONArray("items") ?: return emptyList()
            return parsePipedItems(items)
        }
    }

    private fun queryPipedTrending(baseUrl: String): List<YouTubeSearchResult> {
        val req = Request.Builder()
            .url("$baseUrl/trending?region=ID")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val items = JSONArray(resp.body?.string().orEmpty())
            return parsePipedItems(items)
        }
    }

    private fun parsePipedItems(items: JSONArray): List<YouTubeSearchResult> {
        val out = ArrayList<YouTubeSearchResult>(items.length())
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val url = obj.optString("url")
            val vid = YouTubeUrlParser.extractVideoId("https://youtube.com$url") ?: continue
            val title = obj.optString("title").ifBlank { continue }
            val uploader = obj.optString("uploaderName").ifBlank { "YouTube" }
            val durSec = obj.optLong("duration", -1L)
            val durText = if (durSec <= 0L) "LIVE" else {
                val m = durSec / 60L
                val s = durSec % 60L
                "%02d:%02d".format(m, s)
            }
            val views = obj.optLong("views", -1L)
            val viewsText = when {
                views >= 1_000_000 -> "${views / 1_000_000}M x"
                views >= 1_000 -> "${views / 1_000}K x"
                views > 0 -> "$views x"
                else -> ""
            }
            val thumb = obj.optString("thumbnail").ifBlank {
                "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
            }
            out.add(
                YouTubeSearchResult(
                    videoId = vid,
                    title = title,
                    channel = uploader,
                    durationText = durText,
                    viewsText = viewsText,
                    thumbnailUrl = thumb
                )
            )
        }
        return out
    }

    private fun queryInnerTubePlayerVr(videoId: String): YouTubePlayableStream {
        val ua = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        val clientObj = JSONObject().apply {
            put("clientName", "ANDROID_VR")
            put("clientVersion", "1.60.19")
            put("deviceMake", "Oculus")
            put("deviceModel", "Quest 3")
            put("osName", "Android")
            put("osVersion", "12L")
            put("androidSdkVersion", 32)
            put("hl", "id")
            put("gl", "ID")
        }
        return executeInnerTubePlayer(videoId, clientObj, ua)
    }

    private fun queryInnerTubePlayerIos(videoId: String): YouTubePlayableStream {
        val ua = "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)"
        val clientObj = JSONObject().apply {
            put("clientName", "IOS")
            put("clientVersion", "19.45.4")
            put("deviceMake", "Apple")
            put("deviceModel", "iPhone16,2")
            put("osName", "iPhone")
            put("osVersion", "18.1.0")
            put("hl", "id")
            put("gl", "ID")
        }
        return executeInnerTubePlayer(videoId, clientObj, ua)
    }

    private fun queryInnerTubePlayerAndroid(videoId: String): YouTubePlayableStream {
        val ua = "com.google.android.youtube/19.44.38 (Linux; U; Android 14) gzip"
        val clientObj = JSONObject().apply {
            put("clientName", "ANDROID")
            put("clientVersion", "19.44.38")
            put("androidSdkVersion", 34)
            put("osName", "Android")
            put("osVersion", "14")
            put("hl", "id")
            put("gl", "ID")
        }
        return executeInnerTubePlayer(videoId, clientObj, ua)
    }

    private fun executeInnerTubePlayer(
        videoId: String,
        clientObj: JSONObject,
        userAgent: String
    ): YouTubePlayableStream {
        val payload = JSONObject().apply {
            put("context", JSONObject().put("client", clientObj))
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val req = Request.Builder()
            .url(INNERTUBE_PLAYER_URL)
            .header("User-Agent", userAgent)
            .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = JSONObject(resp.body?.string().orEmpty())
            val status = root.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
            if (status.isNotEmpty() && status != "OK" && status != "LIVE_STREAM_OFFLINE") {
                val reason = root.optJSONObject("playabilityStatus")?.optString("reason").orEmpty()
                error(reason.ifBlank { "Video status: $status" })
            }

            val details = root.optJSONObject("videoDetails")
            val title = details?.optString("title")?.takeIf { it.isNotBlank() }
            val durSec = details?.optString("lengthSeconds")?.toLongOrNull() ?: 0L

            val streaming = root.optJSONObject("streamingData")
                ?: error("streamingData tidak ditemukan")
            val hlsUrl = streaming.optString("hlsManifestUrl").takeIf { it.startsWith("http") }

            val candidates = ArrayList<StreamFormatCandidate>()
            fun collectFormats(arr: JSONArray?) {
                if (arr == null) return
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val directUrl = f.optString("url")
                    if (!directUrl.startsWith("http")) continue
                    val mime = f.optString("mimeType")
                    val hasVideo = f.has("width") || mime.startsWith("video/", ignoreCase = true)
                    val hasAudio = mime.startsWith("audio/", ignoreCase = true) ||
                        f.has("audioQuality") ||
                        f.has("audioSampleRate") ||
                        mime.contains("mp4a", ignoreCase = true)
                    candidates.add(
                        StreamFormatCandidate(
                            url = directUrl,
                            mimeType = mime,
                            hasVideo = hasVideo,
                            hasAudio = hasAudio,
                            width = f.optInt("width", 0),
                            bitrate = f.optInt("bitrate", 0)
                        )
                    )
                }
            }
            collectFormats(streaming.optJSONArray("formats"))
            collectFormats(streaming.optJSONArray("adaptiveFormats"))

            return selectBestPlayableStream(
                videoId = videoId,
                hlsUrl = hlsUrl,
                candidates = candidates,
                userAgent = userAgent,
                title = title,
                durationMs = durSec * 1000L
            ) ?: error("Tidak ada format stream langsung")
        }
    }

    private fun queryPipedStream(baseUrl: String, videoId: String): YouTubePlayableStream {
        val req = Request.Builder()
            .url("$baseUrl/streams/$videoId")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = JSONObject(resp.body?.string().orEmpty())
            val title = root.optString("title").takeIf { it.isNotBlank() }
            val durSec = root.optLong("duration", 0L).coerceAtLeast(0L)
            val hls = root.optString("hls").takeIf { it.startsWith("http") }

            val candidates = ArrayList<StreamFormatCandidate>()
            val videos = root.optJSONArray("videoStreams")
            if (videos != null) {
                for (i in 0 until videos.length()) {
                    val v = videos.optJSONObject(i) ?: continue
                    val url = v.optString("url")
                    if (!url.startsWith("http")) continue
                    val videoOnly = v.optBoolean("videoOnly", true)
                    candidates.add(
                        StreamFormatCandidate(
                            url = url,
                            mimeType = v.optString("mimeType"),
                            hasVideo = true,
                            hasAudio = !videoOnly,
                            width = v.optInt("width", 0),
                            bitrate = v.optInt("bitrate", 0)
                        )
                    )
                }
            }
            val audios = root.optJSONArray("audioStreams")
            if (audios != null) {
                for (i in 0 until audios.length()) {
                    val a = audios.optJSONObject(i) ?: continue
                    val url = a.optString("url")
                    if (!url.startsWith("http")) continue
                    candidates.add(
                        StreamFormatCandidate(
                            url = url,
                            mimeType = a.optString("mimeType"),
                            hasVideo = false,
                            hasAudio = true,
                            width = 0,
                            bitrate = a.optInt("bitrate", 0)
                        )
                    )
                }
            }

            return selectBestPlayableStream(
                videoId = videoId,
                hlsUrl = hls,
                candidates = candidates,
                userAgent = null,
                title = title,
                durationMs = durSec * 1000L
            ) ?: error("Piped tidak menyediakan stream")
        }
    }
}

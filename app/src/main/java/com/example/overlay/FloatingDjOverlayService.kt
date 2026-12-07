package com.example.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.YouTubeStreamUiState
import com.example.dj.DjSessionManager
import com.example.youtube.YouTubeUrlParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Streamlined Floating Pop-Up Overlay ("Tampil di atas aplikasi lain") showing ONLY:
 * 1. Draggable header with Play/Pause, Minimize to Bubble, Full App, and Close
 * 2. Prominent 16:9 Video & YouTube Streaming Screen (with quick link loader if empty)
 * 3. Dedicated VOCAL & INSTRUMEN audio controls (sliders + instant No Vocal / Only Vocal toggles)
 */
class FloatingDjOverlayService : Service() {

    companion object {
        const val ACTION_START = "com.example.overlay.START"
        const val ACTION_STOP = "com.example.overlay.STOP"
        private const val CHANNEL_ID = "mopio_dj_playback"
        private const val NOTIF_ID = 3501

        fun startOverlay(context: Context) {
            val intent = Intent(context, FloatingDjOverlayService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopOverlay(context: Context) {
            val intent = Intent(context, FloatingDjOverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var session: DjSessionManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootContainer: FrameLayout? = null
    private var expandedCard: LinearLayout? = null
    private var collapsedBubble: FrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    // UI References
    private lateinit var playPauseHeaderBtn: Button
    private lateinit var sizeToggleBtn: Button
    private lateinit var ytViewportFrame: FrameLayout
    private var ytTextureView: TextureView? = null
    private lateinit var ytEmptyOverlay: LinearLayout
    private lateinit var ytEmptyTitleTv: TextView
    private lateinit var ytEmptySubTv: TextView
    private lateinit var ytRetryBtn: Button
    private lateinit var ytStatusBadgeTv: TextView
    private lateinit var ytUrlBarRow: LinearLayout
    private lateinit var ytUrlEditText: EditText

    private lateinit var vocalSeek: SeekBar
    private lateinit var instSeek: SeekBar
    private lateinit var vocalPctTv: TextView
    private lateinit var instPctTv: TextView
    private lateinit var noVocalBtn: Button
    private lateinit var onlyVocalBtn: Button
    private lateinit var sizeLabelTv: TextView

    private var currentCardWidthPx = 0
    private var lastCompactWidthPx = 0
    private var isDraggingVocal = false
    private var isDraggingInst = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        session = DjSessionManager.getInstance(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            session.setPopupActive(false)
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat()
        if (rootContainer == null) {
            createOverlayView()
            observeSessionState()
        }
        session.setPopupActive(true)
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        session.setPopupActive(false)
        serviceScope.cancel()
        detachOverlayTextureView()
        rootContainer?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        rootContainer = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (rootContainer != null && currentCardWidthPx > 0) {
            applyCardWidth(currentCardWidthPx)
        }
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.popup_notif_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.popup_notif_text)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingDjOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(getString(R.string.popup_notif_title))
            .setContentText(getString(R.string.popup_notif_text))
            .setContentIntent(openAppIntent)
            .addAction(0, "Tutup Pop-Up", stopIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun setOverlayFocusable(focusable: Boolean) {
        val lp = layoutParams ?: return
        if (focusable) {
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        runCatching { windowManager.updateViewLayout(rootContainer, lp) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createOverlayView() {
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(64)
        }
        layoutParams = params

        val root = FrameLayout(this)

        // 1. Collapsed Mopio Floating Bubble
        val bubbleSize = dp(56)
        val bubble = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(bubbleSize, bubbleSize)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#EE10131C"))
                setStroke(dp(2), Color.parseColor("#F4B400"))
            }
            visibility = View.GONE
        }
        val bubbleLogo = ImageView(this).apply {
            setImageResource(R.drawable.mopio_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            val pad = dp(4)
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            clipToOutline = true
        }
        bubble.addView(bubbleLogo)
        attachDragTouch(bubble, onTap = { toggleExpand(true) })

        // 2. Expanded Pop-Up: Adjustable Video & YouTube Screen (up to max screen width) + Vocal & Instrument Controls
        val (screenW, screenH) = getScreenSizePx()
        val initialW = dp(312).coerceIn(dp(260).coerceAtMost(screenW), screenW)
        currentCardWidthPx = initialW
        lastCompactWidthPx = initialW
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(initialW, FrameLayout.LayoutParams.WRAP_CONTENT)
            setPadding(dp(8), dp(7), dp(8), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#F40D1018"))
                setStroke(dp(2), Color.parseColor("#F4B400"))
            }
        }

        // Minimal Draggable Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        val headerLogo = ImageView(this).apply {
            setImageResource(R.drawable.mopio_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        }
        val titleTv = TextView(this).apply {
            text = "MOPIO TUBE"
            setTextColor(Color.parseColor("#F4B400"))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(6), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        playPauseHeaderBtn = makeHeaderActionBtn("▶", "#00E5FF", "#080A0F", widthDp = 28) {
            session.toggleYouTubePlayPause()
        }
        val linkToggleBtn = makeHeaderActionBtn("URL", "#272E40", "#F4B400", widthDp = 30) {
            val showing = ytUrlBarRow.visibility == View.VISIBLE
            if (showing) {
                ytUrlBarRow.visibility = View.GONE
                setOverlayFocusable(false)
            } else {
                ytUrlBarRow.visibility = View.VISIBLE
                setOverlayFocusable(true)
                ytUrlEditText.requestFocus()
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(ytUrlEditText, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        sizeToggleBtn = makeHeaderActionBtn("⛶", "#272E40", "#00E5FF", widthDp = 26) {
            toggleFullWidthPopup()
        }
        val minimizeBtn = makeHeaderActionBtn("—", "#272E40", "#F4F6FA", widthDp = 24) {
            setOverlayFocusable(false)
            toggleExpand(false)
        }
        val openFullBtn = makeHeaderActionBtn("↗", "#00E5FF", "#080A0F", widthDp = 24) {
            setOverlayFocusable(false)
            val openIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(openIntent)
        }
        val closeBtn = makeHeaderActionBtn("✕", "#FF3B5C", "#FFFFFF", widthDp = 24) {
            setOverlayFocusable(false)
            stopSelf()
        }

        header.addView(headerLogo)
        header.addView(titleTv)
        header.addView(playPauseHeaderBtn)
        header.addView(linkToggleBtn)
        header.addView(sizeToggleBtn)
        header.addView(minimizeBtn)
        header.addView(openFullBtn)
        header.addView(closeBtn)
        attachDragTouch(header, onTap = null)
        card.addView(header)

        // Optional collapsible URL Paste Bar
        ytUrlBarRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
            visibility = View.GONE
        }
        ytUrlEditText = EditText(this).apply {
            hint = "Tempel link / ID YouTube…"
            setHintTextColor(Color.parseColor("#626B80"))
            setTextColor(Color.WHITE)
            textSize = 11f
            isSingleLine = true
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(Color.parseColor("#080A0F"))
                setStroke(dp(1), Color.parseColor("#353F57"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f)
            setOnFocusChangeListener { _, hasFocus -> setOverlayFocusable(hasFocus) }
        }
        val goUrlBtn = makePillBtn("PUTAR", "#F4B400", "#080A0F") {
            loadUrlFromPopupInput()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(32)).apply { marginStart = dp(5) }
        }
        ytUrlBarRow.addView(ytUrlEditText)
        ytUrlBarRow.addView(goUrlBtn)
        card.addView(ytUrlBarRow)

        // Prominent 16:9 Video & YouTube Screen (scales proportionally up to max screen width)
        val initialVideoH = computeVideoHeightPx(initialW, screenH)
        ytViewportFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                initialVideoH
            )
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.BLACK)
                setStroke(dp(1), Color.parseColor("#2A3245"))
            }
            clipToOutline = true
        }

        // Quick Start Prompt / Renderer Recovery Overlay
        ytEmptyOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0A0D14"))
        }
        ytEmptyTitleTv = TextView(this).apply {
            text = "LAYAR VIDEO YOUTUBE"
            setTextColor(Color.parseColor("#F4B400"))
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        ytEmptySubTv = TextView(this).apply {
            text = "Pilih stream atau ketuk URL di atas untuk memutar video:"
            setTextColor(Color.parseColor("#9BA4B8"))
            textSize = 10f
            gravity = Gravity.CENTER
            setPadding(0, dp(3), 0, dp(8))
        }
        ytEmptyOverlay.addView(ytEmptyTitleTv)
        ytEmptyOverlay.addView(ytEmptySubTv)

        ytRetryBtn = makePillBtn("MUAT ULANG VIDEO", "#F4B400", "#080A0F") {
            session.retryYouTubeStream()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(160), dp(30)).apply {
                bottomMargin = dp(6)
            }
            visibility = View.GONE
        }
        ytEmptyOverlay.addView(ytRetryBtn)

        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        session.youtubeBookmarks.value.take(2).forEachIndexed { index, bm ->
            val btn = makePillBtn(
                label = bm.title.take(15),
                bgHex = if (index == 0) "#00E5FF" else "#F4B400",
                fgHex = "#080A0F"
            ) {
                session.playYouTubeVideo(bm.videoId, bm.title)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                    if (index > 0) marginStart = dp(6)
                }
            }
            quickRow.addView(btn)
        }
        ytEmptyOverlay.addView(quickRow)
        ytViewportFrame.addView(ytEmptyOverlay)

        // Subtle Stream Title Pill inside video corner
        ytStatusBadgeTv = TextView(this).apply {
            text = "YT"
            setTextColor(Color.parseColor("#F4B400"))
            textSize = 9.5f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            background = GradientDrawable().apply {
                cornerRadius = dp(5).toFloat()
                setColor(Color.parseColor("#AA080A0F"))
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(dp(6), dp(6), 0, 0)
            }
            visibility = View.GONE
        }
        ytViewportFrame.addView(ytStatusBadgeTv)

        card.addView(ytViewportFrame)

        // Strictly Vocal & Instrument Controls right below the Video Screen
        val stemsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(7)
            }
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#161B26"))
                setStroke(dp(1), Color.parseColor("#2A3245"))
            }
        }

        // Vocal Row: Label + % + Instant NO VOCAL Toggle + Slider
        val vocHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        vocHeader.addView(makeLabel("VOKAL", "#C77DFF", 1f))
        vocalPctTv = makeLabel("100%", "#F4F6FA", 0f).apply {
            setPadding(0, 0, dp(6), 0)
        }
        noVocalBtn = makeToggleChip("NO VOCAL", "#232938", "#C77DFF") {
            session.toggleYouTubeVocalKill()
        }
        vocHeader.addView(vocalPctTv)
        vocHeader.addView(noVocalBtn)
        stemsBox.addView(vocHeader)

        vocalSeek = makeStyledSeekBar(150, "#C77DFF").apply {
            progress = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val v = p / 100f
                        session.updateYouTubeVocal(v)
                        vocalPctTv.text = "${p}%"
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { isDraggingVocal = true }
                override fun onStopTrackingTouch(sb: SeekBar?) { isDraggingVocal = false }
            })
        }
        stemsBox.addView(vocalSeek)

        // Instrument Row: Label + % + Instant VOCAL ONLY Toggle + Slider
        val instHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        instHeader.addView(makeLabel("INSTRUMEN", "#06D6A0", 1f))
        instPctTv = makeLabel("100%", "#F4F6FA", 0f).apply {
            setPadding(0, 0, dp(6), 0)
        }
        onlyVocalBtn = makeToggleChip("VOCAL ONLY", "#232938", "#06D6A0") {
            session.toggleYouTubeAcapella()
        }
        instHeader.addView(instPctTv)
        instHeader.addView(onlyVocalBtn)
        stemsBox.addView(instHeader)

        instSeek = makeStyledSeekBar(150, "#06D6A0").apply {
            progress = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val v = p / 100f
                        session.updateYouTubeInst(v)
                        instPctTv.text = "${p}%"
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { isDraggingInst = true }
                override fun onStopTrackingTouch(sb: SeekBar?) { isDraggingInst = false }
            })
        }
        stemsBox.addView(instSeek)

        card.addView(stemsBox)

        // Bottom Width Adjustment Strip with Draggable Corner Grip (up to 100% screen width)
        val resizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5)
            }
        }
        sizeLabelTv = TextView(this).apply {
            text = "UKURAN LAYAR: ${((initialW * 100f) / screenW.coerceAtLeast(1)).roundToInt()}%"
            setTextColor(Color.parseColor("#9BA4B8"))
            textSize = 9.5f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val resizeHandle = TextView(this).apply {
            text = "⤢ GESER / LEBAR ◢"
            setTextColor(Color.parseColor("#F4B400"))
            textSize = 9.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(Color.parseColor("#1D2332"))
                setStroke(dp(1), Color.parseColor("#F4B400"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(26)
            )
        }
        attachResizeTouch(resizeHandle)
        resizeRow.addView(sizeLabelTv)
        resizeRow.addView(resizeHandle)
        card.addView(resizeRow)

        expandedCard = card
        collapsedBubble = bubble
        root.addView(card)
        root.addView(bubble)
        rootContainer = root

        windowManager.addView(root, params)
    }

    private fun loadUrlFromPopupInput() {
        val raw = ytUrlEditText.text?.toString().orEmpty()
        val vid = YouTubeUrlParser.extractVideoId(raw)
        if (vid != null) {
            session.playYouTubeVideo(vid, "YT: $vid")
            ytUrlEditText.setText("")
            ytUrlBarRow.visibility = View.GONE
            setOverlayFocusable(false)
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(ytUrlEditText.windowToken, 0)
        } else {
            Toast.makeText(this, "Link atau ID YouTube tidak valid", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleExpand(expand: Boolean) {
        expandedCard?.visibility = if (expand) View.VISIBLE else View.GONE
        collapsedBubble?.visibility = if (expand) View.GONE else View.VISIBLE
        layoutParams?.let { lp ->
            runCatching { windowManager.updateViewLayout(rootContainer, lp) }
        }
    }

    private fun getScreenSizePx(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun computeVideoHeightPx(cardWidthPx: Int, screenHeightPx: Int): Int {
        val innerVideoW = (cardWidthPx - dp(16)).coerceAtLeast(dp(160))
        val maxVideoH = (screenHeightPx * 0.56f).roundToInt().coerceAtLeast(dp(120))
        return (innerVideoW * 9f / 16f).roundToInt().coerceIn(dp(120), maxVideoH)
    }

    private fun toggleFullWidthPopup() {
        val (screenW, _) = getScreenSizePx()
        val isNearFull = currentCardWidthPx >= screenW - dp(8)
        if (isNearFull) {
            val target = lastCompactWidthPx.coerceIn(dp(260).coerceAtMost(screenW), (screenW - dp(24)).coerceAtLeast(dp(260)))
            applyCardWidth(target)
        } else {
            lastCompactWidthPx = currentCardWidthPx
            layoutParams?.x = 0
            applyCardWidth(screenW)
        }
    }

    private fun applyCardWidth(requestedWidthPx: Int) {
        val (screenW, screenH) = getScreenSizePx()
        val minW = dp(260).coerceAtMost(screenW)
        val clampedW = requestedWidthPx.coerceIn(minW, screenW)
        currentCardWidthPx = clampedW

        expandedCard?.layoutParams = (expandedCard?.layoutParams as? FrameLayout.LayoutParams
            ?: FrameLayout.LayoutParams(clampedW, FrameLayout.LayoutParams.WRAP_CONTENT)).apply {
            width = clampedW
        }

        val videoH = computeVideoHeightPx(clampedW, screenH)
        ytViewportFrame.layoutParams = (ytViewportFrame.layoutParams as? LinearLayout.LayoutParams
            ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, videoH)).apply {
            height = videoH
        }
        expandedCard?.requestLayout()

        val isFull = clampedW >= screenW - dp(8)
        val pct = ((clampedW * 100f) / screenW.coerceAtLeast(1)).roundToInt().coerceIn(1, 100)
        sizeLabelTv.text = if (isFull) "UKURAN LAYAR: 100% (MAKSIMAL)" else "UKURAN LAYAR: $pct%"

        sizeToggleBtn.background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(Color.parseColor(if (isFull) "#00E5FF" else "#272E40"))
        }
        sizeToggleBtn.setTextColor(Color.parseColor(if (isFull) "#080A0F" else "#00E5FF"))

        layoutParams?.let { lp ->
            lp.x = lp.x.coerceIn(0, (screenW - clampedW).coerceAtLeast(0))
            lp.y = lp.y.coerceIn(0, (screenH - dp(120)).coerceAtLeast(0))
            runCatching { windowManager.updateViewLayout(rootContainer, lp) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachResizeTouch(handle: View) {
        var initWidth = 0
        var touchX = 0f
        var touchY = 0f

        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initWidth = currentCardWidthPx
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).roundToInt()
                    val dy = ((event.rawY - touchY) * 1.15f).roundToInt()
                    val delta = if (abs(dx) >= abs(dy)) dx else dy
                    applyCardWidth(initWidth + delta)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val (screenW, _) = getScreenSizePx()
                    if (currentCardWidthPx < screenW - dp(16)) {
                        lastCompactWidthPx = currentCardWidthPx
                    }
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragTouch(target: View, onTap: (() -> Unit)?) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        target.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initX = lp.x
                    initY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).roundToInt()
                    val dy = (event.rawY - touchY).roundToInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                    }
                    val (screenW, screenH) = getScreenSizePx()
                    val activeW = if (expandedCard?.visibility == View.VISIBLE) currentCardWidthPx else dp(56)
                    lp.x = (initX + dx).coerceIn(0, (screenW - activeW).coerceAtLeast(0))
                    lp.y = (initY + dy).coerceIn(0, (screenH - dp(56)).coerceAtLeast(0))
                    runCatching { windowManager.updateViewLayout(rootContainer, lp) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && onTap != null) {
                        onTap()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun observeSessionState() {
        serviceScope.launch {
            combine(
                session.youtubeStream,
                session.masterVolume
            ) { yt, _ ->
                yt
            }.collect { yt ->
                refreshYouTubeSlotSelection(yt)

                playPauseHeaderBtn.text = if (yt.isPlaying) "❚❚" else "▶"

                val vocKilled = yt.vocalLevel <= 0.05f
                noVocalBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(5).toFloat()
                    setColor(Color.parseColor(if (vocKilled) "#C77DFF" else "#232938"))
                }
                noVocalBtn.setTextColor(Color.parseColor(if (vocKilled) "#080A0F" else "#C77DFF"))

                val instKilled = yt.instLevel <= 0.05f
                onlyVocalBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(5).toFloat()
                    setColor(Color.parseColor(if (instKilled) "#06D6A0" else "#232938"))
                }
                onlyVocalBtn.setTextColor(Color.parseColor(if (instKilled) "#080A0F" else "#06D6A0"))

                if (!isDraggingVocal) {
                    val pct = (yt.vocalLevel * 100f).roundToInt().coerceIn(0, 150)
                    vocalSeek.progress = pct
                    vocalPctTv.text = "${pct}%"
                }
                if (!isDraggingInst) {
                    val pct = (yt.instLevel * 100f).roundToInt().coerceIn(0, 150)
                    instSeek.progress = pct
                    instPctTv.text = "${pct}%"
                }
            }
        }
    }

    private fun ensureOverlayTextureView(): TextureView {
        ytTextureView?.let { return it }
        val tv = TextureView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            isOpaque = false
        }
        ytViewportFrame.addView(tv, 0)
        ytTextureView = tv
        session.youtubePlayer.attachTextureView(tv)
        return tv
    }

    private fun detachOverlayTextureView() {
        ytTextureView?.let { tv ->
            session.youtubePlayer.detachTextureView(tv)
            runCatching { ytViewportFrame.removeView(tv) }
        }
        ytTextureView = null
    }

    private fun refreshYouTubeSlotSelection(yt: YouTubeStreamUiState) {
        val vid = yt.videoId
        if (vid == null) {
            detachOverlayTextureView()
            ytEmptyTitleTv.text = "LAYAR VIDEO YOUTUBE"
            ytEmptySubTv.text = "Pilih stream atau ketuk URL di atas untuk memutar video:"
            ytRetryBtn.visibility = View.GONE
            ytEmptyOverlay.visibility = View.VISIBLE
            ytStatusBadgeTv.visibility = View.GONE
            return
        }

        val err = yt.error
        if (err != null) {
            ytTextureView?.visibility = View.GONE
            ytEmptyTitleTv.text = "STREAM VIDEO BERMASALAH"
            ytEmptySubTv.text = err
            ytRetryBtn.visibility = View.VISIBLE
            ytEmptyOverlay.visibility = View.VISIBLE
            ytStatusBadgeTv.visibility = View.GONE
            return
        }

        ytEmptyOverlay.visibility = View.GONE
        val textureView = ensureOverlayTextureView()
        textureView.visibility = View.VISIBLE
        session.youtubePlayer.attachTextureView(textureView)
        ytStatusBadgeTv.visibility = View.VISIBLE
        ytStatusBadgeTv.text = if (yt.isReady) yt.title.take(24) else "Memuat… ${yt.title.take(18)}"
    }

    private fun makeHeaderActionBtn(
        label: String,
        bgHex: String,
        fgHex: String,
        widthDp: Int = 26,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(fgHex))
        setPadding(0, 0, 0, 0)
        minimumWidth = 0
        minimumHeight = 0
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(Color.parseColor(bgHex))
        }
        layoutParams = LinearLayout.LayoutParams(dp(widthDp), dp(26)).apply {
            marginStart = dp(4)
        }
        setOnClickListener { onClick() }
    }

    private fun makeToggleChip(
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        textSize = 9.5f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(fgHex))
        setPadding(dp(7), 0, dp(7), 0)
        minimumWidth = 0
        minimumHeight = 0
        background = GradientDrawable().apply {
            cornerRadius = dp(5).toFloat()
            setColor(Color.parseColor(bgHex))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(24)
        )
        setOnClickListener { onClick() }
    }

    private fun makePillBtn(
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(fgHex))
        setPadding(dp(4), dp(2), dp(4), dp(2))
        minimumHeight = 0
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(Color.parseColor(bgHex))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(28)
        )
        setOnClickListener { onClick() }
    }

    private fun makeLabel(text: String, colorHex: String, weight: Float): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor(colorHex))
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        layoutParams = if (weight > 0f) {
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
        } else {
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun makeStyledSeekBar(maxVal: Int, tintHex: String): SeekBar = SeekBar(this).apply {
        max = maxVal
        val color = Color.parseColor(tintHex)
        progressTintList = ColorStateList.valueOf(color)
        thumbTintList = ColorStateList.valueOf(color)
        progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#272E40"))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }
}

package com.example

import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.dj.DjSessionManager
import com.example.ui.VirtualDjScreen
import com.example.ui.theme.MopioDjTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MopioDjTheme {
                VirtualDjScreen()
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val session = DjSessionManager.getInstance(applicationContext)
            val yt = session.youtubeStream.value
            val ytPlaying = yt.videoId != null && yt.isPlaying

            // If user leaves app while YouTube stream is playing and floating DJ overlay isn't open,
            // seamlessly enter Picture-in-Picture mode so video stays visible above other apps.
            if (!session.isPopupActive.value && ytPlaying) {
                val pipParams = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                runCatching { enterPictureInPictureMode(pipParams) }
            }
        }
    }
}

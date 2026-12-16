package com.example

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import com.example.browser.BrowserViewModel
import com.example.ui.AABrowseApp

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: BrowserViewModel
    private var inPipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        viewModel = ViewModelProvider(
            this,
            BrowserViewModel.Factory(application)
        )[BrowserViewModel::class.java]

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            AABrowseApp(
                viewModel = viewModel,
                isInPictureInPictureMode = inPipMode,
                onExitApp = { removeTask ->
                    if (removeTask) {
                        finishAndRemoveTask()
                    } else {
                        finish()
                    }
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val url = intent.dataString
            if (!url.isNullOrBlank() &&
                (url.startsWith("http://", ignoreCase = true) ||
                    url.startsWith("https://", ignoreCase = true))
            ) {
                viewModel.openUrlInNewTab(url, incognito = false, switchToTab = true)
            }
        }
    }
}

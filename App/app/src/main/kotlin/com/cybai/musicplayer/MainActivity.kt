package com.cybai.musicplayer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.cybai.musicplayer.ui.MainScaffold
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.ui.theme.MusicZTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) takeShared(intent)
        setContent {
            MusicZTheme {
                MainScaffold(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeShared(intent)
    }

    private fun takeShared(intent: Intent) {
        // Opened from the recent apps, Android sends the old share again.
        val isOld = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (intent.action == Intent.ACTION_SEND && !isOld) intent.getStringExtra(Intent.EXTRA_TEXT)?.let(viewModel::share)
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppOpened()
    }

    override fun onStop() {
        viewModel.onAppLeft()
        super.onStop()
    }
}

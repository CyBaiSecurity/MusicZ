package com.cybai.musicplayer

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
        setContent {
            MusicZTheme {
                MainScaffold(viewModel)
            }
        }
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

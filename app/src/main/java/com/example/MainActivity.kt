package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ads.AdMobManager
import com.example.audio.SoundEffectPlayer
import com.example.data.ProgressRepository
import com.example.ui.PuzzleScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.PuzzleViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SoundEffectPlayer.init(this)
        AdMobManager.initialize(this)
        enableEdgeToEdge()
        val progressRepository = ProgressRepository(applicationContext)
        setContent {
            MyApplicationTheme {
                val puzzleViewModel: PuzzleViewModel = viewModel(
                    factory = PuzzleViewModel.factory(progressRepository)
                )
                PuzzleScreen(viewModel = puzzleViewModel)
            }
        }
    }
}

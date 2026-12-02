package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ads.AdMobManager
import com.example.ui.PuzzleScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.PuzzleViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AdMobManager.initialize(this)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val puzzleViewModel: PuzzleViewModel = viewModel()
                PuzzleScreen(viewModel = puzzleViewModel)
            }
        }
    }
}

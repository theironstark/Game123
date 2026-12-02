package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ads.ActiveAdSession
import com.example.ads.AdMobManager
import com.example.ads.AdUiState
import com.example.ui.theme.BoardCardBorder
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.HintGold
import com.example.ui.theme.NavyArrowPrimary
import com.example.ui.theme.SkyBlueArrow
import com.example.ui.theme.SkyBlueArrowLight
import com.example.ui.theme.SurfacePillGray
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDarkNavy
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import kotlinx.coroutines.delay

/**
 * Clean, subtle play icon badge for rewarded triggers.
 */
@Composable
fun RewardVideoBadge(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(18.dp)
            .background(HintGold, CircleShape)
            .border(1.dp, SurfaceWhite, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = null,
            tint = NavyArrowPrimary,
            modifier = Modifier.size(12.dp)
        )
    }
}

/**
 * Standard 320x50 bottom banner ad container fixed cleanly at the bottom of the screen.
 * Contains zero debug text, zero placeholder text, and zero exposed Ad Unit IDs.
 */
@Composable
fun BottomBannerAdSlot(
    adState: AdUiState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(vertical = 4.dp)
            .testTag("bottom_banner_ad_container"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(320.dp)
                .height(50.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceWhite)
                .border(1.dp, BoardCardBorder.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (adState.isSdkInitialized && !adState.isPreviewEnvironment) {
                val adView = remember {
                    AdView(context).apply {
                        setAdSize(AdSize.BANNER)
                        adUnitId = AdMobManager.getBannerAdUnitId()
                        adListener = object : AdListener() {
                            override fun onAdLoaded() {
                                AdMobManager.onBannerLoaded()
                            }

                            override fun onAdFailedToLoad(error: LoadAdError) {
                                AdMobManager.onBannerFailed()
                            }
                        }
                        try {
                            loadAd(AdRequest.Builder().build())
                        } catch (_: Throwable) {
                        }
                    }
                }

                DisposableEffect(adView) {
                    onDispose {
                        try {
                            adView.destroy()
                        } catch (_: Throwable) {
                        }
                    }
                }

                AndroidView(
                    modifier = Modifier
                        .width(320.dp)
                        .height(50.dp),
                    factory = { adView }
                )
            }
        }
    }
}

/**
 * Clean preview-safe full-screen rewarded video overlay when running in preview mode
 * or while ad inventory warms up — contains zero Ad Unit IDs or technical strings.
 */
@Composable
fun RewardedAdOverlay(
    session: ActiveAdSession,
    onCompleted: () -> Unit
) {
    var secondsLeft by remember(session) { mutableIntStateOf(session.durationSeconds) }
    val isComplete = secondsLeft <= 0

    BackHandler {
        if (isComplete) {
            onCompleted()
        }
    }

    LaunchedEffect(session) {
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft--
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE60B0F19))
            .padding(24.dp)
            .testTag("rewarded_ad_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceWhite, RoundedCornerShape(24.dp))
                .border(1.5.dp, BoardCardBorder, RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(
                        color = if (isComplete) EmeraldSuccess.copy(alpha = 0.14f) else SkyBlueArrowLight,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isComplete) Icons.Default.CheckCircle else Icons.Default.SmartDisplay,
                    contentDescription = null,
                    tint = if (isComplete) EmeraldSuccess else SkyBlueArrow,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = if (isComplete) session.rewardTitle else "${secondsLeft}s",
                style = MaterialTheme.typography.titleLarge,
                color = TextDarkNavy,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            val progress = 1f - (secondsLeft.toFloat() / session.durationSeconds.coerceAtLeast(1))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50)),
                color = if (isComplete) EmeraldSuccess else SkyBlueArrow,
                trackColor = SurfacePillGray
            )

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = { if (isComplete) onCompleted() },
                enabled = isComplete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isComplete) EmeraldSuccess else SurfacePillGray,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("rewarded_ad_continue_button")
            ) {
                Text(
                    text = if (isComplete) "Continue" else "Please wait...",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

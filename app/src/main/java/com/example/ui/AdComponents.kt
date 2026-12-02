package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ads.AdMobManager
import com.example.ads.AdUiState
import com.example.ui.theme.BoardCardBorder
import com.example.ui.theme.HintGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NavyArrowPrimary
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextSlateGray
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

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
 * Real Google Mobile Ads 320x50 bottom banner ad slot + live on-screen status bar showing the
 * exact Ad Unit ID and load/retry status for each format.
 * Banner retries are strictly driven by [AdUiState.bannerReloadTick] after exponential backoff.
 */
@Composable
fun BottomBannerAdSlot(
    adState: AdUiState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(top = 2.dp, bottom = 4.dp)
            .testTag("bottom_banner_ad_container"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Exact Ad Unit ID + live load/retry result for each format
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("admob_status_debug_text"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StatusLine("Banner [${adState.bannerUnitId}]: ${adState.bannerStatus}")
            StatusLine("Rewarded [${adState.rewardedUnitId}]: ${adState.rewardedStatus}")
            StatusLine("RewInt [${adState.rewardedInterstitialUnitId}]: ${adState.rewardedInterstitialStatus}")
            StatusLine("Interstitial [${adState.interstitialUnitId}]: ${adState.interstitialStatus}")
        }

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
                                AdMobManager.onBannerLoaded(
                                    responseInfo?.mediationAdapterClassName
                                )
                            }

                            override fun onAdFailedToLoad(error: LoadAdError) {
                                AdMobManager.onBannerFailed(error)
                            }
                        }
                        try {
                            loadAd(AdRequest.Builder().build())
                        } catch (_: Throwable) {
                        }
                    }
                }

                // Trigger banner retry ONLY when exponential backoff advances bannerReloadTick
                val initialTick = remember(adView) { adState.bannerReloadTick }
                LaunchedEffect(adView, adState.bannerReloadTick) {
                    if (adState.bannerReloadTick > initialTick) {
                        try {
                            adView.loadAd(AdRequest.Builder().build())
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

@Composable
private fun StatusLine(text: String) {
    Text(
        text = text,
        fontFamily = JetBrainsMonoFamily,
        fontSize = 8.sp,
        lineHeight = 10.sp,
        color = TextSlateGray,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth()
    )
}

package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import com.example.audio.SoundEffectPlayer
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Minimal preview-safe full-screen rewarded session state (zero technical strings or IDs).
 */
data class ActiveAdSession(
    val rewardTitle: String,
    val durationSeconds: Int
)

/**
 * Clean UI state for ad presentation without exposing any private IDs or technical status text.
 */
data class AdUiState(
    val isSdkInitialized: Boolean = false,
    val isPreviewEnvironment: Boolean = false,
    val bannerLoaded: Boolean = false,
    val isLoadingAd: Boolean = false,
    val activeAdSession: ActiveAdSession? = null
)

/**
 * Background AdMob + Unity Ads Mediation manager using [PrivateAdConfig].
 *
 * - Runs full native Google Mobile Ads SDK (`AdView`, `RewardedAd`, `RewardedInterstitialAd`,
 *   `InterstitialAd`) on real Android devices.
 * - Handles preview/emulator environments safely without invoking unsigned system WebViews or crashing.
 */
object AdMobManager {

    private val adScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var rewardedAd: RewardedAd? = null
    private var rewardedInterstitialAd: RewardedInterstitialAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var isInitializing = false
    private var pendingRewardCallback: (() -> Unit)? = null

    private val _adState = MutableStateFlow(AdUiState())
    val adState: StateFlow<AdUiState> = _adState.asStateFlow()

    internal fun getBannerAdUnitId(): String = PrivateAdConfig.BANNER_AD_UNIT_ID

    fun isPreviewEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val product = Build.PRODUCT.lowercase()
        return fingerprint.startsWith("generic") ||
            fingerprint.contains("emulator") ||
            model.contains("sdk_gphone") ||
            model.contains("emulator") ||
            model.contains("android sdk built for") ||
            hardware.contains("ranchu") ||
            hardware.contains("goldfish") ||
            product.contains("sdk_gphone") ||
            product.contains("emulator")
    }

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        val inPreview = isPreviewEmulator()

        if (_adState.value.isSdkInitialized || isInitializing) return
        isInitializing = true

        if (inPreview) {
            _adState.update {
                it.copy(
                    isSdkInitialized = true,
                    isPreviewEnvironment = true,
                    bannerLoaded = false
                )
            }
            isInitializing = false
            return
        }

        adScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val config = RequestConfiguration.Builder()
                        .setTestDeviceIds(emptyList())
                        .build()
                    MobileAds.setRequestConfiguration(config)
                    MobileAds.initialize(appContext) {}
                }
                _adState.update {
                    it.copy(
                        isSdkInitialized = true,
                        isPreviewEnvironment = false
                    )
                }
                preloadRewardedAd(appContext)
                preloadRewardedInterstitialAd(appContext)
                preloadInterstitialAd(appContext)
            } catch (_: Throwable) {
                _adState.update {
                    it.copy(
                        isSdkInitialized = true,
                        isPreviewEnvironment = false
                    )
                }
            } finally {
                isInitializing = false
            }
        }
    }

    fun onBannerLoaded() {
        _adState.update { it.copy(bannerLoaded = true) }
    }

    fun onBannerFailed() {
        _adState.update { it.copy(bannerLoaded = false) }
    }

    /**
     * Triggers a high-eCPM Rewarded Video Ad for Stage Complete, Revive, Extra Heart, or Hint.
     * Falls back seamlessly to Rewarded Interstitial if Rewarded Video is still filling,
     * and handles preview mode cleanly with zero crashes.
     */
    fun showRewardedAd(
        context: Context,
        rewardTitle: String,
        onRewardEarned: () -> Unit
    ) {
        if (isPreviewEmulator()) {
            startPreviewRewardedSession(rewardTitle = rewardTitle, onComplete = onRewardEarned)
            return
        }

        val activity = context.findActivity() ?: run {
            onRewardEarned()
            return
        }

        val loadedRewarded = rewardedAd
        if (loadedRewarded != null) {
            presentRewardedAd(activity, loadedRewarded, onRewardEarned)
            return
        }

        val loadedRewardedInterstitial = rewardedInterstitialAd
        if (loadedRewardedInterstitial != null) {
            presentRewardedInterstitialAd(activity, loadedRewardedInterstitial, onRewardEarned)
            return
        }

        // Load on demand and show immediately once ready
        _adState.update { it.copy(isLoadingAd = true) }
        try {
            RewardedAd.load(
                activity.applicationContext,
                PrivateAdConfig.REWARDED_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                        _adState.update { it.copy(isLoadingAd = false) }
                        if (!activity.isFinishing) {
                            presentRewardedAd(activity, ad, onRewardEarned)
                        }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                        loadRewardedInterstitialFallback(activity, rewardTitle, onRewardEarned)
                    }
                }
            )
        } catch (_: Throwable) {
            _adState.update { it.copy(isLoadingAd = false) }
            startPreviewRewardedSession(rewardTitle = rewardTitle, onComplete = onRewardEarned)
        }
    }

    private fun loadRewardedInterstitialFallback(
        activity: Activity,
        rewardTitle: String,
        onRewardEarned: () -> Unit
    ) {
        try {
            RewardedInterstitialAd.load(
                activity.applicationContext,
                PrivateAdConfig.REWARDED_INTERSTITIAL_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedInterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedInterstitialAd) {
                        rewardedInterstitialAd = ad
                        _adState.update { it.copy(isLoadingAd = false) }
                        if (!activity.isFinishing) {
                            presentRewardedInterstitialAd(activity, ad, onRewardEarned)
                        }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedInterstitialAd = null
                        _adState.update { it.copy(isLoadingAd = false) }
                        startPreviewRewardedSession(rewardTitle = rewardTitle, onComplete = onRewardEarned)
                    }
                }
            )
        } catch (_: Throwable) {
            _adState.update { it.copy(isLoadingAd = false) }
            startPreviewRewardedSession(rewardTitle = rewardTitle, onComplete = onRewardEarned)
        }
    }

    private fun preloadRewardedAd(context: Context) {
        if (isPreviewEmulator()) return
        try {
            RewardedAd.load(
                context.applicationContext,
                PrivateAdConfig.REWARDED_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                    }
                }
            )
        } catch (_: Throwable) {
            rewardedAd = null
        }
    }

    private fun preloadRewardedInterstitialAd(context: Context) {
        if (isPreviewEmulator()) return
        try {
            RewardedInterstitialAd.load(
                context.applicationContext,
                PrivateAdConfig.REWARDED_INTERSTITIAL_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedInterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedInterstitialAd) {
                        rewardedInterstitialAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedInterstitialAd = null
                    }
                }
            )
        } catch (_: Throwable) {
            rewardedInterstitialAd = null
        }
    }

    private fun preloadInterstitialAd(context: Context) {
        if (isPreviewEmulator()) return
        try {
            InterstitialAd.load(
                context.applicationContext,
                PrivateAdConfig.INTERSTITIAL_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                    }
                }
            )
        } catch (_: Throwable) {
            interstitialAd = null
        }
    }

    private fun presentRewardedAd(
        activity: Activity,
        ad: RewardedAd,
        onRewardEarned: () -> Unit
    ) {
        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                rewardedAd = null
                SoundEffectPlayer.setAdShowing(true)
            }

            override fun onAdDismissedFullScreenContent() {
                SoundEffectPlayer.setAdShowing(false)
                preloadRewardedAd(activity)
                if (earned) {
                    onRewardEarned()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                SoundEffectPlayer.setAdShowing(false)
                rewardedAd = null
                preloadRewardedAd(activity)
            }
        }
        SoundEffectPlayer.setAdShowing(true)
        ad.show(activity) {
            earned = true
        }
    }

    private fun presentRewardedInterstitialAd(
        activity: Activity,
        ad: RewardedInterstitialAd,
        onRewardEarned: () -> Unit
    ) {
        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                rewardedInterstitialAd = null
                SoundEffectPlayer.setAdShowing(true)
            }

            override fun onAdDismissedFullScreenContent() {
                SoundEffectPlayer.setAdShowing(false)
                preloadRewardedInterstitialAd(activity)
                if (earned) {
                    onRewardEarned()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                SoundEffectPlayer.setAdShowing(false)
                rewardedInterstitialAd = null
                preloadRewardedInterstitialAd(activity)
            }
        }
        SoundEffectPlayer.setAdShowing(true)
        ad.show(activity) {
            earned = true
        }
    }

    private fun startPreviewRewardedSession(
        rewardTitle: String,
        onComplete: () -> Unit
    ) {
        SoundEffectPlayer.setAdShowing(true)
        pendingRewardCallback = onComplete
        _adState.update {
            it.copy(
                activeAdSession = ActiveAdSession(
                    rewardTitle = rewardTitle,
                    durationSeconds = 3
                )
            )
        }
    }

    fun completeActiveAdSession() {
        SoundEffectPlayer.setAdShowing(false)
        val callback = pendingRewardCallback
        pendingRewardCallback = null
        _adState.update { it.copy(activeAdSession = null) }
        callback?.invoke()
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

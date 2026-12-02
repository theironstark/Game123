package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import android.widget.Toast
import com.example.BuildConfig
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Live AdMob SDK state including exact active Ad Unit IDs and load/retry status per format.
 */
data class AdUiState(
    val isSdkInitialized: Boolean = false,
    val isPreviewEnvironment: Boolean = false,
    val bannerLoaded: Boolean = false,
    val bannerReloadTick: Int = 0,
    val bannerUnitId: String = PrivateAdConfig.BANNER_AD_UNIT_ID,
    val rewardedUnitId: String = PrivateAdConfig.REWARDED_AD_UNIT_ID,
    val rewardedInterstitialUnitId: String = PrivateAdConfig.REWARDED_INTERSTITIAL_AD_UNIT_ID,
    val interstitialUnitId: String = PrivateAdConfig.INTERSTITIAL_AD_UNIT_ID,
    val nativeAdvancedUnitId: String = PrivateAdConfig.NATIVE_ADVANCED_AD_UNIT_ID,
    val bannerStatus: String = "Init...",
    val interstitialStatus: String = "Init...",
    val rewardedStatus: String = "Init...",
    val rewardedInterstitialStatus: String = "Init..."
)

/**
 * Real-ads-only Google Mobile Ads SDK manager.
 * - Preloads ads in the background; never loads on button tap (only calls `show()` on a ready ad).
 * - Uses exponential backoff retry (30s, 60s, 120s, 240s, max 5 min) for all ad types after failure.
 * - Zero simulated/fake ad dialogs.
 */
object AdMobManager {

    private const val TAG = "AdMobManager"
    private const val INITIAL_BACKOFF_SECONDS = 30L
    private const val MAX_BACKOFF_SECONDS = 300L // 5 minutes

    private val adScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var rewardedAd: RewardedAd? = null
    private var rewardedInterstitialAd: RewardedInterstitialAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var isInitializing = false

    private var bannerRetryAttempt = 0
    private var rewardedRetryAttempt = 0
    private var rewardedInterstitialRetryAttempt = 0
    private var interstitialRetryAttempt = 0

    private var bannerRetryJob: Job? = null
    private var rewardedRetryJob: Job? = null
    private var rewardedInterstitialRetryJob: Job? = null
    private var interstitialRetryJob: Job? = null

    private val _adState = MutableStateFlow(AdUiState())
    val adState: StateFlow<AdUiState> = _adState.asStateFlow()

    internal fun getBannerAdUnitId(): String = PrivateAdConfig.BANNER_AD_UNIT_ID

    private fun computeBackoffSeconds(attempt: Int): Long {
        val shifted = INITIAL_BACKOFF_SECONDS shl attempt.coerceIn(0, 4)
        return minOf(shifted, MAX_BACKOFF_SECONDS)
    }

    /**
     * Strictly returns `false` on ALL release builds and ALL real physical Android phones.
     * Only returns `true` inside the debug AI Studio cloud streaming emulator (`ranchu`/`goldfish`/`sdk_gphone`).
     */
    fun isPreviewEmulator(): Boolean {
        if (!BuildConfig.DEBUG) return false
        val hardware = Build.HARDWARE.lowercase()
        val model = Build.MODEL.lowercase()
        val product = Build.PRODUCT.lowercase()
        return hardware == "ranchu" ||
            hardware == "goldfish" ||
            model.startsWith("sdk_gphone") ||
            product.startsWith("sdk_gphone")
    }

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        val inPreview = isPreviewEmulator()

        if (_adState.value.isSdkInitialized || isInitializing) return
        isInitializing = true

        _adState.update {
            it.copy(
                bannerUnitId = PrivateAdConfig.BANNER_AD_UNIT_ID,
                rewardedUnitId = PrivateAdConfig.REWARDED_AD_UNIT_ID,
                rewardedInterstitialUnitId = PrivateAdConfig.REWARDED_INTERSTITIAL_AD_UNIT_ID,
                interstitialUnitId = PrivateAdConfig.INTERSTITIAL_AD_UNIT_ID,
                nativeAdvancedUnitId = PrivateAdConfig.NATIVE_ADVANCED_AD_UNIT_ID
            )
        }

        if (inPreview) {
            _adState.update {
                it.copy(
                    isSdkInitialized = true,
                    isPreviewEnvironment = true,
                    bannerLoaded = false,
                    bannerStatus = "Emulator preview",
                    interstitialStatus = "Emulator preview",
                    rewardedStatus = "Emulator preview",
                    rewardedInterstitialStatus = "Emulator preview"
                )
            }
            isInitializing = false
            return
        }

        _adState.update {
            it.copy(
                isPreviewEnvironment = false,
                bannerStatus = "Initializing SDK...",
                interstitialStatus = "Initializing...",
                rewardedStatus = "Initializing...",
                rewardedInterstitialStatus = "Initializing..."
            )
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val config = RequestConfiguration.Builder()
                    .setTestDeviceIds(emptyList())
                    .build()
                MobileAds.setRequestConfiguration(config)
                MobileAds.initialize(appContext) { initStatus ->
                    Log.d(TAG, "MobileAds initialized: ${initStatus.adapterStatusMap.keys}")
                    adScope.launch {
                        _adState.update {
                            it.copy(
                                isSdkInitialized = true,
                                isPreviewEnvironment = false,
                                bannerStatus = "Loading...",
                                interstitialStatus = "Loading...",
                                rewardedStatus = "Loading...",
                                rewardedInterstitialStatus = "Loading..."
                            )
                        }
                        isInitializing = false
                        preloadRewardedAd(appContext)
                        preloadRewardedInterstitialAd(appContext)
                        preloadInterstitialAd(appContext)
                    }
                }
            } catch (t: Throwable) {
                val errMsg = t.message ?: t.javaClass.simpleName
                Log.e(TAG, "MobileAds.initialize failed: $errMsg", t)
                adScope.launch {
                    _adState.update {
                        it.copy(
                            isSdkInitialized = true,
                            isPreviewEnvironment = false,
                            bannerStatus = "SDK Error: $errMsg",
                            interstitialStatus = "SDK Error: $errMsg",
                            rewardedStatus = "SDK Error: $errMsg",
                            rewardedInterstitialStatus = "SDK Error: $errMsg"
                        )
                    }
                    isInitializing = false
                }
            }
        }
    }

    fun onBannerLoaded(adapterName: String? = null) {
        bannerRetryJob?.cancel()
        bannerRetryAttempt = 0
        val shortAdapter = adapterName?.substringAfterLast('.')?.takeIf { it.isNotBlank() }
        val label = if (shortAdapter != null) "Loaded ($shortAdapter)" else "Loaded"
        Log.d(TAG, "Banner: $label")
        _adState.update { it.copy(bannerLoaded = true, bannerStatus = label) }
    }

    fun onBannerFailed(error: LoadAdError) {
        val waitSec = computeBackoffSeconds(bannerRetryAttempt++)
        val status = "${formatLoadError(error)} (retry ${waitSec}s)"
        Log.w(TAG, "Banner failed: $status")
        _adState.update { it.copy(bannerLoaded = false, bannerStatus = status) }

        bannerRetryJob?.cancel()
        bannerRetryJob = adScope.launch {
            delay(waitSec * 1000L)
            _adState.update {
                it.copy(
                    bannerStatus = "Loading...",
                    bannerReloadTick = it.bannerReloadTick + 1
                )
            }
        }
    }

    /**
     * Shows an already-preloaded ad immediately (`show()` only).
     * NEVER initiates a new ad load on button tap — background preloading with exponential backoff
     * handles all ad loading.
     */
    fun showRewardedAd(
        context: Context,
        allowProceedOnFailure: Boolean = false,
        onRewardEarned: () -> Unit
    ) {
        if (isPreviewEmulator()) {
            if (allowProceedOnFailure) {
                onRewardEarned()
            } else {
                showToast(context, "Ads require a real Android device")
            }
            return
        }

        val activity = context.findActivity()
        if (activity == null || activity.isFinishing) {
            if (allowProceedOnFailure) onRewardEarned()
            return
        }

        val loadedRewarded = rewardedAd
        if (loadedRewarded != null) {
            presentRewardedAd(activity, loadedRewarded, allowProceedOnFailure, onRewardEarned)
            return
        }

        val loadedRewardedInterstitial = rewardedInterstitialAd
        if (loadedRewardedInterstitial != null) {
            presentRewardedInterstitialAd(activity, loadedRewardedInterstitial, allowProceedOnFailure, onRewardEarned)
            return
        }

        if (allowProceedOnFailure) {
            val loadedInterstitial = interstitialAd
            if (loadedInterstitial != null) {
                presentInterstitialAd(activity, loadedInterstitial, onRewardEarned)
                return
            }
        }

        // No preloaded ad ready — do NOT load on button tap; inform user with live status
        val state = _adState.value
        showToast(activity, "Ad not ready yet • Rewarded: ${state.rewardedStatus}")
        if (allowProceedOnFailure) {
            onRewardEarned()
        }
    }

    private fun preloadRewardedAd(context: Context) {
        if (isPreviewEmulator()) return
        val appContext = context.applicationContext
        _adState.update { it.copy(rewardedStatus = "Loading...") }
        try {
            RewardedAd.load(
                appContext,
                PrivateAdConfig.REWARDED_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedRetryJob?.cancel()
                        rewardedRetryAttempt = 0
                        rewardedAd = ad
                        Log.d(TAG, "Rewarded: Loaded")
                        _adState.update { it.copy(rewardedStatus = "Loaded") }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                        scheduleRewardedRetry(appContext, formatLoadError(error))
                    }
                }
            )
        } catch (t: Throwable) {
            rewardedAd = null
            scheduleRewardedRetry(appContext, t.message ?: "Error")
        }
    }

    private fun scheduleRewardedRetry(appContext: Context, errorSummary: String) {
        val waitSec = computeBackoffSeconds(rewardedRetryAttempt++)
        val status = "$errorSummary (retry ${waitSec}s)"
        Log.w(TAG, "Rewarded failed: $status")
        _adState.update { it.copy(rewardedStatus = status) }

        rewardedRetryJob?.cancel()
        rewardedRetryJob = adScope.launch {
            delay(waitSec * 1000L)
            preloadRewardedAd(appContext)
        }
    }

    private fun preloadRewardedInterstitialAd(context: Context) {
        if (isPreviewEmulator()) return
        val appContext = context.applicationContext
        _adState.update { it.copy(rewardedInterstitialStatus = "Loading...") }
        try {
            RewardedInterstitialAd.load(
                appContext,
                PrivateAdConfig.REWARDED_INTERSTITIAL_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedInterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedInterstitialAd) {
                        rewardedInterstitialRetryJob?.cancel()
                        rewardedInterstitialRetryAttempt = 0
                        rewardedInterstitialAd = ad
                        Log.d(TAG, "RewInt: Loaded")
                        _adState.update { it.copy(rewardedInterstitialStatus = "Loaded") }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedInterstitialAd = null
                        scheduleRewardedInterstitialRetry(appContext, formatLoadError(error))
                    }
                }
            )
        } catch (t: Throwable) {
            rewardedInterstitialAd = null
            scheduleRewardedInterstitialRetry(appContext, t.message ?: "Error")
        }
    }

    private fun scheduleRewardedInterstitialRetry(appContext: Context, errorSummary: String) {
        val waitSec = computeBackoffSeconds(rewardedInterstitialRetryAttempt++)
        val status = "$errorSummary (retry ${waitSec}s)"
        Log.w(TAG, "RewInt failed: $status")
        _adState.update { it.copy(rewardedInterstitialStatus = status) }

        rewardedInterstitialRetryJob?.cancel()
        rewardedInterstitialRetryJob = adScope.launch {
            delay(waitSec * 1000L)
            preloadRewardedInterstitialAd(appContext)
        }
    }

    private fun preloadInterstitialAd(context: Context) {
        if (isPreviewEmulator()) return
        val appContext = context.applicationContext
        _adState.update { it.copy(interstitialStatus = "Loading...") }
        try {
            InterstitialAd.load(
                appContext,
                PrivateAdConfig.INTERSTITIAL_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialRetryJob?.cancel()
                        interstitialRetryAttempt = 0
                        interstitialAd = ad
                        Log.d(TAG, "Interstitial: Loaded")
                        _adState.update { it.copy(interstitialStatus = "Loaded") }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                        scheduleInterstitialRetry(appContext, formatLoadError(error))
                    }
                }
            )
        } catch (t: Throwable) {
            interstitialAd = null
            scheduleInterstitialRetry(appContext, t.message ?: "Error")
        }
    }

    private fun scheduleInterstitialRetry(appContext: Context, errorSummary: String) {
        val waitSec = computeBackoffSeconds(interstitialRetryAttempt++)
        val status = "$errorSummary (retry ${waitSec}s)"
        Log.w(TAG, "Interstitial failed: $status")
        _adState.update { it.copy(interstitialStatus = status) }

        interstitialRetryJob?.cancel()
        interstitialRetryJob = adScope.launch {
            delay(waitSec * 1000L)
            preloadInterstitialAd(appContext)
        }
    }

    private fun presentRewardedAd(
        activity: Activity,
        ad: RewardedAd,
        allowProceedOnFailure: Boolean,
        onRewardEarned: () -> Unit
    ) {
        var earned = false
        val appContext = activity.applicationContext
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                rewardedAd = null
                SoundEffectPlayer.setAdShowing(true)
            }

            override fun onAdDismissedFullScreenContent() {
                SoundEffectPlayer.setAdShowing(false)
                rewardedRetryAttempt = 0
                preloadRewardedAd(appContext)
                if (earned || allowProceedOnFailure) {
                    onRewardEarned()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                SoundEffectPlayer.setAdShowing(false)
                rewardedAd = null
                val msg = "Show err ${adError.code}: ${adError.message}"
                showToast(activity, "Rewarded: $msg")
                scheduleRewardedRetry(appContext, msg)
                if (allowProceedOnFailure) {
                    onRewardEarned()
                }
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
        allowProceedOnFailure: Boolean,
        onRewardEarned: () -> Unit
    ) {
        var earned = false
        val appContext = activity.applicationContext
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                rewardedInterstitialAd = null
                SoundEffectPlayer.setAdShowing(true)
            }

            override fun onAdDismissedFullScreenContent() {
                SoundEffectPlayer.setAdShowing(false)
                rewardedInterstitialRetryAttempt = 0
                preloadRewardedInterstitialAd(appContext)
                if (earned || allowProceedOnFailure) {
                    onRewardEarned()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                SoundEffectPlayer.setAdShowing(false)
                rewardedInterstitialAd = null
                val msg = "Show err ${adError.code}: ${adError.message}"
                showToast(activity, "RewInt: $msg")
                scheduleRewardedInterstitialRetry(appContext, msg)
                if (allowProceedOnFailure) {
                    onRewardEarned()
                }
            }
        }
        SoundEffectPlayer.setAdShowing(true)
        ad.show(activity) {
            earned = true
        }
    }

    private fun presentInterstitialAd(
        activity: Activity,
        ad: InterstitialAd,
        onCompleted: () -> Unit
    ) {
        val appContext = activity.applicationContext
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                interstitialAd = null
                SoundEffectPlayer.setAdShowing(true)
            }

            override fun onAdDismissedFullScreenContent() {
                SoundEffectPlayer.setAdShowing(false)
                interstitialRetryAttempt = 0
                preloadInterstitialAd(appContext)
                onCompleted()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                SoundEffectPlayer.setAdShowing(false)
                interstitialAd = null
                val msg = "Show err ${adError.code}: ${adError.message}"
                showToast(activity, "Interstitial: $msg")
                scheduleInterstitialRetry(appContext, msg)
                onCompleted()
            }
        }
        SoundEffectPlayer.setAdShowing(true)
        ad.show(activity)
    }

    private fun formatLoadError(error: LoadAdError): String {
        val codeLabel = when (error.code) {
            AdRequest.ERROR_CODE_INTERNAL_ERROR -> "Internal error"
            AdRequest.ERROR_CODE_INVALID_REQUEST -> "Invalid request"
            AdRequest.ERROR_CODE_NETWORK_ERROR -> "Network error"
            AdRequest.ERROR_CODE_NO_FILL -> "No fill"
            AdRequest.ERROR_CODE_APP_ID_MISSING -> "App ID missing"
            AdRequest.ERROR_CODE_MEDIATION_NO_FILL -> "Mediation no fill"
            else -> "Code ${error.code}"
        }
        val msg = error.message.trim()
        return if (msg.isNotEmpty() && !msg.equals(codeLabel, ignoreCase = true)) {
            "Err ${error.code} ($codeLabel): $msg"
        } else {
            "Err ${error.code} ($codeLabel)"
        }
    }

    private fun showToast(context: Context, message: String) {
        adScope.launch {
            try {
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
            } catch (_: Throwable) {
            }
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

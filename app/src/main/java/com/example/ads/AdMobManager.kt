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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Live AdMob SDK state including exact load/error results for each ad format.
 */
data class AdUiState(
    val isSdkInitialized: Boolean = false,
    val isPreviewEnvironment: Boolean = false,
    val bannerLoaded: Boolean = false,
    val isLoadingAd: Boolean = false,
    val bannerStatus: String = "Banner: Init...",
    val interstitialStatus: String = "Interstitial: Init...",
    val rewardedStatus: String = "Rewarded: Init...",
    val rewardedInterstitialStatus: String = "RewInt: Init..."
)

/**
 * Real-ads-only Google Mobile Ads SDK + Unity Ads Mediation manager.
 * Zero simulated or fake ad dialogs: every ad call uses the real Google Mobile Ads SDK
 * (`AdView`, `InterstitialAd.load`, `RewardedAd.load`, `RewardedInterstitialAd.load`).
 */
object AdMobManager {

    private const val TAG = "AdMobManager"
    private val adScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var rewardedAd: RewardedAd? = null
    private var rewardedInterstitialAd: RewardedInterstitialAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var isInitializing = false

    private val _adState = MutableStateFlow(AdUiState())
    val adState: StateFlow<AdUiState> = _adState.asStateFlow()

    internal fun getBannerAdUnitId(): String = PrivateAdConfig.BANNER_AD_UNIT_ID

    /**
     * Strictly returns `false` on ALL release builds and ALL real physical Android phones.
     * Only returns `true` inside the debug AI Studio cloud streaming emulator (`ranchu`/`goldfish`/`sdk_gphone`)
     * to prevent unsigned emulator WebView startup errors.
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

        if (inPreview) {
            _adState.update {
                it.copy(
                    isSdkInitialized = true,
                    isPreviewEnvironment = true,
                    bannerLoaded = false,
                    bannerStatus = "Banner: Emulator preview",
                    interstitialStatus = "Interstitial: Emulator preview",
                    rewardedStatus = "Rewarded: Emulator preview",
                    rewardedInterstitialStatus = "RewInt: Emulator preview"
                )
            }
            isInitializing = false
            return
        }

        _adState.update {
            it.copy(
                isPreviewEnvironment = false,
                bannerStatus = "Banner: Initializing SDK...",
                interstitialStatus = "Interstitial: Initializing...",
                rewardedStatus = "Rewarded: Initializing...",
                rewardedInterstitialStatus = "RewInt: Initializing..."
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
                                bannerStatus = "Banner: Loading...",
                                interstitialStatus = "Interstitial: Loading...",
                                rewardedStatus = "Rewarded: Loading...",
                                rewardedInterstitialStatus = "RewInt: Loading..."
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
        val shortAdapter = adapterName?.substringAfterLast('.')?.takeIf { it.isNotBlank() }
        val label = if (shortAdapter != null) "Banner: Loaded ($shortAdapter)" else "Banner: Loaded"
        Log.d(TAG, label)
        _adState.update { it.copy(bannerLoaded = true, bannerStatus = label) }
    }

    fun onBannerFailed(error: LoadAdError) {
        val status = "Banner: ${formatLoadError(error)}"
        Log.w(TAG, status)
        _adState.update { it.copy(bannerLoaded = false, bannerStatus = status) }
    }

    /**
     * Shows a real Google Mobile Ads Rewarded Ad (falling back to real Rewarded Interstitial,
     * and optionally real Interstitial for stage transitions). Never shows any simulated/fake dialog.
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

        // Load real RewardedAd on demand
        _adState.update { it.copy(isLoadingAd = true, rewardedStatus = "Rewarded: Loading...") }
        try {
            RewardedAd.load(
                activity.applicationContext,
                PrivateAdConfig.REWARDED_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                        _adState.update {
                            it.copy(
                                isLoadingAd = false,
                                rewardedStatus = "Rewarded: Loaded"
                            )
                        }
                        if (!activity.isFinishing) {
                            presentRewardedAd(activity, ad, allowProceedOnFailure, onRewardEarned)
                        }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                        val errText = "Rewarded: ${formatLoadError(error)}"
                        Log.w(TAG, errText)
                        _adState.update { it.copy(rewardedStatus = errText) }
                        loadRewardedInterstitialOnDemand(activity, errText, allowProceedOnFailure, onRewardEarned)
                    }
                }
            )
        } catch (t: Throwable) {
            val errText = "Rewarded error: ${t.message ?: t.javaClass.simpleName}"
            _adState.update { it.copy(isLoadingAd = false, rewardedStatus = errText) }
            showToast(activity, errText)
            if (allowProceedOnFailure) onRewardEarned()
        }
    }

    private fun loadRewardedInterstitialOnDemand(
        activity: Activity,
        previousError: String,
        allowProceedOnFailure: Boolean,
        onRewardEarned: () -> Unit
    ) {
        _adState.update { it.copy(rewardedInterstitialStatus = "RewInt: Loading...") }
        try {
            RewardedInterstitialAd.load(
                activity.applicationContext,
                PrivateAdConfig.REWARDED_INTERSTITIAL_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedInterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedInterstitialAd) {
                        rewardedInterstitialAd = ad
                        _adState.update {
                            it.copy(
                                isLoadingAd = false,
                                rewardedInterstitialStatus = "RewInt: Loaded"
                            )
                        }
                        if (!activity.isFinishing) {
                            presentRewardedInterstitialAd(activity, ad, allowProceedOnFailure, onRewardEarned)
                        }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedInterstitialAd = null
                        val errText = "RewInt: ${formatLoadError(error)}"
                        Log.w(TAG, errText)
                        _adState.update {
                            it.copy(
                                isLoadingAd = false,
                                rewardedInterstitialStatus = errText
                            )
                        }
                        showToast(activity, "$previousError | $errText")
                        if (allowProceedOnFailure) {
                            onRewardEarned()
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            val errText = "RewInt error: ${t.message ?: t.javaClass.simpleName}"
            _adState.update { it.copy(isLoadingAd = false, rewardedInterstitialStatus = errText) }
            showToast(activity, errText)
            if (allowProceedOnFailure) onRewardEarned()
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
                        Log.d(TAG, "Rewarded: Loaded")
                        _adState.update { it.copy(rewardedStatus = "Rewarded: Loaded") }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                        val status = "Rewarded: ${formatLoadError(error)}"
                        Log.w(TAG, status)
                        _adState.update { it.copy(rewardedStatus = status) }
                    }
                }
            )
        } catch (t: Throwable) {
            rewardedAd = null
            _adState.update { it.copy(rewardedStatus = "Rewarded: ${t.message ?: "Error"}") }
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
                        Log.d(TAG, "RewInt: Loaded")
                        _adState.update { it.copy(rewardedInterstitialStatus = "RewInt: Loaded") }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedInterstitialAd = null
                        val status = "RewInt: ${formatLoadError(error)}"
                        Log.w(TAG, status)
                        _adState.update { it.copy(rewardedInterstitialStatus = status) }
                    }
                }
            )
        } catch (t: Throwable) {
            rewardedInterstitialAd = null
            _adState.update { it.copy(rewardedInterstitialStatus = "RewInt: ${t.message ?: "Error"}") }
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
                        Log.d(TAG, "Interstitial: Loaded")
                        _adState.update { it.copy(interstitialStatus = "Interstitial: Loaded") }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                        val status = "Interstitial: ${formatLoadError(error)}"
                        Log.w(TAG, status)
                        _adState.update { it.copy(interstitialStatus = status) }
                    }
                }
            )
        } catch (t: Throwable) {
            interstitialAd = null
            _adState.update { it.copy(interstitialStatus = "Interstitial: ${t.message ?: "Error"}") }
        }
    }

    private fun presentRewardedAd(
        activity: Activity,
        ad: RewardedAd,
        allowProceedOnFailure: Boolean,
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
                if (earned || allowProceedOnFailure) {
                    onRewardEarned()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                SoundEffectPlayer.setAdShowing(false)
                rewardedAd = null
                val status = "Rewarded show error ${adError.code}: ${adError.message}"
                _adState.update { it.copy(rewardedStatus = status) }
                showToast(activity, status)
                preloadRewardedAd(activity)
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
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                rewardedInterstitialAd = null
                SoundEffectPlayer.setAdShowing(true)
            }

            override fun onAdDismissedFullScreenContent() {
                SoundEffectPlayer.setAdShowing(false)
                preloadRewardedInterstitialAd(activity)
                if (earned || allowProceedOnFailure) {
                    onRewardEarned()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                SoundEffectPlayer.setAdShowing(false)
                rewardedInterstitialAd = null
                val status = "RewInt show error ${adError.code}: ${adError.message}"
                _adState.update { it.copy(rewardedInterstitialStatus = status) }
                showToast(activity, status)
                preloadRewardedInterstitialAd(activity)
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
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                interstitialAd = null
                SoundEffectPlayer.setAdShowing(true)
            }

            override fun onAdDismissedFullScreenContent() {
                SoundEffectPlayer.setAdShowing(false)
                preloadInterstitialAd(activity)
                onCompleted()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                SoundEffectPlayer.setAdShowing(false)
                interstitialAd = null
                val status = "Interstitial show error ${adError.code}: ${adError.message}"
                _adState.update { it.copy(interstitialStatus = status) }
                showToast(activity, status)
                preloadInterstitialAd(activity)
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

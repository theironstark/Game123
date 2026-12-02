package com.example.ads

import com.example.BuildConfig

/**
 * Private background monetization identifiers for Game (Android).
 * Reads build-time values injected from `.env` / GitHub Actions secrets via [BuildConfig]
 * with safe fallbacks to the real production AdMob IDs so values are never empty in APKs.
 */
internal object PrivateAdConfig {
    const val APP_NAME = "Game"

    private fun resolve(fromBuildConfig: String, fallback: String): String =
        fromBuildConfig.trim().ifEmpty { fallback }

    val ADMOB_APP_ID: String
        get() = resolve(BuildConfig.ADMOB_APP_ID, "ca-app-pub-8536898362439283~9400305222")

    // Unity Ads Mediation Configuration (populated from environment / GitHub Secrets)
    val UNITY_ADS_GAME_ID: String
        get() = BuildConfig.UNITY_ADS_GAME_ID.trim()

    val UNITY_PLACEMENT_BANNER: String
        get() = BuildConfig.UNITY_PLACEMENT_BANNER.trim()

    val UNITY_PLACEMENT_INTERSTITIAL: String
        get() = BuildConfig.UNITY_PLACEMENT_INTERSTITIAL.trim()

    val UNITY_PLACEMENT_REWARDED: String
        get() = BuildConfig.UNITY_PLACEMENT_REWARDED.trim()

    // AdMob Ad Unit IDs (populated from GitHub Secrets / .env via BuildConfig)
    val BANNER_AD_UNIT_ID: String
        get() = resolve(BuildConfig.ADMOB_BANNER_AD_UNIT_ID, "ca-app-pub-8536898362439283/6576716201")

    val INTERSTITIAL_AD_UNIT_ID: String
        get() = resolve(BuildConfig.ADMOB_INTERSTITIAL_AD_UNIT_ID, "ca-app-pub-8536898362439283/8971779400")

    val NATIVE_ADVANCED_AD_UNIT_ID: String
        get() = resolve(BuildConfig.ADMOB_NATIVE_ADVANCED_AD_UNIT_ID, "ca-app-pub-8536898362439283/8907753114")

    val REWARDED_AD_UNIT_ID: String
        get() = resolve(BuildConfig.ADMOB_REWARDED_AD_UNIT_ID, "ca-app-pub-8536898362439283/6325434761")

    val REWARDED_INTERSTITIAL_AD_UNIT_ID: String
        get() = resolve(BuildConfig.ADMOB_REWARDED_INTERSTITIAL_AD_UNIT_ID, "ca-app-pub-8536898362439283/8951598105")
}

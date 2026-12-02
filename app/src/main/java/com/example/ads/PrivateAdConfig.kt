package com.example.ads

import com.example.BuildConfig

/**
 * AdMob identifiers for Game (Android).
 * Active build defaults use the older Banner, Rewarded, and Rewarded Interstitial ad units
 * alongside the newer Interstitial and Native Advanced units, while remaining overridable
 * via `.env` / GitHub Actions secrets through [BuildConfig].
 */
internal object PrivateAdConfig {
    const val APP_NAME = "Game"

    // Newer Ad Unit IDs saved for easy switching back later:
    const val NEW_BANNER_ID = "ca-app-pub-8536898362439283/6576716201"
    const val NEW_REWARDED_ID = "ca-app-pub-8536898362439283/6325434761"
    const val NEW_REWARDED_INTERSTITIAL_ID = "ca-app-pub-8536898362439283/8951598105"

    private fun resolve(fromBuildConfig: String, fallback: String): String =
        fromBuildConfig.trim().ifEmpty { fallback }

    // App ID (same app - active)
    val ADMOB_APP_ID: String
        get() = resolve(BuildConfig.ADMOB_APP_ID, "ca-app-pub-8536898362439283~9400305222")

    // Banner (OLD - active: Iron). Fixed directly so stale .env/GitHub Secrets cannot override it.
    const val BANNER_AD_UNIT_ID: String = "ca-app-pub-8536898362439283/1497764476"

    // Interstitial (NEW - active, no older unit exists)
    val INTERSTITIAL_AD_UNIT_ID: String
        get() = resolve(BuildConfig.ADMOB_INTERSTITIAL_AD_UNIT_ID, "ca-app-pub-8536898362439283/8971779400")

    // Native Advanced (NEW - active)
    val NATIVE_ADVANCED_AD_UNIT_ID: String
        get() = resolve(BuildConfig.ADMOB_NATIVE_ADVANCED_AD_UNIT_ID, "ca-app-pub-8536898362439283/8907753114")

    // Rewarded (OLD - active). Fixed directly so stale .env/GitHub Secrets cannot override it.
    const val REWARDED_AD_UNIT_ID: String = "ca-app-pub-8536898362439283/7706567683"

    // Rewarded Interstitial (OLD - active: Gh). Fixed directly so stale .env/GitHub Secrets cannot override it.
    const val REWARDED_INTERSTITIAL_AD_UNIT_ID: String = "ca-app-pub-8536898362439283/5902632089"
}

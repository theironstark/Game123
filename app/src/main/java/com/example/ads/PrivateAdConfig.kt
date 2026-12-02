package com.example.ads

import com.example.BuildConfig

/**
 * AdMob identifiers for Game (Android).
 * - Debug builds (`BuildConfig.DEBUG == true`) use ONLY Google's official test App ID and
 *   official test Ad Unit IDs for every format.
 * - Release builds (`BuildConfig.DEBUG == false`) use the real production constants below.
 */
internal object PrivateAdConfig {
    const val APP_NAME = "Game"

    // Google's official AdMob test IDs (used exclusively in debug builds)
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_NATIVE_ADVANCED_ID = "ca-app-pub-3940256099942544/2247696110"
    const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"
    const val TEST_REWARDED_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/5354046379"

    // Real production AdMob IDs (used in release builds)
    const val RELEASE_APP_ID = "ca-app-pub-8536898362439283~9400305222"
    const val RELEASE_BANNER_ID = "ca-app-pub-8536898362439283/1497764476" // OLD (Iron)
    const val RELEASE_INTERSTITIAL_ID = "ca-app-pub-8536898362439283/8971779400" // NEW
    const val RELEASE_NATIVE_ADVANCED_ID = "ca-app-pub-8536898362439283/8907753114" // NEW
    const val RELEASE_REWARDED_ID = "ca-app-pub-8536898362439283/7706567683" // OLD
    const val RELEASE_REWARDED_INTERSTITIAL_ID = "ca-app-pub-8536898362439283/5902632089" // OLD (Gh)

    // Newer real Ad Unit IDs saved for easy switching back later
    const val NEW_BANNER_ID = "ca-app-pub-8536898362439283/6576716201"
    const val NEW_REWARDED_ID = "ca-app-pub-8536898362439283/6325434761"
    const val NEW_REWARDED_INTERSTITIAL_ID = "ca-app-pub-8536898362439283/8951598105"

    val ADMOB_APP_ID: String
        get() = if (BuildConfig.DEBUG) TEST_APP_ID else RELEASE_APP_ID

    val BANNER_AD_UNIT_ID: String
        get() = if (BuildConfig.DEBUG) TEST_BANNER_ID else RELEASE_BANNER_ID

    val INTERSTITIAL_AD_UNIT_ID: String
        get() = if (BuildConfig.DEBUG) TEST_INTERSTITIAL_ID else RELEASE_INTERSTITIAL_ID

    val NATIVE_ADVANCED_AD_UNIT_ID: String
        get() = if (BuildConfig.DEBUG) TEST_NATIVE_ADVANCED_ID else RELEASE_NATIVE_ADVANCED_ID

    val REWARDED_AD_UNIT_ID: String
        get() = if (BuildConfig.DEBUG) TEST_REWARDED_ID else RELEASE_REWARDED_ID

    val REWARDED_INTERSTITIAL_AD_UNIT_ID: String
        get() = if (BuildConfig.DEBUG) TEST_REWARDED_INTERSTITIAL_ID else RELEASE_REWARDED_INTERSTITIAL_ID
}

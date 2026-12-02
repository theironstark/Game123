package com.example.ads

/**
 * Private background monetization identifiers for Game (Android).
 * Strictly internal to the ad SDK layer — never exposed to UI composables or user-facing strings.
 */
internal object PrivateAdConfig {
    const val APP_NAME = "Game"
    const val ADMOB_APP_ID = "ca-app-pub-8536898362439283~9482081143"

    // Unity Ads Mediation Configuration (AdMob Mediation)
    const val UNITY_ADS_GAME_ID = "800462571"
    const val UNITY_PLACEMENT_BANNER = "BP_Banner_Android"
    const val UNITY_PLACEMENT_INTERSTITIAL = "BP_Interstitial_Android"
    const val UNITY_PLACEMENT_REWARDED = "BP_Rewarded_Android"

    // AdMob Ad Unit IDs
    const val BANNER_AD_UNIT_ID = "ca-app-pub-8536898362439283/6576716201"
    const val INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-8536898362439283/8971779400"
    const val NATIVE_ADVANCED_AD_UNIT_ID = "ca-app-pub-8536898362439283/8907753114"
    const val REWARDED_AD_UNIT_ID = "ca-app-pub-8536898362439283/6325434761"
    const val REWARDED_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-8536898362439283/8951598105"
}

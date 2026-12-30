package com.betapix.cubit

import android.app.Activity
import android.content.Context
import android.os.SystemClock
// import android.util.Log
import android.widget.Toast
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

/**
 * Loads and shows a single interstitial ad. Loading and showing happen on the main thread, only
 * one ad is ever in flight or cached, a cached ad older than an hour is thrown away, and the ad is
 * attempted on every third completed game. The caller's continuation always runs, so game
 * transitions (retry, next level, home) never hang when the ad is missing or fails.
 */
class InterstitialAdManager(
    context: Context,
    private val adUnitId: String = AdIds.INTERSTITIAL,
    private val isDebug: Boolean = false,
    private val showEveryNGames: Int = 3
) {
    companion object {
        private const val AD_EXPIRY_MS = 60L * 60L * 1000L // one hour
    }

    private val appContext = context.applicationContext
    private var interstitialAd: InterstitialAd? = null
    private var isLoading = false
    private var loadTimeElapsedMs = 0L
    private var gamesCompletedCount = 0

    /** True while the interstitial owns the screen, so the App Open / Rewarded ads stay out of its way. */
    var isShowingAd: Boolean = false
        private set

    fun isAdAvailable(): Boolean {
        val ad = interstitialAd ?: return false
        if ((SystemClock.elapsedRealtime() - loadTimeElapsedMs) >= AD_EXPIRY_MS) {
            interstitialAd = null
            return false
        }
        return true
    }

    /** Preloads an interstitial if none is cached or already loading. */
    fun loadAd() {
        if (isLoading || isAdAvailable()) return
        isLoading = true

        InterstitialAd.load(
            appContext,
            adUnitId,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    isLoading = false
                    interstitialAd = ad
                    loadTimeElapsedMs = SystemClock.elapsedRealtime()
                    showDebugToast("IN: LOAD")
                    // if (isDebug) Log.d("AdMediation", "Interstitial adapter: ${ad.responseInfo?.mediationAdapterClassName}")
                }

                override fun onAdFailedToLoad(adError: LoadAdError) {
                    isLoading = false
                    interstitialAd = null
                    showDebugToast("IN: FAIL")
                }
            }
        )
    }

    /**
     * Call at a natural game-end transition (retry, next level, home). Shows an interstitial every
     * [showEveryNGames] games when one is ready, otherwise returns at once, and always runs
     * [onFinished] so the transition is never blocked.
     */
    fun onGameCompletedAndMaybeShow(
        activity: Activity,
        isOtherFullScreenAdActive: Boolean = false,
        onFinished: () -> Unit
    ) {
        gamesCompletedCount++
        if (gamesCompletedCount < showEveryNGames || isOtherFullScreenAdActive) {
            if (!isAdAvailable()) loadAd()
            onFinished()
            return
        }

        showIfReady(activity) { wasShown ->
            if (wasShown) gamesCompletedCount = 0
            onFinished()
        }
    }

    /** Shows the cached interstitial if it is ready and valid; otherwise preloads and returns at once. */
    fun showIfReady(activity: Activity, onComplete: (wasShown: Boolean) -> Unit) {
        val ad = interstitialAd
        if (activity.isFinishing || activity.isDestroyed || !isAdAvailable() || ad == null) {
            loadAd()
            onComplete(false)
            return
        }

        var completed = false
        fun finishOnce(wasShown: Boolean) {
            if (completed) return
            completed = true
            onComplete(wasShown)
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                showDebugToast("IN: SHOW")
            }

            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                isShowingAd = false
                showDebugToast("IN: CLOSE")
                loadAd()
                finishOnce(true)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                interstitialAd = null
                isShowingAd = false
                showDebugToast("IN: FAIL")
                loadAd()
                finishOnce(false)
            }
        }

        // Drop the reference before showing so the single-use ad can never be shown twice.
        interstitialAd = null
        isShowingAd = true
        ad.show(activity)
    }

    private fun showDebugToast(message: String) {
        if (!isDebug) return
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }
}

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
import com.google.android.gms.ads.OnUserEarnedRewardListener
import com.google.android.gms.ads.rewarded.RewardItem
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/**
 * Loads and shows a single rewarded ad. Loading and showing happen on the main thread, only one ad
 * is ever in flight or cached, and a cached ad older than an hour is thrown away. The reward is
 * handed out only when Google's listener says the user earned it, and the caller's close callback
 * always runs so the Store and game-over screens never freeze.
 */
class RewardedAdManager(
    context: Context,
    private val adUnitId: String = AdIds.REWARDED,
    private val isDebug: Boolean = false
) {
    companion object {
        private const val AD_EXPIRY_MS = 60L * 60L * 1000L // one hour
    }

    private val appContext = context.applicationContext
    private var rewardedAd: RewardedAd? = null
    private var isLoading = false
    private var loadTimeElapsedMs = 0L

    /** Callers waiting on the next fetch; all get the same answer, since only one ad is ever in flight. */
    private val loadCallbacks = ArrayList<(Boolean) -> Unit>()

    var isShowingAd: Boolean = false
        private set

    fun isAdAvailable(): Boolean {
        val ad = rewardedAd ?: return false
        if ((SystemClock.elapsedRealtime() - loadTimeElapsedMs) >= AD_EXPIRY_MS) {
            rewardedAd = null
            return false
        }
        return true
    }

    /** Preloads a rewarded ad if none is cached or already loading. [onResult] fires with true once an ad is ready
     *  to show (immediately if one is already cached), or false when the fetch fails. */
    fun loadAd(onResult: ((Boolean) -> Unit)? = null) {
        if (isAdAvailable()) { onResult?.invoke(true); return }
        onResult?.let { loadCallbacks.add(it) }
        if (isLoading) return
        isLoading = true

        RewardedAd.load(
            appContext,
            adUnitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    isLoading = false
                    rewardedAd = ad
                    loadTimeElapsedMs = SystemClock.elapsedRealtime()
                    showDebugToast("RW: LOAD")
                    // if (isDebug) Log.d("AdMediation", "Rewarded adapter: ${ad.responseInfo?.mediationAdapterClassName}")
                    finishLoad(true)
                }

                override fun onAdFailedToLoad(adError: LoadAdError) {
                    isLoading = false
                    rewardedAd = null
                    showDebugToast("RW: FAIL")
                    finishLoad(false)
                }
            }
        )
    }

    /** Hands the finished fetch to everyone who asked to know; the list is drained so nobody is told twice. */
    private fun finishLoad(ok: Boolean) {
        if (loadCallbacks.isEmpty()) return
        val waiting = ArrayList(loadCallbacks)
        loadCallbacks.clear()
        waiting.forEach { it(ok) }
    }

    /**
     * Shows the cached rewarded ad when one is ready.
     * - [onRewardEarned] fires only when Google confirms the user watched enough to earn it.
     * - [onClosed] always fires on dismiss, failure, or no ad, so the caller never waits.
     */
    fun showAd(
        activity: Activity,
        onRewardEarned: (RewardItem) -> Unit,
        onClosed: (rewardEarned: Boolean) -> Unit = {}
    ) {
        if (isShowingAd || activity.isFinishing || activity.isDestroyed || !isAdAvailable()) {
            loadAd()
            onClosed(false)
            return
        }

        val ad = rewardedAd ?: run {
            loadAd()
            onClosed(false)
            return
        }

        var rewardEarned = false
        var closedNotified = false
        fun notifyClosedOnce() {
            if (closedNotified) return
            closedNotified = true
            isShowingAd = false
            onClosed(rewardEarned)
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                isShowingAd = true
                showDebugToast("RW: SHOW")
            }

            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                showDebugToast("RW: CLOSE")
                loadAd()
                notifyClosedOnce()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                rewardedAd = null
                showDebugToast("RW: FAIL")
                loadAd()
                notifyClosedOnce()
            }
        }

        // Drop the reference before showing so the single-use ad can never be shown twice.
        rewardedAd = null
        isShowingAd = true
        ad.show(activity, OnUserEarnedRewardListener { rewardItem ->
            rewardEarned = true
            onRewardEarned(rewardItem)
        })
    }

    private fun showDebugToast(message: String) {
        if (!isDebug) return
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }
}

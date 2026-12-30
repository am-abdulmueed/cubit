package com.betapix.cubit

import android.app.Activity
import android.content.Context
// import android.util.Log
import android.widget.Toast
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import java.util.Date

/**
 * Loads and shows a single App Open ad. Loading and showing must happen on the main thread.
 * Only one ad is ever in flight or cached, a cached ad older than four hours is thrown away,
 * and it never shows while another full-screen ad is on screen.
 */
class AppOpenAdManager(
    context: Context,
    private val adUnitId: String = AdIds.APP_OPEN,
    private val isDebug: Boolean = false
) {
    companion object {
        private const val FOUR_HOURS_MS = 4L * 3_600_000L
    }

    private val appContext = context.applicationContext
    private var appOpenAd: AppOpenAd? = null
    private var isLoadingAd = false
    private var loadTimeMs: Long = 0L

    var isShowingAd: Boolean = false
        private set

    fun isAdAvailable(): Boolean {
        val ad = appOpenAd ?: return false
        val isFresh = (Date().time - loadTimeMs) < FOUR_HOURS_MS
        if (!isFresh) {
            appOpenAd = null
            return false
        }
        return true
    }

    fun loadAd() {
        if (isLoadingAd || isAdAvailable()) return
        isLoadingAd = true

        AppOpenAd.load(
            appContext,
            adUnitId,
            AdRequest.Builder().build(),
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    appOpenAd = ad
                    isLoadingAd = false
                    loadTimeMs = Date().time
                    showDebugToast("OP: LOAD")
                    // if (isDebug) Log.d("AdMediation", "App open adapter: ${ad.responseInfo?.mediationAdapterClassName}")
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    appOpenAd = null
                    isLoadingAd = false
                    showDebugToast("OP: FAIL")
                }
            }
        )
    }

    fun showAdIfAvailable(
        activity: Activity,
        isOtherFullScreenAdActive: Boolean = false,
        onShowAdComplete: () -> Unit = {}
    ) {
        if (isShowingAd || isOtherFullScreenAdActive) {
            onShowAdComplete()
            return
        }

        if (activity.isFinishing || activity.isDestroyed || !isAdAvailable()) {
            onShowAdComplete()
            loadAd()
            return
        }

        val ad = appOpenAd ?: run {
            onShowAdComplete()
            loadAd()
            return
        }

        var completed = false
        fun finishOnce() {
            if (completed) return
            completed = true
            onShowAdComplete()
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                isShowingAd = true
                showDebugToast("OP: SHOW")
            }

            override fun onAdDismissedFullScreenContent() {
                appOpenAd = null
                isShowingAd = false
                showDebugToast("OP: CLOSE")
                finishOnce()
                loadAd()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                appOpenAd = null
                isShowingAd = false
                showDebugToast("OP: FAIL")
                finishOnce()
                loadAd()
            }
        }

        appOpenAd = null
        isShowingAd = true
        ad.show(activity)
    }

    private fun showDebugToast(message: String) {
        if (!isDebug) return
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }
}

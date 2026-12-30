package com.betapix.cubit

import android.app.Activity
// import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

/**
 * Owns the single standard 320x50 dp banner shown at the very bottom of the game screen, below the
 * board. The 50 dp height is reserved up front so the board never jumps when the ad finishes
 * loading, and nothing is shown when the available width is under 320 dp. All calls must be on the
 * main thread.
 */
class ProgrammaticBannerManager(
    private val activity: Activity,
    private val adUnitId: String = AdIds.FIXED_BANNER,
    private val isDebug: Boolean = false
) {
    companion object {
        private const val MIN_WIDTH_DP = 320f
        private const val RESERVED_HEIGHT_DP = 50f
    }

    private var adView: AdView? = null
    private var isLoadRequested = false

    /** Reserves the fixed 50 dp slot (or collapses it when the container is under 320 dp wide) before any ad exists. */
    fun reserveSlotHeight(container: ViewGroup) {
        val widthDp = resolveWidthDp(container)
        if (widthDp < MIN_WIDTH_DP) {
            container.visibility = View.GONE
            container.minimumHeight = 0
            return
        }

        container.minimumHeight = dpToPx(RESERVED_HEIGHT_DP)
    }

    /**
     * Attaches a standard 320x50 dp AdView into [container] (the bottom of the game screen, below the
     * board) if screen/container width >= 320 dp. Must be called on the main thread, after
     * initialization.
     */
    fun attachAndLoad(container: ViewGroup) {
        if (activity.isFinishing || activity.isDestroyed) return

        val widthDp = resolveWidthDp(container)
        if (widthDp < MIN_WIDTH_DP) {
            container.removeAllViews()
            container.visibility = View.GONE
            return
        }

        // Reserve the fixed height up front: the slot holds its size and the board above never shifts
        // when the ad arrives.
        container.minimumHeight = dpToPx(RESERVED_HEIGHT_DP)
        container.visibility = View.VISIBLE

        val existing = adView
        if (existing != null) {
            if (existing.parent !== container) {
                (existing.parent as? ViewGroup)?.removeView(existing)
                container.removeAllViews()
                container.addView(existing, createCenteredParams())
            }
            if (!isLoadRequested) {
                isLoadRequested = true
                existing.loadAd(AdRequest.Builder().build())
            }
            return
        }

        val newAdView = AdView(activity).apply {
            this.adUnitId = this@ProgrammaticBannerManager.adUnitId
            setAdSize(AdSize.BANNER)
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    showDebugToast("BN: LOAD")
                    // if (isDebug) Log.d("AdMediation", "Banner adapter: ${adView?.responseInfo?.mediationAdapterClassName}")
                }

                override fun onAdFailedToLoad(adError: LoadAdError) {
                    isLoadRequested = false
                    showDebugToast("BN: FAIL")
                }

                override fun onAdOpened() {
                    showDebugToast("BN: OPEN")
                }

                override fun onAdClosed() {
                    showDebugToast("BN: CLOSE")
                }
            }
        }

        adView = newAdView
        container.removeAllViews()
        container.addView(newAdView, createCenteredParams())

        isLoadRequested = true
        newAdView.loadAd(AdRequest.Builder().build())
    }

    /** The banner lives only on the game screen, so it is hidden whenever that screen goes away. */
    fun hideOnHomeScreen(container: ViewGroup?) {
        container?.removeAllViews()
        container?.visibility = View.GONE
    }

    fun onPause() {
        adView?.pause()
    }

    fun onResume() {
        adView?.resume()
    }

    fun destroy() {
        val current = adView ?: return
        (current.parent as? ViewGroup)?.removeView(current)
        current.destroy()
        adView = null
        isLoadRequested = false
    }

    /** Width in dp the banner slot spans: the container's inner width, or the full screen width. */
    private fun resolveWidthDp(container: ViewGroup): Float {
        val metrics = activity.resources.displayMetrics
        val widthPx = (container.width - container.paddingLeft - container.paddingRight)
            .takeIf { it > 0 } ?: metrics.widthPixels
        return widthPx / metrics.density
    }

    private fun createCenteredParams(): FrameLayout.LayoutParams {
        return FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            activity.resources.displayMetrics
        ).toInt()
    }

    private fun showDebugToast(message: String) {
        if (!isDebug || activity.isFinishing || activity.isDestroyed) return
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}

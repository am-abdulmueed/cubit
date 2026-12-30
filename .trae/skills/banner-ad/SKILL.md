---
name: android-admob-legacy-banner-ads
description: Step 2 — Implement AdMob Standard 320x50 dp Banner Ads in a pure programmatic classic Android Views (Kotlin) app at the bottom of the game screen (below the gameplay board, never on the home screen), reserving 50 dp height in advance to prevent layout jumps, skipping display when screen width is under 320 dp, loading on the main thread, and cleaning up with pause/resume/destroy.
---

# Android AdMob SDK (Legacy) — Standard 320x50 dp Banner Ads Skill

## Scope & Architecture Rules
- Target architecture: **Pure programmatic classic Android Views (Kotlin)** (`Activity`, `LinearLayout`, `FrameLayout`, `ScrollView` in Kotlin code — NO XML screen layouts and NO Jetpack Compose).
- **ONLY implement Banner Ads** in this step (do NOT add App Open, Interstitial, or Rewarded ads yet unless requested in later steps).
- Make **all** `adView.loadAd(...)` calls on the **main UI thread**, and only after `MobileAds` initialization has completed.
- Keep hardware acceleration enabled on the `Activity` hosting the banner (default is enabled; never set `android:hardwareAccelerated="false"` on ad-hosting activities).

## Placement, Size & Screen-Width Rules
1. **Placement (Game Screen Bottom Only):**
   - Place the banner container at the **very bottom of the game screen, below the gameplay board** (never on the home screen).
   - Keep it strictly outside active touch/tap controls and gameplay board cells so accidental clicks or board shifts do not happen.
   - Hide or detach the banner container when navigating back to the home screen or leaving the game screen.
2. **Size & Reserved Space (`320 × 50 dp`):**
   - Use standard `AdSize.BANNER` (`320 × 50 dp`).
   - Reserve `50 dp` (`TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 50f, metrics).toInt()`) on the programmatic container before/when setting up the slot so the gameplay board does not jump or resize when the ad finishes loading.
3. **Minimum Width Guard (`< 320 dp` Skip):**
   - Check available width in `dp` (`availableWidthPx / density`). If the screen or container width is **less than `320 dp`**, do **not** create or show the banner (keep container hidden/unloaded).

## Official Test Ad Unit ID (Debug / Development)
- **Android Banner Test IDs:**
  - Standard / Fixed Banner Test ID: `ca-app-pub-3940256099942544/6300978111`
  - (Anchored Adaptive Test ID if ever needed later: `ca-app-pub-3940256099942544/9214589741`)
- Never use production ad unit IDs in debug builds without test device configuration.

## Debug-Only Short Toasts (`BuildConfig.DEBUG` Only)
Show short debug toasts **only when `BuildConfig.DEBUG` is true** (never in release builds):
- `onAdLoaded`: `BN: LOAD`
- `onAdFailedToLoad`: `BN: FAIL`
- `onAdOpened`: `BN: OPEN`
- `onAdClosed`: `BN: CLOSE`

## Strict Lifecycle & Resource Cleanup
- Forward `Activity` lifecycle events to the banner manager:
  - `onPause()` -> `adView?.pause()`
  - `onResume()` -> `adView?.resume()`
  - `onDestroy()` -> remove `adView` from its parent `ViewGroup`, call `adView?.destroy()`, and set `adView = null` to prevent memory leaks.

## Reference Implementation (`ProgrammaticBannerManager.kt`)
```kotlin
package com.example.app.ads // Adjust to project package

import android.app.Activity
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

class ProgrammaticBannerManager(
    private val activity: Activity,
    private val adUnitId: String = TEST_BANNER_ID,
    private val isDebug: Boolean = false
) {
    companion object {
        const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
        private const val MIN_WIDTH_DP = 320f
        private const val RESERVED_HEIGHT_DP = 50f
    }

    private var adView: AdView? = null
    private var isLoadRequested = false

    fun reserveSlotHeight(container: ViewGroup) {
        val metrics = activity.resources.displayMetrics
        val widthDp = resolveWidthDp(container)
        if (widthDp < MIN_WIDTH_DP) {
            container.visibility = View.GONE
            container.minimumHeight = 0
            return
        }

        val heightPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            RESERVED_HEIGHT_DP,
            metrics
        ).toInt()
        container.minimumHeight = heightPx
    }

    /**
     * Attaches a standard 320x50 dp AdView into [container] (at the bottom of the game screen,
     * below the board) if screen/container width >= 320 dp. Must be called on the main thread.
     */
    fun attachAndLoad(container: ViewGroup) {
        if (activity.isFinishing || activity.isDestroyed) return

        val widthDp = resolveWidthDp(container)
        if (widthDp < MIN_WIDTH_DP) {
            container.removeAllViews()
            container.visibility = View.GONE
            return
        }

        reserveSlotHeight(container)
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

    fun hideOnHomeScreen(container: ViewGroup?) {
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

    private fun showDebugToast(message: String) {
        if (!isDebug || activity.isFinishing || activity.isDestroyed) return
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}
```

## Step 2 Verification Checklist
1. Banner appears **only on the game screen** at the very bottom **below the gameplay board**, and stays hidden/absent on the **home screen**.
2. Uses standard **`AdSize.BANNER` (`320 × 50 dp`)** with **`50 dp` reserved height** (`minimumHeight`) in advance so the board never jumps when the ad loads.
3. Skips showing/loading the banner when available width is **less than `320 dp`**.
4. `loadAd(...)` runs on the main thread after `MobileAds` initialization completes, using `ca-app-pub-3940256099942544/6300978111` in debug builds.
5. `onPause()`, `onResume()`, and `destroy()` are wired into the `Activity` lifecycle, debug toasts (`BN: LOAD`, `BN: FAIL`, `BN: OPEN`, `BN: CLOSE`) appear only when `BuildConfig.DEBUG` is true, and `./gradlew assembleDebug` succeeds.
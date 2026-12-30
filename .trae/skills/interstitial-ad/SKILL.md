---
name: android-admob-legacy-interstitial-ads
description: Step 3 — Implement AdMob Interstitial Ads in a pure programmatic classic Android Views (Kotlin) app with main-thread SDK calls, strict single-slot preloading, 1-hour cache expiration check, frequency cap (1 interstitial per 3 games), safe FullScreenContentCallback cleanup, and debug-only toasts.
---

# Android AdMob SDK (Legacy) — Interstitial Ads Skill

## Scope & Architecture Rules
- Target architecture: **Pure programmatic classic Android Views (Kotlin)** (`Activity`, `LinearLayout`, `FrameLayout`, `ScrollView` in Kotlin code — NO XML screen layouts and NO Jetpack Compose).
- **ONLY implement Interstitial Ads** in this step (do NOT add App Open or Rewarded ads yet unless requested in later steps).
- Make **all** `InterstitialAd.load(...)` and `interstitialAd.show(activity)` calls on the **main UI thread**, and only after `MobileAds` initialization has completed.

## Official Test Ad Unit ID (Debug / Development)
- **Android Interstitial Test ID:** `ca-app-pub-3940256099942544/1033173712`
- Never use live production ad unit IDs in debug builds without test device configuration.

## Debug-Only Short Toasts (`BuildConfig.DEBUG` Only)
Show short debug toasts **only when `BuildConfig.DEBUG` is true** (never in release builds):
- `onAdLoaded`: `IN: LOAD`
- `onAdFailedToLoad` / `onAdFailedToShowFullScreenContent`: `IN: FAIL`
- `onAdShowedFullScreenContent`: `IN: SHOW`
- `onAdDismissedFullScreenContent`: `IN: CLOSE`

## Core Interstitial Rules (Google Docs + Performance Guardrails)
1. **Strict Single-Slot Preloading (No Overlapping Loads):**
   - Maintain a single cached `InterstitialAd?` instance and an `isLoading` lock.
   - Never call `InterstitialAd.load(...)` if `isLoading` is `true` or an unexpired ad is already cached (`interstitialAd != null`).
   - Preload the next ad only after the current ad is dismissed, fails to show, or expires.
2. **1-Hour Cache Expiration:**
   - Interstitial ads expire after **1 hour** (`3,600,000 ms`). Track `loadTimeMs = SystemClock.elapsedRealtime()`; if an ad is older than 1 hour, discard it (`interstitialAd = null`) and load a fresh one.
3. **Single-Use Disposal & Non-Blocking Flow:**
   - An `InterstitialAd` can only be shown **once**. Always set `interstitialAd = null` and trigger `loadAd()` inside **both** `onAdDismissedFullScreenContent()` and `onAdFailedToShowFullScreenContent(adError)`.
   - Always invoke the caller's continuation callback (`onComplete()`) in **all** paths (ad dismissed, ad failed to show, or ad not ready) so gameplay transitions (Retry, Home, Next Level) never freeze or hang.
4. **Natural Transition Points & Frequency Cap (1 Ad Per 3 Games):**
   - Show interstitials only at natural pauses (e.g., level complete, game over -> retry/home, or between sessions) — never mid-drag or during active gameplay.
   - Track completed games (`gamesSinceLastAd`) and trigger an interstitial on every **3rd** completed game (`gamesSinceLastAd >= 3`), resetting the counter when shown.

## Reference Implementation (`InterstitialAdManager.kt`)
```kotlin
package com.example.app.ads // Adjust to project package

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

class InterstitialAdManager(
    context: Context,
    private val adUnitId: String = TEST_INTERSTITIAL_ID,
    private val isDebug: Boolean = false,
    private val showEveryNGames: Int = 3
) {
    companion object {
        const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
        private const val AD_EXPIRY_MS = 60L * 60L * 1000L // 1 hour
    }

    private val appContext = context.applicationContext
    private var interstitialAd: InterstitialAd? = null
    private var isLoading = false
    private var loadTimeElapsedMs = 0L
    private var gamesCompletedCount = 0

    fun isAdAvailable(): Boolean {
        val ad = interstitialAd ?: return false
        val isExpired = (SystemClock.elapsedRealtime() - loadTimeElapsedMs) >= AD_EXPIRY_MS
        if (isExpired) {
            interstitialAd = null
            return false
        }
        return true
    }

    /**
     * Preloads an interstitial ad on the main thread if none is currently loaded or loading.
     */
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
     * Call at natural game-end transitions. Shows an interstitial every [showEveryNGames] games
     * if ready, and always invokes [onFinished] so the UI never freezes.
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
            if (wasShown) {
                gamesCompletedCount = 0
            }
            onFinished()
        }
    }

    /**
     * Shows the cached interstitial if ready and valid; otherwise triggers preload and returns immediately.
     */
    fun showIfReady(
        activity: Activity,
        onComplete: (wasShown: Boolean) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed || !isAdAvailable()) {
            loadAd()
            onComplete(false)
            return
        }

        val ad = interstitialAd
        if (ad == null) {
            loadAd()
            onComplete(false)
            return
        }

        var completed = false
        fun finishOnce(shown: Boolean) {
            if (completed) return
            completed = true
            onComplete(shown)
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                showDebugToast("IN: SHOW")
            }

            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                showDebugToast("IN: CLOSE")
                loadAd()
                finishOnce(true)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                interstitialAd = null
                showDebugToast("IN: FAIL")
                loadAd()
                finishOnce(false)
            }
        }

        // Clear reference immediately so it can never be shown twice
        interstitialAd = null
        ad.show(activity)
    }

    private fun showDebugToast(message: String) {
        if (!isDebug) return
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }
}
```

## Step 3 Verification Checklist
1. `InterstitialAdManager` enforces strict single-slot preloading (`if (isLoading || isAdAvailable()) return`) and 1-hour expiry checks on the main thread.
2. `interstitialAd` is nulled out before/upon `show(activity)` and inside both `onAdDismissedFullScreenContent` and `onAdFailedToShowFullScreenContent`, followed by preloading the next ad.
3. Natural game transitions (Retry / Next Level / Home after game end) use the 3-game frequency cap and always proceed via `onFinished()` even if the ad fails or isn't loaded yet (zero UI freeze risk).
4. Debug toasts (`IN: LOAD`, `IN: SHOW`, `IN: CLOSE`, `IN: FAIL`) appear only when `BuildConfig.DEBUG` is true, and test ID `ca-app-pub-3940256099942544/1033173712` is used in debug builds.
5. `./gradlew assembleDebug` compiles cleanly with zero errors.




---

Interstitial Ad
Placement: Natural transition par—game khatam/completed hone ke baad jab user bahar jata hai ya aglay game ki taraf jata hai. Gameplay ke darmiyan nahi.
Frequency: Har 3 waqai khatam hue games ke baad ad dikhane ki koshish hoti hai. Rewarded Ad se continue karna game ko khatam nahi karta, isliye us par count nahi barhta. Ad ready na ho ya doosra full-screen ad chal raha ho to player ko wait nahi karwata.
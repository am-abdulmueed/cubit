---
name: android-admob-legacy-rewarded-ads
description: Step 5 — Implement AdMob Rewarded Ads in a pure programmatic classic Android Views (Kotlin) app with main-thread SDK calls, strict single-slot preloading, 1-hour cache expiration check, safe OnUserEarnedRewardListener + FullScreenContentCallback lifecycle, Store (+10 coins) and Game-Over (Continue / +2 min) reward hooks, coordination with Interstitial/App Open ads, and debug-only toasts.
---

# Android AdMob SDK (Legacy) — Rewarded Ads Skill

## Scope & Architecture Rules
- Target architecture: **Pure programmatic classic Android Views (Kotlin)** (`Activity`, `LinearLayout`, `FrameLayout`, `ScrollView`, programmatic `AlertDialog`/bottom sheets in Kotlin code — NO XML screen layouts and NO Jetpack Compose).
- Make **all** `RewardedAd.load(...)` and `rewardedAd.show(activity, ...)` calls on the **main UI thread**, and only after `MobileAds` initialization has completed.

## Official Test Ad Unit ID (Debug / Development)
- **Android Rewarded Test ID:** `ca-app-pub-3940256099942544/5224354917`
- Never use live production ad unit IDs in debug builds without test device configuration.

## Debug-Only Short Toasts (`BuildConfig.DEBUG` Only)
Show short debug toasts **only when `BuildConfig.DEBUG` is true** (never in release builds):
- `onAdLoaded`: `RW: LOAD`
- `onAdFailedToLoad` / `onAdFailedToShowFullScreenContent`: `RW: FAIL`
- `onAdShowedFullScreenContent`: `RW: SHOW`
- `onAdDismissedFullScreenContent`: `RW: CLOSE`

## Core Rewarded Rules (Google Docs + Gameplay Coordination)
1. **Strict Single-Slot Preloading & 1-Hour Cache Expiration:**
   - Maintain a single cached `RewardedAd?` instance, `isLoading` lock, and `loadTimeElapsedMs`.
   - Never call `RewardedAd.load(...)` while `isLoading` is `true` or an unexpired ad (`< 1 hour` / `< 3,600,000 ms`) is already cached.
   - Preload the next ad only after the current ad is dismissed, fails to show, or expires.
2. **Grant Reward ONLY in `OnUserEarnedRewardListener`:**
   - Set `fullScreenContentCallback` **before** calling `ad.show(activity, listener)`.
   - Grant the in-game reward **only** inside `OnUserEarnedRewardListener { rewardItem -> ... }` (set a `rewardEarned = true` flag there, and apply/finalize cleanly without ever rewarding inside `onAdDismissedFullScreenContent` if the user closed early).
3. **Single-Use Disposal & Non-Blocking Flow:**
   - Null out `rewardedAd` upon `show` and inside **both** `onAdDismissedFullScreenContent()` and `onAdFailedToShowFullScreenContent(adError)`, then trigger `loadAd()`.
   - Always invoke `onClosed(rewardEarned)` in every exit path (dismissed, failed to show, or not ready) so dialogs/buttons never freeze.
4. **Reward Use-Cases & Coordination with Interstitial / App Open Ads:**
   - **Store / Shop Button:** Watch Rewarded Ad -> grant **+10 coins** in `onUserEarnedReward`.
   - **Game-Over / Out-of-Moves / Time-Expired Dialog:** Watch Rewarded Ad -> **Continue** current game (e.g., clear space / grant **+2 minutes** in Time Attack) instead of ending the session.
   - **Mutual Ad Guard:** While a Rewarded Ad is active (`isShowingAd == true`), block `AppOpenAdManager` from triggering on resume, and do **not** stack an `InterstitialAd` immediately after a Rewarded "Continue" flow (a continued game is still the same session; only count the game toward the 3-game interstitial cycle once the run actually finishes).

## Reference Implementation (`RewardedAdManager.kt`)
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
import com.google.android.gms.ads.OnUserEarnedRewardListener
import com.google.android.gms.ads.rewarded.RewardItem
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

class RewardedAdManager(
    context: Context,
    private val adUnitId: String = TEST_REWARDED_ID,
    private val isDebug: Boolean = false
) {
    companion object {
        const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"
        private const val AD_EXPIRY_MS = 60L * 60L * 1000L // 1 hour
    }

    private val appContext = context.applicationContext
    private var rewardedAd: RewardedAd? = null
    private var isLoading = false
    private var loadTimeElapsedMs = 0L

    var isShowingAd: Boolean = false
        private set

    fun isAdAvailable(): Boolean {
        val ad = rewardedAd ?: return false
        val isExpired = (SystemClock.elapsedRealtime() - loadTimeElapsedMs) >= AD_EXPIRY_MS
        if (isExpired) {
            rewardedAd = null
            return false
        }
        return true
    }

    /**
     * Preloads a rewarded ad on the main thread if none is currently loaded or loading.
     */
    fun loadAd() {
        if (isLoading || isAdAvailable()) return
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
                }

                override fun onAdFailedToLoad(adError: LoadAdError) {
                    isLoading = false
                    rewardedAd = null
                    showDebugToast("RW: FAIL")
                }
            }
        )
    }

    /**
     * Shows the cached rewarded ad if ready.
     * - [onRewardEarned] fires ONLY when Google confirms the user earned the reward.
     * - [onClosed] ALWAYS fires when the ad closes or fails so UI never freezes.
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
```

## Step 5 Verification Checklist
1. `RewardedAdManager` enforces main-thread calls, strict single-slot preloading (`if (isLoading || isAdAvailable()) return`), and 1-hour expiration checks.
2. `fullScreenContentCallback` is set before `ad.show(activity, ...)` and rewards (+10 coins in Store; Continue / +2 min on Game Over) are granted strictly inside `OnUserEarnedRewardListener`.
3. `isShowingAd` prevents `AppOpenAdManager` from showing an App Open ad when returning from a Rewarded Ad, and Rewarded "Continue" does not trigger a back-to-back Interstitial Ad.
4. Debug toasts (`RW: LOAD`, `RW: SHOW`, `RW: CLOSE`, `RW: FAIL`) appear only when `BuildConfig.DEBUG` is true, and test ID `ca-app-pub-3940256099942544/5224354917` is used in debug builds.
5. `./gradlew assembleDebug` compiles cleanly with zero errors.


Rewarded Ad
Placement: User khud tap karta hai—game-over par “Watch Ad to Continue”, ya Store mein “Watch Ad & Earn 10 Coins”.
Ad poora dekhne par hi reward milta hai: game-over se continue karne ka faida, ya Store mein 10 coins.
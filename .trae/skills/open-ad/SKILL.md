---
name: android-admob-legacy-app-open-ads
description: Step 4 — Implement AdMob App Open Ads in a pure programmatic classic Android Views (Kotlin) app using Application + ProcessLifecycleOwner + ActivityLifecycleCallbacks, 4-hour expiration check, cold-start best practices, mutual full-screen ad guard, and debug-only toasts.
---

# Android AdMob SDK (Legacy) — App Open Ads Skill

## Scope & Architecture Rules
- Target architecture: **Pure programmatic classic Android Views (Kotlin)** (`Application`, `Activity`, `LinearLayout`, `FrameLayout`, `ScrollView` in Kotlin code — NO XML screen layouts and NO Jetpack Compose).
- **ONLY implement App Open Ads** in this step (do NOT add Rewarded Ads yet unless requested in later steps).
- Make **all** `AppOpenAd.load(...)` and `appOpenAd.show(activity)` calls on the **main UI thread**, and only after `MobileAds` initialization has completed.

## Gradle & Manifest Prerequisites
1. **Gradle Dependency (`app/build.gradle.kts`):**
   Ensure `androidx.lifecycle:lifecycle-process` is included alongside `play-services-ads:25.5.0`:
   ```kotlin
   implementation("androidx.lifecycle:lifecycle-process:2.8.3")
   ```
2. **`AndroidManifest.xml` Application Class:**
   Register your custom `Application` subclass in `<application android:name=".YourApplication" ...>` so `ActivityLifecycleCallbacks` and `ProcessLifecycleOwner` run globally across the app.

## Official Test Ad Unit ID (Debug / Development)
- **Android App Open Test ID:** `ca-app-pub-3940256099942544/9257395921`
- Never use live production ad unit IDs in debug builds without test device configuration.

## Debug-Only Short Toasts (`BuildConfig.DEBUG` Only)
Show short debug toasts **only when `BuildConfig.DEBUG` is true** (never in release builds):
- `onAdLoaded`: `OP: LOAD`
- `onAdFailedToLoad` / `onAdFailedToShowFullScreenContent`: `OP: FAIL`
- `onAdShowedFullScreenContent`: `OP: SHOW`
- `onAdDismissedFullScreenContent`: `OP: CLOSE`

## Core App Open Rules (Google Docs + Performance Guardrails)
1. **Strict Single-Slot Preloading & 4-Hour Expiration:**
   - Maintain a single `AppOpenAd?` instance, `isLoadingAd` lock, and `loadTimeMs`.
   - Never call `AppOpenAd.load(...)` while `isLoadingAd` is `true` or an unexpired ad (`< 4 hours` / `< 14,400,000 ms`) is already cached.
   - If a cached ad is 4 hours or older, discard it (`appOpenAd = null`) and preload a fresh one.
2. **Track Current Non-Ad `Activity` Safely:**
   - Implement `Application.ActivityLifecycleCallbacks`.
   - In `onActivityStarted(activity)`, update `currentActivity = activity` **only when `!appOpenAdManager.isShowingAd`** (so `AdActivity` never overwrites the host activity), and clear `currentActivity` in `onActivityDestroyed` if it matches.
3. **Foreground Trigger (`DefaultLifecycleObserver`):**
   - Register `ProcessLifecycleOwner.get().lifecycle.addObserver(this)` in `Application.onCreate()`.
   - In `onStart(owner)`, show the App Open ad if available and `currentActivity` is valid (`!isFinishing && !isDestroyed`).
4. **Mutual Full-Screen Ad Guard & Cold-Start Best Practice:**
   - Never show an App Open ad if `isShowingAd` is already `true` OR another full-screen ad (Interstitial / Rewarded) is active or just dismissed.
   - On cold starts, never interrupt active gameplay mid-screen if an ad arrives late; show on loading/launch windows or subsequent foreground transitions, and after first few sessions if configured.

## Reference Implementation (`AppOpenAdManager.kt` + `Application` Wiring)
```kotlin
package com.example.app.ads // Adjust to project package

import android.app.Activity
import android.content.Context
import android.widget.Toast
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import java.util.Date

class AppOpenAdManager(
    context: Context,
    private val adUnitId: String = TEST_APP_OPEN_ID,
    private val isDebug: Boolean = false
) {
    companion object {
        const val TEST_APP_OPEN_ID = "ca-app-pub-3940256099942544/9257395921"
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
```

### `Application` Class Integration Pattern
```kotlin
class App : Application(), Application.ActivityLifecycleCallbacks, DefaultLifecycleObserver {
    lateinit var appOpenAdManager: AppOpenAdManager
        private set
    private var currentActivity: Activity? = null

    override fun onCreate() {
        super<Application>.onCreate()
        registerActivityLifecycleCallbacks(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        appOpenAdManager = AppOpenAdManager(this, isDebug = BuildConfig.DEBUG)
    }

    override fun onStart(owner: LifecycleOwner) {
        super.onStart(owner)
        val activity = currentActivity ?: return
        appOpenAdManager.showAdIfAvailable(activity)
    }

    override fun onActivityStarted(activity: Activity) {
        if (!appOpenAdManager.isShowingAd) {
            currentActivity = activity
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (currentActivity === activity) {
            currentActivity = null
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
}
```

## Step 4 Verification Checklist
1. `androidx.lifecycle:lifecycle-process` is in `app/build.gradle.kts`, and the `Application` subclass is registered in `AndroidManifest.xml`.
2. `AppOpenAdManager` enforces single-slot preloading (`isLoadingAd || isAdAvailable()`), 4-hour expiration, and `BuildConfig.DEBUG`-only toasts (`OP: LOAD`, `OP: SHOW`, `OP: CLOSE`, `OP: FAIL`).
3. `ActivityLifecycleCallbacks` tracks `currentActivity` only when `!isShowingAd`, and `DefaultLifecycleObserver.onStart` triggers `showAdIfAvailable(...)` cleanly without colliding with Interstitial ads.
4. `appOpenAd` is nulled and reloaded on both `onAdDismissedFullScreenContent` and `onAdFailedToShowFullScreenContent`.
5. `./gradlew assembleDebug` compiles cleanly with zero errors.
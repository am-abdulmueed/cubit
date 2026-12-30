package com.betapix.cubit

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

/**
 * Owns the App Open ad for the whole process: it tracks the current activity, gathers ad consent once, and
 * shows the App Open ad whenever the app comes back to the foreground.
 */
class CubitApp : Application(), Application.ActivityLifecycleCallbacks, DefaultLifecycleObserver {

    lateinit var appOpenAdManager: AppOpenAdManager
        private set

    lateinit var consentManager: ConsentManager
        private set

    /** Set by the game screen: true while an Interstitial or Rewarded ad owns the screen, so an App Open ad never lands on top of it. */
    var isOtherFullScreenAdShowing: (() -> Boolean)? = null

    /** Set by the game screen: runs once the ad SDK is ready to load ads (consent resolved, SDK initialized). */
    var onAdsReady: (() -> Unit)? = null

    /** True only once consent allowed ads and the SDK is up, so nothing touches the ad SDK before consent resolves. */
    @Volatile
    var adsAllowed = false
        private set

    private var consentGathered = false
    private var adsStarted = false
    private var currentActivity: Activity? = null

    override fun onCreate() {
        super<Application>.onCreate()
        registerActivityLifecycleCallbacks(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        appOpenAdManager = AppOpenAdManager(this, AdIds.APP_OPEN, BuildConfig.DEBUG)
        consentManager = ConsentManager(this, BuildConfig.DEBUG)
    }

    /** The app came to the foreground: show the App Open ad, but only once consent has cleared us to use one. */
    override fun onStart(owner: LifecycleOwner) {
        val activity = currentActivity ?: return
        if (!adsAllowed) return
        appOpenAdManager.showAdIfAvailable(activity, isOtherFullScreenAdShowing?.invoke() == true)
    }

    override fun onActivityStarted(activity: Activity) {
        // Keep the host activity, but never let the ad's own AdActivity take its place.
        if (!appOpenAdManager.isShowingAd) currentActivity = activity
        // No ad may be requested before consent is resolved, so gather it once, on the first real screen.
        if (!consentGathered) { consentGathered = true; gatherConsent(activity) }
    }

    /** Asks for consent, then starts the ad SDK once — and only if consent allows ads to be requested at all. */
    private fun gatherConsent(activity: Activity) {
        consentManager.gatherConsent(activity) {
            if (consentManager.canRequestAds) startAdsOnce()
        }
    }

    /** Initialises the SDK on a background thread and preloads the App Open ad, exactly once per process. */
    private fun startAdsOnce() {
        if (adsStarted) return
        adsStarted = true
        AdMobInitializer.initialize(this) {
            adsAllowed = true
            appOpenAdManager.loadAd()
            onAdsReady?.invoke()
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (currentActivity === activity) currentActivity = null
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
}

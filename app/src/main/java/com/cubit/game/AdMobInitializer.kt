package com.betapix.cubit

import android.content.Context
// import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Initializes the Google Mobile Ads SDK exactly once, on a background thread, so app startup
 * never blocks the UI thread. Every caller's [onComplete] runs once initialization has finished
 * (or immediately if it already has).
 */
object AdMobInitializer {
    private val started = AtomicBoolean(false)
    private val ready = AtomicBoolean(false)
    private val pending = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun initialize(
        context: Context,
        testDeviceIds: List<String> = emptyList(),
        onComplete: () -> Unit = {}
    ) {
        if (ready.get()) {
            onComplete()
            return
        }
        pending.add(onComplete)
        if (started.getAndSet(true)) return

        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            if (testDeviceIds.isNotEmpty()) {
                val configuration = RequestConfiguration.Builder()
                    .setTestDeviceIds(testDeviceIds)
                    .build()
                MobileAds.setRequestConfiguration(configuration)
            }

            MobileAds.initialize(appContext) { status ->
                // Mediation adapters initialize here too; log each one's state so a network that failed to come up
                // is visible in debug builds instead of silently shrinking the ad pool.
                // if (BuildConfig.DEBUG) {
                //     status.adapterStatusMap.forEach { (adapterClass, adapterStatus) ->
                //         Log.d(
                //             "AdMediation",
                //             "Adapter: $adapterClass, State: ${adapterStatus.initializationState}, " +
                //                 "Description: ${adapterStatus.description}, Latency: ${adapterStatus.latency}ms"
                //         )
                //     }
                // }
                ready.set(true)
                pending.forEach { it() }
                pending.clear()
            }
        }
    }
}

/** Google's official sample Android ad unit IDs. Development/testing only — never ship clicks here. */
object AdIds {
    const val APP_OPEN = "ca-app-pub-3940256099942544/9257395921"
    const val FIXED_BANNER = "ca-app-pub-3940256099942544/6300978111"
    const val INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
    const val REWARDED = "ca-app-pub-3940256099942544/5224354917"
}

package com.betapix.cubit

import android.app.Activity
import android.content.Context
import android.widget.Toast
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.google.android.ump.UserMessagingPlatform

/**
 * Wraps the Google User Messaging Platform: it asks for consent on every launch, shows the form when the
 * player's region requires one, and answers whether ads may be requested at all. Every call runs on the main
 * thread, and the debug helpers (test geography, test devices, reset) only ever take effect in debug builds.
 */
class ConsentManager(
    context: Context,
    private val isDebug: Boolean = false,
    private val testDeviceHashedIds: List<String> = emptyList(),
    private val debugGeography: Int? = null
) {
    private val appContext = context.applicationContext
    private val consentInformation: ConsentInformation = UserMessagingPlatform.getConsentInformation(appContext)

    /** False until consent is resolved, and false for good if the player is in a region that refuses ads. */
    val canRequestAds: Boolean
        get() = consentInformation.canRequestAds()

    /** True only where the law asks for a persistent way back into the privacy choices. */
    val isPrivacyOptionsRequired: Boolean
        get() = consentInformation.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    /**
     * Updates the consent state, then shows the consent form when one is required. [onConsentGatheringComplete]
     * runs either way — including on failure, so consent gathered in an earlier session still counts — and the
     * caller uses it to check [canRequestAds] before letting the ad SDK start.
     */
    fun gatherConsent(activity: Activity, onConsentGatheringComplete: (error: FormError?) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) {
            onConsentGatheringComplete(null)
            return
        }

        consentInformation.requestConsentInfoUpdate(
            activity,
            buildConsentRequestParameters(activity),
            {
                showDebugToast("UMP: OK")
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                    if (formError != null) showDebugToast("UMP: ERR") else showDebugToast("UMP: DONE")
                    onConsentGatheringComplete(formError)
                }
            },
            { requestConsentError ->
                showDebugToast("UMP: ERR")
                onConsentGatheringComplete(requestConsentError)
            }
        )
    }

    /** Re-opens the privacy form so the player can change an earlier choice; the caller re-reads the state after. */
    fun showPrivacyOptionsForm(activity: Activity, onDismissed: (error: FormError?) -> Unit = {}) {
        if (activity.isFinishing || activity.isDestroyed) {
            onDismissed(null)
            return
        }

        UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
            if (formError != null) showDebugToast("UMP: ERR") else showDebugToast("UMP: DONE")
            onDismissed(formError)
        }
    }

    /** Clears the stored consent state so the next launch asks again. Debug builds only. */
    fun resetConsentForTesting() {
        if (!isDebug) return
        consentInformation.reset()
    }

    private fun buildConsentRequestParameters(activity: Activity): ConsentRequestParameters {
        val builder = ConsentRequestParameters.Builder()
        if (isDebug && (testDeviceHashedIds.isNotEmpty() || debugGeography != null)) {
            val debugBuilder = ConsentDebugSettings.Builder(activity)
            testDeviceHashedIds.forEach { id -> if (id.isNotBlank()) debugBuilder.addTestDeviceHashedId(id) }
            debugGeography?.let { debugBuilder.setDebugGeography(it) }
            builder.setConsentDebugSettings(debugBuilder.build())
        }
        return builder.build()
    }

    private fun showDebugToast(message: String) {
        if (!isDebug) return
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }
}

---
name: android-ump-consent-sdk
description: Implement the Google User Messaging Platform (UMP) SDK in a pure programmatic classic Android Views (Kotlin) app with requestConsentInfoUpdate(), loadAndShowConsentFormIfRequired(), canRequestAds() ad-request gating, privacy options entry point support, debug geography/test device helpers, and debug-only short toasts.
---

# Google UMP Consent SDK Skill (Programmatic Classic Android Views — Kotlin)

## Scope & Architecture Rules
- Target architecture: **Pure programmatic classic Android Views (Kotlin)** (`Activity`, `LinearLayout`, `FrameLayout`, `ScrollView`, programmatic buttons/dialogs in Kotlin code — NO XML screen layouts and NO Jetpack Compose).
- Make **all** UMP SDK calls (`requestConsentInfoUpdate`, `loadAndShowConsentFormIfRequired`, `showPrivacyOptionsForm`, `canRequestAds`, `privacyOptionsRequirementStatus`) on the **main UI thread**.
- Gate `MobileAds` initialization and any ad loading/showing on `consentInformation.canRequestAds()`, using an atomic/boolean guard so initialization and initial ad requests run **at most once** per session.

## Gradle & Manifest Prerequisites
1. **Gradle Dependency (`app/build.gradle.kts`):**
   ```kotlin
   implementation("com.google.android.ump:user-messaging-platform:4.0.0")
   ```
   *(Compatible with Android API level 21+; project uses `minSdk = 24`, `compileSdk = 35`.)*
2. **`AndroidManifest.xml` Application ID:**
   Ensure `<meta-data android:name="com.google.android.gms.ads.APPLICATION_ID" ... />` is present inside `<application>`.

## Debug-Only Short Toasts (`BuildConfig.DEBUG` Only)
Show short debug toasts **only when `BuildConfig.DEBUG` is true** (never in release builds):
- Consent info updated / ready: `UMP: OK`
- Consent update or form error: `UMP: ERR`
- Privacy form dismissed / updated: `UMP: DONE`

## Core UMP Consent Rules
1. **Update Consent Info on Every App Launch:**
   - Obtain `consentInformation = UserMessagingPlatform.getConsentInformation(appContext)`.
   - Call `consentInformation.requestConsentInfoUpdate(activity, params, onSuccess, onFailure)` on every launch before checking `canRequestAds()`.
2. **Load & Show Form If Required:**
   - Inside `onSuccess`, call `UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError -> ... }`. If no form is required, UMP invokes the callback immediately.
   - Inside `onFailure`, still check `consentInformation.canRequestAds()` so previously gathered consent from an earlier session can still be honored.
3. **Prevent Redundant Ad Initialization / Requests:**
   - Guard ad SDK initialization with a boolean/AtomicBoolean flag so checking `canRequestAds()` both right after `requestConsentInfoUpdate` and after `loadAndShowConsentFormIfRequired` does not trigger duplicate initialization or duplicate ad loads.
4. **Privacy Options Entry Point:**
   - Expose `isPrivacyOptionsRequired` based on `consentInformation.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED`.
   - When `true`, show a programmatic privacy options button/action (e.g., on the home/settings screen) that calls `UserMessagingPlatform.showPrivacyOptionsForm(activity) { ... }` and re-checks `canRequestAds()` afterwards. When `false`, keep that control hidden (`View.GONE`).
5. **Testing & Debug Geography Safety:**
   - Emulators are test devices by default in UMP.
   - Any `ConsentDebugSettings` (`addTestDeviceHashedId`, `setDebugGeography`) or `consentInformation.reset()` must be guarded behind `isDebug` (`BuildConfig.DEBUG`) and never active in release builds.

## Reference Implementation (`ConsentManager.kt`)
```kotlin
package com.example.app.ads // Adjust to project package

import android.app.Activity
import android.content.Context
import android.widget.Toast
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentForm
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.google.android.ump.UserMessagingPlatform

class ConsentManager(
    context: Context,
    private val isDebug: Boolean = false,
    private val testDeviceHashedIds: List<String> = emptyList(),
    private val debugGeography: Int? = null
) {
    private val appContext = context.applicationContext
    private val consentInformation: ConsentInformation =
        UserMessagingPlatform.getConsentInformation(appContext)

    val canRequestAds: Boolean
        get() = consentInformation.canRequestAds()

    val isPrivacyOptionsRequired: Boolean
        get() = consentInformation.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun gatherConsent(
        activity: Activity,
        onConsentGatheringComplete: (error: FormError?) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            onConsentGatheringComplete(null)
            return
        }

        val params = buildConsentRequestParameters(activity)

        consentInformation.requestConsentInfoUpdate(
            activity,
            params,
            {
                showDebugToast("UMP: OK")
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                    if (formError != null) {
                        showDebugToast("UMP: ERR")
                    } else {
                        showDebugToast("UMP: DONE")
                    }
                    onConsentGatheringComplete(formError)
                }
            },
            { requestConsentError ->
                showDebugToast("UMP: ERR")
                onConsentGatheringComplete(requestConsentError)
            }
        )
    }

    fun showPrivacyOptionsForm(
        activity: Activity,
        onDismissed: (error: FormError?) -> Unit = {}
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            onDismissed(null)
            return
        }

        UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
            if (formError != null) {
                showDebugToast("UMP: ERR")
            } else {
                showDebugToast("UMP: DONE")
            }
            onDismissed(formError)
        }
    }

    fun resetConsentForTesting() {
        if (!isDebug) return
        consentInformation.reset()
    }

    private fun buildConsentRequestParameters(activity: Activity): ConsentRequestParameters {
        val builder = ConsentRequestParameters.Builder()
        if (isDebug && (testDeviceHashedIds.isNotEmpty() || debugGeography != null)) {
            val debugBuilder = ConsentDebugSettings.Builder(activity)
            testDeviceHashedIds.forEach { id ->
                if (id.isNotBlank()) debugBuilder.addTestDeviceHashedId(id)
            }
            debugGeography?.let { geo ->
                debugBuilder.setDebugGeography(geo)
            }
            builder.setConsentDebugSettings(debugBuilder.build())
        }
        return builder.build()
    }

    private fun showDebugToast(message: String) {
        if (!isDebug) return
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }
}
```

## Verification Checklist
1. `com.google.android.ump:user-messaging-platform:4.0.0` is added in `app/build.gradle.kts`.
2. `gatherConsent(...)` runs `requestConsentInfoUpdate(...)` on launch followed by `loadAndShowConsentFormIfRequired(...)`, and gates `MobileAds` initialization / ad loading on `canRequestAds` without duplicate initialization.
3. A programmatic privacy options button/entry point respects `isPrivacyOptionsRequired` (`VISIBLE` when required, `GONE` otherwise) and launches `showPrivacyOptionsForm(...)`.
4. Any `ConsentDebugSettings` or `reset()` calls are gated on `BuildConfig.DEBUG`, and debug toasts (`UMP: OK`, `UMP: ERR`, `UMP: DONE`) appear only in debug builds.
5. `./gradlew assembleDebug` compiles cleanly with zero errors.
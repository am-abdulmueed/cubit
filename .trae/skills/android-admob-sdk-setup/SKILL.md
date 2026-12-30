---
name: android-admob-legacy-sdk-setup
description: Step 1 only — Integrate and configure the Google Mobile Ads SDK (Legacy) in a pure programmatic classic Android Views (Kotlin) app, including Gradle dependencies, AndroidManifest.xml setup, background SDK initialization, test mode/demo IDs, and ANR-free startup optimizations. Do NOT implement Banner, App Open, Interstitial, or Rewarded ad formats yet.
---

# Android AdMob SDK (Legacy) — Step 1 Setup Skill

## Scope Guardrail (CRITICAL)
- **ONLY execute Step 1 (SDK integration, Manifest configuration, background initialization, and test mode configuration).**
- **DO NOT** create or wire up **Banner**, **App Open**, **Interstitial**, or **Rewarded** ad managers, containers, or UI yet. Those will be implemented in later steps.
- Target architecture: **Pure programmatic classic Android Views (Kotlin)** (`Activity`, `LinearLayout`, `FrameLayout`, `ScrollView` in Kotlin code — no Jetpack Compose and no XML screen layouts).

---

## 1. App & Gradle Prerequisites
Verify and configure the Android project build files:
1. **SDK Versions (`app/build.gradle.kts` or `app/build.gradle`):**
   - `minSdk` must be **24 or higher**.
   - `compileSdk` must be **35 or higher**.
2. **Repositories (`settings.gradle.kts` or `settings.gradle`):**
   Ensure `google()` and `mavenCentral()` are present in both `pluginManagement.repositories` and `dependencyResolutionManagement.repositories`.
3. **Google Mobile Ads SDK (Legacy) Dependency (`app/build.gradle.kts`):**
   ```kotlin
   dependencies {
       implementation("com.google.android.gms:play-services-ads:25.5.0")
   }
   ```
   *(Ensure Kotlin coroutines `kotlinx-coroutines-android` is available if using `CoroutineScope(Dispatchers.IO)` for background initialization.)*

---

## 2. `AndroidManifest.xml` Configuration
1. **AdMob Application ID (Required):**
   Inside `<application>`, add the `<meta-data>` tag for `com.google.android.gms.ads.APPLICATION_ID`.
   - During development/testing, use Google's official sample App ID: `ca-app-pub-3940256099942544~3347511713` (or keep production IDs configurable via build config / manifest placeholders for release builds).
   ```xml
   <manifest xmlns:android="[http://schemas.android.com/apk/res/android](http://schemas.android.com/apk/res/android)">
       <application ...>
           <!-- Sample AdMob App ID for development/testing -->
           <meta-data
               android:name="com.google.android.gms.ads.APPLICATION_ID"
               android:value="ca-app-pub-3940256099942544~3347511713" />
       </application>
   </manifest>
   ```
   - Never omit this `<meta-data>` tag, otherwise the app crashes at launch with `Missing application ID`.
2. **`AD_ID` Permission Note:**
   - Because SDK `25.5.0` is `>= 20.4.0`, `com.google.android.gms.permission.AD_ID` is merged automatically by the SDK; no manual `<uses-permission>` entry is needed.
3. **Startup & Ad Loading Optimization Flags:**
   - In GMA SDK `24.0.0+` (including `25.5.0`), `com.google.android.gms.ads.flag.OPTIMIZE_INITIALIZATION` and `com.google.android.gms.ads.flag.OPTIMIZE_AD_LOADING` default to `true`. Keep initialization off the main UI thread as the primary optimization.

---

## 3. Background SDK Initialization (ANR-Free)
Initialize `MobileAds` **once** at app startup on a **background thread** so the UI thread is never blocked and ANRs are avoided:

```kotlin
import android.content.Context
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object AdMobInitializer {
    private val isInitialized = AtomicBoolean(false)

    fun initialize(
        context: Context,
        testDeviceIds: List<String> = emptyList(),
        onComplete: () -> Unit = {}
    ) {
        if (isInitialized.getAndSet(true)) {
            onComplete()
            return
        }

        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            if (testDeviceIds.isNotEmpty()) {
                val configuration = RequestConfiguration.Builder()
                    .setTestDeviceIds(testDeviceIds)
                    .build()
                MobileAds.setRequestConfiguration(configuration)
            }

            MobileAds.initialize(appContext) {
                onComplete()
            }
        }
    }
}
```
- Call `AdMobInitializer.initialize(this)` once from the app's `Application.onCreate()` or launcher `Activity.onCreate()` (after any child-directed / under-age / consent flags are configured, if applicable).
- Ensure any UI or ad-loading work inside `onComplete` switches back to the main thread (`Dispatchers.Main` / `runOnUiThread`) when later steps are added.

---

## 4. Test Mode & Official Demo Ad Unit IDs (Reference Only for Next Steps)
- **Debug / Development Safety:** Never use live production ad unit IDs with real clicks during development.
- **Test Devices:**
  - Android Emulators are automatically treated as test devices.
  - Physical test devices can be added via `RequestConfiguration.Builder().setTestDeviceIds(...)` in debug builds only (`BuildConfig.DEBUG`) — **never ship hardcoded test device IDs in release builds**.
- **Official Android Demo Ad Unit IDs (save as constants in a debug/test config object for upcoming steps, do NOT load ads yet):**
  - `APP_OPEN`: `ca-app-pub-3940256099942544/9257395921`
  - `ANCHORED_ADAPTIVE_BANNER`: `ca-app-pub-3940256099942544/9214589741`
  - `FIXED_BANNER`: `ca-app-pub-3940256099942544/6300978111`
  - `INTERSTITIAL`: `ca-app-pub-3940256099942544/1033173712`
  - `REWARDED`: `ca-app-pub-3940256099942544/5224354917`

---

## 5. Step 1 Verification Checklist
Before finishing Step 1, verify:
1. `minSdk >= 24` and `compileSdk >= 35` in Gradle.
2. `com.google.android.gms:play-services-ads:25.5.0` resolves and compiles cleanly.
3. `AndroidManifest.xml` contains `<meta-data android:name="com.google.android.gms.ads.APPLICATION_ID" ... />`.
4. `MobileAds.initialize(...)` runs once on `Dispatchers.IO` (background thread) without blocking startup.
5. No Banner, App Open, Interstitial, or Rewarded ads are loaded or displayed yet.
6. Project builds cleanly (`./gradlew assembleDebug`).
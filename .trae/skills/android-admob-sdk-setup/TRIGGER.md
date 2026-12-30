Use the `android-admob-legacy-sdk-setup` skill and complete ONLY Step 1 in our Kotlin Android project:
1. Check `minSdk >= 24`, `compileSdk >= 35`, repositories, and add `com.google.android.gms:play-services-ads:25.5.0`.
2. Add the required `com.google.android.gms.ads.APPLICATION_ID` meta-data tag in `AndroidManifest.xml` with the sample test App ID.
3. Create `AdMobInitializer` to initialize `MobileAds` once on a background thread (`Dispatchers.IO`) at app startup, plus a constants holder for Google's official Android demo test ad unit IDs.
4. Do NOT implement Banner, App Open, Interstitial, or Rewarded ads yet. Run `./gradlew assembleDebug` to verify the build.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing comes from keystore.properties in the repo root (written by CI) or app/key.properties for local
// builds; neither is in git. Without one, release builds come out unsigned, which is what F-Droid's build server
// expects before it checks the result against our signed APK.
val keystore = Properties().apply {
    val source = listOf(rootProject.file("keystore.properties"), file("key.properties")).firstOrNull { it.exists() }
    source?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.betapix.cubit"
    compileSdk = 36
    defaultConfig {
        applicationId = "me.abdulmueed.cubit"
        minSdk = 24
        targetSdk = 36
        versionCode = 39
        versionName = "1.15.0"
        manifestPlaceholders["appLabel"] = "Cubit"
    }
    buildFeatures { buildConfig = true }
    // Each store has its own update implementation in src/<flavour>/StoreUpdates.kt. The Play flavour
    // also omits donation and tester prompts.
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"; buildConfigField("boolean", "DONATE", "true"); buildConfigField("boolean", "TESTER_ASK", "true")
            buildConfigField("String", "APK", "\"Cubit.apk\"")
        }
        create("clone") {
            dimension = "store"; buildConfigField("boolean", "DONATE", "true"); buildConfigField("boolean", "TESTER_ASK", "false")
            buildConfigField("String", "APK", "\"Cubit-clone.apk\"")
            applicationIdSuffix = ".clone"
            manifestPlaceholders["appLabel"] = "Cubit Clone"
        }
        create("fdroid") { dimension = "store"; buildConfigField("boolean", "DONATE", "true"); buildConfigField("boolean", "TESTER_ASK", "false") }
        create("play") { dimension = "store"; buildConfigField("boolean", "DONATE", "false"); buildConfigField("boolean", "TESTER_ASK", "false") }
    }
    signingConfigs {
        if (keystore.isNotEmpty()) create("release") {
            storeFile = file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
            vcsInfo.include = false // the embedded git commit would make builds from a source tarball differ
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
    // Keep the APK reproducible: no build-time dependency metadata blob (F-Droid also can't read Google's encrypted one).
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

dependencies {
    // Play Store's update flow is isolated to this flavour.
    "playImplementation"("com.google.android.play:app-update:2.1.0")
    testImplementation("junit:junit:4.13.2")
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.lifecycle:lifecycle-process:2.8.3")

    // AdMob Mediation adapters and the third-party SDKs they wrap.
    // implementation("com.google.ads.mediation:applovin:13.7.1.0")
    // implementation("com.google.ads.mediation:chartboost:9.14.1.0")
    // implementation("com.google.ads.mediation:inmobi:11.6.0.0")
    // implementation("com.google.ads.mediation:vungle:7.8.1.0")
    // implementation("com.google.ads.mediation:facebook:6.22.1.0")
    // implementation("com.google.ads.mediation:mintegral:17.2.21.0")
    // implementation("com.google.ads.mediation:pangle:8.4.0.6.0")
    // implementation("com.unity3d.ads:unity-ads:4.22.0")
    // implementation("com.google.ads.mediation:unity:4.22.0.0")
}

// AdMob Mediation adapters are moving to build against the GMA Next-Gen SDK, which clashes with the Legacy SDK this app
// uses (duplicate symbols). Exclude it from every configuration so a future mediation adapter can't pull it in.
// configurations.configureEach {
//     exclude(group = "com.google.android.libraries.ads.mobile.sdk", module = "ads-mobile-sdk")
// }

// The in-app "What's new" reads CHANGELOG.md itself, copied in at build time, so there's only one copy to keep.
val changelogDir = layout.buildDirectory.dir("generated/changelog")
val copyChangelog = tasks.register<Copy>("copyChangelog") { from(rootProject.file("CHANGELOG.md")); into(changelogDir) }
android.sourceSets["main"].assets.srcDir(changelogDir)
// The clone is the GitHub build: same code, same place to ask for updates.
android.sourceSets["clone"].java.srcDir("src/github/java")
tasks.named("preBuild") { dependsOn(copyChangelog) }

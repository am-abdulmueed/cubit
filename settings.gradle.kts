pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // maven { url = uri("https://cboost.jfrog.io/artifactory/chartboost-ads/") }
        // maven { url = uri("https://dl-maven-android.mintegral.com/repository/mbridge_android_sdk_oversea") }
        // maven { url = uri("https://artifact.bytedance.com/repository/pangle/") }
    }
}
rootProject.name = "Cubit"
include(":app")

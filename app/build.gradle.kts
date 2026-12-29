plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.earlylike.numberlist"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.earlylike.numbercapture"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "5.3"
    }
    signingConfigs { getByName("debug") { storeFile = file("signing.p12"); storeType = "pkcs12"; storePassword = "numbercapture"; keyAlias = "app"; keyPassword = "numbercapture" } }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("com.google.mlkit:text-recognition:16.0.1")
}

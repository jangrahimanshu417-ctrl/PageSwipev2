plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.pageswipe.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.pageswipe.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 35
        versionName = "3.6.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // One permanent signing key for every build, so new APKs install over the old app (no uninstall).
    // The key file lives next to this file. Keep the GitHub repository PRIVATE.
    signingConfigs {
        getByName("debug") {
            storeFile = file("pageswipe-signing.p12")
            storePassword = "n2hX0SFAM4bNsSBwB5brxx79"
            keyAlias = "pageswipe"
            keyPassword = "n2hX0SFAM4bNsSBwB5brxx79"
            storeType = "PKCS12"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("debug") }
        // v2.8.1 Play groundwork: an unsigned release build for `bundleRelease` (Play App Signing signs it later).
        getByName("release") {
            isMinifyEnabled = false
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = false }
    lint { abortOnError = false }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.window:window:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // v3.6.4: automatic daily backups and Pip's monthly letter.
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    // v2.5 Taste match: QR code generation (pure Java) and Google's code scanner (no camera permission).
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}

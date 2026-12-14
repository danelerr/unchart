import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// The release key, kept out of the repository (official pattern):
// https://developer.android.com/studio/publish/app-signing#secure-shared-keystore
// The Solana dApp Store rejects debug-signed builds and every update must use this same key:
// https://docs.solanamobile.com/dapp-store/build-and-sign-an-apk
val releaseKeys = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use { load(it) } }
}

android {
    namespace = "com.unchart"
    compileSdk {
        // Backdrop 2.0.2 and Compose 1.13 need Android API 37.2.
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.unchart"
        minSdk = 33
        targetSdk = 37
        versionCode = 4
        versionName = "1.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Weather proxy (Cloudflare Worker in /worker). Release points at the deployed Worker.
        buildConfigField("String", "WEATHER_URL", "\"https://unchart-weather.parmelia.workers.dev\"")
    }

    signingConfigs {
        if (releaseKeys != null) create("release") {
            storeFile = file(releaseKeys.getProperty("storeFile"))
            storePassword = releaseKeys.getProperty("storePassword")
            keyAlias = releaseKeys.getProperty("keyAlias")
            keyPassword = releaseKeys.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            // Signed with Unchart's release key when keystore.properties is present; a fresh clone without it signs
            // with the debug key so anyone can still build and install. Both certificates are listed in
            // site/public/.well-known/assetlinks.json, so wallets show Unchart as verified either way.
            signingConfig = if (releaseKeys != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    // The licenses of what Unchart ships with, readable from Settings (the repository's licenses/ folder).
    sourceSets.getByName("main").assets.srcDir("../licenses")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        // Compress dex inside the APK so the test build is small enough to share.
        dex {
            useLegacyPackaging = true
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.backdrop)
    implementation(libs.kyant.shapes)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.multimult)
    implementation(libs.seeker.connect)
    implementation(libs.reorderable)
    implementation(libs.seeker.connect.compose)
    implementation(libs.web3.solana)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

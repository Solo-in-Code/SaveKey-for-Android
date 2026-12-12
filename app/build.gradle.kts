// SPDX-License-Identifier: AGPL-3.0-or-later
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.soloincode.savekey"
    compileSdk = 35
    // Pinned so that everyone who builds SaveKey gets the same app (see REPRODUCIBLE_BUILDS.md).
    buildToolsVersion = "35.0.0"
    ndkVersion = "27.0.12077973"

    defaultConfig {
        // Permanent: Android, F-Droid and Google Play know SaveKey by this ID.
        applicationId = "io.github.soloincode.savekey"
        minSdk = 26 // Android 8.0, where Android's AutoFill framework starts
        targetSdk = 35
        // Each release: raise both, add fastlane/metadata/android/en-US/changelogs/<versionCode>.txt,
        // and tag the commit v<versionName> (see RELEASING.md).
        versionCode = 1
        versionName = "1.0.0"

        // The app's name on the phone; test builds are called "SaveKey Test" (see buildTypes).
        manifestPlaceholders["appLabel"] = "@string/app_name"

        ndk {
            // Phones (64- and 32-bit ARM) and the x86_64 emulator.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    // Native Argon2 for faster unlocking (app/src/main/cpp).
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        // A fixed key for test builds, so a new test APK installs as an update of the last one.
        // It is public on purpose and only for debug builds; releases will use a private key.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            // Test builds are a separate app ("SaveKey Test"), so they install next to the released
            // SaveKey, which is signed with another key and can't be replaced by them.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = "SaveKey Test"
        }
        release {
            // R8 removes unused code and resources: a much smaller app. Its output is deterministic,
            // so release builds stay reproducible.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Unsigned: the release workflow signs this exact file (see RELEASING.md).
            // No Git commit inside the APK, so a build from a source archive is the same as one from Git.
            vcsInfo.include = false
        }
    }

    // Reproducible builds: no Google-encrypted dependency list in the APK's signing block
    // (nobody else could check it; F-Droid asks for the same).
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Lists SaveKey's languages for Android 13+ (Settings → Apps → SaveKey → Language).
    androidResources {
        generateLocaleConfig = true
    }

    buildFeatures {
        compose = true
        buildConfig = true // BuildConfig.DEBUG shows the clipboard test log in test builds
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.autofill)
    implementation(libs.androidx.biometric)
    // The fingerprint prompt needs a FragmentActivity; this keeps Fragment as new as Activity.
    implementation(libs.androidx.fragment.ktx)
    // QR codes for one-time passwords (Apache 2.0, no Google Play services).
    implementation(libs.zxing.embedded)
    implementation(libs.zxing.core)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Single-module project: the app lives in the repository root (src/main).
plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

// Version 0.N, N = number of commits, so every published build has a new, higher version (1 outside a git checkout).
val commits = runCatching {
    providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }.standardOutput.asText.get().trim().toInt()
}.getOrDefault(1)

android {
    namespace = "astro.phonedsc"
    compileSdk = 35

    defaultConfig {
        applicationId = "astro.phonedsc"
        minSdk = 26 // Android 8.0: notification channels and foreground services without compat code
        targetSdk = 35
        versionCode = commits
        versionName = "0.$commits"
    }

    buildFeatures { buildConfig = true } // BuildConfig.VERSION_NAME, shown in the about panel

    // A fixed debug key, so each new build installs over the previous one.
    signingConfigs {
        getByName("debug") { storeFile = file("debug.keystore") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true // R8 strips unused code (mostly the Kotlin library): the APK stays tiny
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug") // same key, so it installs over earlier builds
        }
    }

    lint { checkReleaseBuilds = false } // skip the release lint pass: it only slows the build

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

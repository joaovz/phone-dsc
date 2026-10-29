// Single-module project: the app lives in the repository root (src/main).
plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
    namespace = "astro.phonedsc"
    compileSdk = 35

    defaultConfig {
        applicationId = "astro.phonedsc"
        minSdk = 26 // Android 8.0: notification channels and foreground services without compat code
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }

    // A fixed debug key, so each new build installs over the previous one.
    signingConfigs {
        getByName("debug") { storeFile = file("debug.keystore") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

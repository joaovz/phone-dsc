import org.gradle.api.tasks.testing.logging.TestExceptionFormat

// Single-module project: the app lives in the repository root (src/main).
plugins {
    id("com.android.application") version "9.5.3" // Kotlin support is built in since AGP 9: no Kotlin plugin
}

// Version 0.N, N = number of commits, so every published build has a new, higher version (1 outside a git checkout).
val commits = runCatching {
    providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }.standardOutput.asText.get().trim().toInt()
}.getOrDefault(1)

android {
    namespace = "io.github.joaovz.phonedsc"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.joaovz.phonedsc"
        minSdk = 26 // Android 8.0: notification channels and foreground services without compat code
        targetSdk = 36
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
            // R8 strips unused code (mostly the Kotlin library) and resources, with Android's default keep rules:
            // the APK stays tiny
            optimization { enable = true }
            signingConfig = signingConfigs.getByName("debug") // same key, so it installs over earlier builds
        }
    }

    lint { checkReleaseBuilds = false } // skip the release lint pass: it only slows the build

    compileOptions { // Kotlin's jvmTarget follows targetCompatibility
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "skipped", "failed") // list every test in the build log
        exceptionFormat = TestExceptionFormat.FULL // and, for a failure, the whole assertion message
    }
}

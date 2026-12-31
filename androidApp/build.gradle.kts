plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.compose.compiler)
}

// Resolve the release version the same way desktopApp does: prefer the RELEASE_VERSION
// env var (set from the git tag in CI), fall back to project.version, else 0.0.0.
val resolvedReleaseVersion: String =
    System
        .getenv("RELEASE_VERSION")
        ?.removePrefix("v")
        ?.takeIf { it.isNotBlank() }
        ?: project.version.toString().takeIf { it != "unspecified" }
        ?: "0.0.0"

// Play requires every upload's versionCode to be unique, and updates people only to a higher one.
// It comes from the version, so that releases rank the same whichever branch they are built from:
// 3.1.3 stays below every 3.2.0 beta, and 3.2.0 comes above them all. The digits are major, minor
// (2), patch (3) and beta number (3), which is 999 for a stable release: 3.2.0-beta.9 is 302000009.
val releaseVersionCode: Int? =
    Regex("""([1-9]|1\d|20)\.(\d{1,2})\.(\d{1,3})(?:-beta\.(\d{1,3}))?""")
        .matchEntire(resolvedReleaseVersion)
        ?.destructured
        ?.let { (major, minor, patch, beta) ->
            major.toInt() * 100_000_000 + minor.toInt() * 1_000_000 + patch.toInt() * 1_000 +
                (beta.toIntOrNull() ?: 999)
        }

// Any other build counts commits, which puts it below every release.
val developmentVersionCode: Int
    get() {
        val commitCount =
            try {
                providers
                    .exec {
                        commandLine("git", "rev-list", "--count", "HEAD")
                    }.standardOutput.asText
                    .get()
                    .trim()
                    .toIntOrNull()
            } catch (_: Exception) {
                null
            } ?: 0
        return 3_000_000 + commitCount
    }

android {
    namespace = "warlockfe.warlock3.android"
    compileSdk {
        version =
            release(
                libs.versions.compileSdk
                    .get()
                    .toInt(),
            ) {
                minorApiLevel =
                    libs.versions.compileSdkMinor
                        .get()
                        .toInt()
            }
    }
    defaultConfig {
        minSdk =
            libs.versions.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.targetSdk
                .get()
                .toInt()
        applicationId = "warlockfe.warlock3"
        versionCode = releaseVersionCode ?: developmentVersionCode
        versionName = resolvedReleaseVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release upload-key signing. Credentials come from env vars (set as GitHub
    // Actions secrets in CI) or, for local release builds, the matching Gradle
    // properties. The keystore is the *upload* key; Google re-signs with the app
    // signing key via Play App Signing. When no keystore is configured the release
    // build is left unsigned (useful for local `bundleRelease` smoke tests).
    val keystorePath =
        System.getenv("ANDROID_KEYSTORE_PATH")
            ?: project.findProperty("warlock.keystore.path") as String?
    if (keystorePath != null && file(keystorePath).exists()) {
        signingConfigs {
            create("release") {
                storeFile = file(keystorePath)
                storePassword =
                    System.getenv("ANDROID_KEYSTORE_PASSWORD")
                        ?: project.findProperty("warlock.keystore.password") as String?
                keyAlias =
                    System.getenv("ANDROID_KEY_ALIAS")
                        ?: project.findProperty("warlock.key.alias") as String?
                keyPassword =
                    System.getenv("ANDROID_KEY_PASSWORD")
                        ?: project.findProperty("warlock.key.password") as String?
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        getByName("debug") {
            isDebuggable = true
            versionNameSuffix = "-debug"
        }
    }
    kotlin {
        jvmToolchain(
            libs.versions.jvmToolchainVersion
                .get()
                .toInt(),
        )
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":compose"))

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kermit)
    // Opens the preferences database (Room.databaseBuilder in WarlockApplication)
    implementation(libs.room.runtime)

    // Compose dependencies
    implementation(libs.compose.material3)

    // Android presentation components
    implementation(libs.androidx.activity.compose)

    // Splash screen compatibility pre-android 12
    implementation(libs.androidx.core.splashscreen)

    implementation(libs.filekit.dialogs)

    // Leak detection
//    debugImplementation(Square.leakCanary.android)
}

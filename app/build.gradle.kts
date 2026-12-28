plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

/**
 * App version: MAJOR.MINOR.PATCH
 * - MAJOR: huge changes, e.g. projects that can't be carried over as they are
 * - MINOR: new features or bigger changes
 * - PATCH: small changes and fixes
 * The build number (versionCode) is derived from it, so it always grows: 0.6.0 -> 600, 1.2.3 -> 10203.
 * MINOR and PATCH must stay below 100.
 */
val appVersion = "0.6.1"
val appVersionCode = appVersion.split(".").map { it.toInt() }.let { (major, minor, patch) ->
    require(minor < 100 && patch < 100) { "MINOR and PATCH must be below 100" }
    major * 10_000 + minor * 100 + patch
}

android {
    namespace = "fi.jakab.yearinseconds"
    compileSdk = 35

    defaultConfig {
        applicationId = "fi.jakab.yearinseconds"
        // Android 10+: scoped storage APIs (RELATIVE_PATH, IS_PENDING, loadThumbnail) without legacy branches.
        minSdk = 29
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersion
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Personal sideloaded app: sign release with the debug key so `assembleRelease` is installable too.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    sourceSets["main"].java.srcDirs("src/main/kotlin")
    sourceSets["test"].java.srcDirs("src/test/kotlin")

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    lint {
        // Media3 Transformer/effect APIs are @UnstableApi; we opt in explicitly, don't block builds on lint.
        abortOnError = false
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.media3.common)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)

    implementation(libs.coil.compose)
    implementation(libs.coil.video)

    testImplementation(libs.junit)
    // Android's org.json is a stub in local unit tests; use the real implementation there.
    testImplementation(libs.org.json)
}

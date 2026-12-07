import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.androidx.baselineprofile)
}

// --- Optional release signing --------------------------------------------------------------------------------------
// A real release key is NOT part of this repository. If keystore.properties exists locally (git-ignored) it is used;
// otherwise the release build is signed with the local debug key so it can be installed for testing, and is clearly
// labelled as a debug-signed release candidate in the docs.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKey = keystoreProps.getProperty("storeFile") != null

android {
    namespace = "com.riyadm.tellybari"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.riyadm.tellybari"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0-rc.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Only ship the locales we actually translate.
        androidResources.localeFilters += listOf("en", "bn")
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Override with -Ptellybari.debugSuffix=.lead to install a second debug copy side by side.
            applicationIdSuffix = providers.gradleProperty("tellybari.debugSuffix").getOrElse(".debug")
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/*.kotlin_module", "DebugProbesKt.bin")
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = true
    }

    // In-app language switching needs all languages in the base module.
    bundle {
        language { enableSplit = false }
    }

    // Reproducible builds for F-Droid: no dependency metadata blob signed by Google.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// Baseline Profile: generated on a device on demand (never as part of a normal build) and committed.
baselineProfile {
    automaticGenerationDuringBuild = false
    saveInSrc = true
    // Dex layout from a start-up profile was measured (docs/performance.md): no clear gain over the Baseline Profile
    // alone on the low-end emulator, +0.18 MB APK. So only baseline-prof.txt is committed (it includes the start-up
    // rules); AGP would split the dex whenever a startup-prof.txt is present in the source set.
    dexLayoutOptimization = false
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.data)
    implementation(projects.core.playback)
    implementation(projects.core.designsystem)
    implementation(projects.core.ui)
    implementation(projects.feature.tv)
    implementation(projects.feature.mobile)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.profileinstaller)
    // Generates src/release/generated/baselineProfiles/baseline-prof.txt (see docs/performance.md).
    baselineProfile(projects.baselineprofile)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.uiautomator)
}

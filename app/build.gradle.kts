import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.androidx.baselineprofile)
}

// --- Release signing --------------------------------------------------------------------------------------------
// No key is ever committed. Sources, first match wins:
//  1. keystore.properties (git-ignored, local builds): storeFile, storePassword, keyAlias, keyPassword
//  2. environment (CI): TELLYBARI_KEYSTORE_PATH, TELLYBARI_KEYSTORE_PASSWORD, TELLYBARI_KEY_ALIAS, TELLYBARI_KEY_PASSWORD
// Without a key the release build is signed with the local debug key (for local testing only). CI sets
// TELLYBARI_REQUIRE_SIGNING=true so a missing key fails the build instead of publishing a debug-signed APK.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? =
    keystoreProps.getProperty(prop)?.takeIf { it.isNotBlank() } ?: providers.environmentVariable(env).orNull?.takeIf { it.isNotBlank() }
val releaseStoreFile = signingValue("storeFile", "TELLYBARI_KEYSTORE_PATH")
val releaseStorePassword = signingValue("storePassword", "TELLYBARI_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "TELLYBARI_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "TELLYBARI_KEY_PASSWORD")
val hasReleaseKey = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all { it != null }
val requireSigning = providers.environmentVariable("TELLYBARI_REQUIRE_SIGNING").orNull == "true"
if (requireSigning && !hasReleaseKey) {
    throw GradleException("TELLYBARI_REQUIRE_SIGNING=true but the release keystore/passwords are missing")
}

// --- Versioning -----------------------------------------------------------------------------------------------------
val versionProps = Properties().apply {
    val text = providers.fileContents(rootProject.layout.projectDirectory.file("version.properties")).asText
    load(StringReader(checkNotNull(text.orNull) { "version.properties is missing" }))
}
val versionMajor = versionProps.getProperty("major").trim().toInt()
val versionMinor = versionProps.getProperty("minor").trim().toInt()
val buildNumber: Int = (
    providers.gradleProperty("tellybari.buildNumber").orNull
        ?: providers.environmentVariable("TELLYBARI_BUILD_NUMBER").orNull
        ?: runCatching {
            providers.exec {
                commandLine("git", "rev-list", "--count", "HEAD")
                isIgnoreExitValue = true
            }.standardOutput.asText.get().trim()
        }.getOrNull()
    )?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 1
val appVersionName = "$versionMajor.$versionMinor.$buildNumber"

tasks.register("printVersion") {
    group = "help"
    description = "Prints versionName and versionCode."
    val line = "versionName=$appVersionName versionCode=$buildNumber"
    doLast { println(line) }
}

android {
    namespace = "com.riyadm.tellybari"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.riyadm.tellybari"
        minSdk = 26
        targetSdk = 37
        versionCode = buildNumber
        versionName = appVersionName
        // In-app updates come from this repository's GitHub Releases (release builds only; see UpdateRepository).
        buildConfigField("String", "UPDATE_REPOSITORY", "\"riyadmondol2006/TellyBari\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Only ship the locales we actually translate.
        androidResources.localeFilters += listOf("en", "bn")
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(releaseStoreFile!!).takeIf { it.isAbsolute } ?: rootProject.file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false // minSdk 26: v2/v3 only
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // Override with -Ptellybari.debugSuffix=.lead to install a second debug copy side by side.
            applicationIdSuffix = providers.gradleProperty("tellybari.debugSuffix").getOrElse(".debug")
            versionNameSuffix = "-debug"
            buildConfigField("boolean", "UPDATES_ENABLED", "false")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
            // Only builds signed with the real release key can update themselves (Android requires the same key).
            buildConfigField("boolean", "UPDATES_ENABLED", hasReleaseKey.toString())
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
        // English is the only required language; translations may be partial (AGENTS.md).
        informational += "MissingTranslation"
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

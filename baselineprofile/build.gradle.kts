plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
}

// Baseline Profile generator and Macrobenchmarks for :app (see docs/performance.md).
// Runs only on a device chosen explicitly (ANDROID_SERIAL / adb -s); never part of the normal unit-test run.
android {
    namespace = "com.riyadm.tellybari.baselineprofile"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        // BaselineProfileRule needs API 28+ (33+ without root).
        minSdk = 28
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Emulator numbers are not hardware numbers; docs/performance.md labels every emulator result as such.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    targetProjectPath = ":app"
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.riyadm.tellybari.core.designsystem"
    buildFeatures { compose = true }
    testOptions {
        unitTests.all { test ->
            // Screenshot tests (Roborazzi, no Gradle plugin): render baselines with -Proborazzi.record=true,
            // compare against them with -Proborazzi.verify=true. Without either flag they only exercise rendering.
            test.systemProperty("roborazzi.test.record", providers.gradleProperty("roborazzi.record").getOrElse("false"))
            test.systemProperty("roborazzi.test.verify", providers.gradleProperty("roborazzi.verify").getOrElse("false"))
        }
    }
}

dependencies {
    api(projects.core.model)
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.animation)
    api(libs.androidx.compose.material3)
    api(libs.androidx.tv.material)
    api(libs.androidx.compose.ui.tooling.preview)
    api(libs.coil.compose)
    implementation(libs.androidx.core.ktx)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // Hosts ComponentActivity for Compose UI / screenshot tests (debug only, same as :feature:tv).
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
}

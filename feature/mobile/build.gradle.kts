plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.riyadm.tellybari.feature.mobile"
    buildFeatures { compose = true }
    testOptions {
        unitTests.all { test ->
            // Screenshot tests (Roborazzi, no Gradle plugin), same approach as :core:designsystem:
            // -Proborazzi.record=true writes baselines, -Proborazzi.verify=true compares against them.
            test.systemProperty("roborazzi.test.record", providers.gradleProperty("roborazzi.record").getOrElse("false"))
            test.systemProperty("roborazzi.test.verify", providers.gradleProperty("roborazzi.verify").getOrElse("false"))
        }
    }
}

dependencies {
    implementation(projects.core.ui)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.serialization.json)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // Hosts ComponentActivity for Compose UI / screenshot tests (debug only).
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

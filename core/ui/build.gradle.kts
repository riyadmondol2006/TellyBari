plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

// Shared presentation layer: ViewModels and UI state used by both the TV and the mobile interfaces,
// plus shared localized strings (English + Bengali).
android {
    namespace = "com.riyadm.tellybari.core.ui"
    buildFeatures { compose = true }
}

dependencies {
    api(projects.core.model)
    api(projects.core.playback)
    api(projects.core.designsystem)
    api(libs.androidx.lifecycle.viewmodel.compose)
    api(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.media3.ui.compose)
    api(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
}

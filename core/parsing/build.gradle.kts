plugins {
    alias(libs.plugins.kotlin.jvm)
}

// Pure-Kotlin parsing and channel logic (M3U, XMLTV, identity, numbering, matching, search folding).
// No Android dependencies, so its unit tests run on the plain JVM in seconds.
dependencies {
    api(projects.core.model)
    // XmlPullParser API only; Android supplies the implementation at runtime (Xml.newPullParser()).
    compileOnly(libs.kxml2)
    testImplementation(libs.kxml2)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

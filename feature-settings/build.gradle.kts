// feature-settings/build.gradle.kts — ajustes, cambio de seguridad y About.

plugins {
    id("securekeyboard.android.library")
    id("securekeyboard.android.compose")
}

android {
    namespace = "com.securekeyboard.feature.settings"
}

dependencies {
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.compose.material.icons.extended)
    implementation(project(":core-keystore"))
    implementation(project(":core-storage"))
}

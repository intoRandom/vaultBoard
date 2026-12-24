// feature-settings/build.gradle.kts — ajustes, cambio de seguridad y About.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.settings"
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(libs.compose.material.icons.extended)
    testImplementation(libs.junit4)
}

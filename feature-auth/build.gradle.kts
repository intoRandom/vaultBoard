// feature-auth/build.gradle.kts — the Main App's login screen.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.auth"
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
}

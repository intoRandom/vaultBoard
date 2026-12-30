// feature-onboarding/build.gradle.kts — initial setup wizard.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.onboarding"
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
}

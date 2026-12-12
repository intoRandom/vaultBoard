// feature-onboarding/build.gradle.kts — wizard de configuración inicial.

plugins {
    id("securekeyboard.android.library")
    id("securekeyboard.android.compose")
}

android {
    namespace = "com.securekeyboard.feature.onboarding"
}

dependencies {
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.compose.material.icons.extended)
    implementation(project(":core-crypto"))
    implementation(project(":core-keystore"))
    implementation(project(":core-storage"))
}

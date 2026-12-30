// feature-contacts/build.gradle.kts — contacts and QR handshake.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.contacts"
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.compose.material.icons.extended)
    implementation(project(":core-crypto"))
    implementation(project(":core-format"))

    implementation(libs.androidx.activity.compose)
    // QR: generation and reading (offline)
    implementation(libs.zxing.core)
    // Camera
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)

    testImplementation(libs.junit4)
    testImplementation(project(":core-messaging"))
}

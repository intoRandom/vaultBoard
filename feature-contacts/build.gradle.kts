// feature-contacts/build.gradle.kts — contactos y handshake por QR.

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
    implementation(project(":core-keystore"))
    implementation(project(":core-storage"))

    implementation(libs.androidx.activity.compose)
    // QR: generación (offline)
    implementation(libs.zxing.core)
    // QR: lectura on-device (offline)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.kotlinx.coroutines.play.services)
    // Cámara
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
}

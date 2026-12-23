// feature-cryptopanel/build.gradle.kts — panel cripto de pantalla completa. No conoce al teclado:
// este lo abre con CryptoPanel.open y recoge el resultado de CryptoPanel.pendingInsertion.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.cryptopanel"
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(project(":core-messaging"))
    implementation(project(":core-crypto"))
    implementation(project(":core-format"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    testImplementation(libs.junit4)
}

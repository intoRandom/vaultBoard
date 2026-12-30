// feature-cryptopanel/build.gradle.kts — full-screen crypto panel. It does not know the keyboard:
// the keyboard opens it with CryptoPanel.open and collects the result from CryptoPanel.pendingInsertion.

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
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    testImplementation(libs.junit4)
}

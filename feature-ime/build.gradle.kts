// feature-ime/build.gradle.kts — conecta LatinIME (keyboard-latin) con vaultBoard. El panel cripto es otro módulo.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.ime"
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(project(":feature-cryptopanel"))
    implementation(project(":keyboard-latin"))

    testImplementation(libs.junit4)
}

// feature-ime/build.gradle.kts — connects LatinIME (keyboard-latin) with vaultBoard. The crypto panel is another module.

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

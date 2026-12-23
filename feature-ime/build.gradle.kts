// feature-ime/build.gradle.kts — teclado (IME) y clipboard propio. El panel cripto es otro módulo.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.ime"
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.compose.material.icons.extended)
    implementation(project(":feature-cryptopanel"))

    implementation(libs.androidx.activity.compose) // owners del ComposeView dentro del Service
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.savedstate.ktx)

    testImplementation(libs.junit4)
}

// feature-ime/build.gradle.kts — teclado (IME), clipboard propio y panel cripto.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.ime"
}

dependencies {
    implementation(project(":core-domain"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.compose.material.icons.extended)
    implementation(project(":core-messaging"))

    implementation(libs.androidx.activity.compose) // owners del ComposeView dentro del Service
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.savedstate.ktx)
}

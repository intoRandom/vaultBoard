// core-ui/build.gradle.kts — tema y componentes visuales compartidos. Sin lógica de negocio.

plugins {
    id("securekeyboard.android.library")
    id("securekeyboard.android.compose")
}

android {
    namespace = "com.securekeyboard.coreui"
}

dependencies {
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose) // BackHandler en MenuScreen
}

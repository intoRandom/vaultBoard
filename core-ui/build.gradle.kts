// core-ui/build.gradle.kts — tema y componentes visuales compartidos. Sin lógica de negocio.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.coreui"
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose) // BackHandler en MenuScreen
    testImplementation(libs.junit4)
}

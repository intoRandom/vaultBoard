// core-ui/build.gradle.kts — shared theme and visual components. No business logic.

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
    implementation(libs.androidx.activity.compose) // BackHandler in MenuScreen
    testImplementation(libs.junit4)
}

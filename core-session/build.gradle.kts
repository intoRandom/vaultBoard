// core-session/build.gradle.kts — sesión compartida Main App/IME: vault, timers, flujo de entrada, biometría, acceso a datos y SecurityAuthBlock.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.coresession"
}

dependencies {
    api(project(":core-domain"))
    implementation(project(":core-ui"))
    api(project(":core-keystore")) // WrappedKeyMaterial es parte de AuthBlockResult/EntryController
    implementation(project(":core-storage"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.datastore.preferences)
    testImplementation(libs.junit4)
}

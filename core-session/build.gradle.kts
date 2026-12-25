// core-session/build.gradle.kts — sesión compartida Main App/IME: vault, timers, flujo de entrada, biometría, acceso a datos y SecurityAuthBlock.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.coresession"
}

dependencies {
    implementation(project(":core-i18n"))
    api(project(":core-domain"))
    api(project(":core-ids"))
    implementation(project(":core-ui"))
    api(project(":core-keystore")) // WrappedKeyMaterial es parte de AuthBlockResult/EntryController
    implementation(project(":core-storage"))
    implementation(project(":core-crypto"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.datastore.preferences)
    testImplementation(libs.junit4)
}

// ArchitectureTest lee el código de todos los módulos: un cambio en cualquiera debe volver a ejecutarlo.
tasks.withType<Test>().configureEach {
    inputs.files(
        fileTree(rootDir) {
            include("*/src/main/**/*.kt", "*/src/main/**/*.java", "*/src/main/AndroidManifest.xml")
        }
    ).withPropertyName("appSources").withPathSensitivity(PathSensitivity.RELATIVE)
}

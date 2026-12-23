// app/build.gradle.kts — shell: Application, MainActivity y navegación. Cablea los módulos.

plugins {
    id("vaultboard.android.application")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.app"

    defaultConfig {
        applicationId = "com.vaultboard.app"
        versionCode = 1
        versionName = "0.3-CP3"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
    }

    // LatinIME lee los diccionarios directamente del APK; no se hereda de keyboard-latin.
    androidResources.noCompress += "dict"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-domain"))
    implementation(project(":core-storage"))
    implementation(project(":core-ids"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))

    implementation(project(":feature-onboarding"))
    implementation(project(":feature-auth"))
    implementation(project(":feature-contacts"))
    implementation(project(":feature-vault"))
    implementation(project(":feature-settings"))
    implementation(project(":feature-ime"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)

    // Solo para las herramientas de prueba manual de src/debug.
    debugImplementation(project(":core-crypto"))
    debugImplementation(project(":core-keystore"))
    debugImplementation(libs.androidx.biometric)
    debugImplementation(libs.androidx.lifecycle.runtime.ktx)
}

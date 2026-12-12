// app/build.gradle.kts

plugins {
    id("securekeyboard.android.application")
    id("securekeyboard.android.compose")
}

android {
    namespace = "com.securekeyboard.app"

    defaultConfig {
        applicationId = "com.securekeyboard.app"
        versionCode = 1
        versionName = "0.3-CP3"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core-crypto"))
    implementation(project(":core-domain"))
    implementation(project(":core-messaging"))
    implementation(project(":core-keystore"))
    implementation(project(":core-format"))
    implementation(project(":core-storage"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.savedstate.ktx)

    // QR: generación (offline)
    implementation(libs.zxing.core)
    // QR: lectura on-device (offline)
    implementation(libs.mlkit.barcode.scanning)
    // Cámara
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    // Puente Task API de ML Kit -> suspend (.await())
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit4)
}

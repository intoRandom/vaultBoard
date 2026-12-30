// app/build.gradle.kts — shell: Application, MainActivity and navigation. Wires the modules together.

plugins {
    id("vaultboard.android.application")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.app"

    defaultConfig {
        applicationId = "com.vaultboard.app"
        versionCode = 2
        versionName = "0.4.0-beta"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // Resources are not shrunk: LatinIME looks up its dictionaries and languages by name.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            ndk.abiFilters += "arm64-v8a"
        }
    }

    // LatinIME reads the dictionaries directly from the APK; this is not inherited from keyboard-latin.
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
}

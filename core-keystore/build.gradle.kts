// core-keystore/build.gradle.kts — Android Keystore + biometría.

plugins {
    id("securekeyboard.android.library")
}

android {
    namespace = "com.securekeyboard.corekeystore"
}

dependencies {
    implementation(project(":core-crypto"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)

    androidTestImplementation(libs.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
}

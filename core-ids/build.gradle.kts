// core-ids/build.gradle.kts — detección local de riesgos del dispositivo (definitions.md §11). Sin UI ni red.

plugins {
    id("vaultboard.android.library")
}

android {
    namespace = "com.vaultboard.coreids"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)

    testImplementation(libs.junit4)
}

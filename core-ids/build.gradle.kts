// core-ids/build.gradle.kts — local detection of device risks (docs/design.md §11). No UI, no network.

plugins {
    id("vaultboard.android.library")
}

android {
    namespace = "com.vaultboard.coreids"
}

dependencies {
    implementation(libs.androidx.datastore.preferences)

    testImplementation(libs.junit4)
}

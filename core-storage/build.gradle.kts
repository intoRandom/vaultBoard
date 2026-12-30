// core-storage/build.gradle.kts — Room + SQLCipher, key wrapping with a passphrase.

plugins {
    id("vaultboard.android.library")
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.vaultboard.corestorage"

    // MigrationTestHelper recreates each previous version from its schema.
    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")
}

dependencies {
    implementation(project(":core-keystore"))
    implementation(project(":core-crypto"))
    implementation(libs.bouncycastle.prov)

    api(project(":core-domain"))

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(variantOf(libs.sqlcipher.android) { artifactType("aar") })
    implementation(libs.androidx.sqlite)

    testImplementation(libs.junit4)
    androidTestImplementation(libs.junit4)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
}

// Room schemas versioned in git (docs/design.md §5.9): a published schema is never modified;
// any table change raises the version and adds its migration.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

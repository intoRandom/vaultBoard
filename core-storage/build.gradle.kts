// core-storage/build.gradle.kts — Room + SQLCipher, envoltura de claves con passphrase.

plugins {
    id("vaultboard.android.library")
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.vaultboard.corestorage"

    // MigrationTestHelper recrea cada versión anterior a partir de su esquema.
    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")
}

dependencies {
    implementation(project(":core-keystore"))
    implementation(project(":core-crypto"))
    implementation(libs.androidx.core.ktx)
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

// Esquemas Room versionados en git (definitions.md §5.9): un esquema publicado no se modifica;
// cualquier cambio de tablas sube la versión y agrega su migración.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

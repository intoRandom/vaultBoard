// core-storage/build.gradle.kts — Room + SQLCipher, envoltura de claves con passphrase.

plugins {
    id("securekeyboard.android.library")
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.securekeyboard.corestorage"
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
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
}

// Esquemas Room versionados en git: base para escribir migraciones reales cuando se agreguen
// tablas nuevas (vault, archivos) en vez de exigir reinstalación limpia.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// core-format/build.gradle.kts — formatos de transporte (SK1, QR), Kotlin puro.

plugins {
    id("vaultboard.jvm.library")
}

dependencies {
    testImplementation(project(":core-crypto"))
}

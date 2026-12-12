// core-crypto/build.gradle.kts — primitivas criptográficas, Kotlin puro.

plugins {
    id("securekeyboard.jvm.library")
}

dependencies {
    // Única dependencia de terceros justificada: open source (MIT), auditada, necesaria porque
    // el soporte de X25519 es inconsistente entre niveles de API de Android.
    implementation(libs.bouncycastle.prov)
}

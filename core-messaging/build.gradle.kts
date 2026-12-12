// core-messaging/build.gradle.kts — lógica de mensajería cifrada (ratchet + AEAD + SK1).
// Kotlin puro: no conoce Android, la DB ni la UI. Recibe modelos de dominio y devuelve
// resultados + el nuevo estado de ratchet que el caller debe persistir.

plugins {
    id("securekeyboard.jvm.library")
}

dependencies {
    api(project(":core-domain"))
    api(project(":core-format"))
    implementation(project(":core-crypto"))
}

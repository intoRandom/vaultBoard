// core-messaging/build.gradle.kts — encrypted messaging logic (ratchet + AEAD + SK1).
// Pure Kotlin: it knows nothing about Android, the DB or the UI. It receives domain models and returns
// results + the new ratchet state that the caller must persist.

plugins {
    id("vaultboard.jvm.library")
}

dependencies {
    api(project(":core-domain"))
    api(project(":core-format"))
    implementation(project(":core-crypto"))
}

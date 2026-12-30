// core-crypto/build.gradle.kts — cryptographic primitives, pure Kotlin.

plugins {
    id("vaultboard.jvm.library")
}

dependencies {
    // The only justified third-party dependency: open source (MIT), audited, and needed because
    // X25519 support is inconsistent across Android API levels.
    implementation(libs.bouncycastle.prov)
}

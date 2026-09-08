// core-crypto/build.gradle.kts

plugins {
    id("org.jetbrains.kotlin.jvm")
}

dependencies {
    // Single justified third-party dependency: open source (MIT), long-audited,
    // needed because X25519 support is inconsistent across Android API levels.
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
}

tasks.test {
    useJUnitPlatform()
}

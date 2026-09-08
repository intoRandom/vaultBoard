// core-format/build.gradle.kts

plugins {
    id("org.jetbrains.kotlin.jvm")
}

dependencies {
    // pure Kotlin, no Android deps where possible (testable with plain JUnit)
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testImplementation(project(":core-crypto"))
}

tasks.test {
    useJUnitPlatform()
}

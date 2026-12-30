// core-domain/build.gradle.kts — data models and contracts. Pure Kotlin: neither Android nor Room.
// Every feature talks to the data through these types; core-storage implements them.

plugins {
    id("vaultboard.jvm.library")
}

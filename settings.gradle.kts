pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "secure-keyboard"

include(":app")
include(":core-crypto")
include(":core-keystore")
include(":core-storage")
include(":core-format")
include(":core-domain")
include(":core-messaging")
include(":core-panic")

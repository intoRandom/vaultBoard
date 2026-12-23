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

rootProject.name = "vaultBoard"

include(":app")
include(":core-crypto")
include(":core-keystore")
include(":core-storage")
include(":core-format")
include(":core-domain")
include(":core-messaging")
include(":core-ids")
include(":core-session")
include(":core-ui")
include(":core-i18n")
include(":feature-onboarding")
include(":feature-auth")
include(":feature-contacts")
include(":feature-settings")
include(":feature-cryptopanel")
include(":feature-ime")
include(":feature-vault")
include(":keyboard-latin")

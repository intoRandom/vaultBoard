// core-i18n/build.gradle.kts — all the visible texts of the app. Resources only, no code.
// Adding a language = adding src/main/res/values-xx/strings.xml with the same keys.

plugins {
    id("vaultboard.android.library")
}

android {
    namespace = "com.vaultboard.corei18n"
}

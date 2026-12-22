// core-i18n/build.gradle.kts — todos los textos visibles de la app. Solo recursos, sin código.
// Agregar un idioma = agregar src/main/res/values-xx/strings.xml con las mismas claves.

plugins {
    id("vaultboard.android.library")
}

android {
    namespace = "com.vaultboard.corei18n"
}

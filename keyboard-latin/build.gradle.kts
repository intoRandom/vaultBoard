// keyboard-latin/build.gradle.kts — LatinIME (AOSP / LineageOS) como biblioteca. Ver UPSTREAM.md.

plugins {
    id("vaultboard.android.library")
}

android {
    namespace = "com.android.inputmethod.latin"
    ndkVersion = "28.2.13676358"

    sourceSets.getByName("main") {
        manifest.srcFile("java/AndroidManifest.xml")
        java.directories.clear()
        java.directories.addAll(listOf("java/src", "common/src"))
        res.directories.clear()
        res.directories.add("java/res")
    }

    defaultConfig {
        consumerProguardFiles("java/proguard.flags")
        // ndk-build ignora --max-workers: sin este límite lanza un proceso por núcleo.
        externalNativeBuild.ndkBuild.arguments += "-j2"
    }
    // En debug solo la arquitectura de los teléfonos de prueba; release compila las cuatro.
    buildTypes.getByName("debug").externalNativeBuild.ndkBuild.abiFilters += "arm64-v8a"
    externalNativeBuild.ndkBuild.path = file("native/jni/AndroidNdk.mk")
    androidResources.noCompress += "dict"
    // Avisos del código original, casi todos por traducciones incompletas. El resto se comprueba.
    lint.disable += setOf(
        "MissingTranslation", "MissingDefaultResource", "MissingSuperCall", "RestrictedApi", "StringFormatMatches",
        "WrongConstant", "AppCompatResource", "AppCompatCustomView", "ByteOrderMark"
    )
    testOptions.unitTests.isReturnDefaultValues = true // los tests crean un EditorInfo
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.autofill)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.viewpager2)
    implementation(libs.jsr305)
    implementation(libs.material)

    testImplementation(libs.junit4)
}

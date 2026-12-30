// keyboard-latin/build.gradle.kts — LatinIME (AOSP / LineageOS) as a library. See UPSTREAM.md.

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
        // ndk-build ignores --max-workers: without this limit it launches one process per core.
        externalNativeBuild.ndkBuild.arguments += "-j2"
    }
    // In debug, only the architecture of the test phones; release builds all four.
    buildTypes.getByName("debug").externalNativeBuild.ndkBuild.abiFilters += "arm64-v8a"
    externalNativeBuild.ndkBuild.path = file("native/jni/AndroidNdk.mk")
    androidResources.noCompress += "dict"
    // Warnings from the original code, almost all about incomplete translations. Everything else is checked.
    lint.disable += setOf(
        "MissingTranslation", "MissingDefaultResource", "MissingSuperCall", "RestrictedApi", "StringFormatMatches",
        "WrongConstant", "AppCompatResource", "AppCompatCustomView", "ByteOrderMark"
    )
    testOptions.unitTests.isReturnDefaultValues = true // the tests create an EditorInfo
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.viewpager2)
    implementation(libs.jsr305)
    implementation(libs.material)

    testImplementation(libs.junit4)
}

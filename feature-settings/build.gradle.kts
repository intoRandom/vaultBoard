// feature-settings/build.gradle.kts — settings, security change and About.

plugins {
    id("vaultboard.android.library")
    id("vaultboard.android.compose")
}

android {
    namespace = "com.vaultboard.feature.settings"
}

/** The legal notices shown in About are the repository's own files. */
abstract class CopyLicenses : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val licenses: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        val folder = output.get().dir("licenses").asFile
        licenses.forEachIndexed { index, file -> file.copyTo(folder.resolve("$index.txt"), overwrite = true) }
    }
}

val copyLicenses = tasks.register<CopyLicenses>("copyLicenses") {
    val root = rootProject.layout.projectDirectory
    licenses.from(root.file("NOTICE"), root.file("LICENSE"), root.file("keyboard-latin/java/NOTICE"))
}

androidComponents.onVariants {
    it.sources.assets?.addGeneratedSourceDirectory(copyLicenses, CopyLicenses::output)
}

dependencies {
    implementation(project(":core-i18n"))
    implementation(project(":core-domain"))
    implementation(project(":core-format"))
    implementation(project(":core-session"))
    implementation(project(":core-ui"))
    implementation(libs.compose.material.icons.extended)
    testImplementation(libs.junit4)
}

// build-logic/convention/src/main/kotlin/AndroidComposeConventionPlugin.kt

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/**
 * Activa Compose sobre un módulo que ya aplicó securekeyboard.android.application o .library,
 * y agrega el BOM + el set base de Compose. Cada módulo suma solo lo extra que necesite.
 */
class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        val android = extensions.getByName("android") as CommonExtension<*, *, *, *, *, *>
        android.apply {
            buildFeatures.compose = true
            composeOptions.kotlinCompilerExtensionVersion = libs.version("composeCompiler")
        }

        dependencies {
            val bom = platform(libs.library("compose-bom"))
            add("implementation", bom)
            add("implementation", libs.library("compose-ui"))
            add("implementation", libs.library("compose-foundation"))
            add("implementation", libs.library("compose-material3"))
            add("implementation", libs.library("compose-ui-tooling-preview"))
            add("debugImplementation", libs.library("compose-ui-tooling"))
        }
    }
}

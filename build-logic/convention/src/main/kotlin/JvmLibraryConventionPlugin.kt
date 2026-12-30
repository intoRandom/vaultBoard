// build-logic/convention/src/main/kotlin/JvmLibraryConventionPlugin.kt

import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType

/** Pure Kotlin module (no Android): primitives, format, domain. Tests with JUnit 5. */
class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.jvm")

        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        configureKotlinJvmTarget()

        dependencies {
            add("testImplementation", libs.library("junit5-jupiter"))
            add("testRuntimeOnly", libs.library("junit-platform-launcher")) // Gradle 9 no longer includes it
        }
        tasks.withType<Test>().configureEach { useJUnitPlatform() }
    }
}

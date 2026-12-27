import org.gradle.kotlin.dsl.flatDir
import org.gradle.kotlin.dsl.maven
import org.gradle.kotlin.dsl.mavenCentral

rootProject.name = "neo-scripts"

pluginManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases")
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.8.0"
}

val loaders = if (providers.gradleProperty("neoforgeOnly").isPresent) listOf("neoforge")
              else listOf("fabric", "neoforge")
for (mc in listOf("26.2", "26.3", "26.4")) {
    for (loader in loaders) {
        // Preserve the original single-loader task names for 26.2.
        val module = if (mc == "26.2") loader else loader + mc.replace(".", "")
        include(module)
        project(":$module").apply {
            projectDir = file("versions/$mc/$loader")
            buildFileName = "../../shared/$loader/build.gradle.kts"
        }
    }
}

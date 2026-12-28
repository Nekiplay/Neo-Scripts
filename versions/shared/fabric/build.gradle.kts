import java.util.zip.ZipFile

plugins {
    id("net.fabricmc.fabric-loom") version "1.19.7"
    id("org.jetbrains.kotlin.jvm") version "2.4.0"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.0"
    id("com.gradleup.shadow") version "9.3.0"
}

val mc = property("minecraft_version").toString()
val loaderDir = rootProject.file("versions/shared/fabric/src/main")
val commonDir = rootProject.file("versions/shared/common/src/main")
val versionDir = file("../common/src/main")

sourceSets.main {
    if (mc != "26.2") {
        val generated = tasks.named("prepareSources")
        java.srcDir(generated)
        kotlin.srcDir(generated)
    } else {
        for (dir in listOf(loaderDir, commonDir)) {
            java.srcDir(dir.resolve("java"))
            kotlin.srcDir(dir.resolve("kotlin"))
        }
    }
    java.srcDir(versionDir.resolve("java"))
    kotlin.srcDir(versionDir.resolve("kotlin"))
    resources.srcDirs(loaderDir.resolve("resources"), commonDir.resolve("resources"), versionDir.resolve("resources"))
}

repositories {
    flatDir {
        dirs(rootProject.file("libs"))
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

val shadowModImpl = configurations.create("shadowModImpl") {
    configurations.implementation.get().extendsFrom(this)
}

dependencies {
    minecraft("com.mojang:minecraft:$mc")

    val luaj = "local:luaj-jse:3.0.2"
    implementation(luaj)
    include(luaj)

    implementation("net.fabricmc:fabric-loader:${project.property("fabric_loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${project.property("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${project.property("fabric_kotlin_version")}")

    include(implementation("io.github.classgraph:classgraph:4.8.184")!!)

    val imguiVersion = property("imgui_version") as String
    for (module in listOf("binding", "lwjgl3", "natives-windows", "natives-linux", "natives-macos")) {
        include(implementation("io.github.spair:imgui-java-$module:$imguiVersion")!!)
    }

    // Catboost
    val catboostDep = "ai.catboost:catboost-prediction:${property("catboost_version")}"
    include(implementation(catboostDep)!!)

    val catboostTransitive = "ai.catboost:catboost-common:${property("catboost_version")}"
    include(implementation(catboostTransitive)!!)

    include(implementation("ai.djl:api:0.36.0")!!)
    include(implementation("ai.djl:basicdataset:0.36.0")!!)

    include(implementation("ai.djl.pytorch:pytorch-engine:0.36.0")!!)
    include(implementation("ai.djl.pytorch:pytorch-native-cpu:2.7.1")!!)

    // Apache Commons Compress for archive handling
    val commonsCompressVersion = "1.27.1"
    include(implementation("org.apache.commons:commons-compress:$commonsCompressVersion")!!)

    // HWID System
    // Minecraft 26.4 supplies OSHI 7 FFM, which conflicts with the OSHI 6 classes.
    if (mc != "26.4") include(implementation("com.github.oshi:oshi-core:6.9.0")!!)

    compileOnly(rootProject.files("libs/xaerominimap-fabric-26.2-26.4.2.jar"))

    compileOnly(rootProject.files("libs/baritone-api-fabric-1.11.1-17-g57758940.jar"))
}

tasks {
    shadowJar {
        from(sourceSets.main.get().output)
        configurations = listOf(shadowModImpl)
        archiveClassifier.set("shadow")
        mergeServiceFiles()
    }

    jar {
        dependsOn(shadowJar)
        from("src/main/resources/neoscripts.classtweaker") {
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        }
        doLast {
            ZipFile(archiveFile.get().asFile).use { zip ->
                check((zip.getEntry("neoscripts.classtweaker")?.size ?: 0L) > 0L) {
                    "Missing or empty neoscripts.classtweaker in Fabric JAR"
                }
            }
        }
    }

    processResources {
        // the properties listed here can be used in the fabric.mod.json
        val properties =
            listOf(
                "minecraft_version", "fabric_api_version", "fabric_loader_version", "mod_version", "mod_id", "mod_name",
                "mod_description", "mod_authors", "mod_license"
            )

        val map = mutableMapOf<String, String>()
        properties.forEach { map[it] = project.property(it).toString() }
        if (mc == "26.4") map["minecraft_version"] = ">=26.4 <=26.4.1"
        inputs.property("property_map", map)

        inputs.file(project.buildFile)
        val commonMixins = if (mc == "26.4") "\"CommandsMixin\", \"ScriptComposterMixin\"" else "\"ScriptComposterMixin\""
        val reliefMixins = if (mc == "26.4") "\"renderer.PlayerReliefMixin\", \"renderer.SkinTextureDownloaderMixin\"" else "\"renderer.PlayerReliefMixin\""
        inputs.property("minecraftVersion", mc)
        if (mc != "26.2") filesMatching("mixins.neoscripts.json") {
            filter { line -> line
                .replace("\"renderer.PlayerReliefMixin\"", reliefMixins)
                .replace("\"renderer.LuaVkFeaturesMixin\"", "\"renderer.LuaVkFeaturesMixin\", \"renderer.LuaShaderCompilerMixin\"")
                .replace("\"YggdrasilSessionServiceMixin\",", "")
                .replace("\"mixins\": [", "\"mixins\": [$commonMixins,")
                .replace("\"imgui.RenderPassMixin\"", "\"imgui.RenderPassMixin\", \"imgui.ItemQuadsAccessor\", \"imgui.SdlEventsMixin\"") }
        }
        filesMatching("fabric.mod.json") {
            @Suppress("UNCHECKED_CAST")
            expand(inputs.properties["property_map"] as Map<String, String>)
        }
    }

    named("compileTestJava").configure {
        enabled = false
    }

    named("test").configure {
        enabled = false
    }
}

loom {
    clientOnlyMinecraftJar()
    accessWidenerPath = file("src/main/resources/neoscripts.classtweaker")
    mixin.useLegacyMixinAp.set(false)
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    sourceCompatibility = "25"
    targetCompatibility = "25"
}

plugins {
    id("maven-publish")
    id("idea")
    id("net.neoforged.moddev") version "2.0.148"
    id("org.jetbrains.kotlin.jvm") version "2.4.0"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.0"
}

val mc = property("minecraft_version").toString()
val loaderDir = rootProject.file("versions/shared/neoforge/src/main")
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
    exclusiveContent {
        forRepository {
            flatDir {
                dirs(rootProject.file("libs"))
            }
        }
        filter {
            includeGroup("local")
        }
    }
    exclusiveContent {
        forRepository {
            maven {
                name = "Kotlin for Forge"
                url = uri("https://thedarkcolour.github.io/KotlinForForge/")
            }
        }
        filter {
            includeGroup("thedarkcolour")
        }
    }
    // Mojang metadata (contains net.neoforged:minecraft-dependencies used by NeoForm).
    // ModDevGradle normally registers this itself, but defining repositories here
    // disables its centrally managed repositories.
    exclusiveContent {
        forRepository {
            maven("https://maven.neoforged.net/mojang-meta/")
        }
        filter {
            includeModule("net.neoforged", "minecraft-dependencies")
        }
    }
    // The root project registers Fabric's Maven first; restrict NeoForge artifacts
    // to the NeoForged repository so a 404 there does not abort resolution.
    exclusiveContent {
        forRepository {
            maven("https://maven.neoforged.net/releases")
        }
        filter {
            // Everything in net.neoforged except minecraft-dependencies (above).
            includeModuleByRegex("net\\.neoforged(\\..*)?", "(?!minecraft-dependencies$).*")
            includeGroupByRegex("net\\.minecraftforge.*")
            includeGroup("de.oceanlabs.mcp")
        }
    }
}

java.toolchain.languageVersion = JavaLanguageVersion.of(25)
kotlin.jvmToolchain(25)

neoForge {
    enable {
        version = project.property("neoforge_version").toString()
        // Use NeoForge's binary patches for 26.4 to avoid decompiling the entire game.
        if (mc == "26.4") isDisableRecompilation = true
    }

    runs {
        val vmArgs = arrayOf("-XX:+UseZGC", "-XX:+IgnoreUnrecognizedVMOptions", "-XX:+AllowEnhancedClassRedefinition", "-Xms500M", "-Xmx2G")
        create("Client") {
            client()
            gameDirectory = rootProject.file("run/client/$mc")
            jvmArguments.addAll(*vmArgs)
        }
        create("Server") {
            server()
            gameDirectory = rootProject.file("run/server/$mc")
            jvmArguments.addAll(*vmArgs)
        }
    }

    mods {
        create(project.property("mod_id").toString()) {
            sourceSet(sourceSets.main.get())
        }
    }

    accessTransformers {
        file("src/main/resources/META-INF/accesstransformer.cfg")
    }
}

dependencies {
    implementation("net.neoforged:neoforge:${project.property("neoforge_version")}")
    implementation("thedarkcolour:kotlinforforge-neoforge:6.4.0")

    val luaj = "local:luaj-jse:3.0.2"
    implementation(luaj)
    jarJar(luaj)

    jarJar(implementation("io.github.classgraph:classgraph:4.8.184")!!)

    // ImGUI
    val imguiVersion = property("imgui_version") as String
    implementation("io.github.spair:imgui-java-binding:$imguiVersion")
    implementation("io.github.spair:imgui-java-lwjgl3:$imguiVersion")
    implementation("io.github.spair:imgui-java-natives-windows:$imguiVersion")
    implementation("io.github.spair:imgui-java-natives-linux:$imguiVersion")
    implementation("io.github.spair:imgui-java-natives-macos:$imguiVersion")
    jarJar("io.github.spair:imgui-java-binding:$imguiVersion")
    jarJar("io.github.spair:imgui-java-lwjgl3:$imguiVersion")
    jarJar("io.github.spair:imgui-java-natives-windows:$imguiVersion")
    jarJar("io.github.spair:imgui-java-natives-linux:$imguiVersion")
    jarJar("io.github.spair:imgui-java-natives-macos:$imguiVersion")

    // Catboost
    val catboostDep = "ai.catboost:catboost-prediction:${property("catboost_version")}"
    jarJar(implementation(catboostDep)!!)

    val catboostTransitive = "ai.catboost:catboost-common:${property("catboost_version")}"
    jarJar(implementation(catboostTransitive)!!)

    jarJar(implementation("ai.djl:api:0.36.0")!!)
    jarJar(implementation("ai.djl:basicdataset:0.36.0")!!)

    jarJar(implementation("ai.djl.pytorch:pytorch-engine:0.36.0")!!)
    jarJar(implementation("ai.djl.pytorch:pytorch-native-cpu:2.7.1")!!)

    // Apache Commons Compress for archive handling
    val commonsCompressVersion = "1.27.1"
    jarJar(implementation("org.apache.commons:commons-compress:$commonsCompressVersion")!!)

    // HWID System
    // Minecraft 26.4 supplies OSHI 7 FFM, which conflicts with the OSHI 6 classes.
    if (mc != "26.4") jarJar(implementation("com.github.oshi:oshi-core:6.9.0")!!)

    // Optional integrations. The Fabric jars only provide loader-independent classes
    // (Xaero's API, Baritone API), so they are safe to compile against on NeoForge.
    compileOnly(rootProject.files("libs/xaerominimap-fabric-26.2-26.4.2.jar"))
    compileOnly(rootProject.files("libs/baritone-api-fabric-1.11.1-17-g57758940.jar"))
}

tasks {
    withType<AbstractArchiveTask>().matching { it.name == "bundleJarJar" }.configureEach {
        archiveClassifier.set("")
    }

    jar {
        archiveClassifier.set("")
    }

    withType<ProcessResources>().configureEach {
        val properties = mapOf(
            "mod_id" to project.property("mod_id").toString(),
            "mod_version" to project.property("mod_version").toString(),
            "mc_versions_neo" to project.property("mc_versions_neo").toString(),
            "neo_loader_version_range" to project.property("neo_loader_version_range").toString(),
            "mod_name" to project.property("mod_name").toString(),
            "mod_description" to project.property("mod_description").toString(),
            "mod_authors" to project.property("mod_authors").toString(),
            "mod_license" to project.property("mod_license").toString()
        )
        inputs.properties(properties)

        inputs.file(project.buildFile)
        val commonMixins = if (mc == "26.4") "\"CommandsMixin\", \"ScriptComposterMixin\"" else "\"ScriptComposterMixin\""
        val reliefMixins = if (mc == "26.4") "\"renderer.PlayerReliefMixin\", \"renderer.SkinTextureDownloaderMixin\"" else "\"renderer.PlayerReliefMixin\""
        inputs.property("minecraftVersion", mc)
        if (mc != "26.2") filesMatching("neoscripts.mixins.json") {
            filter { line -> line
                .replace("\"renderer.PlayerReliefMixin\"", reliefMixins)
                .replace("\"renderer.LuaVkFeaturesMixin\"", "\"renderer.LuaVkFeaturesMixin\", \"renderer.LuaShaderCompilerMixin\"")
                .replace("\"YggdrasilSessionServiceMixin\",", "")
                .replace("\"mixins\": [", "\"mixins\": [$commonMixins,")
                .replace("\"imgui.RenderPassMixin\"", "\"imgui.RenderPassMixin\", \"imgui.ItemQuadsAccessor\", \"imgui.SdlEventsMixin\"") }
        }
        filesMatching("META-INF/neoforge.mods.toml") {
            expand(properties)
        }
    }
}
tasks.build {
    dependsOn(tasks.jarJar)
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    sourceCompatibility = "25"
    targetCompatibility = "25"
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
        jvmDefault.set(org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode.NO_COMPATIBILITY)
    }
}

plugins {
    id("java")
    id("idea")
}

// 26.2 is directly editable in the IDE. For 26.3 and 26.4 select the API-specific
// lines and apply package moves to imports and JVM descriptors.
@CacheableTask
abstract class PrepareSources : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val roots: ConfigurableFileCollection
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val mappings: RegularFileProperty
    @get:Input abstract val mcVersion: Property<String>
    @get:OutputDirectory abstract val destination: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations

    @TaskAction fun prepare() {
        val dir = destination.get().asFile
        val moves = mappings.get().asFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .flatMap { line ->
                listOf('.', '/').map { separator ->
                    ("com.mojang.blaze3d." + line.substringBefore('=')).replace('.', separator) to
                        ("com.mojang.renderpearl." + line.substringAfter('=')).replace('.', separator)
                }
            }
        val moves264 = listOf(
            "com.mojang.renderpearl.api.pipeline.RenderPipeline" to "com.mojang.blaze3d.pipeline.RenderPipeline",
            "com.mojang.renderpearl.api.vertex.VertexFormat" to "com.mojang.blaze3d.vertex.VertexFormat",
            "net.minecraft.client.renderer.RenderPipelines" to "com.nekiplay.neoscripts.client.utils.render.RenderPipelines",
            "net.minecraft.client.renderer.texture.AbstractTexture" to "net.minecraft.client.renderer.texture.TextureHandle",
            "net.minecraft.client.renderer.texture.DynamicTexture" to "com.nekiplay.neoscripts.client.utils.render.DynamicTexture",
            "AbstractTexture" to "TextureHandle",
            "BlockSetType.OAK" to "BlockSetType.DEFAULT_WOOD"
        ).flatMap { (old, new) -> listOf(old to new, old.replace('.', '/') to new.replace('.', '/')) }
        files.sync {
            from(roots)
            into(dir)
            include("**/*.java", "**/*.kt")
        }
        dir.walkTopDown().filter { it.isFile }.forEach { file ->
            val text = file.readText()
            var result = text
            if ("// #if " in text) {
                val latest = mcVersion.get() == "26.4"
                var active = true
                var inside = false
                result = buildString {
                    text.lineSequence().forEachIndexed { index, line ->
                        val code = line.trimStart()
                        when (code) {
                            "// #if MC_26_2", "// #if MC_26_3", "// #if MC_26_4" -> {
                                check(!inside) { "Nested version block in $file at $index" }
                                inside = true
                                active = code.endsWith("26_3") || (latest && code.endsWith("26_4"))
                            }
                            "// #elif MC_26_4" -> { check(inside); active = latest }
                            "// #else" -> { check(inside); active = !active }
                            "// #endif" -> { check(inside); active = true; inside = false }
                            else -> if (active) append(if (inside) line.replaceFirst("//| ", "").removeSuffix("//|") else line)
                        }
                        appendLine()
                    }
                    check(!inside) { "Unclosed version block in $file" }
                }
            }
            if ("com.mojang.blaze3d" in result || "com/mojang/blaze3d" in result) {
                for ((old, new) in moves) result = result.replace(old, new)
            }
            if (mcVersion.get() == "26.4") {
                for ((old, new) in moves264) result = result.replace(old, new)
            }
            if (result != text) file.writeText(result)
        }
    }
}

subprojects {
    val loader = projectDir.name
    val mc = property("minecraft_version").toString()
    if (mc != "26.2") {
        tasks.register<PrepareSources>("prepareSources") {
            mcVersion.set(mc)
            roots.from(rootProject.file("versions/shared/$loader/src/main"), rootProject.file("versions/shared/common/src/main"))
            mappings.set(rootProject.layout.projectDirectory.file("gradle/renderpearl.properties"))
            destination.set(layout.buildDirectory.dir("generated/port"))
        }
    }

    apply(plugin = "java-library")
    apply(plugin = "idea")
    apply(plugin = "maven-publish")

    repositories {
        mavenCentral()
        mavenLocal()

        maven("https://jitpack.io")
		maven("https://maven.fabricmc.net/")
        maven("https://maven.notenoughupdates.org/releases/")
        maven("https://repo.codemc.io/repository/maven-public/")
        maven("https://maven.azureaaron.net/releases")
        maven("https://repo1.maven.org/maven2/")
        maven("https://repo.nea.moe/releases")
        maven("https://api.modrinth.com/maven")
        maven("https://maven.neoforged.net/releases")
        exclusiveContent {
            forRepository {
                maven {
                    name = "Modrinth"
                    url = uri("https://api.modrinth.com/maven")
                }
            }
            filter {
                includeGroup("maven.modrinth")
            }
        }
    }

    java.toolchain.languageVersion = JavaLanguageVersion.of(rootProject.property("java_version").toString())

    tasks {
        withType<JavaCompile> {
            options.encoding = "UTF-8"
            options.release.set(rootProject.property("java_version").toString().toInt())
        }
        withType<GenerateModuleMetadata>().configureEach {
            enabled = false
        }

        jar {
            // put all built jars in the correct directory
            destinationDirectory = rootDir.resolve("build").resolve("libs_$loader")

            // add license file to jars
            from(rootDir.resolve("LICENSE.md"))

            // required because apparently some classes are duplicated
        }
    }

    version = property("mod_version").toString()
    group = property("mod_group").toString()

    base {
        // format artifact names as [mod_id]-[loader]-[mc_version]-[mod_version].jar
        archivesName =
            "${rootProject.property("mod_id")}-$loader-$mc"
    }

    dependencies {
        compileOnly("org.jetbrains:annotations:26.0.1")
        compileOnly("net.luckperms:api:5.5")
    }
}

tasks.jar {
    enabled = false
}

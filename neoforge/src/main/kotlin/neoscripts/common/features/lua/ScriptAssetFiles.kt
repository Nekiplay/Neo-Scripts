package com.nekiplay.neoscripts.common.features.lua

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/** Both peers enforce the same limits. No paths or executable files on the wire. */
internal object ScriptAssetFiles {
    const val CHUNK = 21 * 1024 // 28 KiB as Base64, below the UTF-8 packet limit
    const val MAX_FILES = 512
    const val MAX_FILE = 4L * 1024 * 1024 * 1024
    const val MAX_TOTAL = MAX_FILE * MAX_FILES
    private val filename = Regex("[a-zA-Z0-9_-]{1,64}\\.(png|jpg|jpeg|ttf|otf|gif|glsl|frag|fsh|vert|vsh|geom|gsh|tesc|tese|comp|csh)", RegexOption.IGNORE_CASE)
    private val device = Regex("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])")

    fun valid(name: String) = name.all { it.code < 128 } && filename.matches(name) &&
        !device.matches(name.substringBefore('.'))

    private val shaders = setOf("glsl", "frag", "fsh", "vert", "vsh", "geom", "gsh", "tesc", "tese", "comp", "csh")
    fun isShader(name: String) = name.substringAfterLast('.').lowercase() in shaders
    fun limit(name: String): Long = when {
        isShader(name) -> 1024L * 1024
        name.endsWith(".gif", true) -> 32L * 1024 * 1024
        else -> MAX_FILE
    }

    fun isFont(name: String) = name.substringAfterLast('.').lowercase() in setOf("ttf", "otf")

    fun directory(config: Path): Path {
        val absolute = config.toAbsolutePath().normalize()
        // Resolve Windows short names in the trusted parent before checking child links.
        val root = absolute.parent.toRealPath().resolve(absolute.fileName)
        val path = root.resolve("server-modules")
        require(!Files.isSymbolicLink(root) && !Files.isSymbolicLink(path))
        Files.createDirectories(path)
        require(path.toRealPath() == path && Files.isDirectory(path, NOFOLLOW_LINKS))
        return path
    }

    fun read(directory: Path, name: String): ByteArray {
        require(valid(name))
        val path = directory.resolve(name)
        require(path.toRealPath() == path && Files.isRegularFile(path, NOFOLLOW_LINKS))
        require(Files.size(path) in 1L..limit(name))
        return Files.newInputStream(path, NOFOLLOW_LINKS).use { it.readNBytes(Files.size(path).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) }
            .also { require(it.size.toLong() in 1L..limit(name)) }
    }
}

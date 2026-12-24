package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.common.features.lua.ScriptAssetFiles as Rules
import java.awt.Font
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.Base64
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import javax.imageio.stream.MemoryCacheImageOutputStream

/** A request owns only files it created. Locally installed helpers are never overwritten or deleted. */
internal class ServerAssets(private val config: Path) : AutoCloseable {
    private var directory: Path? = null
    private val files = mutableMapOf<String, Path>()
    private var closed = false
    var bytes = 0
        private set

    @Synchronized
    fun install(name: String, data: ByteArray) {
        require(!closed && Rules.valid(name) && data.size in 1..Rules.MAX_FILE)
        val key = name.lowercase()
        require(key !in files && files.size < Rules.MAX_FILES * 2)
        val font = Rules.isFont(name)
        val content = if (font) {
            Font.createFont(Font.TRUETYPE_FONT, data.inputStream())
            data
        } else checkedImage(data)
        val cost = maxOf(content.size, data.size)
        require(bytes + cost <= Rules.MAX_TOTAL)
        val dir = directory ?: Files.createTempDirectory(Rules.directory(config), "session-").also {
            directory = it
            it.toFile().deleteOnExit()
        }
        check(dir.toRealPath() == dir)
        val file = dir.resolve(if (font) key else "$key.png")
        Files.newOutputStream(file, CREATE_NEW, NOFOLLOW_LINKS).use { output ->
            files[key] = file
            file.toFile().deleteOnExit()
            output.write(content)
        }
        bytes += cost
    }

    private fun checkedImage(data: ByteArray): ByteArray {
        MemoryCacheImageInputStream(data.inputStream()).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: error("Unsupported image")
            try {
                require(reader.formatName.lowercase() in setOf("png", "jpeg"))
                reader.input = input
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                require(width in 1..4096 && height in 1..4096 && width.toLong() * height <= 8_388_608)
                val image = reader.read(0)
                val bytes = ByteArrayOutputStream()
                MemoryCacheImageOutputStream(bytes).use { check(ImageIO.write(image, "png", it)) }
                require(bytes.size() <= Rules.MAX_FILE)
                return bytes.toByteArray()
            } finally {
                reader.dispose()
            }
        }
    }

    @Synchronized
    fun resolve(name: String, font: Boolean): String {
        require(!closed && Rules.valid(name) && Rules.isFont(name) == font)
        val key = name.lowercase()
        // Local assets use exactly the same validation as downloads, once per script.
        if (key !in files) install(name, Rules.read(Rules.directory(config), name))
        val file = files.getValue(key)
        check(file.toRealPath() == file && Files.isRegularFile(file, NOFOLLOW_LINKS))
        return file.toString()
    }

    @Synchronized
    override fun close() {
        closed = true
        val dir = directory ?: return
        if (runCatching { dir.toRealPath() == dir }.getOrDefault(false)) {
            for (file in files.values) runCatching { Files.deleteIfExists(file) }
            runCatching { Files.deleteIfExists(dir) }
        }
        files.clear()
        directory = null
    }
}

internal class AssetDownload(val id: String, val source: String, val assets: ServerAssets, count: Int) {
    private var remaining = count
    private var name = ""
    private var buffer = ByteArray(0)
    private var offset = 0

    fun receive(header: String, encoded: String): Boolean {
        val fields = header.removePrefix("@").split(':', limit = 3)
        val size = fields[1].toInt()
        require(remaining > 0 && fields[2].toInt() == offset && size in 1..Rules.MAX_FILE)
        if (offset == 0) {
            name = fields[0]
            require(Rules.valid(name) && assets.bytes + size <= Rules.MAX_TOTAL)
            buffer = ByteArray(size)
        }
        require(fields[0] == name && size == buffer.size)
        val chunk = Base64.getDecoder().decode(encoded)
        require(chunk.size == minOf(Rules.CHUNK, size - offset))
        chunk.copyInto(buffer, offset)
        offset += chunk.size
        if (offset == size) {
            assets.install(name, buffer)
            remaining--
            offset = 0
            buffer = ByteArray(0)
        }
        return remaining == 0
    }
}

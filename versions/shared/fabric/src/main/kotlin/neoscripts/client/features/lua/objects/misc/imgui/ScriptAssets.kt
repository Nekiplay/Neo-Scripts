package com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui

import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import java.awt.Font
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream

internal object ScriptAssets {
    private const val MAX_BYTES = 32 * 1024 * 1024
    private const val MAX_PIXELS = 16L * 1024 * 1024

    private fun readable(file: File) {
        if (!file.isFile || !file.canRead()) throw LuaError("Cannot read file: $file")
        if (file.length() !in 1L..MAX_BYTES.toLong()) throw LuaError("Empty file or larger than 32 MiB: $file")
    }

    fun font(path: String, size: Float): File {
        if (size !in 1f..256f) throw LuaError("Font size must be 1..256 pixels")
        val file = File(path).absoluteFile
        readable(file)
        try {
            Font.createFont(Font.TRUETYPE_FONT, file)
        } catch (e: Exception) {
            throw LuaError("Invalid TrueType/OpenType font $file: ${e.message}")
        }
        return file
    }

    fun ranges(value: LuaValue): ShortArray {
        val table = value.checktable()
        val length = table.length()
        if (length > 65535) throw LuaError("Too many glyph range endpoints")
        val count = if (length > 0 && table.get(length).checkdouble() == 0.0) length - 1 else length
        if (count % 2 != 0) throw LuaError("Glyph ranges need start/end pairs")
        val result = ShortArray(count + 1)
        var previous = 0
        for (i in 1..count) {
            val n = table.get(i).checkdouble()
            if (n !in 1.0..65535.0 || n != n.toInt().toDouble() || (i % 2 == 0 && n < previous)) {
                throw LuaError("Invalid glyph range at index $i")
            }
            previous = n.toInt()
            result[i - 1] = previous.toShort()
        }
        return result
    }

    fun image(file: File): ByteArray {
        readable(file)
        val bytes = file.inputStream().use { it.readNBytes(MAX_BYTES + 1) }
        if (bytes.size > MAX_BYTES) throw LuaError("Image exceeds 32 MiB: $file")
        MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull()
                ?: throw LuaError("Unsupported image: $file")
            try {
                reader.input = input
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                if (width !in 1..16384 || height !in 1..16384 || width.toLong() * height > MAX_PIXELS)
                    throw LuaError("Image dimensions exceed limits: ${width}x$height")
            } finally {
                reader.dispose()
            }
        }
        return bytes
    }
}

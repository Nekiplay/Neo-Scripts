package com.nekiplay.neoscripts.client.features.lua.objects.misc

import com.mojang.blaze3d.platform.NativeImage
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/** Detached ARGB snapshot. Lua may retain it after a reload or a callback. */
internal class TexturePixels(val width: Int, val height: Int, sample: (Int, Int) -> Int) : LuaUserdata(Any()) {
    init {
        require(width > 0 && height > 0 && width.toLong() * height <= 16_777_216) { "Texture exceeds 16 megapixels" }
    }
    private val pixels = IntArray(width * height) { sample(it % width, it / width) }

    constructor(image: NativeImage, w: Int = image.width, h: Int = image.height) : this(w, h, image::getPixel)

    override fun typename() = "TexturePixels"
    override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
        "width" -> valueOf(width)
        "height" -> valueOf(height)
        "getPixel" -> getPixel
        else -> NIL
    }

    private val getPixel = object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val first = if (args.arg1() === this@TexturePixels) 2 else 1
            val x = args.checkint(first)
            val y = args.checkint(first + 1)
            if (x !in 0 until width || y !in 0 until height) return NIL
            return varargsOf(channels(pixels[y * width + x]))
        }
    }

    private fun channels(pixel: Int) = arrayOf<LuaValue>(
        valueOf(pixel ushr 16 and 255), valueOf(pixel ushr 8 and 255),
        valueOf(pixel and 255), valueOf(pixel ushr 24)
    )

    fun each(callback: LuaValue, skipTransparent: Boolean, select: ((Int, Int) -> Boolean)? = null, accept: (Int, Int, Int, Varargs) -> Unit) {
        for (y in 0 until height) for (x in 0 until width) {
            val pixel = pixels[y * width + x]
            if (skipTransparent && pixel ushr 24 == 0) continue
            if (select != null && !select(x, y)) continue
            val args = arrayOf<LuaValue>(valueOf(x), valueOf(y), *channels(pixel), this)
            accept(x, y, pixel, callback.invoke(varargsOf(args)))
        }
    }
}

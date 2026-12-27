package com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui

import com.nekiplay.neoscripts.client.imgui.TextureBindings
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.nekiplay.neoscripts.ClientMain
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Supplier

internal fun AbstractTexture.imguiId(): Long =
    // #if MC_26_4
    //| TextureBindings.INSTANCE.textureId(textureView(), sampler())
    // #else
    TextureBindings.INSTANCE.textureId(textureView, sampler)
    // #endif

internal data class RegisteredImage(val identifier: Identifier, val id: Long)

// Takes ownership of the pixels, including on failed uploads.
internal fun registerImage(pixels: NativeImage): RegisteredImage {
    val name = "imgui_${imageCounter.incrementAndGet()}"
    val identifier = Identifier.fromNamespaceAndPath("neoscripts", name)
    val texture = try {
        DynamicTexture(Supplier { name }, pixels)
    } catch (e: Exception) {
        pixels.close()
        throw e
    }
    try {
        val id = texture.imguiId()
        check(id > 0) { "Image has no usable texture" }
        // #if MC_26_4
        //| texture.register(ClientMain.mc.textureManager, identifier)
        // #else
        ClientMain.mc.textureManager.register(identifier, texture)
        // #endif
        return RegisteredImage(identifier, id)
    } catch (e: Exception) {
        texture.close()
        throw e
    }
}

private val imageCounter = AtomicLong()

class ImGuiTexture(
    private val loaded: MutableSet<ImGuiTexture>,
    private val id: AtomicLong = AtomicLong()
) : LuaUserdata(id) {
    private var identifier: Identifier? = null

    override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
        "loadImage" -> LoadImage()
        "release" -> Release()
        "getId" -> GetID()
        else -> super.get(key)
    }

    private inner class GetID : ZeroArgFunction() {
        override fun call(): LuaValue = valueOf(id.get().toDouble())
    }

    private inner class LoadImage : OneArgFunction() {
        override fun call(path: LuaValue): LuaValue {
            if (!path.isstring() || !RenderSystem.isOnRenderThread()) return FALSE
            val file = File(path.tojstring())
            return try {
                val image = registerImage(NativeImage.read(ScriptAssets.image(file)))
                releaseTexture()
                identifier = image.identifier
                id.set(image.id)
                loaded.add(this@ImGuiTexture)
                TRUE
            } catch (e: Exception) {
                println("Failed to load image $file: ${e.message}")
                FALSE
            }
        }
    }

    private inner class Release : ZeroArgFunction() {
        override fun call(): LuaValue {
            releaseTexture()
            return NIL
        }
    }

    fun releaseTexture() {
        val previous = identifier ?: return
        identifier = null
        id.set(0)
        loaded.remove(this)
        ClientMain.mc.execute { ClientMain.mc.textureManager.release(previous) }
    }

    override fun typename(): String = "imgui_image"
}

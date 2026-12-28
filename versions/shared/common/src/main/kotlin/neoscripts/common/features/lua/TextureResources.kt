package com.nekiplay.neoscripts.common.features.lua

import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import org.luaj.vm2.LuaValue

/** Client callbacks keep the shared Lua datatypes usable on dedicated servers. */
internal object TextureResources {
    data class Source(val file: Identifier, val pack: String)

    @Volatile var item: ((ItemStack) -> Source?)? = null
    @Volatile var block: ((BlockState) -> Source?)? = null

    fun field(name: String, resolve: () -> Source?): LuaValue {
        if (name == "getTexture") return luaFn { field("texture", resolve) }
        val source = try {
            resolve()
        } catch (_: Exception) {
            // A custom renderer may not expose an atlas sprite.
            null
        } ?: return LuaValue.NIL
        return LuaValue.valueOf(if (name == "texture_pack") source.pack else source.file.toString())
    }
}

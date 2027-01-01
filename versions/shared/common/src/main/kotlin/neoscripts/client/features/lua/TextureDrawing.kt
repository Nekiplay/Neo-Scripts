package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.client.features.lua.objects.misc.Textures
import com.nekiplay.neoscripts.client.features.lua.objects.render.TwoRenderObject
import com.nekiplay.neoscripts.common.features.lua.luaFn
import org.luaj.vm2.LuaValue

internal object TextureDrawing {
    val renderSprite = luaFn { args ->
        val gui = TwoRenderObject.context ?: return@luaFn LuaValue.FALSE
        val id = net.minecraft.resources.Identifier.tryParse(args.checkjstring(1)) ?: return@luaFn LuaValue.FALSE
        val width = args.checkint(4)
        val height = args.checkint(5)
        if (width <= 0 || height <= 0) return@luaFn LuaValue.FALSE
        // #if MC_26_4
        //| val pipeline = net.minecraft.client.gui.GuiPipeline.TEXTURED
        // #else
        val pipeline = net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED
        // #endif
        gui.blitSprite(pipeline, id, args.checkint(2), args.checkint(3), width, height)
        LuaValue.TRUE
    }

    val renderTexture = luaFn { args ->
        val gui = TwoRenderObject.context ?: return@luaFn LuaValue.FALSE
        val id = (args.arg1() as? Textures.ItemTexture)?.guiTexture() ?: return@luaFn LuaValue.FALSE
        val x = args.checkint(2)
        val y = args.checkint(3)
        val width = args.checkint(4)
        val height = args.checkint(5)
        if (width <= 0 || height <= 0) return@luaFn LuaValue.FALSE
        val u0 = args.optdouble(6, 0.0).toFloat()
        val v0 = args.optdouble(7, 0.0).toFloat()
        val u1 = args.optdouble(8, 1.0).toFloat()
        val v1 = args.optdouble(9, 1.0).toFloat()
        gui.blit(id, x, y, x + width, y + height, u0, u1, v0, v1)
        LuaValue.TRUE
    }
}

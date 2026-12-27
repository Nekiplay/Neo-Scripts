package com.nekiplay.neoscripts.client.features.lua.objects.player

import com.nekiplay.neoscripts.ClientMain.mcSafe as mc
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.OneArgFunction

class WindowObject: LuaValue() {
    override fun call(): LuaValue {
        return this
    }

    override fun get(key: LuaValue): LuaValue {
        return when (key.tojstring()) {
            // Objects
            // #if MC_26_2
            "isMinimized" -> valueOf(mc.window.isMinimized)
            "isFullscreen" -> valueOf(mc.window.isFullscreen)
            "refreshRate" -> valueOf(mc.window.refreshRate)
            // #else
            //| "isMinimized" -> valueOf(mc.window.isIconified)
            //| "isFullscreen" -> valueOf((org.lwjgl.sdl.SDLVideo.SDL_GetWindowFlags(mc.window.handle()) and org.lwjgl.sdl.SDLVideo.SDL_WINDOW_FULLSCREEN) != 0L)
            //| "refreshRate" -> valueOf(mc.window.activeVideoMode?.refreshRate?.toInt() ?: 0)
            // #endif

            "y" -> valueOf(mc.window.y)
            "x" -> valueOf(mc.window.x)

            "width" -> valueOf(mc.window.width)
            "height" -> valueOf(mc.window.height)
            "screenWidth" -> valueOf(mc.window.screenWidth)
            "screenHeight" -> valueOf(mc.window.screenHeight)
            "setTitle" -> SetTitleFunction()
            else -> super.get(key)
        }
    }

    private class SetTitleFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue? {
            return if (arg != null && arg.isstring()) {
                mc.window.setTitle(arg.tojstring())
                TRUE
            } else {
                NIL
            }
        }
    }


    override fun typename(): String = "window"
    override fun tojstring(): String = "WindowObject"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }
}

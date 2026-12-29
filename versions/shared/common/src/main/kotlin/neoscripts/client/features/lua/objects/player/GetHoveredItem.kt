package com.nekiplay.neoscripts.client.features.lua.objects.player

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.common.mixins.gui.AbstractContainerScreenAccessor
import net.minecraft.client.Minecraft
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.ZeroArgFunction

internal object GetHoveredItem : ZeroArgFunction() {
    override fun call(): LuaValue {
        val screen = Minecraft.getInstance().gui.screen() as? AbstractContainerScreenAccessor ?: return NIL
        // #if MC_26_4
        //| val slot = screen.`neoscripts$getHoveredSlotWidget`()?.slot()
        // #else
        val slot = screen.`neoscripts$getHoveredSlot`()
        // #endif
        val stack = slot?.item ?: return NIL
        return if (stack.isEmpty) NIL else LuaItemStack(stack)
    }
}

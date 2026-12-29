package com.nekiplay.neoscripts.client.features.lua.objects.player

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.common.mixins.gui.AbstractContainerScreenAccessor
import net.minecraft.client.Minecraft
import net.minecraft.world.inventory.Slot
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.ZeroArgFunction

private fun hoveredSlot(): Slot? {
    val screen = Minecraft.getInstance().gui.screen() as? AbstractContainerScreenAccessor ?: return null
    // #if MC_26_4
    //| return screen.`neoscripts$getHoveredSlotWidget`()?.slot()
    // #else
    return screen.`neoscripts$getHoveredSlot`()
    // #endif
}

internal object GetHoveredSlot : ZeroArgFunction() {
    override fun call(): LuaValue {
        val slot = hoveredSlot() ?: return NIL
        return LuaValue.valueOf(slot.index)
    }
}

internal object GetHoveredItem : ZeroArgFunction() {
    override fun call(): LuaValue {
        val stack = hoveredSlot()?.item ?: return NIL
        return if (stack.isEmpty) NIL else LuaItemStack(stack)
    }
}

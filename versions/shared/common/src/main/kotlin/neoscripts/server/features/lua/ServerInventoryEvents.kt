package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.features.lua.InventoryActions
import com.nekiplay.neoscripts.common.features.lua.InventoryEvent
import com.nekiplay.neoscripts.ServerMain
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket
import net.minecraft.server.level.ServerPlayer
import org.luaj.vm2.LuaValue

internal object ServerInventoryEvents : InventoryActions<ServerPlayer>() {
    override fun window(player: ServerPlayer) = player.containerMenu as? ScriptWindow

    @JvmStatic
    fun rename(player: ServerPlayer, rawName: String) = allowRename(player, rawName)

    @JvmStatic
    fun click(player: ServerPlayer, packet: ServerboundContainerClickPacket) =
        click(player, packet.slotNum().toInt(), packet.buttonNum().toInt(), packet.containerInput())

    override fun dispatch(player: ServerPlayer, event: InventoryEvent, fill: (LuaValue) -> Unit): Boolean {
        val menu = player.containerMenu
        var allow = true
        ServerMain.LUA_MANAGER?.scripts?.values?.forEach { script ->
            if (player.containerMenu !== menu) return false
            if (script is LuaServerScript && !script.inventoryEvent(event, player) {
                if (menu is ScriptWindow) it.set("container", menu.handle)
                fill(it)
            }) allow = false
        }
        return allow && player.containerMenu === menu
    }

    @JvmStatic
    fun handAction(player: ServerPlayer, action: Action): Boolean {
        if (player.isSpectator) return true
        if (action != Action.DROP_ITEM && action != Action.DROP_ALL_ITEMS && action != Action.SWAP_ITEM_WITH_OFFHAND) return true
        val menu = player.containerMenu
        val inventory = player.inventory
        val slot = menu.findSlot(inventory, inventory.selectedSlot).orElse(AUTOMATIC)
        val stack = inventory.selectedItem
        if (action == Action.SWAP_ITEM_WITH_OFFHAND) {
            val offhand = menu.findSlot(inventory, 40).orElse(AUTOMATIC)
            return if (stack.isEmpty) move(player, action.name, offhand, slot, player.offhandItem)
            else move(player, action.name, slot, offhand, stack, player.offhandItem)
        }
        return drop(player, action.name, slot, stack, action == Action.DROP_ALL_ITEMS)
    }

    @JvmStatic
    fun creative(player: ServerPlayer, packet: ServerboundSetCreativeModeSlotPacket): Boolean {
        val slot = packet.slotNum().toInt()
        val stack = packet.itemStack()
        if (slot < 0) return drop(player, "CREATIVE_DROP", CURSOR, stack, true)
        val old = player.inventoryMenu.getSlot(slot).item
        if (!dispatch(player, InventoryEvent.CLICK) {
            it.set("action", "CREATIVE_SET")
            it.set("slot", LuaValue.valueOf(slot))
            it.set("button", LuaValue.valueOf(-1))
            it.set("clickType", LuaValue.valueOf(-1))
            it.stack("item", old)
            it.stack("carried", stack)
        }) return false
        return if (stack.isEmpty) move(player, "CREATIVE_SET", slot, AUTOMATIC, old)
        else move(player, "CREATIVE_SET", AUTOMATIC, slot, stack, old)
    }
}

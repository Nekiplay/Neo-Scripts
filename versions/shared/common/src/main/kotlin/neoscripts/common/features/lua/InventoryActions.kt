package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.common.mixins.packets.AnvilNameAccessor
import net.minecraft.core.component.DataComponents
import net.minecraft.util.StringUtil
import net.minecraft.world.inventory.AnvilMenu
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.ItemEnchantments
import org.luaj.vm2.LuaValue
import net.minecraft.world.entity.player.Player

internal enum class InventoryEvent(val apiName: String) {
    CLICK("SlotClick"), MOVE("ItemMove"), DROP("ItemDrop"),
    RENAME("AnvilRename"), RESULT("AnvilResult"), ENCHANT("AnvilEnchant")
}

internal fun anvilName(menu: AnvilMenu): String =
        (menu as AnvilNameAccessor).neoScriptsItemName() ?: ""

internal abstract class InventoryActions<P : Player> {
    protected abstract fun window(player: P): MenuWindow?
    protected abstract fun dispatch(player: P, event: InventoryEvent, fill: (LuaValue) -> Unit): Boolean

    protected val CURSOR = -1
    protected val AUTOMATIC = -2
    protected val OUTSIDE = -999

    protected fun LuaValue.stack(key: String, stack: ItemStack) {
        if (!stack.isEmpty) set(key, LuaItemStack(stack.copy()))
    }

    protected fun move(player: P, action: String, from: Int, to: Int, item: ItemStack,
                     target: ItemStack = ItemStack.EMPTY, button: Int = -1): Boolean {
        if (item.isEmpty && target.isEmpty) return true
        return dispatch(player, InventoryEvent.MOVE) {
            it.set("action", action)
            it.set("fromSlot", LuaValue.valueOf(from))
            it.set("toSlot", LuaValue.valueOf(to))
            it.set("button", LuaValue.valueOf(button))
            it.stack("item", item)
            it.stack("target", target)
        }
    }

    protected fun drop(player: P, action: String, slot: Int, stack: ItemStack, whole: Boolean): Boolean {
        if (stack.isEmpty) return true
        return dispatch(player, InventoryEvent.DROP) {
            val count = if (whole) stack.count else 1
            it.set("action", action)
            it.set("slot", LuaValue.valueOf(slot))
            it.set("count", LuaValue.valueOf(count))
            it.set("wholeStack", LuaValue.valueOf(whole))
            it.stack("item", stack.copyWithCount(count))
        }
    }

    private fun LuaValue.anvilData(menu: AnvilMenu, name: String) {
        set("name", name)
        stack("item", menu.getSlot(0).item)
        stack("material", menu.getSlot(1).item)
    }

    fun allowRename(player: P, rawName: String): Boolean {
        val menu = player.containerMenu as? AnvilMenu ?: return true
        val name = StringUtil.filterText(rawName)
        if (name.length > 50 || !menu.getSlot(0).hasItem()) return false
        val previous = anvilName(menu)
        if (name == previous) return true
        val revision = window(player)?.revision
        return dispatch(player, InventoryEvent.RENAME) {
            it.set("action", "RENAME")
            it.set("previousName", previous)
            it.anvilData(menu, name)
        } && window(player)?.revision == revision
    }

    private fun ItemStack.anvilEnchantments() =
        get(DataComponents.STORED_ENCHANTMENTS) ?: get(DataComponents.ENCHANTMENTS) ?: ItemEnchantments.EMPTY

    private fun anvilResult(player: P, menu: AnvilMenu, slot: Int,
                            input: ContainerInput, button: Int): Boolean {
        val output = menu.getSlot(2)
        if (!output.hasItem()) return true
        val collect = input == ContainerInput.PICKUP_ALL && slot in menu.slots.indices &&
            !menu.carried.isEmpty && menu.carried.count < menu.carried.maxStackSize &&
            (!menu.getSlot(slot).hasItem() || !menu.getSlot(slot).mayPickup(player)) &&
            AbstractContainerMenu.canItemQuickReplace(output, menu.carried, true) &&
            menu.canTakeItemForPickAll(menu.carried, output)
        if (!collect && (slot != 2 || input !in resultActions)) return true
        val name = anvilName(menu)
        val revision = window(player)?.revision
        val result = output.item
        val before = menu.getSlot(0).item.anvilEnchantments()
        val after = result.anvilEnchantments()
        val book = menu.getSlot(1).item.get(DataComponents.STORED_ENCHANTMENTS)
        fun notifyEvent(event: InventoryEvent): Boolean = dispatch(player, event) {
            it.anvilData(menu, name)
            it.set("slot", LuaValue.valueOf(2))
            it.set("button", LuaValue.valueOf(button))
            it.set("action", input.name)
            it.set("cost", LuaValue.valueOf(menu.cost))
            it.stack("result", result)
            if (event == InventoryEvent.ENCHANT) {
                it.stack("book", menu.getSlot(1).item)
                val enchantments = LuaValue.tableOf()
                val changes = LuaValue.tableOf()
                for (key in after.keySet()) {
                    val level = after.getLevel(key)
                    enchantments.set(key.registeredName, LuaValue.valueOf(level))
                    if (level > before.getLevel(key) && (book?.getLevel(key) ?: 0) > 0) {
                        changes.set(key.registeredName, LuaValue.valueOf(level))
                    }
                }
                it.set("enchantments", enchantments)
                it.set("changes", changes)
            }
        } && window(player)?.revision == revision
        if (!notifyEvent(InventoryEvent.RESULT)) return false
        if (book == null || book.keySet().none { after.getLevel(it) > before.getLevel(it) }) return true
        return notifyEvent(InventoryEvent.ENCHANT)
    }

    private val resultActions = setOf(ContainerInput.PICKUP, ContainerInput.QUICK_MOVE,
        ContainerInput.SWAP, ContainerInput.THROW)

    fun click(player: P, slot: Int, button: Int, input: ContainerInput): Boolean {
        val menu = player.containerMenu
        val custom = window(player)
        val revision = custom?.revision
        val carried = menu.carried
        val item = menu.slots.getOrNull(slot)?.item ?: ItemStack.EMPTY
        // Never use the client's predicted slot changes as authoritative inventory data.
        val allow = dispatch(player, InventoryEvent.CLICK) {
            it.set("slot", LuaValue.valueOf(slot))
            it.set("button", LuaValue.valueOf(button))
            it.set("clickType", LuaValue.valueOf(input.ordinal))
            it.set("action", input.name)
            it.stack("item", item)
            it.stack("carried", carried)
        }
        if (!allow || player.containerMenu !== menu) return false
        if (custom?.revision != revision) return false
        if (menu is AnvilMenu && !anvilResult(player, menu, slot, input, button)) return false
        return when (input) {
            ContainerInput.THROW -> !carried.isEmpty || drop(player, input.name, slot, item, button == 1)
            ContainerInput.PICKUP -> when {
                slot == OUTSIDE -> drop(player, "OUTSIDE", CURSOR, carried, button == 0)
                slot < 0 -> true
                carried.isEmpty -> move(player, input.name, slot, CURSOR, item, button = button)
                else -> move(player, input.name, CURSOR, slot, carried, item, button)
            }
            ContainerInput.QUICK_MOVE -> slot < 0 || move(player, input.name, slot, AUTOMATIC, item, button = button)
            ContainerInput.PICKUP_ALL -> carried.isEmpty || move(player, input.name, AUTOMATIC, CURSOR, carried, button = button)
            ContainerInput.QUICK_CRAFT -> slot < 0 || AbstractContainerMenu.getQuickcraftHeader(button) != 1 ||
                move(player, input.name, CURSOR, slot, carried, item, button)
            ContainerInput.SWAP -> {
                if (slot < 0 || (button !in 0..8 && button != 40)) return false
                val other = player.inventory.getItem(button)
                val otherSlot = menu.findSlot(player.inventory, button).orElse(AUTOMATIC)
                if (item.isEmpty) move(player, input.name, otherSlot, slot, other, button = button)
                else move(player, input.name, slot, otherSlot, item, other, button)
            }
            else -> true
        } && player.containerMenu === menu && custom?.revision == revision &&
            (custom == null || custom.allows(slot, input))
    }

}

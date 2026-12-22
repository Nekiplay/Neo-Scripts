package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.client.sugar.toComponent
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.SimpleContainer
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

/** A private, temporary menu. Player items must never be deposited into it. */
internal class ScriptMenu private constructor(
    override val owner: LuaServerScript,
    override val viewer: ServerPlayer,
    id: Int,
    type: MenuType<*>,
    override val size: Int,
    override val kind: String,
    override val title: String,
    private val defaultTake: Boolean
) : AbstractContainerMenu(type, id), ScriptWindow {
    override val nativeMenu get() = this
    private val contents = SimpleContainer(size)
    private val take = BooleanArray(size) { defaultTake }
    override val handle = LuaContainer(this)
    override var revision = 0
        private set

    init {
        for (index in 0 until size) {
            addSlot(object : Slot(contents, index, 0, 0) {
                override fun mayPlace(stack: ItemStack) = false
                override fun mayPickup(player: Player) = player === viewer && canTake(index)
            })
        }
        addStandardInventorySlots(viewer.inventory, 8, 18 + size / 9 * 18 + 13)
    }

    override fun canTake(index: Int) = take[index]

    override fun setCanTake(index: Int, allowed: Boolean) {
        take[index] = allowed
    }

    override fun clearEntries() {
        contents.clearContent()
        take.fill(defaultTake)
        revision++
        broadcastChanges()
    }

    override fun setEntry(index: Int, entry: LuaValue, count: LuaValue) {
        val stack = menuStack(entry, count)
        take[index] = if (entry.istable()) entry.get("allowTake").optboolean(defaultTake) else defaultTake
        contents.setItem(index, stack)
        revision++
        broadcastChanges()
    }

    override fun allows(index: Int, input: ContainerInput): Boolean {
        if (input == ContainerInput.QUICK_CRAFT || input == ContainerInput.PICKUP_ALL) return false
        if (index !in 0 until size) return input != ContainerInput.QUICK_MOVE
        return !contents.getItem(index).isEmpty && canTake(index) &&
            (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE ||
                input == ContainerInput.THROW || input == ContainerInput.SWAP)
    }

    override fun removed(player: Player) {
        handle.detach()
        super.removed(player)
    }

    override fun stillValid(player: Player) = player === viewer
    override fun canDragTo(slot: Slot) = slot.container !== contents
    override fun canTakeItemForPickAll(carried: ItemStack, target: Slot) = target.container !== contents

    override fun quickMoveStack(player: Player, slotIndex: Int): ItemStack {
        if (slotIndex !in 0 until size || !slots[slotIndex].mayPickup(player)) return ItemStack.EMPTY
        val slot = slots[slotIndex]
        val stack = slot.item
        val old = stack.copy()
        if (stack.isEmpty || !moveItemStackTo(stack, size, slots.size, true)) return ItemStack.EMPTY
        if (stack.isEmpty) slot.setByPlayer(ItemStack.EMPTY) else slot.setChanged()
        slot.onTake(player, stack)
        return old
    }

    companion object {
        private val chests = listOf(MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
            MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6)

        fun open(owner: LuaServerScript, player: ServerPlayer, options: LuaValue): LuaValue {
            options.checktable()
            val kind = options.get("type").optjstring("chest").lowercase()
            val title = options.get("title").toComponent() ?: Component.literal("Menu")
            if (kind == "anvil") return ScriptAnvil.open(owner, player, options, title)
            val (type, size) = when (kind) {
                "chest" -> {
                    val rows = options.get("rows").optint(3)
                    if (rows !in 1..6) throw LuaError("Chest rows must be 1..6")
                    chests[rows - 1] to rows * 9
                }
                "hopper" -> MenuType.HOPPER to 5
                "dispenser", "dropper" -> MenuType.GENERIC_3x3 to 9
                "shulker" -> MenuType.SHULKER_BOX to 27
                else -> throw LuaError("Unknown menu type")
            }
            val allowTake = options.get("allowTake").optboolean(false)
            var created: ScriptMenu? = null
            val result = player.openMenu(SimpleMenuProvider({ id, _, _ ->
                ScriptMenu(owner, player, id, type, size, kind, title.string, allowTake).also { created = it }
            }, title))
            val opened = created ?: return LuaValue.NIL
            return if (result.isPresent && player.containerMenu === opened) opened.handle else LuaValue.NIL
        }
    }
}

internal fun menuStack(entry: LuaValue, count: LuaValue): ItemStack {
    val item = if (entry.istable()) entry.get("item").let { if (it.isnil()) entry.get("id") else it } else entry
    val stack = when {
        item.isnil() -> ItemStack.EMPTY
        item is LuaItemStack -> item.stack.copy()
        else -> {
            val key = Identifier.tryParse(item.checkjstring()) ?: throw LuaError("Invalid item ID")
            val holder = BuiltInRegistries.ITEM.get(key).orElseThrow { LuaError("Unknown item: $key") }
            ItemStack(holder.value())
        }
    }
    if (entry.istable()) {
        if (!stack.isEmpty) {
            stack.count = entry.get("count").optint(stack.count).coerceIn(1, stack.maxStackSize)
            entry.get("name").toComponent()?.let { stack.set(DataComponents.CUSTOM_NAME, it) }
            val lore = entry.get("lore")
            if (!lore.isnil()) {
                val lines = lore.checktable()
                if (lines.length() > 256) throw LuaError("Menu lore exceeds 256 lines")
                val text = (1..lines.length()).map {
                    lines.get(it).toComponent() ?: throw LuaError("Expected text in lore line $it")
                }
                stack.set(DataComponents.LORE, ItemLore(text, text))
            }
            val glow = entry.get("glow")
            if (!glow.isnil()) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, glow.checkboolean())
        }
    }
    if (!stack.isEmpty && !count.isnil()) stack.count = count.checkint().coerceIn(1, stack.maxStackSize)
    return stack
}

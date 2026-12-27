package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.features.lua.MenuWindow
import com.nekiplay.neoscripts.common.features.lua.LuaContainer
import com.nekiplay.neoscripts.common.features.lua.menuStack
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.AnvilMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

internal interface ScriptWindow : MenuWindow {
    val owner: LuaServerScript
    override val viewer: ServerPlayer
    override fun isActive(): Boolean {
        if (owner.server?.isSameThread != true) throw LuaError("Use server.runTask for container access")
        return viewer.containerMenu === nativeMenu
    }
    override fun close() = viewer.closeContainer()
}

/** Input mode owns disposable stacks. Vanilla mode owns real player items. */
internal class ScriptAnvil private constructor(
    override val owner: LuaServerScript,
    override val viewer: ServerPlayer,
    id: Int,
    override val title: String,
    override val mode: String
) : AnvilMenu(id, viewer.inventory), ScriptWindow {
    override val nativeMenu get() = this
    override val kind = "anvil"
    override val size = 3
    override val handle = LuaContainer(this)
    override var revision = 0
        private set

    private fun requireInput() {
        if (mode != "input") throw LuaError("Player-owned anvil slots are read-only")
    }

    override fun canTake(index: Int) = mode == "vanilla" && getSlot(index).mayPickup(viewer)

    override fun setCanTake(index: Int, allowed: Boolean) {
        throw LuaError("Use anvil mode and cancellable events to control withdrawals")
    }

    override fun setEntry(index: Int, entry: LuaValue, count: LuaValue) {
        requireInput()
        if (index == 2) throw LuaError("Minecraft calculates the anvil result")
        val item = menuStack(entry, count)
        revision++
        inputSlots.setItem(index, item)
        if (index == 0) setItemName(item.get(DataComponents.CUSTOM_NAME)?.string ?: "")
        broadcastChanges()
    }

    override fun clearEntries() {
        requireInput()
        revision++
        inputSlots.clearContent()
        setItemName("")
        createResult()
        broadcastChanges()
    }

    override fun allows(index: Int, input: ContainerInput): Boolean {
        if (mode == "vanilla") return true
        // Prevent indirect transfers via quick move, double-click and drag distribution.
        return index !in 0..2 && input != ContainerInput.QUICK_MOVE &&
            input != ContainerInput.PICKUP_ALL && input != ContainerInput.QUICK_CRAFT
    }

    override fun removed(player: Player) {
        handle.detach()
        super.removed(player)
        // ContainerLevelAccess.NULL skips vanilla's block-bound cleanup.
        if (mode == "vanilla") clearContainer(player, inputSlots)
    }

    companion object {
        fun open(owner: LuaServerScript, viewer: ServerPlayer, options: LuaValue, title: Component): LuaValue {
            val mode = options.get("mode").optjstring("input")
            if (mode != "input" && mode != "vanilla") throw LuaError("Expected anvil mode input or vanilla")
            val text = options.get("text").optjstring("")
            if (text.length > 50) throw LuaError("Anvil text cannot exceed 50 characters")
            var created: ScriptAnvil? = null
            val result = viewer.openMenu(SimpleMenuProvider({ id, _, _ ->
                ScriptAnvil(owner, viewer, id, title.string, mode).also { menu ->
                    created = menu
                    if (mode == "input") {
                        val paper = ItemStack(Items.PAPER)
                        paper.set(DataComponents.CUSTOM_NAME, Component.literal(text))
                        menu.inputSlots.setItem(0, paper)
                        menu.setItemName(text)
                    }
                }
            }, title))
            val opened = created ?: return LuaValue.NIL
            return if (result.isPresent && viewer.containerMenu === opened) opened.handle else LuaValue.NIL
        }
    }
}

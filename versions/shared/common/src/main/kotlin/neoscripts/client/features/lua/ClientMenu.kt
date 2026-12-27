package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.client.sugar.toComponent
import com.nekiplay.neoscripts.common.features.lua.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.*
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.player.RemotePlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.*
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs

internal interface LocalMenuScreen {
    val localWindow: ClientMenu
}

/** The preview player never joins the level. Vanilla clicks affect only its copied stacks. */
internal class ClientMenu private constructor(
    val owner: LuaClientScript,
    override val viewer: LocalPlayer,
    private val preview: RemotePlayer,
    override val nativeMenu: AbstractContainerMenu,
    override val kind: String,
    override val title: String,
    override val mode: String?,
    private val defaultTake: Boolean
) : MenuWindow, InventoryActions<RemotePlayer>() {
    override val size = nativeMenu.slots.size - 36
    override val handle = LuaContainer(this)
    override var revision = 0
        private set
    private val take = BooleanArray(size) { defaultTake }
    private val anvil = nativeMenu as? AnvilMenu
    private var updating = false

    override fun window(player: RemotePlayer) = this

    override fun isActive(): Boolean {
        requireThread()
        return current() === this && Minecraft.getInstance().player === viewer
    }

    override fun close() {
        if (isActive()) Minecraft.getInstance().gui.setScreen(null)
    }

    fun removed() = handle.detach()

    override fun dispatch(player: RemotePlayer, event: InventoryEvent, fill: (LuaValue) -> Unit): Boolean {
        var allow = true
        for (script in ClientMain.LUA_MANAGER?.scripts?.values?.toList().orEmpty()) {
            if (!isActive()) return false
            if (script is LuaClientScript && !script.menuEvent(event, this, fill)) allow = false
        }
        return allow && isActive()
    }

    fun slotClick(slot: Int, button: Int, input: ContainerInput) {
        if (!isActive() || !click(preview, slot, button, input)) return
        nativeMenu.clicked(slot, button, input, preview)
        nativeMenu.broadcastChanges()
    }

    fun rename(raw: String): String? {
        val menu = anvil ?: return null
        if (updating || !isActive()) return null
        val base = menu.getSlot(0).item
        if (base.isEmpty) return null
        val original = if (base.has(DataComponents.CUSTOM_NAME)) "" else base.hoverName.string
        val text = if (raw == original) "" else raw
        val before = anvilName(menu)
        val version = revision
        if (allowRename(preview, text)) {
            menu.setItemName(text)
            menu.broadcastChanges()
        } else if (isActive() && version == revision) {
            return before.ifEmpty { original }
        }
        return null
    }

    override fun canTake(index: Int) = if (anvil == null) take[index]
        else mode == "vanilla" && nativeMenu.getSlot(index).mayPickup(preview)

    override fun setCanTake(index: Int, allowed: Boolean) {
        if (anvil != null) throw LuaError("Use anvil mode and cancellable events to control withdrawals")
        take[index] = allowed
    }

    override fun allows(index: Int, input: ContainerInput): Boolean {
        if (mode == "vanilla") return true
        if (input == ContainerInput.QUICK_CRAFT || input == ContainerInput.PICKUP_ALL) return false
        if (index !in 0 until size) return input != ContainerInput.QUICK_MOVE
        // Vanilla preview slots accept deposits. Keep menu buttons withdrawal-only.
        return canTake(index) && nativeMenu.getSlot(index).hasItem() && when (input) {
            ContainerInput.PICKUP -> nativeMenu.carried.isEmpty
            ContainerInput.QUICK_MOVE, ContainerInput.THROW -> true
            ContainerInput.SWAP -> false
            else -> false
        }
    }

    private inline fun edit(block: () -> Unit) {
        if (mode == "vanilla") throw LuaError("Player-owned anvil slots are read-only")
        updating = true
        try {
            block()
            revision++
            nativeMenu.broadcastChanges()
        } finally {
            updating = false
        }
    }

    override fun clearEntries() = edit {
        for (slot in 0 until if (anvil == null) size else 2) nativeMenu.getSlot(slot).set(ItemStack.EMPTY)
        take.fill(defaultTake)
        anvil?.setItemName("")
        anvil?.createResult()
    }

    override fun setEntry(index: Int, entry: LuaValue, count: LuaValue) = edit {
        if (anvil != null && index == 2) throw LuaError("Minecraft calculates the anvil result")
        val item = menuStack(entry, count)
        take[index] = if (entry.istable()) entry.get("allowTake").optboolean(defaultTake) else defaultTake
        nativeMenu.getSlot(index).set(item)
        if (index == 0) anvil?.setItemName(item.get(DataComponents.CUSTOM_NAME)?.string ?: "")
        anvil?.createResult()
    }

    private fun screen(title: Component): AbstractContainerScreen<*> {
        val inventory = preview.inventory
        return when (val menu = nativeMenu) {
            is ChestMenu -> object : ContainerScreen(menu, inventory, title), LocalMenuScreen {
                override val localWindow = this@ClientMenu
            }
            is HopperMenu -> object : HopperScreen(menu, inventory, title), LocalMenuScreen {
                override val localWindow = this@ClientMenu
            }
            is DispenserMenu -> object : DispenserScreen(menu, inventory, title), LocalMenuScreen {
                override val localWindow = this@ClientMenu
            }
            is ShulkerBoxMenu -> object : ShulkerBoxScreen(menu, inventory, title), LocalMenuScreen {
                override val localWindow = this@ClientMenu
            }
            is AnvilMenu -> object : AnvilScreen(menu, inventory, title), LocalMenuScreen {
                override val localWindow = this@ClientMenu
                override fun keyPressed(event: KeyEvent): Boolean {
                    if (!event.isEscape) return super.keyPressed(event)
                    onClose()
                    return true
                }
                override fun resize(width: Int, height: Int) {
                    updating = true
                    try { super.resize(width, height) } finally { updating = false }
                }
            }
            else -> throw LuaError("Unsupported local menu")
        }
    }

    companion object {
        private val chests = listOf(MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
            MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6)

        private fun requireThread() {
            if (!Minecraft.getInstance().isSameThread) throw LuaError("Use a client tick callback for container access")
        }

        fun current(): ClientMenu? {
            requireThread()
            return (Minecraft.getInstance().gui.screen() as? LocalMenuScreen)?.localWindow
        }

        fun open(owner: LuaClientScript, args: Varargs): LuaValue {
            requireThread()
            val mc = Minecraft.getInstance()
            val player = mc.player ?: return LuaValue.NIL
            val level = mc.level ?: return LuaValue.NIL
            if (player.containerMenu !== player.inventoryMenu || !player.inventoryMenu.carried.isEmpty) return LuaValue.NIL
            val options = if (args.arg1().istable()) args.arg1() else LuaValue.tableOf().apply {
                set("type", args.arg1())
                set("title", args.arg(2))
                set("rows", args.arg(3))
            }
            val kind = options.get("type").optjstring("chest").lowercase()
            val title = options.get("title").toComponent() ?: Component.literal("Menu")
            val type = when (kind) {
                "chest" -> chests.getOrNull(options.get("rows").optint(3) - 1)
                    ?: throw LuaError("Chest rows must be 1..6")
                "hopper" -> MenuType.HOPPER
                "dispenser", "dropper" -> MenuType.GENERIC_3x3
                "shulker" -> MenuType.SHULKER_BOX
                "anvil" -> MenuType.ANVIL
                else -> throw LuaError("Unknown menu type")
            }
            val mode = if (kind == "anvil") options.get("mode").optjstring("input") else null
            if (mode != null && mode != "input" && mode != "vanilla") throw LuaError("Expected anvil mode input or vanilla")
            val text = if (mode == "input") options.get("text").optjstring("") else ""
            if (text.length > 50) throw LuaError("Anvil text cannot exceed 50 characters")
            val preview = RemotePlayer(level, player.gameProfile)
            for (i in 0 until player.inventory.containerSize) {
                preview.inventory.setItem(i, player.inventory.getItem(i).copy())
            }
            preview.experienceLevel = player.experienceLevel
            preview.abilities.instabuild = player.abilities.instabuild
            val menu = type.create(-1, preview.inventory)
            preview.containerMenu = menu
            val window = ClientMenu(owner, player, preview, menu, kind, title.string, mode,
                options.get("allowTake").optboolean(false))
            mc.gui.setScreen(window.screen(title))
            if (!window.isActive()) return LuaValue.NIL
            if (mode == "input") {
                val paper = ItemStack(Items.PAPER)
                paper.set(DataComponents.CUSTOM_NAME, Component.literal(text))
                window.edit {
                    menu.getSlot(0).set(paper)
                    (menu as AnvilMenu).setItemName(text)
                }
            }
            return window.handle
        }
    }
}

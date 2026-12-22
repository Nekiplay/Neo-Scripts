package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/** One stable Lua identity for a single opening, even when Minecraft reuses a window ID. */
internal class LuaContainer(menu: ScriptWindow) : LuaUserdata(Any()) {
    private var current: ScriptWindow? = menu
    private val id = menu.nativeMenu.containerId
    private val size = menu.size
    private val kind = menu.kind
    private val title = menu.title

    fun detach() {
        current = null
    }

    private fun active(): ScriptWindow? {
        val menu = current ?: return null
        if (menu.owner.server?.isSameThread != true) throw LuaError("Use server.runTask for container access")
        return menu.takeIf { it.viewer.containerMenu === it }
    }

    override fun tojstring() = "LuaContainer($kind, $id)"

    override fun get(key: LuaValue): LuaValue = when (val name = key.tojstring()) {
        "id", "containerId" -> valueOf(id)
        "size" -> valueOf(size)
        "type" -> valueOf(kind)
        "title" -> valueOf(title)
        "player" -> active()?.let { LuaEntity(it.viewer) } ?: NIL
        "mode" -> (active() as? ScriptAnvil)?.let { valueOf(it.mode) } ?: NIL
        "name" -> (active() as? ScriptAnvil)?.let { valueOf(ServerInventoryEvents.anvilName(it)) } ?: NIL
        "cost" -> (active() as? ScriptAnvil)?.let { valueOf(it.cost) } ?: NIL
        "setItem", "getItem", "removeItem", "clear", "setCanTake", "canTake", "close", "isOpen" ->
            object : VarArgFunction() {
                override fun invoke(args: Varargs): Varargs {
                    val menu = active() ?: return if (name == "getItem") NIL else FALSE
                    val values = if (args.arg1() === this@LuaContainer) args.subargs(2) else args
                    when (name) {
                        "isOpen" -> return TRUE
                        "close" -> {
                            menu.viewer.closeContainer()
                            return TRUE
                        }
                        "clear" -> {
                            menu.clearEntries()
                            return TRUE
                        }
                    }
                    val slot = values.checkint(1)
                    if (slot !in 0 until size) throw LuaError("Container slot must be in 0..${size - 1}")
                    when (name) {
                        "getItem" -> {
                            val stack = menu.nativeMenu.getSlot(slot).item
                            return if (stack.isEmpty) NIL else LuaItemStack(stack.copy())
                        }
                        "setItem" -> menu.setEntry(slot, values.arg(2), values.arg(3))
                        "removeItem" -> menu.setEntry(slot, NIL, NIL)
                        "canTake" -> return valueOf(menu.canTake(slot))
                        "setCanTake" -> menu.setCanTake(slot, values.checkboolean(2))
                    }
                    return TRUE
                }
            }
        else -> super.get(key)
    }
}

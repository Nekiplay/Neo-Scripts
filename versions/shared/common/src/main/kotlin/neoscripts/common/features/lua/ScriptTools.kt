package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.*
import org.luaj.vm2.*
import org.luaj.vm2.lib.VarArgFunction

internal fun luaFn(body: (Varargs) -> LuaValue) = object : VarArgFunction() {
    override fun invoke(args: Varargs) = body(args)
}

internal fun damageData(entity: net.minecraft.world.entity.LivingEntity, source: net.minecraft.world.damagesource.DamageSource) =
    LuaTable().apply {
        val victim = LuaEntity(entity)
        set("entity", victim)
        if (entity is Player) set("player", victim)
        set("source", source.msgId)
        source.entity?.let { set("attacker", LuaEntity(it)) }
        source.directEntity?.let { set("direct", LuaEntity(it)) }
    }

internal fun LuaValue.cancelled() = this == LuaValue.FALSE || (istable() &&
    (get("cancel").toboolean() || get("cancelled").toboolean() || get("allow") == LuaValue.FALSE))

internal fun applyReply(result: LuaValue, data: LuaValue): Boolean {
    if (result.cancelled()) return false
    if (result.istable()) {
        for (field in listOf("pages", "title", "lines", "message", "damage", "gamemode", "to", "radius", "value", "active", "keepInventory", "keepExperience", "deathMessage")) {
            if (!result.get(field).isnil() && !data.get(field).isnil()) data.set(field, result.get(field))
        }
    } else if (result.type() == LuaValue.TNUMBER && data.get("damage").isnumber()) data.set("damage", result)
    else if (result.type() == LuaValue.TSTRING && data.get("message").isstring()) data.set("message", result)
    return true
}

internal class ScriptTools(private val report: (Exception) -> Unit) {
    private val listeners = mutableMapOf<String, ArrayList<LuaValue>>()
    private val workers = java.util.concurrent.ConcurrentHashMap.newKeySet<Thread>()
    val async = luaFn { a ->
        val callback = a.checkfunction(1)
        val worker = Thread({
            try { callback.call() }
            catch (e: Exception) { if (!Thread.currentThread().isInterrupted) report(e) }
            finally { workers.remove(Thread.currentThread()) }
        }, "NeoScripts-task").apply { isDaemon = true }
        workers.add(worker)
        worker.start()
        LuaTable().apply {
            set("cancel", luaFn { worker.interrupt(); LuaValue.NIL })
            set("isAlive", luaFn { LuaValue.valueOf(worker.isAlive) })
        }
    }
    private val tasks = mutableListOf<Task>()
    val cleanups = mutableListOf<() -> Unit>()
    private var tick = 0L
    private class Task(var due: Long, val period: Int, val callback: LuaValue) {
        var cancelled = false
        val handle = LuaTable().apply {
            set("cancel", luaFn { cancelled = true; LuaValue.NIL })
            set("isCancelled", luaFn { LuaValue.valueOf(cancelled) })
        }
    }

    fun install(globals: LuaValue, names: List<String>) {
        val close = listOf("InventoryClose", "ChestClose", "AnvilClose", "HopperClose", "ShulkerClose", "SignClose")
        for (name in names + listOf("BookOpen", "BookUpdate", "BookSign", "BookEdit") + close + close.map { "Before$it" }) {
            val callbacks = listeners.getOrPut(name) { arrayListOf() }
            val add = luaFn { LuaValue.valueOf(callbacks.add(it.checkfunction(1))) }
            val remove = luaFn { LuaValue.valueOf(callbacks.remove(it.arg1())) }
            globals.set("on$name", add)
            for (suffix in listOf("", "Callback")) {
                globals.set("register$name$suffix", add)
                globals.set("unregister$name$suffix", remove)
            }
        }
        for (prefix in listOf("on", "register", "unregister")) {
            globals.set(prefix + "BookRead", globals.get(prefix + "BookOpen"))
            for (phase in listOf("", "Before")) {
                globals.set("$prefix${phase}ShulkerBoxClose", globals.get("$prefix${phase}ShulkerClose"))
            }
        }
    }

    fun listens(name: String) = !listeners[name].isNullOrEmpty()

    fun fire(name: String, data: LuaValue): Boolean {
        var allow = true
        for (callback in listeners[name]?.toList().orEmpty()) {
            try {
                val reply = callback.call(data)
                if (name == "ScoreboardLine" && reply.type() == LuaValue.TSTRING) {
                    data.set("text", reply)
                } else if (!applyReply(reply, data)) allow = false
            } catch (e: Exception) { report(e) }
        }
        return allow
    }

    fun close(player: Player, menu: AbstractContainerMenu, before: Boolean = false): Boolean {
        val kind = when {
            menu is InventoryMenu -> "Inventory"
            menu is AnvilMenu -> "Anvil"
            menu is HopperMenu -> "Hopper"
            menu is ShulkerBoxMenu -> "Shulker"
            menu is ChestMenu -> "Chest"
            else -> when (runCatching { menu.type }.getOrNull()) {
                MenuType.HOPPER -> "Hopper"
                MenuType.SHULKER_BOX -> "Shulker"
                MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3,
                MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6 -> "Chest"
                else -> "Other"
            }
        }
        val data = LuaTable()
        data.set("player", LuaEntity(player))
        data.set("containerId", LuaValue.valueOf(menu.containerId))
        data.set("type", kind.lowercase())
        val prefix = if (before) "Before" else ""
        val allowed = fire(prefix + "InventoryClose", data)
        if (kind == "Inventory" || kind == "Other") return allowed
        return fire(prefix + kind + "Close", data) && allowed
    }

    fun timer(repeat: Boolean) = luaFn { args ->
        val delay = args.checkint(1).coerceAtLeast(1)
        val period = if (repeat) args.checkint(2) else 0
        if (repeat && period < 1) throw LuaError("Period must be positive")
        val task = Task(tick + delay, period, args.checkfunction(if (repeat) 3 else 2))
        tasks.add(task)
        task.handle
    }

    fun advance() {
        tick++
        if (tasks.isEmpty()) return
        for (task in tasks.toList()) {
            if (task.cancelled || task.due > tick) continue
            try { task.callback.call(task.handle) }
            catch (e: Exception) { task.cancelled = true; report(e) }
            if (task.period == 0) task.cancelled = true else task.due += task.period
        }
        tasks.removeAll { it.cancelled }
    }

    fun clear() {
        cleanups.toList().forEach { try { it() } catch (e: Exception) { report(e) } }
        cleanups.clear()
        workers.forEach { it.interrupt() }
        listeners.clear()
        tasks.forEach { it.cancelled = true }
        tasks.clear()
    }
}

package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.server.features.lua.objects.ServerWorldObject
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.OneArgFunction
import java.util.concurrent.CopyOnWriteArrayList

internal class EntityCallbacks(private val script: Script, private val serverSide: Boolean) {
    class Event(val name: String) {
        val listeners = CopyOnWriteArrayList<LuaValue>()
    }

    val move = Event("EntityMove")
    val equipment = Event("EntityEquipmentUpdate")
    val effect = Event("EntityEffectUpdate")
    val click = Event("EntityClick")
    private val events = if (serverSide) listOf(move, equipment, effect) else listOf(move, equipment, effect, click)

    fun install() {
        for (event in events) {
            val register = object : OneArgFunction() {
                override fun call(arg: LuaValue): LuaValue =
                    valueOf(event.listeners.addIfAbsent(arg.checkfunction()))
            }
            script.scriptGlobals.set("register" + event.name, register)
            script.scriptGlobals.set("on" + event.name, register)
            if (event === click) script.scriptGlobals.set("onEntitityClick", register)
            val unregister = object : OneArgFunction() {
                override fun call(arg: LuaValue): LuaValue = valueOf(event.listeners.remove(arg))
            }
            script.scriptGlobals.set("unregister" + event.name, unregister)
            if (serverSide) {
                script.scriptGlobals.set("register" + event.name + "Callback", register)
                script.scriptGlobals.set("unregister" + event.name + "Callback", unregister)
            }
        }
    }

    fun clear() = events.forEach { it.listeners.clear() }

    fun allowMove(entity: Entity, from: Vec3, to: Vec3): Boolean {
        if (move.listeners.isEmpty()) return true
        return fire(move, entity) {
            if (entity is ServerPlayer) it.set("player", it.get("entity"))
            it.set("from", LuaVector3d(from))
            it.set("to", LuaVector3d(to))
        }
    }

    fun fire(event: Event, entity: Entity, fill: (LuaTable) -> Unit): Boolean {
        if (event.listeners.isEmpty()) return true
        var allow = true
        val data = LuaTable()
        data.set("entity", LuaEntity(entity))
        if (serverSide) data.set("world", ServerWorldObject(entity.level() as ServerLevel))
        fill(data)
        for (callback in event.listeners) {
            try {
                val result = callback.call(data)
                if (result.isboolean() && !result.toboolean()) allow = false
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("Error in " + event.name + " in " + script.scriptName, e)
            }
        }
        return allow
    }
}

internal class EntityStateTracker {
    private data class Effect(val amplifier: Int, val duration: Int)
    private class State {
        var seen = false
        var position: Vec3? = null
        var packetTarget: Vec3? = null
        var level: ServerLevel? = null
        var items: Array<ItemStack>? = null
        var effects: Map<String, Effect>? = null
    }

    // One snapshot per tracked entity, shared by all subscribed scripts.
    private val states = mutableMapOf<Entity, State>()
    private val slots = EquipmentSlot.values()

    fun clear() = states.clear()

    fun notePlayerTarget(player: ServerPlayer, target: Vec3) {
        states[player]?.packetTarget = target
    }

    fun tick(scripts: List<EntityCallbacks>, snapshot: () -> List<Entity>) {
        val moves = scripts.filter { it.move.listeners.isNotEmpty() }
        val equipment = scripts.filter { it.equipment.listeners.isNotEmpty() }
        val effects = scripts.filter { it.effect.listeners.isNotEmpty() }
        if (moves.isEmpty() && equipment.isEmpty() && effects.isEmpty()) {
            states.clear()
            return
        }
        // Lua handlers can spawn or remove entities during dispatch.
        for (entity in snapshot()) {
            if (entity.isRemoved || (moves.isEmpty() && entity !is LivingEntity)) continue
            val state = states.getOrPut(entity) { State() }
            state.seen = true
            val level = entity.level() as? ServerLevel
            val old = if (level === state.level) state.position else null
            state.level = level
            val pos = entity.position()
            // Normal player packets already ran the cancellable event before movement.
            val alreadyChecked = state.packetTarget == pos
            state.packetTarget = null
            state.position = if (moves.isEmpty()) null else pos
            if (old != null && old != pos && !alreadyChecked) {
                var allow = true
                for (script in moves) {
                    if (!script.allowMove(entity, old, pos)) allow = false
                }
                if (!allow && level != null && level === entity.level() && !entity.isRemoved && entity.position() == pos) {
                    if (entity.isPassenger) entity.stopRiding()
                    entity.setDeltaMovement(Vec3.ZERO)
                    entity.teleportTo(old.x, old.y, old.z)
                    state.position = entity.position()
                }
            }
            if (entity !is LivingEntity) continue
            if (equipment.isEmpty()) state.items = null
            else updateEquipment(entity, state, equipment)
            if (effects.isEmpty()) state.effects = null
            else updateEffects(entity, state, effects)
        }
        states.values.removeIf { state ->
            val stale = !state.seen
            state.seen = false
            stale
        }
    }

    private fun updateEquipment(entity: LivingEntity, state: State, scripts: List<EntityCallbacks>) {
        val items = state.items
        if (items == null) {
            state.items = Array(slots.size) { entity.getItemBySlot(slots[it]).copy() }
            return
        }
        for ((i, slot) in slots.withIndex()) {
            val previous = items[i]
            val current = entity.getItemBySlot(slot)
            if (ItemStack.matches(previous, current)) continue
            items[i] = current.copy()
            for (script in scripts) script.fire(script.equipment, entity) {
                it.set("slot", slot.name)
                it.set("previous", LuaItemStack(previous.copy()))
                it.set("item", LuaItemStack(items[i].copy()))
            }
        }
    }

    private fun updateEffects(entity: LivingEntity, state: State, scripts: List<EntityCallbacks>) {
        val previous = state.effects
        if (entity.activeEffectsMap.isEmpty() && previous.isNullOrEmpty()) {
            state.effects = emptyMap()
            return
        }
        val current = entity.activeEffectsMap.entries.associate { (key, value) ->
            key.registeredName to Effect(value.amplifier, value.duration)
        }
        state.effects = current
        if (previous == null || (current.isEmpty() && previous.isEmpty())) return
        for (id in current.keys + previous.keys) {
            val before = previous[id]
            val after = current[id]
            // Normal countdown is not an update.
            if (before != null && after != null && before.amplifier == after.amplifier &&
                (before.duration == after.duration || before.duration - 1 == after.duration)) continue
            val effect = after ?: before ?: continue
            for (script in scripts) script.fire(script.effect, entity) {
                it.set("type", id)
                it.set("action", when {
                    before == null -> "added"
                    after == null -> "removed"
                    else -> "updated"
                })
                it.set("amplifier", LuaValue.valueOf(effect.amplifier))
                it.set("duration", LuaValue.valueOf(effect.duration))
            }
        }
    }
}

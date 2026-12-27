package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.features.lua.*
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import org.luaj.vm2.*

private data class Cell(val state: BlockState, val tag: CompoundTag?)

internal fun regionFactory(level: ServerLevel, owner: LuaServerScript?) = luaFn { args ->
    val first = BlockPos.containing(args.arg1().posArg())
    val last = BlockPos.containing(args.arg(2).posArg())
    val box = AABB.encapsulatingFullBlocks(first, last)
    fun inside(entity: Entity) = entity.level() === level && box.contains(entity.position())
    fun players() = level.players().filter(::inside)
    val snapshots = mutableMapOf<String, List<Cell>>()
    val api = LuaTable()
    api.set("contains", luaFn {
        val v = it.arg1()
        LuaValue.valueOf(if (v is LuaEntity) inside(v.entity) else box.contains(v.posArg()))
    })
    api.set("getPlayers", luaFn { LuaValue.listOf(players().map { LuaEntity(it) }.toTypedArray()) })
    api.set("getEntities", luaFn {
        LuaValue.listOf(level.getEntities(null as Entity?, box) { inside(it) }.map { LuaEntity(it) }.toTypedArray())
    })
    fun positions(): Iterable<BlockPos> {
        if (box.xsize * box.ysize * box.zsize > 1048576) throw LuaError("Region exceeds 1048576 blocks")
        return BlockPos.betweenClosed(first, last)
    }
    api.set("save", luaFn { a ->
        snapshots[a.checkjstring(1)] = positions().map {
            Cell(level.getBlockState(it), level.getBlockEntity(it)?.saveWithFullMetadata(level.registryAccess()))
        }
        LuaValue.TRUE
    })
    fun repeating(callback: LuaValue): LuaValue {
        val tools = owner?.tools ?: throw LuaError("Use server.getWorld() to create a scheduled region")
        return tools.timer(true).invoke(LuaValue.varargsOf(arrayOf(LuaValue.ONE, LuaValue.ONE, callback))).arg1()
    }
    for (op in listOf("fill", "restore")) {
        api.set(op, luaFn { a ->
            val id = a.checkjstring(1)
            val saved = if (op == "restore") snapshots[id] ?: throw LuaError("Unknown snapshot") else null
            val block = if (saved == null) {
                val key = Identifier.parse(id)
                if (!BuiltInRegistries.BLOCK.containsKey(key)) throw LuaError("Unknown block")
                BuiltInRegistries.BLOCK.getValue(key).defaultBlockState()
            } else null
            val iterator = positions().iterator()
            var index = 0
            val done = a.arg(2)
            repeating(luaFn { tick ->
                var budget = 1024
                while (iterator.hasNext() && budget-- > 0) {
                    val pos = iterator.next().immutable()
                    val cell = saved?.get(index++)
                    val state = cell?.state ?: block!!
                    level.setBlock(pos, state, 2 or 32)
                    cell?.tag?.let { tag ->
                        BlockEntity.loadStatic(pos, state, tag.copy(), level.registryAccess())?.let {
                            level.setBlockEntity(it)
                            it.setChanged()
                            level.sendBlockUpdated(pos, state, state, 3)
                        }
                    }
                }
                if (!iterator.hasNext()) {
                    tick.arg1().get("cancel").call()
                    if (done.isfunction()) done.call()
                }
                LuaValue.NIL
            })
        })
    }
    for (op in listOf("onEnter", "onLeave")) {
        api.set(op, luaFn { a ->
            val callback = a.checkfunction(1)
            var previous = players().associateBy { it.uuid }
            repeating(luaFn {
                val now = players().associateBy { it.uuid }
                val changes = if (op == "onEnter") now - previous.keys else previous - now.keys
                previous = now
                changes.values.forEach { callback.call(LuaEntity(it)) }
                LuaValue.NIL
            })
        })
    }
    api
}

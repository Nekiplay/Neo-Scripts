package com.nekiplay.neoscripts.common.features.lua.objects.misc

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaBlockState
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.Block
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.VarArgFunction

class Blocks : LuaValue() {
    override fun typename(): String = "blocks"
    override fun tojstring(): String = "BlocksObject"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }

    override fun call(): LuaValue {
        return this
    }

    override fun get(key: LuaValue): LuaValue {
        return when (key.tojstring()) {
            "getAll", "getBlocks", "getBlockStates" -> GetBlocks()
            "getFromId" -> GetFromId()
            "getFromIdentifier" -> GetFromIdentifier()
            else -> super.get(key)
        }
    }

    class GetFromIdentifier : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (args.arg(1).isstring()) {
                com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks.state(args.checkjstring(1))?.let { return LuaBlockState(it) }
                val optional = BuiltInRegistries.BLOCK.get(Identifier.parse(args.arg(1).tojstring()))
                if (optional.isPresent) {
                    val state = LuaBlockState(optional.get().value().defaultBlockState())
                    if (args.narg() >= 2 && args.arg(2).istable()) {
                        val table = args.arg(2).checktable()
                        val properties = state.get(LuaValue.valueOf("properties"))
                        var key: LuaValue = LuaValue.NIL
                        while (true) {
                            val n = table.next(key)
                            if (n.arg(1).isnil()) break
                            key = n.arg(1)
                            properties.set(key, n.arg(2))
                        }
                    }
                    return state
                }
            }
            return NIL
        }
    }

    class GetFromId : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (args.arg(1).isint()) {
                return LuaBlockState(
                    Block.stateById(args.arg(1).toint())
                )
            }
            return NIL
        }
    }

    class GetBlocks : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            val blocksList = tableOf()
            var index = 1

            for (block in BuiltInRegistries.BLOCK) {
                if (com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks.isCarrier(block) &&
                    com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks.definition(block.defaultBlockState()) == null) continue
                blocksList.set(index++,
                    LuaBlockState(block.defaultBlockState())
                )
            }

            return blocksList
        }
    }
}
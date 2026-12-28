package com.nekiplay.neoscripts.common.features.lua

import com.google.gson.*
import org.luaj.vm2.*
import java.nio.file.*
import java.util.UUID

internal object ScriptStorage {
    private fun encode(value: LuaValue, depth: Int = 0): JsonElement {
        if (depth > 64) throw LuaError("Storage table is cyclic or too deep")
        return when (value.type()) {
            LuaValue.TBOOLEAN -> JsonPrimitive(value.toboolean())
            LuaValue.TNUMBER -> JsonPrimitive(value.todouble().also { if (!it.isFinite()) throw LuaError("Invalid number") })
            LuaValue.TSTRING -> JsonPrimitive(value.tojstring())
            LuaValue.TTABLE -> {
                val keys = value.checktable().keys()
                if (keys.isNotEmpty() && keys.all { it.type() == LuaValue.TNUMBER && it.isint() && it.toint() in 1..keys.size })
                    JsonArray().apply { for (i in 1..keys.size) add(encode(value.get(i), depth + 1)) }
                else JsonObject().apply {
                    for (key in keys) {
                        if (key.type() != LuaValue.TSTRING) throw LuaError("Expected string keys or an array")
                        add(key.tojstring(), encode(value.get(key), depth + 1))
                    }
                }
            }
            else -> throw LuaError("Storage supports booleans, numbers, strings and tables")
        }
    }

    internal fun decode(json: JsonElement): LuaValue = when {
        json.isJsonNull -> LuaValue.NIL
        json.isJsonObject -> LuaTable().apply { json.asJsonObject.entrySet().forEach { set(it.key, decode(it.value)) } }
        json.isJsonArray -> LuaValue.listOf(json.asJsonArray.map { decode(it) }.toTypedArray())
        json.asJsonPrimitive.isBoolean -> LuaValue.valueOf(json.asBoolean)
        json.asJsonPrimitive.isNumber -> LuaValue.valueOf(json.asDouble)
        else -> LuaValue.valueOf(json.asString)
    }

    fun open(root: Path, scope: String): LuaTable {
        val path = root.resolve(UUID.nameUUIDFromBytes(scope.toByteArray()).toString() + ".json")
        fun read() = if (Files.exists(path)) decode(JsonParser.parseString(Files.readString(path))).checktable() else LuaTable()
        fun write(table: LuaTable) {
            Files.createDirectories(root)
            val json = encode(table).toString()
            val tmp = Files.createTempFile(root, "store", ".tmp")
            try {
                Files.writeString(tmp, json)
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally { Files.deleteIfExists(tmp) }
        }
        val api = LuaTable()
        for (op in listOf("set", "get", "delete", "exists", "increment")) {
            api.set(op, luaFn { a ->
                synchronized(this) {
                    val key = a.checkjstring(1)
                    val table = read()
                    val value = table.get(key)
                    when (op) {
                        "get" -> if (value.isnil()) a.arg(2) else value
                        "exists" -> LuaValue.valueOf(!value.isnil())
                        else -> {
                            val next = when (op) {
                                "delete" -> LuaValue.NIL
                                "increment" -> LuaValue.valueOf(value.optdouble(0.0) + a.optdouble(2, 1.0))
                                else -> a.arg(2)
                            }
                            table.set(key, next)
                            write(table)
                            if (op == "increment") next else LuaValue.TRUE
                        }
                    }
                }
            })
        }
        return api
    }
}

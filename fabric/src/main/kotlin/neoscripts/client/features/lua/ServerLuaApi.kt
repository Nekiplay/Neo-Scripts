package com.nekiplay.neoscripts.client.features.lua

import org.luaj.vm2.LuaFunction
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.JavaInstance
import java.lang.ref.WeakReference
import java.util.IdentityHashMap
import java.util.WeakHashMap

/** Per-script boundary for game objects returned by methods and delivered in events. */
internal class ServerLuaApi {
    private val callbacks = WeakHashMap<LuaValue, WeakReference<LuaValue>>()

    // Registration and unregistration must see exactly the same callback, including packet aliases.
    @Synchronized
    private fun callback(fn: LuaValue): LuaValue {
        if (!fn.isfunction()) return fn
        callbacks[fn]?.get()?.let { return it }
        val guarded = object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = fn.invoke(exposeResults(args))
        }
        callbacks[fn] = WeakReference(guarded)
        return guarded
    }

    fun eventBinding(binding: LuaValue) = object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs =
            binding.invoke(varargsOf(Array(args.narg()) { callback(args.arg(it + 1)) }))
    }

    private fun exposeResults(values: Varargs): Varargs {
        if (values.narg() == 0) return LuaValue.NONE
        if (values.narg() == 1) return expose(values.arg1())
        return LuaValue.varargsOf(Array(values.narg()) { expose(values.arg(it + 1)) })
    }

    fun expose(value: LuaValue): LuaValue = expose(value, IdentityHashMap())

    private fun expose(value: LuaValue, seen: IdentityHashMap<LuaTable, LuaTable>): LuaValue = when (value) {
        is JavaInstance -> LuaValue.NIL
        is GameObject -> value
        is LuaTable -> {
            // Do not share host tables, their metatables, or nested raw game objects.
            seen[value] ?: LuaTable().also { copy ->
                seen[value] = copy
                for (key in value.keys()) {
                    val safeKey = expose(key, seen)
                    if (!safeKey.isnil()) copy.rawset(safeKey, expose(value.rawget(key), seen))
                }
            }
        }
        is LuaFunction -> object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                // Only pass native game values back to the mod's own Kotlin bindings.
                val inputs = if (value.javaClass.name.startsWith("com.nekiplay.neoscripts.")) {
                    varargsOf(Array(args.narg()) { unwrap(args.arg(it + 1)) })
                } else args
                return exposeResults(value.invoke(inputs))
            }
        }
        else -> if (value.type() == LuaValue.TUSERDATA) GameObject(value) else value
    }

    private fun unwrap(value: LuaValue): LuaValue = (value as? GameObject)?.target ?: value

    private inner class GameObject(val target: LuaValue) : LuaValue() {
        override fun type() = TUSERDATA
        override fun typename() = target.typename()
        override fun tojstring() = target.tojstring()
        override fun call(): LuaValue = this
        override fun eq(other: LuaValue): LuaValue = target.eq(unwrap(other))
        override fun eq_b(other: LuaValue): Boolean = target.eq_b(unwrap(other))

        override fun get(key: LuaValue): LuaValue {
            if (key.tojstring() in excluded) return NIL
            return expose(target.get(key))
        }

        override fun set(key: LuaValue, value: LuaValue) {
            if (key.tojstring() !in excluded) target.set(key, unwrap(value))
        }
    }

    private companion object {
        val excluded = setOf(
            "class", "javaClass", "renderImage", "createImageObject", "createFontObject",
            "network", "sendCommand", "runAsync", "runSync", "runLater", "runRepeating"
        )
    }
}

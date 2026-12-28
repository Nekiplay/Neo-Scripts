package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.common.features.lua.objects.misc.http.HttpClientLib
import org.luaj.vm2.LuaError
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
internal class ServerLuaApi(private val owner: LuaClientScript) {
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

    private val connection = net.minecraft.client.Minecraft.getInstance().connection

    private fun endpoint(address: String, http: Boolean): String {
        if (connection == null || connection !== net.minecraft.client.Minecraft.getInstance().connection)
            throw LuaError("Server session has ended")
        val peer = (connection.connection.remoteAddress as? java.net.InetSocketAddress)?.address
            ?: throw LuaError("No remote server address")
        val host = if (http) {
            val uri = runCatching { java.net.URI(address) }.getOrNull()
            if (uri?.scheme !in setOf("http", "https") || uri?.host == null || uri.userInfo != null)
                throw LuaError("Expected an HTTP or HTTPS URL")
            uri.host
        } else address
        val literal = host.removeSurrounding("[", "]")
        val server = net.minecraft.client.Minecraft.getInstance().currentServer?.ip.orEmpty()
        val serverHost = server.removePrefix("[").substringBefore(']').let {
            if ('[' in server) it else it.substringBefore(':')
        }
        if (literal != peer.hostAddress &&
            !literal.equals(serverHost, true)) throw LuaError("Only the connected game server is allowed")
        if (literal.isBlank() || !runCatching { java.net.InetAddress.getAllByName(literal).all { it == peer } }.getOrDefault(false))
            throw LuaError("Address does not match the game server")
        return if (http) address else peer.hostAddress
    }

    private fun restrictedCall(fn: LuaValue, name: String, http: Boolean) = object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val input = args.checkjstring(1)
            val first = if (http || name == "connect") {
                endpoint(input, http)
            } else {
                val font = name == "createFontObject"
                if (font && args.checkdouble(4) !in 1.0..256.0) throw LuaError("Expected a font size of 1..256")
                try {
                    owner.serverAssets?.resolve(input, font) ?: throw LuaError("No asset session")
                } catch (_: Exception) {
                    throw LuaError("Invalid or unavailable server asset")
                }
            }
            return fn.invoke(varargsOf(valueOf(first), args.subargs(2)))
        }
    }

    private inner class GameObject(val target: LuaValue) : LuaValue() {
        override fun type() = TUSERDATA
        override fun typename() = target.typename()
        override fun tojstring() = target.tojstring()
        override fun call(): LuaValue = this
        override fun eq(other: LuaValue): LuaValue = target.eq(unwrap(other))
        override fun eq_b(other: LuaValue): Boolean = target.eq_b(unwrap(other))

        override fun get(key: LuaValue): LuaValue {
            val name = key.tojstring()
            val http = target is HttpClientLib
            if (name in excluded || (http && "proxy" in name)) return NIL
            val result = expose(target.get(key))
            if (!result.isfunction()) return result
            return when {
                name in setOf("renderShader", "renderInventoryShader", "renderItemStack", "renderText", "renderModel") -> object : VarArgFunction() {
                    override fun invoke(args: Varargs): Varargs {
                        val sourceIndex = when (name) {
                            "renderInventoryShader" -> if (args.arg1() === this@GameObject) 1 else 0
                            "renderItemStack", "renderText", "renderModel" -> args.narg() - 1
                            else -> if (args.arg1() === this@GameObject) 2 else 1
                        }
                        val inputs = Array(args.narg()) { callback(args.arg(it + 1)) }
                        val request = inputs.getOrNull(sourceIndex)
                        if (request != null && request.istable() && !request.rawget("source").isnil()) {
                            // Guard nested selectors just like positional callbacks, without mutating the script table.
                            val copy = LuaTable()
                            for (key in request.checktable().keys()) {
                                val field = request.rawget(key)
                                copy.rawset(key, if (key.tojstring() in shaderCallbacks) callback(field) else field)
                            }
                            inputs[sourceIndex] = copy
                        }
                        return result.invoke(varargsOf(inputs))
                    }
                }
                http || name == "connect" || name == "loadImage" || name == "renderImage" ||
                    name == "createFontObject" -> restrictedCall(result, name, http)
                else -> result
            }
        }

        override fun set(key: LuaValue, value: LuaValue) {
            if (key.tojstring() !in excluded) target.set(key, unwrap(value))
        }
    }

    private companion object {
        val shaderCallbacks = setOf("condition", "select")
        val excluded = setOf(
            "class", "javaClass", "listen", "accept", "create_server", "getLocalAddress",
            "network", "sendCommand", "runAsync", "runSync", "runLater", "runRepeating"
        )
    }
}

package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain.LUA_MANAGER
import com.nekiplay.neoscripts.common.network.NeoLuaC2SPayload
import com.nekiplay.neoscripts.common.network.NeoPacketSenders
import com.nekiplay.neoscripts.server.features.lua.ScriptRequests.CHANNEL
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ConfirmScreen
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.chat.Component

object ClientScriptRequests {
    private var session: ClientPacketListener? = null
    private val running = mutableListOf<LuaClientScript>()
    private var prompt: ConfirmScreen? = null
    private var waiting: (() -> Unit)? = null
    private var started = 0L
    private var currentId = ""

    private fun reply(id: String, status: String) {
        NeoPacketSenders.sendToServer(NeoLuaC2SPayload(CHANNEL, "$id:$status"))
    }

    fun receive(message: String) {
        val mc = Minecraft.getInstance()
        val connection = mc.connection ?: return
        val parts = message.split('\n', limit = 3)
        if (parts.size != 3) return
        val (id, name, source) = parts
        if (!Regex("[0-9a-f-]{36}").matches(id) || !Regex("[a-zA-Z0-9_.-]{1,48}").matches(name) ||
            source.toByteArray().size > 30000 || '\u001b' in source) return
        tick()
        val address = mc.currentServer?.ip.orEmpty()
        val policy = ServerScriptPolicy.read(address)
        if (policy == "deny") return reply(id, "declined")
        if (waiting != null || prompt != null ||
            (policy != "allow" && session === connection && System.nanoTime() - started < 10_000_000_000L)) {
            return reply(id, "busy")
        }
        session = connection
        started = System.nanoTime()
        currentId = id
        waiting = { present(connection, address, policy, id, name, source) }
    }

    private fun present(connection: ClientPacketListener, address: String, policy: String,
                        id: String, name: String, source: String) {
        val mc = Minecraft.getInstance()
        if (policy == "allow") return reply(id, if (start(id, source)) "accepted" else "error")
        val shown = System.nanoTime()
        lateinit var screen: ConfirmScreen
        screen = ConfirmScreen({ yes ->
            if (prompt === screen && mc.gui.screen() === screen && mc.connection === connection) {
                prompt = null
                mc.gui.setScreen(null)
                val elapsed = System.nanoTime() - started
                val status = when {
                    !yes || System.nanoTime() - shown < 2_000_000_000L -> "declined"
                    elapsed >= 60_000_000_000L -> "timeout"
                    start(id, source) -> "accepted"
                    else -> "error"
                }
                reply(id, status)
            }
        }, Component.literal("Neo Scripts | $name"),
            Component.literal("Server $address wants to run Lua with full access to your files and programs. " +
                "Only allow this if you trust the server operator completely."),
            Component.literal("Run this session"), Component.literal("Decline"))
        prompt = screen
        mc.gui.setScreen(screen)
        screen.setDelay(40)
    }

    private fun start(id: String, source: String): Boolean {
        val manager = LUA_MANAGER ?: return false
        val key = "remote-$id"
        if (manager.scripts.containsKey(key)) return false
        val script = runCatching { LuaClientScript(key, manager) }.getOrNull() ?: return false
        return try {
            script.scriptGlobals.load(source, key).call()
            script.imguiLib?.onGlfwInit()
            manager.scripts[key] = script
            running.add(script)
            true
        } catch (_: Exception) {
            runCatching { script.cleanup() }
            false
        }
    }

    fun tick() {
        val connection = session ?: return
        val mc = Minecraft.getInstance()
        val disconnected = mc.connection !== connection
        waiting?.let { show ->
            if (disconnected) waiting = null
            else if (System.nanoTime() - started >= 55_000_000_000L) {
                waiting = null
                reply(currentId, "timeout")
            } else if (mc.player != null && mc.gui.screen() == null) {
                waiting = null
                show()
            }
        }
        prompt?.let { screen ->
            val expired = System.nanoTime() - started >= 60_000_000_000L
            if (disconnected || expired || mc.gui.screen() !== screen) {
                prompt = null
                if (mc.gui.screen() === screen) mc.gui.setScreen(null)
                if (!disconnected) reply(currentId, if (expired) "timeout" else "declined")
            }
        }
        if (disconnected) {
            session = null
            for (script in running) {
                if (script.mgr.scripts[script.name] === script) runCatching { script.mgr.unloadScript(script.name) }
            }
            running.clear()
        }
    }
}

object ServerScriptPolicy {
    private val file get() = Minecraft.getInstance().gameDirectory.resolve("config/neoscripts/server-scripts.properties")
    private fun settings() = java.util.Properties().apply {
        if (file.exists()) file.inputStream().use { load(it) }
    }

    @JvmStatic fun read(address: String): String =
        if (address.isBlank()) "ask" else runCatching { settings().getProperty(address, "ask") }.getOrDefault("ask")

    @JvmStatic fun save(address: String, policy: String) {
        val properties = settings()
        if (policy == "ask") properties.remove(address) else properties.setProperty(address, policy)
        file.parentFile.mkdirs()
        file.outputStream().use { properties.store(it, "Neo Scripts server permissions") }
    }
}

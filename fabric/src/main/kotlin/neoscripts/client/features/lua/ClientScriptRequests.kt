package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain.LUA_MANAGER
import com.nekiplay.neoscripts.common.features.lua.ScriptAssetFiles
import com.nekiplay.neoscripts.common.network.NeoLuaC2SPayload
import com.nekiplay.neoscripts.common.network.NeoPacketSenders
import com.nekiplay.neoscripts.server.features.lua.ScriptRequests.CHANNEL
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ConfirmScreen
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.chat.Component

object ClientScriptRequests {
    private var session: ClientPacketListener? = null
    private val starting = mutableSetOf<String>()
    private val moduleName = Regex("[a-zA-Z0-9_-]{1,64}\\.lua")
    private val deviceName = Regex("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])\\.lua")

    internal fun startModule(name: String, assets: ServerAssets?): Boolean {
        if (assets == null) return false
        val mc = Minecraft.getInstance()
        if (session == null || session !== mc.connection || !moduleName.matches(name) || deviceName.matches(name)) return false
        val id = "module-" + name.lowercase()
        if (!starting.add(id)) return false
        try {
            val root = mc.gameDirectory.toPath().toRealPath()
            val path = root.resolve("config/neoscripts/server-modules").resolve(name)
            // Reject symlinks, junctions and files outside the opt-in directory.
            if (path.toRealPath() != path || !java.nio.file.Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return false
            val bytes = java.nio.file.Files.newInputStream(path, java.nio.file.LinkOption.NOFOLLOW_LINKS).use {
                it.readNBytes(30001)
            }
            if (bytes.size > 30000) return false
            return start(id, bytes.toString(Charsets.UTF_8), assets)
        } catch (_: Exception) {
            return false
        } finally {
            starting.remove(id)
        }
    }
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
        val (id, header, source) = parts
        if (header.startsWith('@')) return receiveChunk(id, header, source)
        val name = header.substringBefore('|')
        val count = if ('|' !in header) 0 else header.substringAfter('|').toIntOrNull() ?: return
        if (count !in 0..ScriptAssetFiles.MAX_FILES) return
        if (!Regex("[0-9a-f-]{36}").matches(id) || !Regex("[a-zA-Z0-9_.-]{1,48}").matches(name) ||
            source.toByteArray().size > 30000 || '\u001b' in source) return
        val entries = runCatching { ScriptAssetFiles.entries(source) }.getOrNull()
        if (entries == null || entries.size > count) return reply(id, "error")
        tick()
        val address = mc.currentServer?.ip.orEmpty()
        val policy = ServerScriptPolicy.read(address)
        if (policy == "deny") return reply(id, "declined")
        if (waiting != null || prompt != null || download != null ||
            (policy != "allow" && session === connection && System.nanoTime() - started < 10_000_000_000L)) {
            return reply(id, "busy")
        }
        session = connection
        started = System.nanoTime()
        currentId = id
        waiting = { present(connection, address, policy, id, name, source, count) }
    }

    private fun present(connection: ClientPacketListener, address: String, policy: String,
                        id: String, name: String, source: String, count: Int) {
        val mc = Minecraft.getInstance()
        if (policy == "allow") return reply(id, accept(id, source, count))
        val entries = ScriptAssetFiles.entries(source)
        val scripts = if (entries.size <= 1) "a Lua script" else "${entries.size} Lua scripts"
        val resourceInfo = if (count > 0) " The request includes $count file(s), which may include Lua code." else ""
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
                    else -> accept(id, source, count)
                }
                reply(id, status)
            }
        }, Component.literal("Neo Scripts | $name"),
            Component.literal("Server $address wants to run $scripts on your client.$resourceInfo " +
                "The script can use Neo Scripts client events and Lua libraries."),
            Component.literal("Run this session"), Component.literal("Decline"))
        prompt = screen
        mc.gui.setScreen(screen)
        screen.setDelay(40)
    }

    private var download: AssetDownload? = null
    private val sessionAssets = mutableListOf<ServerAssets>()

    private fun accept(id: String, source: String, count: Int): String {
        if (sessionAssets.size >= 32) return "busy"
        val config = com.nekiplay.neoscripts.ClientMain.neuDir ?: return "error"
        val assets = ServerAssets(config.toPath())
        if (count == 0) return launch(id, source, assets)
        download = AssetDownload(id, source, assets, count)
        return "ready"
    }

    private fun launch(id: String, source: String, assets: ServerAssets): String {
        val entries = ScriptAssetFiles.entries(source)
        val success = if (entries.isEmpty()) start(id, source, assets) else {
            // Validate the entire manifest before running the first entry.
            entries.all { assets.lua(it) != null } && entries.withIndex().all { (index, file) ->
                start("$id-$index", assets.lua(file) ?: return@all false, assets, file)
            }
        }
        if (success) {
            sessionAssets.add(assets)
            return "accepted"
        }
        // A failing entry script may already have started one or more helper files.
        unload(assets)
        assets.close()
        return "error"
    }

    private fun receiveChunk(id: String, header: String, data: String) {
        val active = download ?: return
        if (active.id != id || session !== Minecraft.getInstance().connection) return
        val complete = try {
            active.receive(header, data)
        } catch (_: Exception) {
            download = null
            active.assets.close()
            return reply(id, "error")
        }
        if (complete) {
            download = null
            reply(id, launch(id, active.source, active.assets))
        }
    }

    private fun start(id: String, source: String, assets: ServerAssets, file: String = ""): Boolean {
        val manager = LUA_MANAGER ?: return false
        val key = "remote-$id"
        if (manager.scripts.containsKey(key)) return false
        val script = runCatching { LuaClientScript(key, manager, fromServer = true) }.getOrNull() ?: return false
        return try {
            script.serverAssets = assets
            if (assets.hasLua()) ServerLuaModules(script.scriptGlobals, assets).install(file)
            script.runSource(source, if (file.isEmpty()) key else "@$file")
            script.imguiLib?.onGlfwInit()
            script.sessionLocked = true
            manager.scripts[key] = script
            true
        } catch (_: Exception) {
            runCatching { script.cleanup() }
            false
        }
    }

    private fun unload(assets: ServerAssets?) {
        val manager = LUA_MANAGER ?: return
        for (script in manager.getLoadedScripts()) {
            if (script !is LuaClientScript || !script.fromServer) continue
            if (assets != null && script.serverAssets !== assets) continue
            if (manager.scripts[script.name] !== script) continue
            script.sessionLocked = false
            runCatching { manager.unloadScript(script.name) }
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
        download?.let {
            if (disconnected || System.nanoTime() - started >= 69_000_000_000L) {
                download = null
                it.assets.close()
                if (!disconnected) reply(it.id, "timeout")
            }
        }
        if (disconnected) {
            session = null
            unload(null)
            sessionAssets.forEach { it.close() }
            sessionAssets.clear()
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

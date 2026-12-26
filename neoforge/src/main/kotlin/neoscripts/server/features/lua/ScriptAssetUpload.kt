package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.common.features.lua.ScriptAssetFiles as Files
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import java.util.Base64

/** Read one file at a time, only after the client agrees to the request. */
internal class ScriptAssetUpload(list: LuaValue, private val config: java.nio.file.Path = ServerMain.CONFIG_DIR,
                                 scripts: LuaValue = LuaValue.NIL) {
    private val inline = mutableMapOf<String, ByteArray>()
    private val names = mutableListOf<String>()
    private val seen = mutableSetOf<String>()
    val manifest: String?

    private fun array(value: LuaValue, max: Int): List<LuaValue> {
        val table = value.checktable()
        val size = table.length()
        if (size !in 0..max || table.keys().size != size) throw LuaError("Expected a dense array of up to $max elements")
        return List(size) { table.rawget(it + 1).checknotnil() }
    }

    private fun code(lines: LuaValue): ByteArray {
        val source = if (lines.istable()) {
            val text = StringBuilder()
            for ((i, line) in array(lines, 30000).withIndex()) {
                if (line.type() != LuaValue.TSTRING) throw LuaError("Expected Lua source lines")
                if (i > 0) text.append('\n')
                text.append(line.checkjstring())
                if (text.length > 30000) throw LuaError("Lua source exceeds 30000 bytes")
            }
            text.toString()
        } else {
            if (lines.type() != LuaValue.TSTRING) throw LuaError("Expected Lua source or an array of lines")
            lines.checkjstring()
        }
        val bytes = source.toByteArray()
        if (bytes.size !in 1..30000 || source.isBlank() || '\u001b' in source || '\u0000' in source)
            throw LuaError("Expected Lua text up to 30000 UTF-8 bytes")
        return bytes
    }

    private fun add(value: LuaValue, entry: Int? = null): String {
        val descriptor = value.istable()
        val lines = when {
            descriptor -> value.rawget("lines")
            entry != null -> value
            else -> LuaValue.NIL
        }
        val name = when {
            descriptor && entry != null && !lines.isnil() && value.rawget("file").isnil() -> "entry_$entry.lua"
            descriptor -> value.rawget("file").checkjstring()
            entry != null -> "entry_$entry.lua"
            else -> value.checkjstring()
        }
        if (!Files.transferable(name) || ((entry != null || descriptor) && !Files.isLua(name)))
            throw LuaError("Invalid client file: $name")
        if (!seen.add(name.lowercase())) throw LuaError("Duplicate client file: $name")
        if (!lines.isnil()) inline[name] = code(lines)
        names.add(name)
        return name
    }

    init {
        manifest = if (scripts.isnil()) null else {
            val entries = array(scripts, Files.MAX_ENTRIES)
            if (entries.isEmpty()) throw LuaError("Expected at least one client script")
            Files.BATCH + entries.mapIndexed { i, value ->
                val path = add(value, i + 1)
                if (value.istable() && value.rawget("common").optboolean(false)) Files.COMMON + path else path
            }.joinToString("\n")
        }
        if (!list.isnil()) array(list, Files.MAX_FILES - names.size).forEach { add(it) }
    }
    fun prepareCommon(owner: Any) {
        val entries = manifest?.let(Files::entries).orEmpty().filter { it.startsWith(Files.COMMON) }
        if (entries.isEmpty()) return
        val paths = names.associateBy { it.lowercase() }
        val definitions = com.nekiplay.neoscripts.common.features.lua.RuntimeItems.evaluate(
            entries.map { it.removePrefix(Files.COMMON) }
        ) { path ->
            // Pin the bytes that were evaluated so a changed file cannot desync the two peers.
            val name = paths[path.lowercase()] ?: return@evaluate null
            Files.luaText(inline.getOrPut(name) { Files.read(Files.directory(config), name) })
        }
        for (def in definitions) def.texture?.let {
            if (it.lowercase() !in paths) throw LuaError("Missing runtime item texture in files: $it")
        }
        com.nekiplay.neoscripts.common.features.lua.RuntimeItems.install(owner, definitions)
    }

    val count get() = names.size
    private var index = 0
    private var offset = 0
    private var total = 0L
    private var current: ByteArray? = null
    val complete get() = index == count

    fun next(id: String): String {
        val name = names[index]
        val bytes = current ?: (inline.remove(name) ?: Files.read(Files.directory(config), name)).also {
            total += it.size
            require(total <= Files.MAX_TOTAL)
            current = it
        }
        val end = minOf(offset + Files.CHUNK, bytes.size)
        val data = Base64.getEncoder().encodeToString(bytes.copyOfRange(offset, end))
        val packet = "$id\n@$name:${bytes.size}:$offset\n$data"
        offset = end
        if (offset == bytes.size) {
            index++
            offset = 0
            current = null
        }
        return packet
    }
}

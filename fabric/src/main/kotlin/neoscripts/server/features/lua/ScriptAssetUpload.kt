package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.common.features.lua.ScriptAssetFiles as Files
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import java.util.Base64

/** Read one file at a time, only after the client agrees to the request. */
internal class ScriptAssetUpload(list: LuaValue, private val config: java.nio.file.Path = ServerMain.CONFIG_DIR) {
    private val names = if (list.isnil()) emptyList() else {
        val table = list.checktable()
        if (table.length() !in 0..Files.MAX_FILES) throw LuaError("Too many client assets")
        List(table.length()) { table.get(it + 1).checkjstring() }.also { files ->
            if (files.any { !Files.valid(it) } || files.distinctBy { it.lowercase() }.size != files.size)
                throw LuaError("Expected distinct image, shader or font filenames")
        }
    }
    val count get() = names.size
    private var index = 0
    private var offset = 0
    private var total = 0L
    private var current: ByteArray? = null
    val complete get() = index == count

    fun next(id: String): String {
        val name = names[index]
        val bytes = current ?: Files.read(Files.directory(config), name).also {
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

package com.nekiplay.neoscripts.client.features.lua.objects.player

import java.io.IOException
import java.util.concurrent.TimeUnit

/** Wayland IMEs can compose Chinese text over an ordinary US keymap. */
internal object WaylandInputMethod {
    private val chinese = setOf(
        "pinyin", "libpinyin", "shuangpin", "doublepinyin", "sunpinyin", "googlepinyin",
        "rime", "chewing", "zhuyin", "bopomofo", "libbopomofo", "cangjie", "quick",
        "wubi", "wubi86", "wubi98", "wubipinyin", "jyutping", "cantonese"
    )

    fun detect(engine: String): Pair<String, String>? {
        val name = engine.lowercase().removePrefix("table:").removePrefix("table-")
            .replace("-", "").replace("_", "")
        return if (name in chinese) "zh" to engine else null
    }

    private val commands by lazy {
        val fcitx = listOf("fcitx5-remote", "-n")
        val ibus = listOf("ibus", "engine")
        val preferred = System.getenv("GTK_IM_MODULE") ?: System.getenv("QT_IM_MODULE")
        if (preferred == "ibus") listOf(ibus, fcitx) else listOf(fcitx, ibus)
    }

    @Volatile private var cached: Pair<String, String>? = null
    @Volatile private var refreshing = false
    private var lastRefresh: Long? = null

    // Only the client thread schedules probes. Never wait for a desktop service on it.
    fun current(): Pair<String, String>? {
        val now = System.nanoTime()
        val previous = lastRefresh
        if (!refreshing && (previous == null || now - previous >= 500_000_000L)) {
            lastRefresh = now
            refreshing = true
            Thread.startVirtualThread {
                try {
                    val engine = commands.firstNotNullOfOrNull { query(it) }
                    cached = engine?.let(::detect)
                } finally {
                    refreshing = false
                }
            }
        }
        return cached
    }

    private fun query(command: List<String>): String? {
        try {
            val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            try {
                if (!process.waitFor(200, TimeUnit.MILLISECONDS) || process.exitValue() != 0) return null
                return process.inputStream.readNBytes(256).decodeToString().trim().ifEmpty { null }
            } finally {
                if (process.isAlive) process.destroyForcibly()
                process.inputStream.close()
                process.outputStream.close()
            }
        } catch (_: IOException) {
            return null
        }
    }
}

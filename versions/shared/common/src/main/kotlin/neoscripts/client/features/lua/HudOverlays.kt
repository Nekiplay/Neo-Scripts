package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import java.util.Optional

object HudOverlays {
    @JvmStatic fun texture(gui: GuiGraphicsExtractor, id: Identifier, alpha: Float): Boolean {
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return true
        var allowed = true
        for (script in scripts) {
            if (script !is LuaClientScript || !script.tools.listens("HudTexture")) continue
            val event = LuaTable()
            event.set("id", id.toString())
            event.set("alpha", LuaValue.valueOf(alpha.toDouble()))
            if (!ClientScreenRender.draw(script, "HudTexture", gui, event)) allowed = false
        }
        return allowed
    }

    private val privateGlyphs = Regex("""\p{Co}""")

    private class Run(val style: Style, val text: String) {
        val data = LuaTable().apply {
            val font = style.font
            set("font", if (font is FontDescription.Resource) font.id().toString() else font.toString())
            set("message", text)
            val plain = privateGlyphs.replace(text, "")
            set("privateUse", LuaValue.valueOf(plain != text))
            set("withoutPrivateUse", plain)
        }
    }

    @JvmStatic fun text(source: String, original: Component): Component {
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return original
        var current = original
        for (script in scripts) {
            if (script !is LuaClientScript || !script.tools.listens("HudText")) continue
            val parts = LuaTable()
            val runs = mutableListOf<Run>()
            // #if MC_26_4
            //| current.visitUnbounded<Unit>({ style, value ->
            // #else
            current.visit<Unit>({ style, value ->
            // #endif
                val run = Run(style, value)
                runs.add(run)
                parts.set(runs.size, run.data)
                Optional.empty()
            }, Style.EMPTY)
            val message = current.string
            val event = LuaTable().apply {
                set("source", source)
                set("message", message)
                set("parts", parts)
            }
            if (!script.tools.fire("HudText", event)) return Component.empty()
            val replacement = event.get("message").optjstringSafe(message)
            if (replacement != message) {
                current = Component.literal(replacement)
            } else if (runs.any { it.data.get("message").optjstringSafe(it.text) != it.text }) {
                // Keep untouched runs in their original fonts, including negative advances.
                val result = Component.empty()
                for (run in runs) {
                    val value = run.data.get("message").optjstringSafe(run.text)
                    if (value.isNotEmpty()) result.append(Component.literal(value).setStyle(run.style))
                }
                current = result
            }
        }
        return current
    }

    private fun LuaValue.optjstringSafe(fallback: String) =
        if (type() == LuaValue.TSTRING) tojstring() else fallback
}

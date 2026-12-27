package com.nekiplay.neoscripts.client.features.lua

import com.google.gson.*
import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.common.features.lua.Books
import com.nekiplay.neoscripts.common.network.NeoLuaC2SPayload
import com.nekiplay.neoscripts.common.network.NeoPacketSenders
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.BookEditScreen
import net.minecraft.client.gui.screens.inventory.BookViewScreen
import net.minecraft.server.network.Filterable
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.*
import net.minecraft.world.item.component.WritableBookContent
import org.luaj.vm2.*

object ClientBooks {
    private class Editor(val id: Int?, val owner: LuaClientScript?, val tag: LuaValue, content: WritableBookContent) :
        BookEditScreen(Minecraft.getInstance().player!!, ItemStack(Items.WRITABLE_BOOK), InteractionHand.MAIN_HAND, content)

    private fun fire(name: String, data: LuaValue): Boolean =
        ClientMain.LUA_MANAGER?.scripts?.values?.filterIsInstance<LuaClientScript>().orEmpty()
            .all { it.tools.fire(name, data) }

    @JvmStatic fun opening(stack: ItemStack): Boolean {
        val mc = Minecraft.getInstance()
        val data = Books.read(mc.player ?: return true, stack, mc.isTextFilteringEnabled) ?: return true
        return fire("BookOpen", data)
    }

    fun show(stack: ItemStack) {
        val mc = Minecraft.getInstance()
        mc.execute {
            if (mc.player != null && opening(stack)) {
                val access = BookViewScreen.BookAccess.fromItem(stack) ?: return@execute
                mc.gui.setScreen(BookViewScreen(access))
            }
        }
    }

    internal fun prompt(owner: LuaClientScript?, id: Int?, tag: LuaValue, values: List<String>) {
        if (values.size > 100 || values.any { it.length > 1024 }) throw LuaError("Invalid book pages")
        val mc = Minecraft.getInstance()
        mc.execute {
            val player = mc.player ?: return@execute
            val data = Books.data(player, values, null, null)
            if (!fire("BookOpen", data)) return@execute
            val content = WritableBookContent(values.map { Filterable.passThrough(it) })
            mc.gui.setScreen(Editor(id, owner, tag, content))
        }
    }

    fun receive(json: String) {
        if (json.toByteArray().size > Books.LIMIT) return
        val parsed = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return
        val id = runCatching { parsed.get("id").asInt }.getOrNull() ?: return
        val array = parsed.get("pages")?.takeIf { it.isJsonArray }?.asJsonArray ?: return
        if (array.size() > 100) return
        val pages = array.map {
            if (!it.isJsonPrimitive || !it.asJsonPrimitive.isString || it.asString.length > 1024) return
            it.asString
        }
        prompt(null, id, LuaValue.NIL, pages)
    }

    @JvmStatic fun submit(screen: BookEditScreen, pages: MutableList<String>, title: String?, hand: InteractionHand): String? {
        val player = Minecraft.getInstance().player ?: return null
        val editor = screen as? Editor
        val slot = if (editor != null) -1 else if (hand == InteractionHand.MAIN_HAND) player.inventory.selectedSlot else 40
        val data = Books.data(player, pages, title, if (title != null) player.gameProfile.name else null, slot)
        if (editor != null) {
            data.set("tag", editor.tag)
            editor.id?.let { data.set("id", LuaValue.valueOf(it)) }
        }
        if (!Books.fireEdit(data, title != null) { name, event ->
            editor?.owner?.tools?.fire(name, event) ?: fire(name, event)
        }) return null
        val result = Books.edited(data) ?: return null
        val signedTitle = if (title == null) "" else data.get("title").tojstring().take(32)
        if (editor != null) {
            if (editor.id != null) {
                val json = JsonObject()
                json.addProperty("id", editor.id)
                json.add("pages", JsonArray().apply { result.forEach { add(it) } })
                if (title != null) json.addProperty("title", signedTitle)
                val encoded = json.toString()
                if (encoded.toByteArray().size <= Books.LIMIT)
                    NeoPacketSenders.sendToServer(NeoLuaC2SPayload(Books.CHANNEL, encoded))
            }
            return null
        }
        pages.clear()
        pages.addAll(result)
        return signedTitle
    }
}

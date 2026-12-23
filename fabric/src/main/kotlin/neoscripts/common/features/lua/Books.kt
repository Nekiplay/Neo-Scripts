package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.client.sugar.toItem
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.server.network.Filterable
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.WritableBookContent
import net.minecraft.world.item.component.WrittenBookContent
import org.luaj.vm2.*

internal object Books {
    const val CHANNEL = "neoscripts:book_editor"
    const val LIMIT = 30000

    fun pages(value: LuaValue): List<Component> {
        if (value.isnil()) return emptyList()
        if (!value.istable()) return listOf(value.textArg())
        val table = value.checktable()
        if (table.length() > WritableBookContent.MAX_PAGES) throw LuaError("A book can have at most 100 pages")
        return (1..table.length()).map { table.get(it).textArg() }
    }

    fun written(value: LuaValue): ItemStack {
        val stack = value.toItem()
        if (stack != null) {
            if (!stack.has(DataComponents.WRITTEN_BOOK_CONTENT)) throw LuaError("Expected a written book")
            return stack
        }
        val options = if (value.istable()) value else LuaTable()
        val title = options.get("title").optjstring("Book")
        val author = options.get("author").optjstring("NeoScripts")
        if (title.length > WrittenBookContent.TITLE_MAX_LENGTH || author.length > 256) throw LuaError("Book title or author is too long")
        val content = pages(if (options.get("pages").isnil()) value else options.get("pages"))
        if (content.isEmpty() || content.any { it.string.length > WrittenBookContent.PAGE_LENGTH })
            throw LuaError("Expected non-empty pages with at most 32767 characters each")
        return ItemStack(Items.WRITTEN_BOOK).apply {
            set(DataComponents.WRITTEN_BOOK_CONTENT, WrittenBookContent(Filterable.passThrough(title), author, 0,
                content.map { Filterable.passThrough(it) }, true))
        }
    }

    fun data(player: Player, pages: List<String>, title: String?, author: String?, slot: Int = -1): LuaTable =
        LuaTable().apply {
            set("player", LuaEntity(player))
            set("pages", LuaValue.listOf(pages.map { LuaValue.valueOf(it) }.toTypedArray()))
            set("text", pages.joinToString("\n"))
            set("title", title.orEmpty())
            set("author", author.orEmpty())
            set("signed", LuaValue.valueOf(title != null))
            set("slot", LuaValue.valueOf(slot))
        }

    fun read(player: Player, stack: ItemStack, filtered: Boolean): LuaTable? {
        stack.get(DataComponents.WRITTEN_BOOK_CONTENT)?.let {
            return data(player, it.getPages(filtered).map { page -> page.string }, it.title().get(filtered), it.author())
        }
        val writable = stack.get(DataComponents.WRITABLE_BOOK_CONTENT) ?: return null
        return data(player, writable.getPages(filtered).toList(), null, null)
    }

    fun edited(data: LuaValue): List<String>? {
        val pages = data.get("pages")
        if (!pages.istable() || pages.length() > WritableBookContent.MAX_PAGES) return null
        return (1..pages.length()).map { i ->
            val page = pages.get(i)
            if (!page.isstring() || page.tojstring().length > WritableBookContent.PAGE_EDIT_LENGTH) return null
            page.tojstring()
        }
    }

    fun fireEdit(data: LuaTable, signed: Boolean, send: (String, LuaValue) -> Boolean): Boolean {
        if (!send("BookUpdate", data)) return false
        val pages = edited(data) ?: return false
        data.set("text", pages.joinToString("\n"))
        return send(if (signed) "BookSign" else "BookEdit", data)
    }
}

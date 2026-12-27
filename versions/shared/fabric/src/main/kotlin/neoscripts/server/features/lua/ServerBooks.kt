package com.nekiplay.neoscripts.server.features.lua

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonArray
import com.nekiplay.neoscripts.common.features.lua.Books
import com.nekiplay.neoscripts.common.network.NeoLuaS2CPayload
import net.minecraft.core.component.DataComponents
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.FilteredText
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.WritableBookContent
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket
import net.minecraft.server.network.Filterable
import org.luaj.vm2.*
import java.util.WeakHashMap

object ServerBooks {
    private fun supportsEditor(player: ServerPlayer) =
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, NeoLuaS2CPayload.TYPE)

    private class Prompt(val owner: LuaServerScript, val id: Int, val tag: LuaValue, val expires: Long,
                         val slot: Int = -1, val previous: Int = -1)
    private val pending = WeakHashMap<ServerPlayer, Prompt>()
    private var nextId = 0

    @JvmStatic fun opening(player: ServerPlayer, stack: ItemStack): Boolean {
        if (!ServerHooks.listens("BookOpen")) return true
        val data = Books.read(player, stack, player.isTextFilteringEnabled) ?: return true
        return ServerHooks.fire("BookOpen", data)
    }

    class Edit(val pages: List<FilteredText>, val title: FilteredText?)

    @JvmStatic fun edit(player: ServerPlayer, slot: Int, pages: List<FilteredText>, title: FilteredText?): Edit? {
        val stack = player.inventory.getItem(slot)
        fun text(line: FilteredText) = if (player.isTextFilteringEnabled) line.filteredOrEmpty() else line.raw()
        val prompt = pending[player]
        if (prompt != null && prompt.slot == slot) {
            finish(player, prompt)
            if (stack.isEmpty) {
                if (player.isAlive && !player.isRemoved && player.level().gameTime < prompt.expires)
                    deliver(player, prompt, pages.map(::text), title?.let(::text))
                return null
            }
        }
        if (!stack.has(DataComponents.WRITABLE_BOOK_CONTENT)) return null
        val values = pages.map(::text)
        val data = Books.data(player, values, title?.let(::text), if (title != null) player.gameProfile.name else null, slot)
        fun reject(): Edit? {
            player.connection.send(ClientboundSetPlayerInventoryPacket(slot, player.inventory.getItem(slot).copy()))
            return null
        }
        if (!Books.fireEdit(data, title != null, ServerHooks::fire) || player.inventory.getItem(slot) !== stack) return reject()
        val result = Books.edited(data) ?: return reject()
        val updatedTitle = title?.let {
            val value = data.get("title").tojstring()
            if (value.length > 32) return reject()
            if (value == text(it)) it else FilteredText.passThrough(value)
        }
        return Edit(result.mapIndexed { i, line ->
            if (line == values.getOrNull(i)) pages[i] else FilteredText.passThrough(line)
        }, updatedTitle)
    }

    private fun finish(player: ServerPlayer, prompt: Prompt) {
        if (!pending.remove(player, prompt) || prompt.slot < 0 || player.isRemoved || !player.connection.isAcceptingMessages) return
        val inventory = player.inventory
        player.connection.send(ClientboundSetPlayerInventoryPacket(prompt.slot, inventory.getItem(prompt.slot).copy()))
        if (inventory.selectedSlot == prompt.slot && prompt.previous != prompt.slot) {
            inventory.selectedSlot = prompt.previous
            player.connection.send(ClientboundSetHeldSlotPacket(prompt.previous))
        }
    }

    fun tick() {
        for ((player, prompt) in pending.toMap()) {
            if (player.isRemoved || !player.isAlive || !player.connection.isAcceptingMessages ||
                player.level().gameTime >= prompt.expires ||
                (prompt.slot >= 0 && !player.inventory.getItem(prompt.slot).isEmpty)) finish(player, prompt)
        }
    }

    // Vanilla opens the writable book locally on use. Only the client sees this stack.
    private fun vanilla(owner: LuaServerScript, player: ServerPlayer, id: Int, pages: List<String>, tag: LuaValue): LuaValue {
        val inventory = player.inventory
        val previous = inventory.selectedSlot
        val slot = if (inventory.getItem(previous).isEmpty) previous else
            (0..8).firstOrNull { inventory.getItem(it).isEmpty } ?: return LuaValue.NIL
        val stack = ItemStack(Items.WRITABLE_BOOK)
        stack.set(DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent(pages.map { Filterable.passThrough(it) }))
        if (player.containerMenu !== player.inventoryMenu) player.closeContainer()
        if (!inventory.getItem(slot).isEmpty) return LuaValue.NIL
        pending[player] = Prompt(owner, id, tag, player.level().gameTime + 1200, slot, previous)
        inventory.selectedSlot = slot
        player.connection.send(ClientboundSetPlayerInventoryPacket(slot, stack))
        player.connection.send(ClientboundSetHeldSlotPacket(slot))
        player.sendSystemMessage(Component.translatable("key.use").append(" - ")
            .append(Component.translatable("item.minecraft.writable_book")), true)
        return LuaValue.valueOf(id)
    }

    internal fun prompt(owner: LuaServerScript, player: ServerPlayer, pages: LuaValue, tag: LuaValue, forceVanilla: Boolean): LuaValue {
        val id = ++nextId
        val json = JsonObject()
        json.addProperty("id", id)
        val list = JsonArray()
        Books.pages(pages).forEach {
            if (it.string.length > 1024) throw LuaError("Writable pages are limited to 1024 characters")
            list.add(it.string)
        }
        json.add("pages", list)
        val encoded = json.toString()
        if (encoded.toByteArray().size > Books.LIMIT) throw LuaError("Book prompt exceeds 30000 bytes")
        pending[player]?.let { finish(player, it) }
        if (forceVanilla || !supportsEditor(player))
            return vanilla(owner, player, id, list.map { it.asString }, tag)
        val payload = NeoLuaS2CPayload(Books.CHANNEL, encoded)
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload)
        pending[player] = Prompt(owner, id, tag, player.level().gameTime + 1200)
        return LuaValue.valueOf(id)
    }

    fun receive(player: ServerPlayer, json: String) {
        val prompt = pending[player] ?: return
        if (prompt.slot >= 0 || !player.isAlive || player.isRemoved || player.level().gameTime >= prompt.expires ||
            json.toByteArray().size > Books.LIMIT) return
        val result = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return
        if (result.get("id") != com.google.gson.JsonPrimitive(prompt.id)) return
        val array = result.get("pages")?.takeIf { it.isJsonArray }?.asJsonArray ?: return
        if (array.size() > 100) return
        val pages = array.map {
            if (!it.isJsonPrimitive || !it.asJsonPrimitive.isString || it.asString.length > 1024) return
            it.asString
        }
        val title = result.get("title")?.let {
            if (!it.isJsonPrimitive || !it.asJsonPrimitive.isString || it.asString.length > 32) return
            it.asString
        }
        finish(player, prompt)
        deliver(player, prompt, pages, title)
    }

    private fun deliver(player: ServerPlayer, prompt: Prompt, pages: List<String>, title: String?) {
        val data = Books.data(player, pages, title, if (title != null) player.gameProfile.name else null)
        data.set("tag", prompt.tag)
        data.set("id", LuaValue.valueOf(prompt.id))
        Books.fireEdit(data, title != null, prompt.owner.tools::fire)
    }

    internal fun clear(owner: LuaServerScript) {
        for ((player, prompt) in pending.toMap()) if (prompt.owner === owner) finish(player, prompt)
    }
}

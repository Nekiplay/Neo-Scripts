package com.nekiplay.neoscripts.server.features.lua

import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtOps
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.FilteredText
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.SignBlockEntity
import net.minecraft.world.level.block.entity.SignText
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

/** A client-only sign. No block or block entity is placed in the server level. */
object ServerSigns {
    private data class Prompt(
        val owner: LuaServerScript, val level: ServerLevel, val pos: BlockPos,
        val id: Int, val tag: LuaValue, val started: Long
    )

    private val pending = mutableMapOf<ServerPlayer, Prompt>()
    private var nextId = 0

    internal fun open(owner: LuaServerScript, player: ServerPlayer, lines: LuaValue, tag: LuaValue): LuaValue {
        if (player in pending || player.isRemoved || !player.isAlive) return LuaValue.NIL
        val level = player.level()
        // Keep the supporting block intact, including on a one-block platform.
        val feet = player.blockPosition()
        val pos = (2..4).asSequence().map { feet.below(it) }.firstOrNull {
            level.isInWorldBounds(it) && level.hasChunkAt(it) && !level.getBlockState(it).hasBlockEntity()
        } ?: feet.above(3).takeIf {
            // At the bottom of the world there may be no block below the floor.
            level.isInWorldBounds(it) && level.hasChunkAt(it) && level.isEmptyBlock(it)
        } ?: return LuaValue.NIL
        var text = SignText()
        if (!lines.isnil()) lines.checktable()
        for (i in 0..3) {
            val line = if (lines.isnil()) "" else lines.get(i + 1).optjstring("")
            if (line.length > 384) throw LuaError("Sign line exceeds 384 characters")
            text = text.setMessage(i, Component.literal(line))
        }
        val state = Blocks.OAK_SIGN.defaultBlockState()
        val sign = SignBlockEntity(pos, state)
        sign.setLevel(level)
        // setText would notify the real level. Serialize only the virtual front face.
        val data = ClientboundBlockEntityDataPacket.create(sign) { _, registries ->
            val ops = registries.createSerializationContext(NbtOps.INSTANCE)
            CompoundTag().apply {
                put("front_text", SignText.DIRECT_CODEC.encodeStart(ops, text).getOrThrow())
            }
        }
        if (player.containerMenu !== player.inventoryMenu) player.closeContainer()
        val prompt = Prompt(owner, level, pos, ++nextId, tag, level.gameTime)
        pending[player] = prompt
        player.connection.send(ClientboundBlockUpdatePacket(pos, state))
        player.connection.send(data)
        player.connection.send(ClientboundOpenSignEditorPacket(pos, true))
        return LuaValue.valueOf(prompt.id)
    }

    private fun restore(player: ServerPlayer, prompt: Prompt) {
        val level = prompt.level
        if (player.level() !== level || player.isRemoved || !player.connection.isAcceptingMessages ||
            !level.hasChunkAt(prompt.pos)) return
        // The real block may have changed while the editor was open.
        player.connection.send(ClientboundBlockUpdatePacket(level, prompt.pos))
        level.getBlockEntity(prompt.pos)?.updatePacket?.let { player.connection.send(it) }
    }

    // Vanilla invokes updateSignText on the server thread after filtering the four lines.
    @JvmStatic
    fun submit(player: ServerPlayer, packet: ServerboundSignUpdatePacket, lines: List<FilteredText>): Boolean {
        val prompt = pending[player] ?: return false
        if (packet.pos != prompt.pos || player.level() !== prompt.level || !packet.isFrontText) return false
        pending.remove(player)
        restore(player, prompt)
        if (player.isAlive && !player.isRemoved && lines.size == 4 && prompt.level.gameTime - prompt.started < 1200) {
            val values = lines.map { if (player.isTextFilteringEnabled) it.filteredOrEmpty() else it.raw() }
            prompt.owner.signUpdate(player, prompt.id, prompt.tag, values)
        }
        return true
    }

    fun tick() {
        pending.entries.removeIf { (player, prompt) ->
            val expired = player.isRemoved || !player.isAlive || !player.connection.isAcceptingMessages ||
                player.level() !== prompt.level || prompt.level.gameTime - prompt.started >= 1200
            if (expired) restore(player, prompt)
            expired
        }
    }

    internal fun clear(owner: LuaServerScript? = null) {
        pending.entries.removeIf { (player, prompt) ->
            if (owner != null && prompt.owner !== owner) return@removeIf false
            restore(player, prompt)
            true
        }
    }
}

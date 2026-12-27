package com.nekiplay.neoscripts.server.features.lua

import net.minecraft.core.BlockPos
import net.minecraft.world.phys.shapes.CollisionContext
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
// #if MC_26_3
//| import net.minecraft.world.level.block.entity.SignTextSlot
// #endif
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

/** A client-only sign. No block or block entity is placed in the server level. */
object ServerSigns {
    private data class Prompt(
        val owner: LuaServerScript, val level: ServerLevel, var pos: BlockPos,
        val id: Int, val tag: LuaValue, val started: Long,
        var waitingText: SignText?, var lastFeet: BlockPos
    )

    private val pending = mutableMapOf<ServerPlayer, Prompt>()
    private var nextId = 0

    // Find the highest collision surface under the footprint, including partial blocks.
    @Suppress("DEPRECATION")
    private fun signPosition(player: ServerPlayer, level: ServerLevel): BlockPos? {
        val box = player.boundingBox
        val context = CollisionContext.of(player)
        val feet = player.blockPosition()
        var highest = Double.NEGATIVE_INFINITY
        var floor: BlockPos? = null
        val columns = BlockPos.betweenClosed(
            BlockPos.containing(box.minX, box.minY, box.minZ),
            BlockPos.containing(box.maxX, box.minY, box.maxZ)
        ).map { it.immutable() }.sortedBy { it != feet }
        val loaded = columns.filter { level.hasChunkAt(it) }
        if (loaded.isEmpty()) return null
        // Scan one layer at a time. Include the layer below a hit for tall shapes (fences).
        for (y in minOf(feet.y, level.maxY) downTo level.minY) {
            if (floor != null && y < floor.y - 1) break
            for (column in loaded) {
                val pos = BlockPos(column.x, y, column.z)
                if (!level.isInWorldBounds(pos)) continue
                val shape = level.getBlockState(pos).getCollisionShape(level, pos, context)
                for (part in shape.toAabbs()) {
                    val top = pos.y + part.maxY
                    if (top > box.minY + 1e-5 || top <= highest) continue
                    if (pos.x + part.maxX <= box.minX || pos.x + part.minX >= box.maxX ||
                        pos.z + part.maxZ <= box.minZ || pos.z + part.minZ >= box.maxZ) continue
                    highest = top
                    floor = pos
                }
            }
        }
        val support = floor ?: return null
        for (y in support.y - 1 downTo level.minY) {
            val pos = BlockPos(support.x, y, support.z)
            if (!level.getBlockState(pos).hasBlockEntity()) return pos
        }
        return null
    }

    internal fun open(owner: LuaServerScript, player: ServerPlayer, lines: LuaValue, tag: LuaValue): LuaValue {
        if (player in pending || player.isRemoved || !player.isAlive) return LuaValue.NIL
        val level = player.level()
        val pos = signPosition(player, level) ?: return LuaValue.NIL
        val inRange = player.isWithinBlockInteractionRange(pos, 4.0)
        if (!inRange && player.onGround()) return LuaValue.NIL
        // #if MC_26_2
        var text = SignText()
        // #else
        //| var text = SignText.EMPTY
        // #endif
        if (!lines.isnil()) lines.checktable()
        for (i in 0..3) {
            val line = if (lines.isnil()) "" else lines.get(i + 1).optjstring("")
            if (line.length > 384) throw LuaError("Sign line exceeds 384 characters")
            // #if MC_26_2
            text = text.setMessage(i, Component.literal(line))
            // #else
            //| text = text.asMutable().setLine(i, Component.literal(line)).asImmutable()
            // #endif
        }
        val prompt = Prompt(owner, level, pos, ++nextId, tag, level.gameTime, text, player.blockPosition())
        pending[player] = prompt
        if (inRange) show(player, prompt)
        return LuaValue.valueOf(prompt.id)
    }

    private fun show(player: ServerPlayer, prompt: Prompt) {
        val text = prompt.waitingText ?: return
        val pos = prompt.pos
        val level = prompt.level
        val state = Blocks.OAK_SIGN.defaultBlockState()
        val sign = SignBlockEntity(pos, state)
        sign.setLevel(level)
        // setText would notify the real level. Serialize only the virtual front face.
        val data = ClientboundBlockEntityDataPacket.create(sign) { _, registries ->
            val ops = registries.createSerializationContext(NbtOps.INSTANCE)
            CompoundTag().apply {
                // #if MC_26_2
                put("front_text", SignText.DIRECT_CODEC.encodeStart(ops, text).getOrThrow())
                // #else
                //| put("front_text", SignText.CODEC.encodeStart(ops, text).getOrThrow())
                // #endif
            }
        }
        if (player.containerMenu !== player.inventoryMenu) player.closeContainer()
        prompt.waitingText = null
        player.connection.send(ClientboundBlockUpdatePacket(pos, state))
        player.connection.send(data)
        // #if MC_26_2
        player.connection.send(ClientboundOpenSignEditorPacket(pos, true))
        // #else
        //| player.connection.send(ClientboundOpenSignEditorPacket(pos, SignTextSlot.FRONT))
        // #endif
    }

    @Suppress("DEPRECATION")
    private fun restore(player: ServerPlayer, prompt: Prompt) {
        val level = prompt.level
        if (prompt.waitingText != null || player.level() !== level || player.isRemoved || !player.connection.isAcceptingMessages ||
            !level.hasChunkAt(prompt.pos)) return
        // The real block may have changed while the editor was open.
        player.connection.send(ClientboundBlockUpdatePacket(level, prompt.pos))
        level.getBlockEntity(prompt.pos)?.updatePacket?.let { player.connection.send(it) }
    }

    // Vanilla invokes updateSignText on the server thread after filtering the four lines.
    @JvmStatic
    @Suppress("DEPRECATION")
    fun submit(player: ServerPlayer, packet: ServerboundSignUpdatePacket, lines: List<FilteredText>): List<FilteredText>? {
        if (lines.size != 4 || !player.isAlive || player.isRemoved) return null
        val values = lines.map { if (player.isTextFilteringEnabled) it.filteredOrEmpty() else it.raw() }
        fun replacement(data: LuaValue): List<String> {
            val text = data.get("lines")
            return values.mapIndexed { i, value ->
                if (text.istable() && text.get(i + 1).isstring()) text.get(i + 1).tojstring().take(384) else value
            }
        }
        val prompt = pending[player]
        if (prompt != null && prompt.waitingText == null && packet.pos == prompt.pos &&
            // #if MC_26_2
            player.level() === prompt.level && packet.isFrontText) {
            // #else
            //| player.level() === prompt.level && packet.slot() == SignTextSlot.FRONT) {
            // #endif
            val data = ServerHooks.event(player)
            data.set("lines", LuaValue.listOf(values.map { LuaValue.valueOf(it) }.toTypedArray()))
            data.set("id", LuaValue.valueOf(prompt.id))
            data.set("tag", prompt.tag)
            val allowed = prompt.owner.tools.fire("BeforeSignClose", data)
            if (pending[player] !== prompt) return null
            val result = replacement(data)
            if (!allowed && prompt.level.gameTime - prompt.started < 1200) {
                // #if MC_26_2
                var text = SignText()
                result.forEachIndexed { index, value -> text = text.setMessage(index, Component.literal(value)) }
                // #else
                //| var text = SignText.EMPTY
                //| result.forEachIndexed { index, value -> text = text.asMutable().setLine(index, Component.literal(value)).asImmutable() }
                // #endif
                prompt.waitingText = text
                show(player, prompt)
                return null
            }
            pending.remove(player)
            restore(player, prompt)
            if (allowed && prompt.level.gameTime - prompt.started < 1200)
                prompt.owner.signUpdate(player, prompt.id, prompt.tag, result)
            return null
        }
        if (!player.level().hasChunkAt(packet.pos)) return lines
        val sign = player.level().getBlockEntity(packet.pos) as? SignBlockEntity
        if (sign?.playerWhoMayEdit == player.uuid && !sign.isWaxed && !sign.playerIsTooFarAwayToEdit(player.uuid)) {
            val data = ServerHooks.event(player)
            data.set("lines", LuaValue.listOf(lines.map {
                LuaValue.valueOf(if (player.isTextFilteringEnabled) it.filteredOrEmpty() else it.raw())
            }.toTypedArray()))
            // #if MC_26_2
            data.set("front", LuaValue.valueOf(packet.isFrontText))
            // #else
            //| data.set("front", LuaValue.valueOf(packet.slot() == SignTextSlot.FRONT))
            // #endif
            data.set("x", LuaValue.valueOf(packet.pos.x))
            data.set("y", LuaValue.valueOf(packet.pos.y))
            data.set("z", LuaValue.valueOf(packet.pos.z))
            if (!ServerHooks.fire("BeforeSignClose", data)) {
                // #if MC_26_2
                player.connection.send(ClientboundOpenSignEditorPacket(packet.pos, packet.isFrontText))
                // #else
                //| player.connection.send(ClientboundOpenSignEditorPacket(packet.pos, packet.slot()))
                // #endif
                return null
            }
            val result = replacement(data)
            ServerHooks.fire("SignClose", data)
            return result.mapIndexed { i, line -> if (line == values[i]) lines[i] else FilteredText.passThrough(line) }
        }
        return lines
    }

    fun tick() {
        pending.entries.removeIf { (player, prompt) ->
            val expired = player.isRemoved || !player.isAlive || !player.connection.isAcceptingMessages ||
                player.level() !== prompt.level || prompt.level.gameTime - prompt.started >= 1200
            if (expired) {
                restore(player, prompt)
                return@removeIf true
            }
            if (prompt.waitingText == null) return@removeIf false
            // Vanilla closes a distant sign immediately. Recheck the landing surface as the player falls.
            val feet = player.blockPosition()
            if (feet.x == prompt.lastFeet.x && feet.z == prompt.lastFeet.z && !player.onGround() &&
                !player.isWithinBlockInteractionRange(prompt.pos, 4.0)) return@removeIf false
            prompt.lastFeet = feet
            prompt.pos = signPosition(player, prompt.level) ?: return@removeIf true
            if (player.isWithinBlockInteractionRange(prompt.pos, 4.0)) show(player, prompt)
            else if (player.onGround()) return@removeIf true
            false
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

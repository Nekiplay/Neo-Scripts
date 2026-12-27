package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.client.sugar.*
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import net.minecraft.advancements.*
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.SimpleParticleType
import net.minecraft.core.registries.*
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.numbers.BlankFormat
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.*
import net.minecraft.resources.Identifier
import net.minecraft.world.clock.*
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.ProjectileUtil
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.storage.LevelData
import net.minecraft.world.phys.*
import net.minecraft.world.scores.*
import net.minecraft.world.scores.criteria.ObjectiveCriteria
import org.luaj.vm2.*
import java.util.Optional

internal fun LuaValue.textArg() = toComponent() ?: throw LuaError("Expected text or a component")
internal fun LuaValue.posArg() = toVector() ?: Vec3(get("x").checkdouble(), get("y").checkdouble(), get("z").checkdouble())
internal fun LuaValue.stackArg() = toItem() ?: RuntimeItems.stack(checkjstring())
    ?: ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(checkjstring())))
    .also { if (it.isEmpty) throw LuaError("Unknown item") }

internal fun playerTool(name: String, current: () -> Player?, send: (Packet<in ClientGamePacketListener>) -> Unit): LuaValue? {
    fun action(body: (Player, Varargs) -> Unit) = luaFn { args ->
        val player = current() ?: return@luaFn LuaValue.FALSE
        body(player, args)
        LuaValue.TRUE
    }
    fun query(body: (Player, Varargs) -> LuaValue) = luaFn { args ->
        current()?.let { body(it, args) } ?: LuaValue.NIL
    }
    return when (name) {
        "readBook" -> query { p, a ->
            val stack = if (a.arg1().isnil()) p.mainHandItem else a.arg1().stackArg()
            val filtered = (p as? net.minecraft.server.level.ServerPlayer)?.isTextFilteringEnabled
                ?: net.minecraft.client.Minecraft.getInstance().isTextFilteringEnabled
            Books.read(p, stack, filtered) ?: LuaValue.NIL
        }
        "openBook" -> query { p, a ->
            val book = Books.written(a.arg1())
            if (p is net.minecraft.server.level.ServerPlayer) {
                if (!com.nekiplay.neoscripts.server.features.lua.ServerBooks.opening(p, book)) return@query LuaValue.FALSE
                val slot = p.inventory.selectedSlot
                send(ClientboundSetPlayerInventoryPacket(slot, book))
                try {
                    send(ClientboundOpenBookPacket(net.minecraft.world.InteractionHand.MAIN_HAND))
                } finally {
                    send(ClientboundSetPlayerInventoryPacket(slot, p.inventory.getItem(slot).copy()))
                }
            } else com.nekiplay.neoscripts.client.features.lua.ClientBooks.show(book)
            LuaValue.TRUE
        }
        "sendToast" -> action { _, a ->
            val id = Identifier.parse("neoscripts:toast/" + java.util.UUID.randomUUID())
            val icon = if (a.arg(3).isnil()) ItemStack(net.minecraft.world.item.Items.PAPER) else a.arg(3).stackArg()
            val display = DisplayInfo(net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(icon),
                a.arg1().textArg(), a.arg(2).textArg(), Optional.empty(), AdvancementType.TASK, true, false, false)
            val requires = AdvancementRequirements.allOf(listOf("show"))
            val entry = AdvancementHolder(id, Advancement(Optional.empty(), Optional.of(display),
                AdvancementRewards.EMPTY, emptyMap(), requires, false))
            val progress = AdvancementProgress()
            progress.update(requires)
            progress.grantProgress("show")
            // #if MC_26_2
            send(ClientboundUpdateAdvancementsPacket(false, listOf(entry), emptySet(), mapOf(id to progress), true))
            // #else
            //| send(ClientboundUpdateAdvancementsPacket(false, listOf(ClientboundUpdateAdvancementsPacket.PositionedAdvancement(entry, 0f, 0f)), emptySet(), mapOf(id to progress), true))
            // #endif
            send(ClientboundUpdateAdvancementsPacket(false, emptyList(), setOf(id), emptyMap(), false))
        }
        "clearTitle" -> action { _, _ -> send(ClientboundClearTitlesPacket(false)) }
        "setTitleTimes" -> action { _, a -> send(ClientboundSetTitlesAnimationPacket(a.checkint(1), a.checkint(2), a.checkint(3))) }
        "setTabHeaderFooter" -> action { _, a -> send(ClientboundTabListPacket(a.arg1().textArg(), a.arg(2).textArg())) }
        "stopSound" -> action { _, a -> send(ClientboundStopSoundPacket(Identifier.parse(a.checkjstring(1)), null)) }
        "setCompassTarget" -> action { p, a ->
            send(ClientboundSetDefaultSpawnPositionPacket(LevelData.RespawnData.of(p.level().dimension(), BlockPos.containing(a.arg1().posArg()), 0f, 0f)))
        }
        "setWeather" -> action { _, a ->
            val kind = a.checkjstring(1).lowercase()
            if (kind !in listOf("clear", "rain", "thunder")) throw LuaError("Expected clear, rain or thunder")
            send(ClientboundGameEventPacket(if (kind == "clear") ClientboundGameEventPacket.STOP_RAINING else ClientboundGameEventPacket.START_RAINING, 0f))
            send(ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, if (kind == "clear") 0f else 1f))
            send(ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, if (kind == "thunder") 1f else 0f))
        }
        "setTime" -> action { p, a ->
            val level = p.level()
            val clock = level.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD)
            send(ClientboundSetTimePacket(level.gameTime, mapOf(clock to ClockNetworkState(a.checklong(1), 0f, 1f))))
        }
        "sendParticle" -> action { _, a ->
            val type = BuiltInRegistries.PARTICLE_TYPE.getValue(Identifier.parse(a.checkjstring(1))) as? SimpleParticleType
                ?: throw LuaError("Expected a simple particle type")
            val pos = a.arg(2).posArg()
            val offset = if (a.arg(4).isnil()) Vec3.ZERO else a.arg(4).posArg()
            send(ClientboundLevelParticlesPacket(type, false, false, pos.x, pos.y, pos.z, offset.x.toFloat(),
                offset.y.toFloat(), offset.z.toFloat(), a.optdouble(5, 0.0).toFloat(), a.optint(3, 1).coerceIn(0, 4096)))
        }
        "setSidebar", "clearSidebar" -> action { _, a ->
            val title = if (name == "setSidebar") a.arg1().textArg() else Component.empty()
            val lines = if (name == "setSidebar") a.checktable(2) else LuaTable()
            val texts = (1..minOf(lines.length(), 15)).map { lines.get(it).textArg() }
            val objective = Scoreboard().addObjective("neoscripts_hud", ObjectiveCriteria.DUMMY, title,
                ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE)
            send(ClientboundSetObjectivePacket(objective, 1))
            if (name == "setSidebar") {
                send(ClientboundSetObjectivePacket(objective, 0))
                texts.forEachIndexed { index, text ->
                    send(ClientboundSetScorePacket("ns_$index", objective.name, texts.size - index, Optional.of(text), Optional.empty()))
                }
                send(ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective))
            }
        }
        "closeInventory" -> action { p, _ -> (p as? net.minecraft.server.level.ServerPlayer)?.closeContainer() }
        "getCooldown" -> query { p, a -> LuaValue.valueOf(p.cooldowns.getCooldownPercent(a.arg1().stackArg(), 0f).toDouble()) }
        "countItem", "hasItem" -> query { p, a ->
            val item = a.arg1().stackArg()
            val count = (0 until p.inventory.containerSize).sumOf {
                val stack = p.inventory.getItem(it)
                if (ItemStack.isSameItem(stack, item)) stack.count else 0
            }
            if (name == "countItem") LuaValue.valueOf(count) else LuaValue.valueOf(count >= a.optint(2, 1))
        }
        "getNearbyPlayers" -> query { p, a ->
            val radius = a.checkdouble(1)
            LuaValue.listOf(p.level().players().filter { it !== p && it.distanceToSqr(p) <= radius * radius }.map { LuaEntity(it) }.toTypedArray())
        }
        "getTargetBlock", "getTargetEntity" -> query { p, a ->
            val distance = a.optdouble(1, 5.0).coerceIn(0.0, 256.0)
            val block = p.pick(distance, 1f, false)
            if (name == "getTargetBlock") {
                if (block.type == HitResult.Type.BLOCK) LuaVector3d(Vec3.atLowerCornerOf((block as BlockHitResult).blockPos)) else LuaValue.NIL
            } else {
                val start = p.eyePosition
                val end = block.location
                val hit = ProjectileUtil.getEntityHitResult(p, start, end, AABB(start, end).inflate(1.0),
                    { it.isPickable && !it.isSpectator }, start.distanceToSqr(end))
                hit?.let { LuaEntity(it.entity) } ?: LuaValue.NIL
            }
        }
        else -> null
    }
}

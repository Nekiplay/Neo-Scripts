package com.nekiplay.neoscripts.client.features.lua.objects.player

import com.nekiplay.neoscripts.common.features.lua.bossBar
import com.nekiplay.neoscripts.common.features.lua.luaFn
import com.nekiplay.neoscripts.common.features.lua.playerTool

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.PlayerMessageFunction
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.TitleFunction

import com.nekiplay.neoscripts.client.features.lua.ClientMenu
import com.nekiplay.neoscripts.client.features.lua.ClientSign
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.client.features.lua.objects.VisibleEntities
import com.nekiplay.neoscripts.ClientMain.mcSafe as mc
import com.nekiplay.neoscripts.common.mixins.gui.HudAccessor
import com.nekiplay.neoscripts.client.sugar.getFormattedString
import com.nekiplay.neoscripts.client.sugar.getScorebordLines
import com.nekiplay.neoscripts.client.sugar.getTab
import com.nekiplay.neoscripts.client.sugar.toEntity
import com.nekiplay.neoscripts.client.utils.PlayerUtils
import com.nekiplay.neoscripts.client.utils.RaycastUtils
import com.nekiplay.neoscripts.client.utils.RotationUtils
import com.nekiplay.neoscripts.client.utils.aiming.RotationManager
import com.nekiplay.neoscripts.client.utils.aiming.SentRotation
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaScoreboard
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.phys.LuaRaycast
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponentBuilder
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.LerpingBossEvent
import net.minecraft.client.gui.components.toasts.SystemToast
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.Vec3
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaBlockState
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaBlockPos
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.ThreeArgFunction
import org.luaj.vm2.lib.TwoArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import org.luaj.vm2.lib.jse.JavaInstance

// Module lookups follow the current player. Entity lookups stay bound to the original viewer.
internal fun localPlayerTool(name: String, viewer: net.minecraft.world.entity.player.Player? = null): LuaValue? {
    fun current() = mc.player?.takeIf { viewer == null || it === viewer }
    fun display(update: () -> Unit) = mc.execute { if (current() != null) update() }
    return when (name) {
        "actionBar" -> PlayerMessageFunction { text -> display { mc.gui.hud.setOverlayMessage(text, false) } }
        "title" -> TitleFunction { title, subtitle ->
            display {
                mc.gui.hud.setSubtitle(subtitle)
                mc.gui.hud.setTitle(title)
            }
        }
        "closeInventory" -> luaFn {
            display { mc.gui.screen()?.onClose() }
            LuaValue.TRUE
        }
        "getPing" -> luaFn {
            current()?.let { mc.connection?.getPlayerInfo(it.uuid)?.latency }?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
        }
        "getLocale" -> luaFn { LuaValue.valueOf(mc.options.languageCode) }
        else -> playerTool(name, ::current) { packet -> display { mc.connection?.let { packet.handle(it) } } }
    }
}

class PlayerObject(private val owner: LuaClientScript) : LuaValue() {
    override fun call(): LuaValue {
        return this
    }

    // Precomputed dynamic keys
    private val javaClassKey = LuaValue.valueOf("javaClass")
    private val classKey = LuaValue.valueOf("class")
    private val entityKey = LuaValue.valueOf("entity")
    private val fishHookKey = LuaValue.valueOf("fishHook")

    override fun get(key: LuaValue): LuaValue {
        return when {
            key == javaClassKey || key == classKey -> JavaInstance(mc.player)
            key == entityKey -> {
                if (mc.player != null) {
                    LuaEntity(mc.player!!)
                } else {
                    NIL
                }
            }
            key == fishHookKey -> {
                if (mc.player != null && mc.player?.fishing != null) {
                    LuaEntity(mc.player!!.fishing!!)
                } else {
                    NIL
                }
            }
            key.type() == LuaValue.TSTRING -> functions[key] ?: localPlayerTool(key.tojstring()) ?: NIL
            else -> NIL
        }
    }

    private val functions: Map<LuaValue, LuaValue> by lazy {
        buildMap {
            val open = object : VarArgFunction() {
                override fun invoke(args: Varargs) = ClientMenu.open(owner,
                    if (args.arg1() === this@PlayerObject) args.subargs(2) else args)
            }
            val openSign = object : VarArgFunction() {
                override fun invoke(args: Varargs): LuaValue {
                    val start = if (args.arg1() === this@PlayerObject) 2 else 1
                    return ClientSign.open(owner, args.arg(start), args.arg(start + 1))
                }
            }
            put(valueOf("openBookEditor"), com.nekiplay.neoscripts.common.features.lua.luaFn { args ->
                if (mc.player == null) return@luaFn FALSE
                com.nekiplay.neoscripts.client.features.lua.ClientBooks.prompt(owner, null, args.arg(2), com.nekiplay.neoscripts.common.features.lua.Books.pages(args.arg1()).map { it.string })
                TRUE
            })
            put(valueOf("openSign"), openSign)
            put(valueOf("openSignEditor"), openSign)
            put(valueOf("openContainer"), open)
            put(valueOf("openMenu"), open)
            put(valueOf("getOpenContainer"), object : VarArgFunction() {
                override fun invoke(args: Varargs): LuaValue = ClientMenu.current()?.handle ?: NIL
            })
            put(LuaValue.valueOf("getOxygen"), luaFn {
                LuaValue.valueOf(mc.player?.airSupply?.coerceAtLeast(0) ?: 0)
            })
            put(LuaValue.valueOf("getMaxOxygen"), luaFn {
                LuaValue.valueOf(mc.player?.maxAirSupply ?: 0)
            })
            put(LuaValue.valueOf("input"), InputObject())
            put(LuaValue.valueOf("inventory"), InventoryObject())
            put(LuaValue.valueOf("network"), NetworkObject())
            put(LuaValue.valueOf("addMessage"), AddChatMessageFunction())
            put(LuaValue.valueOf("sendMessage"), SendChatMessageFunction())
            put(LuaValue.valueOf("sendCommand"), SendCommandFunction())
            put(LuaValue.valueOf("getPos"), GetPlayerPosFunction())
            put(LuaValue.valueOf("getPosition"), GetPlayerPosFunction())
            put(LuaValue.valueOf("getRotation"), GetPlayerRotationFunction())
            put(LuaValue.valueOf("getSilentRotation"), GetPlayerSilentRotationFunction())
            put(LuaValue.valueOf("getServerRotation"), GetPlayerSilentRotationFunction())
            put(LuaValue.valueOf("setRotation"), SetPlayerRotationFunction())
            put(LuaValue.valueOf("setSilentRotation"), SetPlayerSilentRotationFunction())
            put(LuaValue.valueOf("setServerRotation"), SetPlayerSilentRotationFunction())
            put(LuaValue.valueOf("getName"), GetPlayerNameFunction())
            put(LuaValue.valueOf("isSneaking"), IsPlayerSneakingFunction())
            put(LuaValue.valueOf("isSprinting"), IsPlayerSprintingFunction())
            put(LuaValue.valueOf("isOnGround"), IsPlayerOnGroundFunction())
            put(LuaValue.valueOf("isHasLineOfSight"), IsHasLineOfSight())
            put(LuaValue.valueOf("swingHand"), SwingHandFunction())
            put(LuaValue.valueOf("getEyePosition"), GetEyePositionFunction())
            put(LuaValue.valueOf("getLookEndPos"), GetLookEndPosFunction())
            put(LuaValue.valueOf("getDirectionFromYawPitch"), GetDirectionFromYawPitch())
            put(LuaValue.valueOf("getScoreBoardLines"), GetScoreboardLinesFunction())
            put(LuaValue.valueOf("getScoreboard"), GetScoreboardFunction())
            put(LuaValue.valueOf("getScoreBoard"), GetScoreboardFunction())
            put(LuaValue.valueOf("getTab"), GetTabFunction())
            put(LuaValue.valueOf("addToast"), AddToastFunction())
            put(LuaValue.valueOf("getBossBar"), GetBossBarFunction())
            put(LuaValue.valueOf("getVisibleEntities"), VisibleEntities(firstOnly = false))
            put(LuaValue.valueOf("getReachableEntities"), VisibleEntities(firstOnly = true))
            put(LuaValue.valueOf("raycast"), RayCastFunction())
            put(LuaValue.valueOf("getVisibleBlocks"), GetVisibleBlocksFunction())
            put(LuaValue.valueOf("getVisibleBlocksFromIdentifier"), GetVisibleBlocksFromIdentifierFunction())
            put(LuaValue.valueOf("getVisibleBlocksFromIdentifiers"), GetVisibleBlocksFromIdentifiersFunction())
            put(LuaValue.valueOf("raycastToEntity"), RayCastToEntityFunction())
            put(LuaValue.valueOf("raycastToBlocksFromId"), RayCastToBlocksFunction())
            put(LuaValue.valueOf("raycastToBlocksFromIdentifier"), RayCastToBlocksFromIdentifierFunction())
            put(LuaValue.valueOf("createBossBar"), owner.tools.bossBar { packet ->
                mc.execute { mc.gui.hud.bossOverlay.update(packet) }
            })
            put(LuaValue.valueOf("runAsync"), owner.tools.async)
            put(LuaValue.valueOf("runSync"), com.nekiplay.neoscripts.common.features.lua.luaFn {
                val callback = it.checkfunction(1)
                mc.execute { callback.call() }
                TRUE
            })
            put(LuaValue.valueOf("runLater"), owner.tools.timer(false))
            put(LuaValue.valueOf("runRepeating"), owner.tools.timer(true))
            put(LuaValue.valueOf("getTitle"), GetTitleFunction())
            put(LuaValue.valueOf("getSubTitle"), GetSubTitleFunction())
            put(LuaValue.valueOf("getActionBar"), GetActionBarFunction())

        }
    }

    private class GetTitleFunction : ZeroArgFunction() {
        override fun call(): LuaValue? {
            val accessed = mc.gui.hud as HudAccessor
            return valueOf(accessed.title?.getFormattedString())
        }
    }

    private class GetSubTitleFunction : ZeroArgFunction() {
        override fun call(): LuaValue? {
            val accessed = mc.gui.hud as HudAccessor
            return valueOf(accessed.subtitle?.getFormattedString())
        }
    }

    private class GetActionBarFunction : ZeroArgFunction() {
        override fun call(): LuaValue? {
            val accessed = mc.gui.hud as HudAccessor
            return valueOf(accessed.actionBar?.getFormattedString())
        }
    }

    private class IsHasLineOfSight : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue? {
            val entity = arg.toEntity()
            if (entity != null && mc.player?.hasLineOfSight(entity) == true) {
                return TRUE
            }
            return FALSE
        }
    }

    private class GetBossBarFunction : ZeroArgFunction() {
        override fun call(): LuaValue? {
            val bossOverlay = mc.gui.hud.bossOverlay
            val eventsMap = bossOverlay.events
            val table = tableOf()
            if (eventsMap.isEmpty()) {
                return table
            }
            eventsMap.forEach { (uuid, bossEvent) ->
                val bossBarTable = tableOf()
                bossBarTable.set("uuid", valueOf(uuid.toString()))
                bossBarTable.set("name", valueOf(bossEvent.name.getFormattedString()))
                bossBarTable.set("percent", valueOf(bossEvent.getProgress().toDouble()))
                bossBarTable.set("color", valueOf(bossEvent.color.name))
                bossBarTable.set("overlay", valueOf(bossEvent.overlay.name))
                bossBarTable.set("shouldCreateFog", valueOf(bossEvent.shouldCreateWorldFog()))
                bossBarTable.set("shouldDarkenScreen", valueOf(bossEvent.shouldDarkenScreen()))
                bossBarTable.set("shouldPlayBossMusic", valueOf(bossEvent.shouldPlayBossMusic()))
                table.set(table.length() + 1, bossBarTable)
            }
            return table
        }
    }

    private class AddToastFunction : ThreeArgFunction() {
        override fun call(arg: LuaValue?, arg2: LuaValue?, arg3: LuaValue?): LuaValue? {
            if (arg?.isstring() == true && arg2?.isstring() == true && arg3?.isnumber() == true) {
                val type = SystemToast.SystemToastId(arg3.tonumber().tolong())
                SystemToast.add(
                    mc.gui.toastManager(),
                    type,
                    Component.literal(arg.tojstring()),
                    Component.literal(arg2.tojstring())
                );
                return TRUE
            }
            return FALSE
        }
    }

    private class SwingHandFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue? {
            if (arg?.isboolean() == true) {
                if (arg.toboolean()) {
                    // #if MC_26_2
                    mc.player?.swing(InteractionHand.OFF_HAND)
                    // #else
                    //| mc.player?.swing(InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false)
                    // #endif
                }
                else {
                    // #if MC_26_2
                    mc.player?.swing(InteractionHand.MAIN_HAND)
                    // #else
                    //| mc.player?.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false)
                    // #endif
                }
            }
            else {
                // #if MC_26_2
                mc.player?.swing(InteractionHand.MAIN_HAND)
                // #else
                //| mc.player?.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false)
                // #endif
            }
            return TRUE
        }
    }

    private class GetTabFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val tab = mc.player?.getTab()
            val table = tableOf()

            table.set("header", if (tab?.header?.isPresent == true)
                valueOf(tab.header.get().getFormattedString()) else NIL)

            table.set("footer", if (tab?.footer?.isPresent == true)
                valueOf(tab.footer.get().getFormattedString()) else NIL)

            val lines = tableOf()
            if (tab?.body != null && tab.body.isNotEmpty()) {
                tab.body.forEachIndexed { index, line ->
                    lines.set(index + 1, valueOf(line.getFormattedString()))
                }
            }
            table.set("body", if (lines.length() == 0) NIL else lines)

            return table
        }
    }

    private class GetScoreboardLinesFunction : ZeroArgFunction() {
        override fun call(): LuaValue? {
            val table = tableOf()
            mc.player?.getScorebordLines()?.forEachIndexed { index, line ->
                table.set(index + 1, valueOf(line.getFormattedString()))
            }
            return table
        }
    }

    private class GetScoreboardFunction : ZeroArgFunction() {
        override fun call(): LuaValue? {
            val player = mc.player ?: return NIL
            return LuaScoreboard(player.level().getScoreboard())
        }
    }

    private class GetDirectionFromYawPitch : TwoArgFunction() {
        override fun call(arg1: LuaValue, arg2: LuaValue): LuaValue? {
            if (arg1.isnumber() && arg2.isnumber()) {
                val table = tableOf()
                val rotations = RotationUtils.getDirectionFromYawPitch(arg1.tofloat(), arg2.tofloat())
                table.set("direction", LuaVector3d(rotations))
                return table
            }
            return NIL
        }
    }

    private class RayCastToBlocksFunction : TwoArgFunction() {
        override fun call(
            arg1: LuaValue?,
            arg2: LuaValue
        ): LuaValue? {
            if (arg1?.isnumber() == true) {
                val player = mc.player ?: return NIL
                val targetBlocks = mutableListOf<Block>()
                if (arg2.istable()) {
                    val table = arg2.checktable()
                    val len = table.length()

                    for (i in 1..len) {
                        val value = table.get(i)
                        if (value.isint()) {
                            val id = value.toint()
                            val state = Block.stateById(id)

                            targetBlocks.add(state.block)
                        }
                    }
                } else {
                    return NIL
                }

                val rotation = SentRotation.current(player)
                val hitResult = RaycastUtils.rayTrace(
                    mc.cameraEntity,
                    4.5,
                    rotation.yaw,
                    rotation.pitch,
                    targetBlocks
                )
                return if (hitResult != null) {
                    LuaRaycast(hitResult)
                } else {
                    NIL
                }
            }
            return NIL
        }
    }

    private class RayCastToBlocksFromIdentifierFunction : TwoArgFunction() {
        override fun call(
            arg1: LuaValue?,
            arg2: LuaValue
        ): LuaValue? {
            if (arg1?.isnumber() == true) {
                val player = mc.player ?: return NIL
                val targetBlocks = mutableListOf<Block>()
                if (arg2.istable()) {
                    val table = arg2.checktable()
                    val len = table.length()

                    for (i in 1..len) {
                        val value = table.get(i)
                        if (value.isstring()) {
                            val id = value.tojstring()
                            val state = BuiltInRegistries.BLOCK.get(Identifier.parse(id))

                            if (state.isPresent) {
                                targetBlocks.add(state.get().value())
                            }
                        }
                    }
                } else {
                    return NIL
                }

                val rotation = SentRotation.current(player)
                val hitResult = RaycastUtils.rayTrace(
                    mc.cameraEntity!!,
                    4.5,
                    rotation.yaw,
                    rotation.pitch,
                    targetBlocks
                )
                return if (hitResult != null) {
                    LuaRaycast(hitResult)
                } else {
                    NIL
                }
            }
            return NIL
        }
    }

    private class RayCastToEntityFunction : OneArgFunction() {
        override fun call(
            arg1: LuaValue?
        ): LuaValue? {
            if (arg1?.isnumber() == true) {
                val player = mc.player ?: return NIL
                val rotation = SentRotation.current(player)
                val hitResult = RaycastUtils.findCrosshairEntity(
                    mc.cameraEntity,
                    player.eyePosition,
                    rotation.yaw,
                    rotation.pitch,
                    arg1.todouble()
                )
                return if (hitResult != null) {
                    LuaRaycast(hitResult)
                } else {
                    NIL
                }
            }
            return NIL
        }
    }

    private class GetVisibleBlocksFunction : OneArgFunction() {
        override fun call(distance: LuaValue) = visibleBlocks(null, distance)
    }

    private class GetVisibleBlocksFromIdentifierFunction : TwoArgFunction() {
        override fun call(arg: LuaValue, distance: LuaValue) =
            visibleBlocks(setOfNotNull(Identifier.tryParse(arg.checkjstring())), distance)
    }

    private class GetVisibleBlocksFromIdentifiersFunction : TwoArgFunction() {
        override fun call(arg: LuaValue, distance: LuaValue): LuaValue {
            val list = arg.checktable()
            val ids = buildSet {
                for (i in 1..list.length()) {
                    Identifier.tryParse(list.get(i).checkjstring())?.let { add(it) }
                }
            }
            return visibleBlocks(ids, distance)
        }
    }

    private class RayCastFunction : OneArgFunction() {
        override fun call(
            arg1: LuaValue?
        ): LuaValue? {
            if (arg1?.isnumber() == true) {
                val player = mc.player ?: return NIL
                val rotation = SentRotation.current(player)
                val hitResult = RaycastUtils.findCrosshairTarget(
                    mc.cameraEntity,
                    player.eyePosition,
                    rotation.yaw,
                    rotation.pitch,
                    arg1.todouble(),
                    arg1.todouble()
                )
                return if (hitResult != null) {
                    LuaRaycast(hitResult)
                } else {
                    NIL
                }
            }
            return NIL
        }
    }

    private class AddChatMessageFunction : OneArgFunction() {
        override fun call(message: LuaValue): LuaValue {
            if (message.isstring()) {
                mc.execute {
                    mc.player?.sendSystemMessage(Component.literal(message.tojstring()))
                }
                return TRUE
            }
            else if (message is LuaComponent) {
                mc.execute {
                    mc.player?.sendSystemMessage(message.component)
                }
                return TRUE
            }
            else if (message is LuaComponentBuilder) {
                mc.execute {
                    mc.player?.sendSystemMessage(message.buildComponent())
                }
                return TRUE
            }
            return FALSE
        }
    }

    private class SendCommandFunction : OneArgFunction() {
        override fun call(message: LuaValue): LuaValue {
            val msg = message.tojstring()
            if (msg.isEmpty()) return FALSE

            val mc = Minecraft.getInstance()

            mc.execute {
                val player = mc.player ?: return@execute
                val connection = player.connection

                if (msg.startsWith("/")) {
                    val commandLine = msg.substring(1) // Текст команды без "/"
                    connection.sendCommand(commandLine)
                } else {
                    // Обычное сообщение в чат
                    connection.sendChat(msg)
                }
            }

            return TRUE
        }
    }

    private class SendChatMessageFunction : OneArgFunction() {
        override fun call(message: LuaValue): LuaValue {
            if (message.isstring()) {
                mc.execute {
                    mc.connection?.sendChat(message.tojstring())
                }
                return TRUE
            }
            return FALSE
        }
    }

    private class SetPlayerSilentRotationFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (args.isnumber(1) && args.isnumber(2)) {
                val player = mc.player
                if (player != null) {
                    val target = RotationTarget.server(args.checkdouble(1), args.checkdouble(2))


                    val movementCorrection = args.optboolean(3, true)
                    var silentMovementCorrection = false
                    if (movementCorrection) {
                        silentMovementCorrection = args.optboolean(4, false)
                    }

                    var priority = args.optint(5, 1)

                    RotationManager.rotateTo(target.yaw, target.pitch, 1, priority, movementCorrection, silentMovementCorrection)
                    return TRUE
                }
                return FALSE
            }
            return NIL
        }
    }

    private class SetPlayerRotationFunction : TwoArgFunction() {
        override fun call(arg1: LuaValue, arg2: LuaValue): LuaValue {
            if (arg1.isnumber() && arg2.isnumber()) {
                val player = mc.player
                if (player != null && mc.gui.screen() == null) {
                    val target = RotationTarget.camera(arg1.tofloat(), arg2.tofloat())
                    player.yRot = target.yaw
                    player.xRot = target.pitch
                    return TRUE
                }
                return FALSE
            }
            return NIL
        }
    }

    private class GetPlayerSilentRotationFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val player = mc.player;
            return if (player != null) {
                val table = tableOf()
                val rotation = SentRotation.current(player)
                table.set("yaw", valueOf(rotation.yaw.toDouble()))
                table.set("pitch", valueOf(rotation.pitch.toDouble()))
                table
            } else {
                NIL
            }
        }
    }


    private class GetPlayerRotationFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val player = mc.player;
            return if (player != null) {
                val table = tableOf()
                table.set("yaw", valueOf(player.yRot.toDouble()))
                table.set("pitch", valueOf(player.xRot.toDouble()))
                table
            } else {
                NIL
            }
        }
    }

    private class GetPlayerPosFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val player = mc.player
            return if (player != null) {
                LuaVector3d(player.getPosition(1f))
            } else {
                NIL
            }
        }
    }

    private class GetPlayerNameFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            return valueOf(mc.player?.name?.string ?: "Unknown")
        }
    }
    private class IsPlayerSneakingFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            return valueOf(mc.player?.isShiftKeyDown ?: false)
        }
    }

    private class IsPlayerSprintingFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            return valueOf(mc.player?.isSprinting ?: false)
        }
    }

    private class IsPlayerOnGroundFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            return valueOf(mc.player?.onGround() ?: false)
        }
    }

    private class GetEyePositionFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val eyePos = PlayerUtils.getEyePosition()
            val table = tableOf()
            table.set("x", valueOf(eyePos.x))
            table.set("y", valueOf(eyePos.y))
            table.set("z", valueOf(eyePos.z))
            return table
        }
    }

    private class GetLookEndPosFunction : TwoArgFunction() {
        override fun call(arg1: LuaValue?, arg2: LuaValue?): LuaValue {
            return if (arg1?.istable() == true && arg2?.isnumber() == true) {
                // Если передан target и distance
                val targetX = arg1.get("x").optdouble(0.0)
                val targetY = arg1.get("y").optdouble(0.0)
                val targetZ = arg1.get("z").optdouble(0.0)
                val distance = arg2.todouble()

                val target = Vec3(targetX, targetY, targetZ)
                val endPos = PlayerUtils.getLookEndPos(target, distance.toFloat())

                val table = tableOf()
                table.set("x", valueOf(endPos.x))
                table.set("y", valueOf(endPos.y))
                table.set("z", valueOf(endPos.z))
                table
            } else if (arg1?.isnumber() == true) {
                // Если передан только distance (от текущего взгляда)
                val distance = arg1.todouble()
                val endPos = PlayerUtils.getLookEndPos(distance.toFloat())

                val table = tableOf()
                table.set("x", valueOf(endPos.x))
                table.set("y", valueOf(endPos.y))
                table.set("z", valueOf(endPos.z))
                table
            } else {
                NIL
            }
        }
    }

    // Переопределяем необходимые методы LuaValue
    override fun typename(): String = "player"
    override fun tojstring(): String = "PlayerObject"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }
}

// Sample the full sphere like mining.lua. A hit is valid only after GCD rounding.
private fun visibleBlocks(ids: Set<Identifier>?, distance: LuaValue): LuaTable {
    val result = LuaTable()
    if (ids != null && ids.isEmpty()) return result
    val player = mc.player ?: return result
    val level = mc.level ?: return result
    val eye = player.eyePosition
    val reach = distance.optdouble(player.blockInteractionRange()).coerceAtMost(128.0)
    if (!reach.isFinite() || reach <= 0) return result
    val baseYaw = RotationManager.getCurrentYaw()
    val basePitch = RotationManager.getCurrentPitch()
    val anglesByPos = mutableMapOf<BlockPos, LuaTable?>()
    val step = 1.37
    val rows = kotlin.math.ceil(180 / step).toInt()
    for (row in 0..rows) {
        val target = 90f - 180f * row / rows
        val pitch = RotationManager.fixedPitch(target, basePitch)
        // Fewer rays near the poles keep the angular spacing approximately uniform.
        val circumference = 360 * kotlin.math.cos(Math.toRadians(target.toDouble()))
        val columns = kotlin.math.ceil(circumference / step).toInt().coerceAtLeast(1)
        for (column in 0 until columns) {
            // Center each interval so rounding cannot cross the +/-180 degree wrap.
            val desired = baseYaw + (360f * (column + 0.5f) / columns - 180f)
            val yaw = RotationManager.fixedYaw(desired, baseYaw)
            val hit = RaycastUtils.findCrosshairTarget(player, eye, yaw, pitch, reach, reach)
            if (hit !is BlockHitResult || hit.type != HitResult.Type.BLOCK) continue
            val pos = hit.blockPos
            if (pos !in anglesByPos) {
                val state = level.getBlockState(pos)
                val id = BuiltInRegistries.BLOCK.getKey(state.block)
                if (ids != null && id !in ids) {
                    anglesByPos[pos] = null
                    continue
                }
                val angles = LuaTable()
                anglesByPos[pos] = angles
                val block = LuaTable()
                block.set("pos", LuaBlockPos(pos))
                block.set("identifier", LuaValue.valueOf(id.toString()))
                block.set("state", LuaBlockState(state))
                block.set("angles", angles)
                result.set(result.length() + 1, block)
            }
            val angles = anglesByPos[pos] ?: continue
            val point = LuaTable()
            point.set("yaw", LuaValue.valueOf(yaw.toDouble()))
            point.set("pitch", LuaValue.valueOf(pitch.toDouble()))
            point.set("location", LuaVector3d(hit.location))
            angles.set(angles.length() + 1, point)
        }
    }
    return result
}

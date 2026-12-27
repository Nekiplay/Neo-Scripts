package com.nekiplay.neoscripts.client.features.lua.objects.world

import com.nekiplay.neoscripts.client.features.lua.objects.VisiblePoints
import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.ClientMain.mc
import com.nekiplay.neoscripts.client.features.lua.customArgs.FourArgFunction
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaBlockState
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.phys.LuaBox
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaBlockPos
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaMutableBlockPos
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.phys.LuaRaycast
import com.nekiplay.neoscripts.common.mixins.minecraft.LevelRenderStateAccessor
import com.nekiplay.neoscripts.common.mixins.minecraft.LevelRendererAccessor
import com.nekiplay.neoscripts.client.utils.RaycastUtils
import com.nekiplay.neoscripts.client.sugar.isBlock
import com.nekiplay.neoscripts.client.sugar.isBlockPos
import com.nekiplay.neoscripts.client.sugar.isBox
import com.nekiplay.neoscripts.client.sugar.isEntity
import com.nekiplay.neoscripts.client.sugar.isEntityType
import com.nekiplay.neoscripts.client.sugar.isVector
import com.nekiplay.neoscripts.client.sugar.toBlock
import com.nekiplay.neoscripts.client.sugar.toBlockPos
import com.nekiplay.neoscripts.client.sugar.toBox
import com.nekiplay.neoscripts.client.sugar.toEntity
import com.nekiplay.neoscripts.client.sugar.toEntityType
import com.nekiplay.neoscripts.client.sugar.toVector
import com.nekiplay.neoscripts.client.utils.RotationUtils
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.LightLayer
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.ThreeArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import org.luaj.vm2.lib.jse.JavaInstance
import java.util.ArrayList
import kotlin.collections.forEachIndexed

class WorldObject : LuaValue() {
    override fun call(): LuaValue {
        return this
    }

    companion object {
        // --- Статические хелперы парсинга ---

        // Precomputed dynamic keys
        private val javaClassKey = LuaValue.valueOf("javaClass")
        private val classKey = LuaValue.valueOf("class")

        private fun parseBlockPos(arg1: LuaValue?, arg2: LuaValue?, arg3: LuaValue?): BlockPos? {
            if (arg1?.isnumber() == true && arg2?.isnumber() == true && arg3?.isnumber() == true) {
                return BlockPos(arg1.toint(), arg2.toint(), arg3.toint())
            }
            return when {
                arg1 is LuaMutableBlockPos -> arg1.pos
                arg1 != null && arg1.isBlockPos() -> arg1.toBlockPos()
                arg1?.istable() == true -> {
                    val x = arg1.get("x").toint()
                    val y = arg1.get("y").toint()
                    val z = arg1.get("z").toint()
                    BlockPos(x, y, z)
                }
                else -> null
            }
        }

        private fun parseVec3(arg1: LuaValue?, arg2: LuaValue?, arg3: LuaValue?): Pair<Vec3?, Int> {
            return when {
                arg1 != null && arg1.isVector() -> Pair(arg1.toVector(), 1)
                arg1?.isnumber() == true && arg2?.isnumber() == true && arg3?.isnumber() == true -> {
                    Pair(Vec3(arg1.todouble(), arg2.todouble(), arg3.todouble()), 3)
                }
                arg1?.istable() == true -> {
                    val xVal = arg1.get("x")
                    val yVal = arg1.get("y")
                    val zVal = arg1.get("z")
                    if (xVal.isnumber() && yVal.isnumber() && zVal.isnumber()) {
                        Pair(Vec3(xVal.todouble(), yVal.todouble(), zVal.todouble()), 1)
                    } else {
                        Pair(null, 0)
                    }
                }
                else -> Pair(null, 0)
            }
        }

        private fun parseBlockPosWithBlockState(
            arg1: LuaValue?, arg2: LuaValue?, arg3: LuaValue?, arg4: LuaValue?
        ): Pair<BlockPos, BlockState>? {
            return when {
                arg1 != null && arg1.isBlockPos() -> {
                    val pos = arg1.toBlockPos()
                    val state = parseBlockState(arg2)
                    if (pos != null && state != null) pos to state else null
                }
                arg1?.isnumber() == true && arg2?.isnumber() == true && arg3?.isnumber() == true -> {
                    val pos = BlockPos(arg1.toint(), arg2.toint(), arg3.toint())
                    val state = parseBlockState(arg4)
                    if (state != null) pos to state else null
                }
                else -> null
            }
        }

        private fun parseBlockState(arg: LuaValue?): BlockState? {
            return if (arg != null && arg.isBlock()) arg.toBlock() else null
        }

        private fun resolveEntityType(arg: LuaValue?): EntityType<*>? {
            return when {
                arg?.isstring() == true -> try {
                    val holder = BuiltInRegistries.ENTITY_TYPE.get(Identifier.parse(arg.tojstring()))
                    if (holder.isPresent) holder.get().value() else null
                } catch (e: Exception) {
                    null
                }
                else -> arg?.toEntityType()
            }
        }
    }

    override fun get(key: LuaValue): LuaValue {
        return when {
            key == javaClassKey || key == classKey -> JavaInstance(mc.level)
            key.type() == LuaValue.TSTRING -> functions[key] ?: NIL
            else -> NIL
        }
    }

    private val functions: Map<LuaValue, LuaValue> by lazy {
        buildMap {
            put(LuaValue.valueOf("getRotation"), GetRotationFunction())
            put(LuaValue.valueOf("getBlock"), GetBlockFunction())
            put(LuaValue.valueOf("getBlockState"), GetBlockFunction())
            put(LuaValue.valueOf("getLight"), GetLightFunction())
            put(LuaValue.valueOf("getBrightness"), GetLightFunction())
            put(LuaValue.valueOf("getLightSky"), GetLightSkyFunction())
            put(LuaValue.valueOf("getBrightnessSky"), GetLightSkyFunction())
            put(LuaValue.valueOf("getDimension"), GetDimension())
            put(LuaValue.valueOf("setBlock"), SetBlockFunction())
            put(LuaValue.valueOf("isBlockLoaded"), IsBlockLoadedFunction())
            put(LuaValue.valueOf("getEntities"), GetEntitiesFunction())
            put(LuaValue.valueOf("getLivingEntities"), GetLivingEntitiesFunction())
            put(LuaValue.valueOf("getNearestPlayerOrMob"), NearestPlayerOrMob())
            put(LuaValue.valueOf("getArmorStandEntities"), GetArmorStandEntitiesFunction())
            put(LuaValue.valueOf("getEntitiesInBox"), GetEntitiesInBoxFunction())
            put(LuaValue.valueOf("getArmorStandEntitiesInBox"), GetArmorStandEntitiesInBoxFunction())
            put(LuaValue.valueOf("getEntityById"), GetEntityByIdFunction())
            put(LuaValue.valueOf("getCollisionBoxes"), GetCollisionBoxesFunction())
            put(LuaValue.valueOf("getOutlineBoxes"), GetOutlineBoxesFunction())
            put(LuaValue.valueOf("getBlocksInBox"), GetBlocksInBoxFunction())
            put(LuaValue.valueOf("getBlocksFromList"), GetBlocksFromListFunction())
            put(LuaValue.valueOf("raycastVisiblePoints"), VisiblePoints(firstOnly = false))
            put(LuaValue.valueOf("raycastFirstVisiblePoint"), VisiblePoints(firstOnly = true))
            put(LuaValue.valueOf("raycast"), RaycastFunction())
            put(LuaValue.valueOf("raycastFromRotation"), RaycastFromRotationFunction())
            put(LuaValue.valueOf("raycastToBlocksFromId"), RaycastToBlocksFunction())
            put(LuaValue.valueOf("raycastToBlocksFromIdentifier"), RaycastToBlocksFromIdentifierFunction())
            put(LuaValue.valueOf("getBreakingBlocksInfo"), GetBreakingBlocksInfo())
            put(LuaValue.valueOf("playSound"), PlaySoundFunction())
            put(LuaValue.valueOf("spawnEntity"), SpawnEntityFunction())
            put(LuaValue.valueOf("removeEntity"), RemoveEntityFunction())
            put(LuaValue.valueOf("despawn"), RemoveEntityFunction())
        }
    }

    private class GetBlocksInBoxFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val level = mc.level ?: return NIL

            val minPos: BlockPos
            val maxPos: BlockPos

            val arg1 = args.arg(1)

            // Вариант 1: world.getBlocksInBox(luaBox)
            if (arg1.isBox()) {
                val aabb = arg1.toBox() ?: return NIL
                minPos = BlockPos(
                    Math.floor(aabb.minX).toInt(),
                    Math.floor(aabb.minY).toInt(),
                    Math.floor(aabb.minZ).toInt()
                )
                maxPos = BlockPos(
                    Math.floor(aabb.maxX).toInt(),
                    Math.floor(aabb.maxY).toInt(),
                    Math.floor(aabb.maxZ).toInt()
                )
            }
            // Вариант 2: world.getBlocksInBox(pos1, pos2)
            else {
                val p1 = parseBlockPos(args.arg(1), null, null)
                val p2 = parseBlockPos(args.arg(2), null, null)

                if (p1 == null || p2 == null) {
                    return error("Invalid arguments: expected (LuaBox) or (BlockPos, BlockPos)")
                }

                minPos = BlockPos(minOf(p1.x, p2.x), minOf(p1.y, p2.y), minOf(p1.z, p2.z))
                maxPos = BlockPos(maxOf(p1.x, p2.x), maxOf(p1.y, p2.y), maxOf(p1.z, p2.z))
            }

            val resultTable = tableOf()
            var index = 1

            // Итерируемся по области
            for (pos in BlockPos.betweenClosed(minPos, maxPos)) {
                // Важно: проверяем, загружен ли чанк
                if (level.hasChunkAt(pos)) {
                    val state = level.getBlockState(pos)

                    val entry = tableOf()
                    entry.set("pos", LuaBlockPos(pos.immutable()))
                    entry.set("state", LuaBlockState(state))

                    resultTable.set(index++, entry)
                }
            }

            return resultTable
        }
    }

    private class GetBlocksFromListFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val level = mc.level ?: return NIL
            if (arg?.istable() != true) return NIL

            val resultTable = tableOf()
            var index = 1
            val len = arg.length()
            val pos = BlockPos.MutableBlockPos()

            for (i in 1..len) {
                val entry = arg.get(i)
                if (!entry.istable()) continue

                val ex = entry.get(1)
                val ey = entry.get(2)
                val ez = entry.get(3)

                if (ex.isnumber() && ey.isnumber() && ez.isnumber()) {
                    pos.set(ex.toint(), ey.toint(), ez.toint())
                } else {
                    val nx = entry.get("x")
                    val ny = entry.get("y")
                    val nz = entry.get("z")
                    if (!nx.isnumber() || !ny.isnumber() || !nz.isnumber()) continue
                    pos.set(nx.toint(), ny.toint(), nz.toint())
                }

                if (level.hasChunkAt(pos)) {
                    val state = level.getBlockState(pos)
                    val row = tableOf()
                    row.set("pos", LuaBlockPos(pos.immutable()))
                    row.set("state", LuaBlockState(state))
                    resultTable.set(index++, row)
                }
            }

            return resultTable
        }
    }

    private class GetDimension : ZeroArgFunction() {
        override fun call(): LuaValue {
            val level = mc.level;

            if (level != null) {
                // Получаем ключ измерения (ResourceKey<Level>)
                val dimensionKey = level.dimension();

                // Получаем уникальный текстовый идентификатор (ResourceLocation), например, "minecraft:overworld"
                val dimensionLocation = dimensionKey.identifier();
                val dimensionString = dimensionLocation.toString();
                return valueOf(dimensionString)
            }
            return NIL
        }
    }

    private class GetBreakingBlocksInfo : ZeroArgFunction() {
        override fun call(): LuaValue {
            val accessed = mc.levelRenderer as LevelRendererAccessor
            var index = 1
            val list = tableOf()
            val renderState = accessed.`neoscripts$getLevelRenderState`() as LevelRenderStateAccessor
            renderState.`neoscripts$getBlockBreakingRenderStates`().forEach {
                val tableInfo = tableOf()
                tableInfo.set("progress", valueOf(it.progress))
                tableInfo.set("blockpos", LuaBlockPos(it.blockPos))
                list.set(index, tableInfo)
                index++
            }
            return list
        }
    }

    private class GetOutlineBoxesFunction : FourArgFunction() {
        override fun invoke(arg1: LuaValue?, arg2: LuaValue?, arg3: LuaValue?, arg4: LuaValue?): LuaValue {
            val level: ClientLevel = mc.level ?: return error("No world loaded")

            val (blockPos, blockState) = parseBlockPosWithBlockState(arg1, arg2, arg3, arg4)
                ?: return error("Invalid arguments: expected BlockPos + BlockState or x, y, z + BlockState")

            val shape = try {
                blockState.getShape(level, blockPos)
            } catch (e: Exception) {
                return error("Error getting shape: ${e.message}")
            }

            if (shape.isEmpty) {
                return tableOf()
            }

            val result = tableOf()
            var index = 1
            shape.toAabbs().forEach { voxel ->
                result.set(index, LuaBox(voxel))
                index++
            }

            return result
        }
    }

    private class GetCollisionBoxesFunction : FourArgFunction() {
        override fun invoke(arg1: LuaValue?, arg2: LuaValue?, arg3: LuaValue?, arg4: LuaValue?): LuaValue {
            val level: ClientLevel = mc.level ?: return error("No world loaded")

            val (blockPos, blockState) = parseBlockPosWithBlockState(arg1, arg2, arg3, arg4)
                ?: return error("Invalid arguments: expected BlockPos + BlockState or x, y, z + BlockState")

            val collisionShape = try {
                blockState.getCollisionShape(level, blockPos)
            } catch (e: Exception) {
                return error("Error getting collision shape: ${e.message}")
            }

            // Если shape пустой, возвращаем пустую таблицу
            if (collisionShape.isEmpty) {
                return tableOf()
            }

            // Конвертируем VoxelShape в Lua таблицу с bounding boxes
            val result = tableOf()

            var index = 1
            collisionShape.toAabbs().forEach { voxel ->
                result.set(index, LuaBox(voxel))
                index++
            }

            return result
        }
    }

    private class RaycastFromRotationFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            if (arg == null || !arg.istable()) return NIL

            val startX = arg.get("startX").optdouble(0.0)
            val startY = arg.get("startY").optdouble(0.0)
            val startZ = arg.get("startZ").optdouble(0.0)
            val yaw = arg.get("yaw").optdouble(0.0).toFloat()
            val pitch = arg.get("pitch").optdouble(0.0).toFloat()
            val range = arg.get("range").optdouble(0.0)

            val includeFluid = arg.get("include_fluid").optboolean(false)
            val includeEntity = arg.get("include_entity").optboolean(false)

            val player = mc.player ?: return NIL
            val level = mc.level ?: return NIL

            val startVec = Vec3(startX, startY, startZ)

            // 1. Вычисляем вектор направления из вращения (Rotation to Vector)
            val f = Math.cos(-yaw * 0.017453292 - Math.PI).toFloat()
            val f1 = Math.sin(-yaw * 0.017453292 - Math.PI).toFloat()
            val f2 = -Math.cos(-pitch * 0.017453292).toFloat()
            val f3 = Math.sin(-pitch * 0.017453292).toFloat()
            val dirVec = Vec3((f1 * f2).toDouble(), f3.toDouble(), (f * f2).toDouble())

            // 2. Вычисляем конечную точку луча
            val endVec = startVec.add(dirVec.scale(range))

            var hitResult: HitResult? = null

            if (includeEntity) {
                hitResult = RaycastUtils.findCrosshairTarget(player, startVec, yaw, pitch, range, range)
            } else {
                val fluidMode = if (includeFluid) ClipContext.Fluid.ANY else ClipContext.Fluid.NONE
                val context = ClipContext(
                    startVec,
                    endVec,
                    ClipContext.Block.OUTLINE,
                    fluidMode,
                    player
                )
                hitResult = level.clip(context)
            }

            return if (hitResult != null && hitResult.type != HitResult.Type.MISS) {
                LuaRaycast(hitResult)
            } else {
                NIL
            }
        }
    }

    private class RaycastFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            return if (arg?.istable() == true) {
                val startX = arg.get("startX").optdouble(0.0)
                val startY = arg.get("startY").optdouble(0.0)
                val startZ = arg.get("startZ").optdouble(0.0)
                val endX = arg.get("endX").optdouble(0.0)
                val endY = arg.get("endY").optdouble(0.0)
                val endZ = arg.get("endZ").optdouble(0.0)

                val include_fluid = arg.get("include_fluid").optboolean(false)
                val include_entity = arg.get("include_entity").optboolean(false)

                val startVec = Vec3(startX, startY, startZ)
                val endVec = Vec3(endX, endY, endZ)

                val player = mc?.player;

                if (player != null) {

                    var context = ClipContext(
                        startVec,
                        endVec,
                        ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE,
                        player
                    )

                    if (include_fluid) {
                        context = ClipContext(
                            startVec,
                            endVec,
                            ClipContext.Block.OUTLINE,
                            ClipContext.Fluid.ANY,
                            player
                        )
                    }

                    var hitResult: HitResult? = null

                    hitResult = if (!include_entity) {
                        mc?.level?.clip(context)
                    } else {
                        RaycastUtils.fastRayTrace(mc?.player!!, startVec, endVec, ArrayList())
                    }

                    if (include_entity) {
                        val sub = endVec.subtract(startVec)
                        val distance = sub.x * sub.x * sub.y * sub.y * sub.z * sub.z
                        return LuaRaycast(RaycastUtils.findCrosshairTarget(mc?.player!!, startVec, endVec, distance, distance))
                    }

                    return if (hitResult != null) {
                        LuaRaycast(hitResult)
                    } else {
                        NIL
                    }
                }
                else {
                    NIL
                }
            } else {
                NIL
            }
        }
    }

    private class RaycastToBlocksFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            return if (arg?.istable() == true) {
                val startX = arg.get("startX").optdouble(0.0)
                val startY = arg.get("startY").optdouble(0.0)
                val startZ = arg.get("startZ").optdouble(0.0)
                val endX = arg.get("endX").optdouble(0.0)
                val endY = arg.get("endY").optdouble(0.0)
                val endZ = arg.get("endZ").optdouble(0.0)

                val startVec = Vec3(startX, startY, startZ)
                val endVec = Vec3(endX, endY, endZ)

                // Получаем список блоков для проверки (если указаны)
                val blocksTable = arg.get("blocks")
                val targetBlocks = mutableListOf<Block>()
                if (blocksTable.istable()) {
                    val len = blocksTable.length() // или lua_len(arg2)
                    for (i in 1..len) {
                        val value = blocksTable.get(i)
                        if (value.isint()) {
                            val id = value.toint()
                            val state = Block.stateById(id)

                            if (state != null) {
                                targetBlocks.add(state.block)
                            } else {
                                ClientMain.LOGGER?.warn("No block found for ID: $id")
                            }
                        }
                    }
                } else {
                }

                val hitResult = RaycastUtils.rayTraceToBlocks(startVec, endVec, targetBlocks)
                return if (hitResult != null) {
                    LuaRaycast(hitResult)
                } else {
                    NIL
                }
            } else {
                NIL
            }
        }
    }

    private class RaycastToBlocksFromIdentifierFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            return if (arg?.istable() == true) {
                val startX = arg.get("startX").optdouble(0.0)
                val startY = arg.get("startY").optdouble(0.0)
                val startZ = arg.get("startZ").optdouble(0.0)
                val endX = arg.get("endX").optdouble(0.0)
                val endY = arg.get("endY").optdouble(0.0)
                val endZ = arg.get("endZ").optdouble(0.0)

                val startVec = Vec3(startX, startY, startZ)
                val endVec = Vec3(endX, endY, endZ)

                // Получаем список блоков для проверки (если указаны)
                val blocksTable = arg.get("blocks")
                val targetBlocks = mutableListOf<Block>()
                if (blocksTable.istable()) {
                    val len = blocksTable.length() // или lua_len(arg2)
                    for (i in 1..len) {
                        val value = blocksTable.get(i)
                        if (value.isint()) {
                            val id = value.tojstring()
                            val state = BuiltInRegistries.BLOCK.get(Identifier.parse(id))

                            if (state.isPresent) {
                                targetBlocks.add(state.get().value())
                            } else {
                                ClientMain.LOGGER?.warn("No block found for ID: $id")
                            }
                        }
                    }
                } else {
                }

                val hitResult = RaycastUtils.rayTraceToBlocks(startVec, endVec, targetBlocks)
                return if (hitResult != null) {
                    LuaRaycast(hitResult)
                } else {
                    NIL
                }
            } else {
                NIL
            }
        }
    }

    private class GetRotationFunction : ThreeArgFunction() {
        override fun call(
            arg1: LuaValue?,
            arg2: LuaValue?,
            arg3: LuaValue?
        ): LuaValue? {
            return if (arg1?.isnumber() == true && arg2?.isnumber() == true && arg3?.isnumber() == true) {
                val yaw = RotationUtils.getYaw(Vec3(arg1.todouble(), arg2.todouble(), arg3.todouble()))
                val pitch = RotationUtils.getPitch(Vec3(arg1.todouble(), arg2.todouble(), arg3.todouble()))
                val table = tableOf()
                table.set("yaw", valueOf(yaw))
                table.set("pitch", valueOf(pitch))
                table
            }
            else if (arg1 != null && arg1.isBlockPos()) {
                val pos = arg1.toBlockPos()

                val yaw = RotationUtils.getYaw(Vec3(pos!!.x.toDouble(), pos.y.toDouble(), pos.z.toDouble()))
                val pitch = RotationUtils.getPitch(Vec3(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble()))
                val table = tableOf()
                table.set("yaw", valueOf(yaw))
                table.set("pitch", valueOf(pitch))
                table
            }
            else {
                NIL
            }
        }
    }

    private class SetBlockFunction : FourArgFunction() {
        override fun invoke(
            arg1: LuaValue?,
            arg2: LuaValue?,
            arg3: LuaValue?,
            arg4: LuaValue?
        ): LuaValue? {
            if (arg1?.isnumber() == true && arg2?.isnumber() == true && arg3?.isnumber() == true && arg4?.isnumber() == true) {
                val blockPos = BlockPos(arg1.toint(), arg2.toint(), arg3.toint())
                val blockId = arg4.toint()
                val blockState = Block.stateById(blockId)

                mc.level?.setBlockAndUpdate(blockPos, blockState)
                mc.level?.updateNeighborsAt(blockPos, blockState.block)
                return TRUE
            }
            else if (arg1?.isnumber() == true && arg2?.isnumber() == true && arg3?.isnumber() == true && arg4 != null && arg4.isBlock()) {
                val blockPos = BlockPos(arg1.toint(), arg2.toint(), arg3.toint())
                val blockState = arg4.toBlock() ?: return NIL

                mc.level?.setBlockAndUpdate(blockPos, blockState)
                mc.level?.updateNeighborsAt(blockPos, blockState.block)
                return TRUE
            }
            else if (arg1?.istable() ?: false) {
                val x: Int = if (arg1.get("x").isnumber()) arg1.get("x").toint() else 0
                val y: Int = if (arg1.get("y").isnumber()) arg1.get("y").toint() else 0
                val z: Int = if (arg1.get("z").isnumber()) arg1.get("z").toint() else 0
                val id: Int = if (arg1.get("id").isnumber()) arg1.get("id").toint() else 0

                val blockPos = BlockPos(x, y, z)
                val blockState = Block.stateById(id)

                mc.level?.setBlockAndUpdate(blockPos, blockState)
                mc.level?.updateNeighborsAt(blockPos, blockState.block)
                return TRUE
            }
            else if (arg1 != null && arg1.isBlockPos()) {
                val pos = arg1.toBlockPos() ?: return NIL
                val blockId = arg2?.optint(1) ?: 1
                val blockState = Block.stateById(blockId)
                mc.level?.setBlockAndUpdate(pos, blockState)
                mc.level?.updateNeighborsAt(pos, blockState.block)
            }
            else if (arg1 != null && arg1.isBlockPos() && arg2 != null && arg2.isBlock()) {
                val pos = arg1.toBlockPos() ?: return NIL
                val state = arg2.toBlock() ?: return NIL
                mc.level?.setBlockAndUpdate(pos, state)
                mc.level?.updateNeighborsAt(pos, state.block)
            }
            return NIL
        }
    }

    private class GetBlockFunction : ThreeArgFunction() {
        override fun call(
            arg1: LuaValue?,
            arg2: LuaValue?,
            arg3: LuaValue?
        ): LuaValue? {
            val blockPos = parseBlockPos(arg1, arg2, arg3)
            if (blockPos != null) {
                val state = mc.level?.getBlockState(blockPos)
                if (state != null) {
                    return LuaBlockState(state);
                }
            }
            return NIL
        }
    }

    private class GetLightFunction : ThreeArgFunction() {
        override fun call(
            arg1: LuaValue?,
            arg2: LuaValue?,
            arg3: LuaValue?
        ): LuaValue? {
            val blockPos = parseBlockPos(arg1, arg2, arg3)
            if (blockPos != null) {
                val lighth = mc.level?.getBrightness(LightLayer.BLOCK, blockPos)
                if (lighth != null) {
                    return valueOf(lighth)
                }
            }
            return NIL
        }
    }

    private class GetLightSkyFunction : ThreeArgFunction() {
        override fun call(
            arg1: LuaValue?,
            arg2: LuaValue?,
            arg3: LuaValue?
        ): LuaValue? {
            val blockPos = parseBlockPos(arg1, arg2, arg3)
            if (blockPos != null) {
                val lighth = mc.level?.getBrightness(LightLayer.SKY, blockPos)
                if (lighth != null) {
                    return valueOf(lighth)
                }
            }
            return NIL
        }
    }

    private class IsBlockLoadedFunction : ThreeArgFunction() {
        override fun call(
            arg1: LuaValue?,
            arg2: LuaValue?,
            arg3: LuaValue?
        ): LuaValue? {
            val blockPos = parseBlockPos(arg1, arg2, arg3)
            if (blockPos != null) {
                return valueOf(mc.level?.isLoaded(blockPos) ?: false);
            }
            return NIL
        }
    }

    private class GetEntitiesFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val entitiesTable = tableOf()

            mc.level?.entitiesForRendering()?.forEachIndexed { index, entity ->
                entitiesTable.set(index + 1, LuaEntity(entity))
            }

            return entitiesTable
        }
    }

    private class GetArmorStandEntitiesInBoxFunction() : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            val box = if (arg.isBox()) arg.toBox() else null
            val entitiesTable = tableOf()
            if (box != null) {
                var index = 0
                mc.level?.getEntitiesOfClass(ArmorStand::class.java, box)?.forEach { entity ->
                    entitiesTable.set(index + 1, LuaEntity(entity))
                    index++
                }
                return entitiesTable
            }
            return entitiesTable
        }
    }

    private class GetEntitiesInBoxFunction() : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            val box = if (arg.isBox()) arg.toBox() else null
            val entitiesTable = tableOf()
            if (box != null) {

                var index = 1
                mc.level?.getEntitiesOfClass(Entity::class.java, box)?.forEach { entity ->
                    entitiesTable.set(index, LuaEntity(entity))
                    index++
                }
                return entitiesTable
            }
            return entitiesTable
        }
    }

    private class GetArmorStandEntitiesFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val entitiesTable = tableOf()

            var index = 1
            mc.level?.entitiesForRendering()?.forEach { entity ->
                if (entity is ArmorStand) {
                    entitiesTable.set(index, LuaEntity(entity))
                    index++
                }
            }

            return entitiesTable
        }
    }

    private class NearestPlayerOrMob : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val self = mc.player ?: return NIL
            val level = mc.level ?: return NIL
            var nearest: Entity? = null
            var best = Double.POSITIVE_INFINITY
            for (entity in level.entitiesForRendering()) {
                if (entity !is Player && entity !is Mob) continue
                if (entity === self || entity.uuid == self.uuid || !entity.isAlive || entity.isRemoved) continue
                val distance = self.distanceToSqr(entity)
                if (distance < best) {
                    nearest = entity
                    best = distance
                }
            }
            return varargsOf(LuaEntity(nearest ?: return NIL), valueOf(kotlin.math.sqrt(best)))
        }
    }

    private class GetLivingEntitiesFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val entitiesTable = tableOf()

            var index = 1
            mc.level?.entitiesForRendering()?.forEach { entity ->
                if (entity is LivingEntity) {
                    entitiesTable.set(index, LuaEntity(entity))
                    index++
                }
            }

            return entitiesTable
        }
    }

    private class GetEntityByIdFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            return if (arg?.isnumber() == true) {
                val entityId = arg.toint()
                val entity = mc?.level?.getEntity(entityId)
                if (entity != null) {
                    LuaEntity(entity)
                }
                else {
                    NIL
                }
            } else {
                NIL
            }
        }
    }

    override fun typename(): String = "world"
    override fun tojstring(): String = "WorldObject"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }

    private class PlaySoundFunction : VarArgFunction() {
        override fun invoke(args: Varargs?): Varargs? {
            val level = mc?.level ?: return NIL

            // Получаем первые 3 аргумента для попытки парсинга вектора
            val a1 = args?.arg(1)
            val a2 = args?.arg(2)
            val a3 = args?.arg(3)

            val (position, offset) = parseVec3(a1, a2, a3)

            if (position == null) {
                return NIL
            }

            val nextArgIndex = 1 + offset

            val soundId = args?.arg(nextArgIndex)?.tojstring() ?: return NIL

            val volume = args.arg(nextArgIndex + 1)?.optdouble(1.0) ?: 1.0
            val pitch = args.arg(nextArgIndex + 2)?.optdouble(1.0) ?: 1.0

            val finalVolume = (volume / 100.0).toFloat().coerceIn(0f, 1f)

            val soundEvent = try {
                val resourceLocation = Identifier.parse(soundId)
                SoundEvent.createVariableRangeEvent(resourceLocation)
            } catch (e: Exception) {
                return NIL
            }

            val player = mc.player ?: return NIL


            level.playSeededSound(
                player,
                position.x,
                position.y,
                position.z,
                soundEvent,
                SoundSource.MASTER,
                finalVolume,
                pitch.toFloat(),
                1
            )

            return TRUE
        }
    }

    /**
     * world.spawnEntity(type, x, y, z [, yaw, pitch])
     * Аналог серверного: type — строка "minecraft:sheep", готовый LuaEntity
     * (будет заспавнен именно этот инстанс) или EntityType.
     * Возвращает заспавненную LuaEntity или NIL.
     */
    private class SpawnEntityFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val lvl = mc.level ?: return NIL

            // Готовый инстанс сущности (LuaEntity или сырой Entity) — спавним его же
            val preCreated = if (args.arg(1).isEntity()) args.arg(1).toEntity() else null

            val entity = preCreated ?: run {
                val type = resolveEntityType(args.arg(1))
                    ?: return error("Unknown entity type: expected identifier string or EntityType")
                type.create(lvl, EntitySpawnReason.COMMAND)
            } ?: return NIL

            val (posVec, offset) = parseVec3(args.arg(2), args.arg(3), args.arg(4))
                .let { if (it.second > 0) it else Pair<Vec3?, Int>(null, 0) }
            if (posVec == null) {
                return error("Invalid position: expected x, y, z numbers or vector")
            }

            val nextArgIndex = 2 + offset
            val yaw = args.arg(nextArgIndex)?.optdouble(0.0) ?: 0.0
            val pitch = args.arg(nextArgIndex + 1)?.optdouble(0.0) ?: 0.0

            entity.snapTo(posVec.x, posVec.y, posVec.z, yaw.toFloat(), pitch.toFloat())
            lvl.addFreshEntity(entity)

            return LuaEntity(entity)
        }
    }

    /**
     * world.removeEntity(entity|entityId) / world.despawn(entity)
     * Удаляет сущность с клиента (без дропа лута).
     */
    private class RemoveEntityFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val lvl = mc.level ?: return NIL
            val entity = when {
                arg?.isnumber() == true -> lvl.getEntity(arg.toint())
                arg != null && arg.isEntity() -> arg.toEntity()
                else -> null
            } ?: return FALSE
            if (!entity.isAlive) return FALSE
            entity.discard()
            return TRUE
        }
    }
}
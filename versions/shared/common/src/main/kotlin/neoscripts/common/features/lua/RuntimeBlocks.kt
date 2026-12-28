package com.nekiplay.neoscripts.common.features.lua

import net.minecraft.core.BlockPos
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.StairBlock
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
// #if MC_26_4
//| import net.minecraft.world.level.block.sounds.BlockSoundSets
// #else
import net.minecraft.world.level.block.SoundType
// #endif
import org.luaj.vm2.LuaTable
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraft.world.level.storage.loot.LootParams
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes

/** The slot is persisted in the chunk palette. Never allocate by join or declaration order. */
object RuntimeBlocks {
    const val COUNT = 256
    fun carrier(index: Int, stairs: Boolean = false) =
        Identifier.parse(if (stairs) "neoscripts:runtime_stairs_$index" else "neoscripts:runtime_block_$index")
    private val stairsBlocks = mutableListOf<Block>()
    private val blocks = mutableListOf<Block>()
    val fields = setOf("slot", "facing", "stairs", "hardness", "collision", "noCollision", "resistance", "friction",
        "sound", "instabreak", "shape", "hitbox", "collisionShape", "speedFactor", "jumpFactor")
    data class Settings(val index: Int, val model: Identifier, val hardness: Float, val collision: Boolean,
                        // #if MC_26_4
                        //| val resistance: Float, val friction: Float, val sound: net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.sounds.BlockSoundSet>,
                        // #else
                        val resistance: Float, val friction: Float, val sound: SoundType,
                        // #endif
                        val shape: VoxelShape, val collisionShape: VoxelShape, val speed: Float, val jump: Float,
                        val facing: Placement, val stairs: Boolean) {
        internal val geometry = OrientedShapes(facing, shape, collisionShape)
    }

    fun parse(t: LuaTable, stairMethod: Boolean = false): Settings {
        val stairs = stairMethod || t.get("stairs").optboolean(false)
        val facing = Placement.parse(t.get("facing").optjstring("fixed"))
        if (stairs) {
            require(facing == Placement.FIXED && listOf("shape", "hitbox", "collisionShape").all { t.get(it).isnil() }) {
                "Stairs determine facing, hitbox and collision from placement and neighbors"
            }
        }
        val index = t.get("slot").checkint()
        require(index in 0 until COUNT && t.get("slot").isint()) { "Expected block slot 0..255" }
        fun number(key: String, default: Double, max: Float): Float {
            val value = t.get(key).optdouble(default).toFloat()
            require(value in 0f..max || (key == "hardness" && value == -1f)) { "Invalid block $key" }
            return value
        }
        val hardness = if (t.get("instabreak").optboolean(false)) 0f else number("hardness", 1.5, Float.MAX_VALUE)
        val model = Identifier.parse(t.get("model").optjstring("minecraft:block/stone"))
        require(model.namespace == "minecraft" && model.path.matches(Regex("block/[a-z0-9_/-]+"))) {
            "Expected minecraft:block/<model>"
        }
        val sound = t.get("sound").optjstring("stone").uppercase()
        // #if MC_26_4
        //| @Suppress("UNCHECKED_CAST")
        //| val type = BlockSoundSets::class.java.getField(sound).get(null) as net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.sounds.BlockSoundSet>
        // #else
        val type = SoundType::class.java.getField(sound).get(null) as SoundType
        // #endif
        require(t.get("collision").isnil() || t.get("noCollision").isnil()) { "Use collision or noCollision" }
        val collision = t.get("collision").optboolean(!t.get("noCollision").optboolean(false))
        val shared = readShape(t, "shape")
        val hitbox = readShape(t, "hitbox")
        val collider = readShape(t, "collisionShape")
        val shape = hitbox ?: shared ?: collider ?: Shapes.block()
        val collisionShape = if (collision) collider ?: shared ?: shape else Shapes.empty()
        return Settings(index, model, hardness, collision, number("resistance", 1.5, Float.MAX_VALUE),
            number("friction", 0.6, 1f), type, shape, collisionShape, number("speedFactor", 1.0, 4f), number("jumpFactor", 1.0, 4f), facing, stairs)
    }

    private fun readShape(settings: LuaTable, key: String): VoxelShape? {
        val value = settings.get(key)
        if (value.isnil()) return null
        val input = value.checktable()
        fun box(b: LuaTable): VoxelShape {
            val v = if (b.get("from").isnil() && b.get("to").isnil()) {
                require(b.length() == 6) { "$key expects six coordinates" }
                DoubleArray(6) { b.get(it + 1).checkdouble() }
            } else {
                val from = b.get("from").checktable()
                val to = b.get("to").checktable()
                require(from.length() == 3 && to.length() == 3) { "$key expects two triples" }
                DoubleArray(6) { (if (it < 3) from else to).get(it % 3 + 1).checkdouble() }
            }
            require(v.all { it in 0.0..16.0 } && (0..2).all { v[it] < v[it + 3] }) {
                "Invalid $key box: expected min < max on each axis in 0..16"
            }
            return Block.box(v[0], v[1], v[2], v[3], v[4], v[5]).also {
                require(!it.isEmpty) { "Empty $key box" }
            }
        }
        if (!input.get(1).istable()) return box(input)
        // Bound native shape work outside the common script's Lua instruction budget.
        val count = input.length()
        require(count in 1..16) { "$key expects 1..16 boxes" }
        var result = box(input.get(1).checktable())
        for (i in 2..count) result = Shapes.or(result, box(input.get(i).checktable()))
        return result
    }

    fun register() {
        for (stairs in listOf(false, true)) for (index in 0 until COUNT) {
            val id = carrier(index, stairs)
            val key = ResourceKey.create(Registries.BLOCK, id)
            val props = BlockBehaviour.Properties.of().setId(key).dynamicShape().noOcclusion().strength(1.5f)
            val block: Block = if (stairs) StairCarrier(props, index) else Carrier(props, index)
            Registry.register(BuiltInRegistries.BLOCK, key, block)
            (if (stairs) stairsBlocks else blocks).add(block)
            val itemKey = ResourceKey.create(Registries.ITEM, id)
            val item = object : BlockItem(block, Item.Properties().setId(itemKey)) {
                override fun getPlacementState(context: BlockPlaceContext): BlockState? {
                    val entry = definition(block.defaultBlockState()) ?: return null
                    if (entry.id != RuntimeItems.identifier(context.itemInHand)) return null
                    return super.getPlacementState(context)
                }
            }
            Registry.register(BuiltInRegistries.ITEM, itemKey, item)
        }
    }

    private interface Slot {
        val index: Int
        val entry get() = RuntimeItems.bySlot(index)?.takeIf { it.block?.stairs == (this is StairCarrier) }
        val settings get() = entry?.block
    }

    fun isCarrier(block: Block) = block is Slot

    fun definition(state: BlockState): RuntimeItems.Definition? = (state.block as? Slot)?.entry

    @JvmStatic fun state(id: String): BlockState? = RuntimeItems.block(id)?.let {
        (if (it.stairs) stairsBlocks else blocks)[it.index].defaultBlockState()
    }

    private class Carrier(properties: BlockBehaviour.Properties, override val index: Int) : OrientedBlock(properties), Slot {
        override val geometry get() = settings?.geometry
        override fun getFriction() = settings?.friction ?: super.getFriction()
        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun getExplosionResistance() = settings?.resistance ?: super.getExplosionResistance()
        override fun getSpeedFactor() = settings?.speed ?: super.getSpeedFactor()
        override fun getJumpFactor() = settings?.jump ?: super.getJumpFactor()
        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        // #if MC_26_4
        //| override fun getSounds(state: BlockState) = settings?.sound?.let { java.util.Optional.of(it) } ?: super.getSounds(state)
        // #else
        override fun getSoundType(state: BlockState) = settings?.sound ?: super.getSoundType(state)
        // #endif
        override fun getDrops(state: BlockState, builder: LootParams.Builder) =
            listOfNotNull(definition(state)?.stack())

        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun getCloneItemStack(level: LevelReader, pos: BlockPos, state: BlockState, data: Boolean) =
            definition(state)?.stack() ?: ItemStack.EMPTY

        override fun getDestroyProgress(state: BlockState, player: Player, level: BlockGetter, pos: BlockPos): Float {
            val hardness = definition(state)?.block?.hardness ?: return 0f
            if (hardness < 0f) return 0f
            if (hardness == 0f) return 1f
            return super.getDestroyProgress(state, player, level, pos) * defaultDestroyTime() / hardness
        }
    }

    // A separate registry entry keeps ordinary blocks out of vanilla stair neighbor checks.
    private class StairCarrier(properties: BlockBehaviour.Properties, override val index: Int) :
        StairBlock(Blocks.STONE.defaultBlockState(), properties), Slot {
        override fun getCollisionShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext) =
            if (settings?.collision == false) Shapes.empty() else getShape(state, level, pos, context)

        override fun getFriction() = settings?.friction ?: super.getFriction()
        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun getExplosionResistance() = settings?.resistance ?: super.getExplosionResistance()
        override fun getSpeedFactor() = settings?.speed ?: super.getSpeedFactor()
        override fun getJumpFactor() = settings?.jump ?: super.getJumpFactor()
        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        // #if MC_26_4
        //| override fun getSounds(state: BlockState) = settings?.sound?.let { java.util.Optional.of(it) } ?: super.getSounds(state)
        // #else
        override fun getSoundType(state: BlockState) = settings?.sound ?: super.getSoundType(state)
        // #endif
        override fun getDrops(state: BlockState, builder: LootParams.Builder) =
            listOfNotNull(definition(state)?.stack())

        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun getCloneItemStack(level: LevelReader, pos: BlockPos, state: BlockState, data: Boolean) =
            definition(state)?.stack() ?: ItemStack.EMPTY

        override fun getDestroyProgress(state: BlockState, player: Player, level: BlockGetter, pos: BlockPos): Float {
            val hardness = definition(state)?.block?.hardness ?: return 0f
            if (hardness < 0f) return 0f
            if (hardness == 0f) return 1f
            return super.getDestroyProgress(state, player, level, pos) * defaultDestroyTime() / hardness
        }
    }
}

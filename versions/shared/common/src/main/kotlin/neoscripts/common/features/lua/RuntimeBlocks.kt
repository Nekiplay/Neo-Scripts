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
    fun carrier(index: Int) = Identifier.parse("neoscripts:runtime_block_$index")
    private val blocks = mutableListOf<Block>()
    val fields = setOf("slot", "hardness", "collision", "noCollision", "resistance", "friction",
        "sound", "instabreak", "shape", "speedFactor", "jumpFactor")
    data class Settings(val index: Int, val model: Identifier, val hardness: Float, val collision: Boolean,
                        // #if MC_26_4
                        //| val resistance: Float, val friction: Float, val sound: net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.sounds.BlockSoundSet>,
                        // #else
                        val resistance: Float, val friction: Float, val sound: SoundType,
                        // #endif
                        val shape: VoxelShape, val speed: Float, val jump: Float)

    fun parse(t: LuaTable): Settings {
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
        val shape = if (t.get("shape").isnil()) Shapes.block() else {
            val box = t.get("shape").checktable()
            val v = DoubleArray(6) { box.get(it + 1).checkdouble() }
            require(box.length() == 6 && v.all { it in 0.0..16.0 } && (0..2).all { v[it] < v[it+3] })
            Block.box(v[0], v[1], v[2], v[3], v[4], v[5])
        }
        return Settings(index, model, hardness, collision, number("resistance", 1.5, Float.MAX_VALUE),
            number("friction", 0.6, 1f), type, shape, number("speedFactor", 1.0, 4f), number("jumpFactor", 1.0, 4f))
    }

    fun register() {
        for (index in 0 until COUNT) {
            val id = carrier(index)
            val key = ResourceKey.create(Registries.BLOCK, id)
            val block = Carrier(BlockBehaviour.Properties.of().setId(key).dynamicShape().noOcclusion().strength(1.5f), index)
            Registry.register(BuiltInRegistries.BLOCK, key, block)
            blocks.add(block)
            val itemKey = ResourceKey.create(Registries.ITEM, id)
            Registry.register(BuiltInRegistries.ITEM, itemKey, BlockItem(block, Item.Properties().setId(itemKey)))
        }
    }

    fun isCarrier(block: Block) = block is Carrier

    fun definition(state: BlockState): RuntimeItems.Definition? =
        (state.block as? Carrier)?.let { RuntimeItems.bySlot(it.index) }

    @JvmStatic fun state(id: String): BlockState? = RuntimeItems.block(id)?.let {
        blocks[it.index].defaultBlockState()
    }

    private class Carrier(properties: BlockBehaviour.Properties, val index: Int) : Block(properties) {
        private val settings get() = RuntimeItems.bySlot(index)?.block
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
        override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext) =
            settings?.shape ?: Shapes.block()

        override fun getStateForPlacement(context: BlockPlaceContext): BlockState? =
            defaultBlockState().takeIf { settings != null && definition(it)?.id == RuntimeItems.identifier(context.itemInHand) }

        override fun getDrops(state: BlockState, builder: LootParams.Builder) =
            listOfNotNull(definition(state)?.stack())

        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun getCloneItemStack(level: LevelReader, pos: BlockPos, state: BlockState, data: Boolean) =
            definition(state)?.stack() ?: ItemStack.EMPTY

        override fun getCollisionShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext) =
            if (settings?.collision == false) Shapes.empty() else getShape(state, level, pos, context)

        override fun getDestroyProgress(state: BlockState, player: Player, level: BlockGetter, pos: BlockPos): Float {
            val hardness = definition(state)?.block?.hardness ?: return 0f
            if (hardness < 0f) return 0f
            if (hardness == 0f) return 1f
            return super.getDestroyProgress(state, player, level, pos) * defaultDestroyTime() / hardness
        }
    }
}

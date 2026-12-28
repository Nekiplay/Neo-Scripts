package com.nekiplay.neoscripts.common.features.lua

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape

enum class Placement {
    FIXED, PLAYER, LOOK, FACE;

    fun direction(horizontal: Direction, clicked: Direction) = when (this) {
        FIXED -> Direction.NORTH
        PLAYER -> horizontal.opposite
        LOOK -> horizontal
        FACE -> clicked
    }

    companion object {
        fun parse(value: String) = valueOf(value.uppercase())
    }
}

internal class OrientedShapes(val placement: Placement, outline: VoxelShape, solid: VoxelShape) {
    private fun variants(shape: VoxelShape) =
        if (placement == Placement.FIXED) emptyMap() else Shapes.rotateAll(shape)
    private val outlines = variants(outline)
    private val solids = if (solid === outline) outlines else variants(solid)
    private val baseOutline = outline
    private val baseSolid = solid
    fun outline(state: BlockState) = outlines[state.getValue(FACING)] ?: baseOutline
    fun solid(state: BlockState) = solids[state.getValue(FACING)] ?: baseSolid
}

internal open class OrientedBlock(props: BlockBehaviour.Properties, private val fixed: OrientedShapes? = null) : Block(props) {
    protected open val geometry get() = fixed

    init { registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)) }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING)
    }

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState? {
        val mode = geometry?.placement ?: return null
        return defaultBlockState().setValue(FACING, mode.direction(context.horizontalDirection, context.clickedFace))
    }

    override fun rotate(state: BlockState, rotation: Rotation) =
        state.setValue(FACING, rotation.rotate(state.getValue(FACING)))

    override fun mirror(state: BlockState, mirror: Mirror) =
        state.setValue(FACING, mirror.mirror(state.getValue(FACING)))

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext) =
        geometry?.outline(state) ?: Shapes.block()

    override fun getCollisionShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext) =
        geometry?.solid(state) ?: Shapes.block()
}

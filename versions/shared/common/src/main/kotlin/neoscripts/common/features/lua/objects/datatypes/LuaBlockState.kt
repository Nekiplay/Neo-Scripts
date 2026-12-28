package com.nekiplay.neoscripts.common.features.lua.objects.datatypes

import com.nekiplay.neoscripts.common.features.lua.TextureResources
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaDirection
import com.nekiplay.neoscripts.client.sugar.getFormattedString
import com.nekiplay.neoscripts.client.sugar.isDirection
import com.nekiplay.neoscripts.client.sugar.toDirection
import com.nekiplay.neoscripts.common.features.lua.BlockModels
import com.nekiplay.neoscripts.common.features.lua.luaFn
import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ComparatorBlock
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.DirectionalBlock
import net.minecraft.world.level.block.DoorBlock
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock
// #if MC_26_2
import net.minecraft.world.level.block.RedStoneWireBlock
// #else
//| import net.minecraft.world.level.block.RedstoneWireBlock
// #endif
import net.minecraft.world.level.block.RedstoneTorchBlock
import net.minecraft.world.level.block.RepeaterBlock
import net.minecraft.world.level.block.SnowLayerBlock
import net.minecraft.world.level.block.piston.PistonBaseBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.AttachFace
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.jse.JavaInstance

class LuaBlockState(var blockState: BlockState) : LuaUserdata(blockState) {
    @Suppress("DEPRECATION")
    override fun get(key: LuaValue): LuaValue {
        return when (val field = key.tojstring()) {
            "javaClass", "class" -> JavaInstance(blockState);
            "id" -> valueOf(Block.getId(blockState))
            "identifier" -> valueOf(RuntimeBlocks.definition(blockState)?.id ?: BuiltInRegistries.BLOCK.wrapAsHolder(blockState.block).registeredName)
            "translation_id" -> valueOf(blockState.block.descriptionId)
            "name" -> valueOf(RuntimeBlocks.definition(blockState)?.name ?: blockState.block.name.getFormattedString())
            "type" -> valueOf(blockState.toString())
            "texture", "texture_pack", "getTexture" -> TextureResources.field(field) {
                TextureResources.block?.invoke(blockState)
            }
            "model" -> BlockModels.lookup(blockState)
            "models" -> BlockModels.lookup(blockState, true)
            "getModel" -> luaFn { BlockModels.lookup(blockState) }
            "getModels" -> luaFn { BlockModels.lookup(blockState, true) }
            "hardness" -> valueOf(RuntimeBlocks.definition(blockState)?.block?.hardness?.toDouble() ?: blockState.block.friction.toDouble())
            "blast_resistance", "blastResistance" -> valueOf(blockState.block.explosionResistance.toDouble())
            "is_solid", "isSolid" -> valueOf(RuntimeBlocks.definition(blockState)?.block?.collision ?: blockState.isSolid)
            "is_liquid", "isLiquid" -> valueOf(blockState.liquid())
            "is_air", "isAir" -> valueOf(blockState.isAir)
            "age" -> {
                val age = blockState.getOptionalValue(CropBlock.AGE)
                if (age.isPresent) {
                    valueOf(age.get())
                } else {
                    NIL
                }
            }
            "delay" -> {
                val delay = blockState.getOptionalValue(RepeaterBlock.DELAY)
                if (delay.isPresent) {
                    valueOf(delay.get())
                } else {
                    NIL
                }
            }
            "locked" -> {
                val locked = blockState.getOptionalValue(RepeaterBlock.LOCKED)
                if (locked.isPresent) {
                    valueOf(locked.get())
                } else {
                    NIL
                }
            }
            "power" -> {
                // #if MC_26_2
                val power = blockState.getOptionalValue(RedStoneWireBlock.POWER)
                // #else
                //| val power = blockState.getOptionalValue(RedstoneWireBlock.POWER)
                // #endif
                if (power.isPresent) {
                    valueOf(power.get())
                } else {
                    NIL
                }
            }
            "facing" -> {
                val facing = blockState.getOptionalValue(DoorBlock.FACING)
                if (facing.isPresent) {
                    LuaDirection(facing.get());
                }
                else {
                    val facing = blockState.getOptionalValue(DirectionalBlock.FACING)
                    if (facing.isPresent) {
                        LuaDirection(facing.get());
                    }
                    else {
                        NIL
                    }
                }
            }
            "face" -> {
                val face = blockState.getOptionalValue(FaceAttachedHorizontalDirectionalBlock.FACE)
                if (face.isPresent) {
                    valueOf(face.get().serializedName)
                }
                else {
                    NIL
                }
            }
            "lit" -> {
                val lit = blockState.getOptionalValue(RedstoneTorchBlock.LIT)
                if (lit.isPresent) {
                    valueOf(lit.get())
                }
                else {
                    NIL
                }
            }
            "mode" -> {
                val mode = blockState.getOptionalValue(ComparatorBlock.MODE)
                if (mode.isPresent) {
                    valueOf(mode.get().serializedName)
                }
                else {
                    NIL
                }
            }
            "extended" -> {
                val extended = blockState.getOptionalValue(PistonBaseBlock.EXTENDED)
                if (extended.isPresent) {
                    valueOf(extended.get())
                } else {
                    NIL
                }
            }
            "layers" -> {
                val layers = blockState.getOptionalValue(SnowLayerBlock.LAYERS)
                if (layers.isPresent) {
                    valueOf(layers.get())
                } else {
                    NIL
                }
            }
            "is_still", "isStill" -> {
                valueOf(blockState.fluidState.isSource)
            }
            "properties" -> {
                LuaBlockProperties(this)
            }

            else -> super.get(key)
        }
    }

    override fun eq(other: LuaValue?): LuaValue {
        val user = other?.touserdata()
        if (other is LuaBlockState) {
            if (other.blockState == blockState) {
                return TRUE
            }
        }
        if (user is BlockState) {
            if (user == blockState) {
                return TRUE
            }
            return TRUE
        }
        return FALSE
    }

    override fun set(key: LuaValue, value: LuaValue) {
        if (blockState.`is`(Blocks.AIR)) return

        when (val field = key.tojstring()) {
            "extended" -> {
                if (value.isboolean() && blockState.hasProperty(PistonBaseBlock.EXTENDED)) {
                    blockState = blockState.setValue(PistonBaseBlock.EXTENDED, value.toboolean())
                }
            }
            "layers" -> {
                if (value.isnumber() && blockState.hasProperty(SnowLayerBlock.LAYERS)) {
                    blockState = blockState.setValue(SnowLayerBlock.LAYERS, value.toint())
                }
            }
            "lit" -> {
                if (value.isboolean() && blockState.hasProperty(RedstoneTorchBlock.LIT)) {
                    blockState = blockState.setValue(RedstoneTorchBlock.LIT, value.toboolean())
                }
            }
            "power" -> {
                // #if MC_26_2
                if (value.isnumber() && blockState.hasProperty(RedStoneWireBlock.POWER)) {
                    blockState = blockState.setValue(RedStoneWireBlock.POWER, value.toint())
                // #else
                //| if (value.isnumber() && blockState.hasProperty(RedstoneWireBlock.POWER)) {
                //|     blockState = blockState.setValue(RedstoneWireBlock.POWER, value.toint())
                // #endif
                }
            }
            "locked" -> {
                if (value.isboolean() && blockState.hasProperty(RepeaterBlock.LOCKED)) {
                    blockState = blockState.setValue(RepeaterBlock.LOCKED, value.toboolean())
                }
            }
            "delay" -> {
                if (value.isnumber() && blockState.hasProperty(RepeaterBlock.DELAY)) {
                    blockState = blockState.setValue(RepeaterBlock.DELAY, value.toint())
                }
            }
            "age" -> {
                if (value.isnumber() && blockState.hasProperty(CropBlock.AGE)) {
                    blockState = blockState.setValue(CropBlock.AGE, value.toint())
                }
            }
            "facing" -> {
                if (blockState.hasProperty(DoorBlock.FACING)) {
                    if (value.isDirection()) {
                        val dir = value.toDirection()
                        if (dir != null) blockState = blockState.setValue(DoorBlock.FACING, dir)
                    }
                    else if (value.isstring()) {
                        blockState = blockState.setValue(DoorBlock.FACING, Direction.valueOf(value.tojstring().uppercase()))
                    }
                }
            }
            "face" -> {
                if (blockState.hasProperty(FaceAttachedHorizontalDirectionalBlock.FACE)) {
                    if (value.isstring()) {
                        blockState = blockState.setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.valueOf(value.tojstring().uppercase()))
                    }
                }
            }
            else -> super.set(key, value)
        }
    }

    override fun typename(): String = "blockstate"
}

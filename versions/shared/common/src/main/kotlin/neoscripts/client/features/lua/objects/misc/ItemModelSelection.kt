package com.nekiplay.neoscripts.client.features.lua.objects.misc

import com.google.gson.JsonElement
import com.mojang.serialization.JsonOps
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.item.*
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack

/** Evaluate the pack's own predicates in the same GUI context as getTexture(). */
internal fun selectItemModels(stack: ItemStack, json: JsonElement, level: ClientLevel?): List<Identifier> {
    val ops = level?.registryAccess()?.createSerializationContext(JsonOps.INSTANCE) ?: JsonOps.INSTANCE
    val root = ItemModels.CODEC.parse(ops, json).result().orElse(null) ?: return emptyList()
    val ids = mutableListOf<Identifier>()
    fun visit(node: ItemModel.Unbaked) {
        when (node) {
            is CuboidItemModelWrapper.Unbaked -> ids.add(node.model())
            is SpecialModelWrapper.Unbaked -> ids.add(node.base())
            is CompositeModel.Unbaked -> node.models().forEach(::visit)
            is ConditionalItemModel.Unbaked -> {
                val active = node.property().get(stack, level, null, 0, ItemDisplayContext.GUI)
                visit(if (active) node.onTrue() else node.onFalse())
            }
            is SelectItemModel.Unbaked -> {
                val selector = node.unbakedSwitch()
                val value = selector.property().get(stack, level, null, 0, ItemDisplayContext.GUI)
                val match = selector.cases().firstOrNull { entry -> entry.values().any { it == value } }
                (match?.model() ?: node.fallback().orElse(null))?.let(::visit)
            }
            is RangeSelectItemModel.Unbaked -> {
                val value = node.property().get(stack, level, null, 0) * node.scale()
                val match = node.entries().filter { it.threshold() <= value }.maxByOrNull { it.threshold() }
                (match?.model() ?: node.fallback().orElse(null))?.let(::visit)
            }
        }
    }
    visit(root)
    return ids
}

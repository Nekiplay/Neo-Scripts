package com.nekiplay.neoscripts.client.sugar

import com.nekiplay.neoscripts.client.utils.ItemUtils
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

@Suppress("EXTENSION_SHADOWED_BY_MEMBER") // Keep the existing JVM helper callable.
fun ItemStack.getDisplayName(): Component {
    return ItemUtils.getDisplayName(this)
}
fun ItemStack.setDisplayName(text: Component) {
    return ItemUtils.setDisplayName(this, text)
}
fun ItemStack.getHeadTexture(): String {
    return ItemUtils.getHeadTexture(this)
}
fun ItemStack.getItemUuid(): String {
    return ItemUtils.getItemUuid(this)
}
fun ItemStack.getItemId(): String {
    return ItemUtils.getItemId(this)
}
fun ItemStack.getNeuId(): String {
    return ItemUtils.getNeuId(this)
}
fun ItemStack.getReforgeModifier(): String {
    return ItemUtils.getReforgeModifier(this)
}
fun ItemStack.isRecombobulated(): Boolean {
    return ItemUtils.isRecombobulated(this)
}
fun ItemStack.isMuseumDonated(): Boolean {
    return ItemUtils.isMuseumDonated(this)
}
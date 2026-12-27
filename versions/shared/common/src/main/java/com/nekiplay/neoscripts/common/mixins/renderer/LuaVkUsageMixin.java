package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.LuaNativeStages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.vulkan.VulkanConst;

@Mixin(VulkanConst.class)
abstract class LuaVkUsageMixin {
    @ModifyReturnValue(method = "textureUsageToVk", at = @At("RETURN"))
    private static int neo$storage(int usage) { return LuaNativeStages.imageUsage(usage); }
}

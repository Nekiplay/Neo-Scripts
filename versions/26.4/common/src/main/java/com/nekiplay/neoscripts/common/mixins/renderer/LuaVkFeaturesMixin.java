package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.LuaNativeStages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Collection;
import java.util.Set;

@Mixin(VulkanBackend.class)
abstract class LuaVkFeaturesMixin {
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "createDevice(Lcom/mojang/renderpearl/backend/vulkan/init/FeatureSet;Lcom/mojang/renderpearl/backend/vulkan/VulkanPhysicalDevice;)Lorg/lwjgl/vulkan/VkDevice;",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VkPhysicalDeviceFeatures2;features()Lorg/lwjgl/vulkan/VkPhysicalDeviceFeatures;"))
    private static VkPhysicalDeviceFeatures neo$enable(VkPhysicalDeviceFeatures enabled,
            com.mojang.renderpearl.backend.vulkan.init.FeatureSet requested, VulkanPhysicalDevice device) {
        try (var stack = MemoryStack.stackPush()) {
            var features = VkPhysicalDeviceFeatures.calloc(stack);
            VK12.vkGetPhysicalDeviceFeatures(device.vkPhysicalDevice(), features);
            LuaNativeStages.geometryEnabled = features.geometryShader();
            LuaNativeStages.tessellationEnabled = features.tessellationShader();
            return enabled.geometryShader(features.geometryShader()).tessellationShader(features.tessellationShader());
        }
    }
}

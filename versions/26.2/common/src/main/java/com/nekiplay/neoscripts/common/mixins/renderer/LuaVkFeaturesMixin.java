package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.LuaNativeStages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.mojang.blaze3d.vulkan.VulkanBackend;
import com.mojang.blaze3d.vulkan.VulkanPhysicalDevice;
import com.mojang.blaze3d.vulkan.init.VulkanFeature;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Collection;
import java.util.Set;

@Mixin(VulkanBackend.class)
abstract class LuaVkFeaturesMixin {
    @Inject(method = "createDevice(Ljava/util/Collection;Lcom/mojang/blaze3d/vulkan/VulkanPhysicalDevice;Ljava/util/Set;)Lorg/lwjgl/vulkan/VkDevice;", at = @At("HEAD"))
    private static void neo$enable(Collection<String> extensions, VulkanPhysicalDevice device,
                                   Set<VulkanFeature> enabled, CallbackInfoReturnable<VkDevice> ci) {
        try (var stack = MemoryStack.stackPush()) {
            var features = VkPhysicalDeviceFeatures.calloc(stack);
            VK12.vkGetPhysicalDeviceFeatures(device.vkPhysicalDevice(), features);
            LuaNativeStages.geometryEnabled = features.geometryShader();
            LuaNativeStages.tessellationEnabled = features.tessellationShader();
            if (features.geometryShader()) enabled.add(new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT,
                    "geometryShader", VkPhysicalDeviceFeatures.GEOMETRYSHADER));
            if (features.tessellationShader()) enabled.add(new VulkanFeature(VulkanBackend.VK10_FEATURES_STRUCT,
                    "tessellationShader", VkPhysicalDeviceFeatures.TESSELLATIONSHADER));
        }
    }
}

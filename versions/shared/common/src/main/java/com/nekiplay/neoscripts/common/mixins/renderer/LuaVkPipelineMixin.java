package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.LuaNativeStages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.mojang.blaze3d.vulkan.VulkanRenderPipeline;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;

@Mixin(VulkanRenderPipeline.class)
abstract class LuaVkPipelineMixin {
    @ModifyArg(method = "compile", index = 2, at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/vulkan/VK12;vkCreateGraphicsPipelines(Lorg/lwjgl/vulkan/VkDevice;JLorg/lwjgl/vulkan/VkGraphicsPipelineCreateInfo$Buffer;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"))
    private static VkGraphicsPipelineCreateInfo.Buffer neo$stages(VkGraphicsPipelineCreateInfo.Buffer info) {
        LuaNativeStages.extend(info);
        return info;
    }
}

package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vulkan.*;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;
import static org.lwjgl.vulkan.VK12.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class LuaVkCompute implements LuaComputePass {
    private final VulkanDevice backend;
    private final VkDevice device;
    private long bindings, layout, pipeline;

    static void check(int status) {
        if (status != VK_SUCCESS) throw new IllegalStateException("Vulkan shader operation failed: " + status);
    }

    static long module(VkDevice device, String source, int kind) {
        long compiler = shaderc_compiler_initialize();
        if (compiler == 0) throw new IllegalStateException("Cannot initialize shaderc");
        long result = 0;
        try (var stack = MemoryStack.stackPush()) {
            result = shaderc_compile_into_spv(compiler, source, kind, "neoscripts.glsl", "main", 0L);
            if (result == 0) throw new IllegalStateException("No shaderc result");
            if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success)
                throw new IllegalArgumentException(shaderc_result_get_error_message(result));
            var info = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(shaderc_result_get_bytes(result));
            var out = stack.mallocLong(1);
            check(vkCreateShaderModule(device, info, null, out));
            return out.get(0);
        } finally {
            if (result != 0) shaderc_result_release(result);
            shaderc_compiler_release(compiler);
        }
    }

    LuaVkCompute(VulkanDevice backend, String source) {
        this.backend = backend;
        device = backend.vkDevice();
        long shader = module(device, source, shaderc_compute_shader);
        try (var stack = MemoryStack.stackPush()) {
            var out = stack.mallocLong(1);
            var slots = VkDescriptorSetLayoutBinding.calloc(2, stack);
            slots.get(0).binding(0).descriptorCount(1).descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT);
            slots.get(1).binding(1).descriptorCount(1).descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT);
            check(vkCreateDescriptorSetLayout(device, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(slots), null, out));
            bindings = out.get(0);
            check(vkCreatePipelineLayout(device, VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(bindings)), null, out));
            layout = out.get(0);
            var info = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default().layout(layout);
            info.stage().sType$Default().stage(VK_SHADER_STAGE_COMPUTE_BIT).module(shader).pName(stack.UTF8("main"));
            check(vkCreateComputePipelines(device, 0, info, null, out));
            pipeline = out.get(0);
        } catch (RuntimeException e) {
            destroy();
            throw e;
        } finally {
            vkDestroyShaderModule(device, shader, null);
        }
    }

    @Override public void dispatch(RenderTarget input, RenderTarget output) {
        var encoder = backend.createCommandEncoder();
        try (var stack = MemoryStack.stackPush()) {
            var sizes = VkDescriptorPoolSize.calloc(2, stack);
            sizes.get(0).type(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(1);
            sizes.get(1).type(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE).descriptorCount(1);
            var out = stack.mallocLong(1);
            check(vkCreateDescriptorPool(device, VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(1).pPoolSizes(sizes), null, out));
            long pool = out.get(0);
            // Descriptor sets must stay alive until this submission has completed.
            encoder.queueForDestroy(() -> vkDestroyDescriptorPool(device, pool, null));
            check(vkAllocateDescriptorSets(device, VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                    .descriptorPool(pool).pSetLayouts(stack.longs(bindings)), out));
            var sampler = (VulkanGpuSampler)RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            var writes = VkWriteDescriptorSet.calloc(2, stack);
            for (int i = 0; i < 2; i++) {
                var view = (VulkanGpuTextureView)(i == 0 ? input : output).getColorTextureView();
                var image = VkDescriptorImageInfo.calloc(1, stack).imageLayout(VK_IMAGE_LAYOUT_GENERAL)
                        .imageView(view.vkImageView()).sampler(i == 0 ? sampler.vkSampler() : 0L);
                writes.get(i).sType$Default().dstSet(out.get(0)).dstBinding(i).descriptorCount(1)
                        .descriptorType(sizes.get(i).type()).pImageInfo(image);
            }
            vkUpdateDescriptorSets(device, writes, null);
            var cmd = encoder.allocateAndBeginTransientCommandBuffer();
            VulkanCommandEncoder.memoryBarrier(cmd, stack);
            vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
            vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, layout, 0, out, null);
            vkCmdDispatch(cmd, (input.width+7)/8, (input.height+7)/8, 1);
            VulkanCommandEncoder.memoryBarrier(cmd, stack);
            check(vkEndCommandBuffer(cmd));
            encoder.execute(cmd);
        }
    }

    private void destroy() {
        vkDestroyPipeline(device, pipeline, null);
        vkDestroyPipelineLayout(device, layout, null);
        vkDestroyDescriptorSetLayout(device, bindings, null);
    }

    @Override public void close() { backend.createCommandEncoder().queueForDestroy(this::destroy); }
}

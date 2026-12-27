package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.nekiplay.neoscripts.common.mixins.renderer.GpuDeviceAccessor;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;
import java.util.ArrayList;
import java.util.List;
import static org.lwjgl.opengl.GL40C.*;
import static org.lwjgl.util.shaderc.Shaderc.*;
import static org.lwjgl.vulkan.VK12.*;

// Extra modules belong to the cached program. Expose them only during its synchronous link.
public final class LuaNativeStages implements AutoCloseable {
    private static final ThreadLocal<LuaNativeStages> linking = new ThreadLocal<>();
    static boolean drawingPatches;
    static boolean allocatingStorage;
    public static boolean geometryEnabled, tessellationEnabled;
    private record Module(int stage, long handle) {}
    private final List<Module> modules = new ArrayList<>();
    private final VulkanDevice vk = backend();
    private final boolean patches;

    static VulkanDevice backend() {
        var backend = ((GpuDeviceAccessor)RenderSystem.getDevice()).getBackend();
        return backend instanceof VulkanDevice device ? device : null;
    }

    LuaNativeStages(LuaShaderStages source) {
        patches = source.tessellation();
        if (patches && !(vk == null ? GL.getCapabilities().OpenGL40 : tessellationEnabled))
            throw new IllegalArgumentException("Tessellation unavailable on this device");
        if (vk != null && source.stages().containsKey("geometry") && !geometryEnabled)
            throw new IllegalArgumentException("Geometry shaders unavailable on this device");
        try {
            add(source.stages().get("tess_control"), GL_TESS_CONTROL_SHADER, shaderc_tess_control_shader, VK_SHADER_STAGE_TESSELLATION_CONTROL_BIT);
            add(source.stages().get("tess_evaluation"), GL_TESS_EVALUATION_SHADER, shaderc_tess_evaluation_shader, VK_SHADER_STAGE_TESSELLATION_EVALUATION_BIT);
            add(source.stages().get("geometry"), GL_GEOMETRY_SHADER, shaderc_geometry_shader, VK_SHADER_STAGE_GEOMETRY_BIT);
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    private void add(String text, int glType, int kind, int stage) {
        if (text == null) return;
        long handle = vk == null ? LuaGlCompute.compile(glType, text) : LuaVkCompute.module(vk.vkDevice(), text, kind);
        modules.add(new Module(stage, handle));
    }

    void beginLink() { if (!modules.isEmpty()) linking.set(this); }
    void endLink() { linking.remove(); }

    public static void attach(int program) {
        var active = linking.get();
        if (active != null && active.vk == null)
            for (var module : active.modules) glAttachShader(program, (int)module.handle);
    }

    public static void extend(VkGraphicsPipelineCreateInfo.Buffer info) {
        var active = linking.get();
        if (active == null || active.vk == null || info.stageCount() != 2) return;
        // The caller owns this stack frame across all depth variants of this pipeline.
        var stack = MemoryStack.stackGet();
        var stages = VkPipelineShaderStageCreateInfo.calloc(2 + active.modules.size(), stack);
        stages.get(0).set(info.pStages().get(0));
        stages.get(1).set(info.pStages().get(1));
        int i = 2;
        for (var module : active.modules)
            stages.get(i++).sType$Default().stage(module.stage).module(module.handle).pName(stack.UTF8("main"));
        info.pStages(stages);
        if (active.patches) {
            info.pInputAssemblyState().topology(VK_PRIMITIVE_TOPOLOGY_PATCH_LIST);
            info.pTessellationState(VkPipelineTessellationStateCreateInfo.calloc(stack).sType$Default().patchControlPoints(3));
        }
    }

    public static int topology(int original) { return drawingPatches ? GL_PATCHES : original; }
    public static int imageUsage(int original) { return allocatingStorage ? original | VK_IMAGE_USAGE_STORAGE_BIT : original; }

    void draw(Runnable draw) {
        if (!patches || vk != null) {
            draw.run();
            return;
        }
        int previous = glGetInteger(GL_PATCH_VERTICES);
        glPatchParameteri(GL_PATCH_VERTICES, 3);
        drawingPatches = true;
        try { draw.run(); }
        finally {
            drawingPatches = false;
            glPatchParameteri(GL_PATCH_VERTICES, previous);
        }
    }

    @Override public void close() {
        for (var module : modules) {
            if (vk == null) glDeleteShader((int)module.handle);
            else vkDestroyShaderModule(vk.vkDevice(), module.handle, null);
        }
        modules.clear();
    }
}

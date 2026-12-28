package com.nekiplay.neoscripts.client.imgui

import com.nekiplay.neoscripts.client.imgui.blaze3d.ImGuiImplBlaze3D
import com.nekiplay.neoscripts.common.mixins.imgui.GlDeviceMixin
import com.nekiplay.neoscripts.common.mixins.renderer.GpuDeviceAccessor
import com.mojang.blaze3d.opengl.FrameBufferAttachment
import com.mojang.blaze3d.opengl.GlStateManager
import com.mojang.blaze3d.opengl.GlTexture
import com.mojang.blaze3d.systems.RenderSystem
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects
import org.joml.Vector4f
import imgui.ImGui
import imgui.ImDrawData
import com.mojang.blaze3d.pipeline.TextureTarget
import com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui.ImGuiText
import imgui.internal.ImGuiContext
import imgui.flag.*
import imgui.gl3.ImGuiImplGl3
import imgui.glfw.ImGuiImplGlfw
import net.minecraft.client.Minecraft
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengl.GL11C
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GL30C
import java.util.Optional
import java.util.function.Supplier
import com.mojang.blaze3d.vulkan.VulkanDevice
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript

internal class ScriptRenderer(private val script: LuaClientScript) {
    private val imGuiImplGlfw = ImGuiImplGlfw()
    private var imGuiImplGl3: ImGuiImplGl3? = null
    private var imGuiImplBlaze3D: ImGuiImplBlaze3D? = null
    val textShaders = ImGuiText(script)
    private var context: ImGuiContext? = null
    private var glfwReady = false

    companion object {
        private val activeContexts = mutableListOf<ImGuiContext>()
        private var gameContext: ImGuiContext? = null
    }

    fun onGlfwInit() {
        if (context != null) return
        check(RenderSystem.isOnRenderThread()) { "Load ImGui scripts on the render thread" }
        val previous = ImGui.getCurrentContext()
        val created = ImGui.createContext()
        ImGui.setCurrentContext(created)
        try {
            val io = ImGui.getIO()
            io.setConfigErrorRecovery(true)
            io.setConfigErrorRecoveryEnableDebugLog(true)
            io.setConfigErrorRecoveryEnableAssert(false)
            io.iniFilename = null
            io.configFlags = ImGuiConfigFlags.NavEnableKeyboard
            io.addConfigFlags(ImGuiConfigFlags.DockingEnable)
            io.backendFlags = ImGuiBackendFlags.HasMouseCursors

            script.onImGuiInitEvent()
            check(imGuiImplGlfw.init(Minecraft.getInstance().window.handle(), !previous.isValidPtr))
            glfwReady = true
            if ((RenderSystem.getDevice() as GpuDeviceAccessor).backend !is VulkanDevice) {
                imGuiImplGl3 = ImGuiImplGl3()
                imGuiImplGl3?.init()
            } else {
                imGuiImplBlaze3D = ImGuiImplBlaze3D()
            }
            if (activeContexts.isEmpty()) gameContext = previous
            activeContexts.add(created)
            context = created
        } catch (failure: Throwable) {
            try {
                disposeContext(created)
            } finally {
                ImGui.setCurrentContext(previous)
            }
            throw failure
        }
    }

    fun onFrameRender() {
        val current = context ?: return
        val previous = ImGui.getCurrentContext()
        ImGui.setCurrentContext(current)
        try {
            val framebuffer = Minecraft.getInstance().gameRenderer.mainRenderTarget()
            if (imGuiImplGl3 != null) {
                // OpenGL path: bind FBO, render ImGui, unbind FBO
                val backend = (RenderSystem.getDevice() as GpuDeviceAccessor).backend
                val directStateAccess = (backend as GlDeviceMixin).directStateAccess
                val frameBufferCache = (backend as GlDeviceMixin).frameBufferCache
                imGuiImplGl3?.newFrame()
                imGuiImplGlfw.newFrame()
                ImGui.newFrame()
                LuaPostEffects.clear2D()

                script.onImGuiRenderEvent()

                ImGui.render()
                fun renderLayer(canvas: TextureTarget, data: ImDrawData) {
                    val canvasTextures =
                        mutableListOf<FrameBufferAttachment?>(canvas.getColorTexture() as GlTexture?)
                    GlStateManager._glBindFramebuffer(
                        GL30C.GL_FRAMEBUFFER,
                        frameBufferCache.getFbo(directStateAccess, canvasTextures, null)
                    )
                    GL11C.glViewport(0, 0, canvas.width, canvas.height)
                    GL11C.glDisable(GL11C.GL_SCISSOR_TEST)
                    GL11C.glColorMask(true, true, true, true)
                    GL11C.glClearColor(0f, 0f, 0f, 0f)
                    GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT)
                    imGuiImplGl3?.renderDrawData(data)
                    GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0)
                }
                textShaders.flush(::renderLayer)
                val drawData = ImGui.getDrawData()
                if (LuaPostEffects.has2D() && drawData.cmdListsCount > 0 && drawData.totalVtxCount > 0) {
                    renderLayer(LuaPostEffects.prepare2D(framebuffer.width, framebuffer.height), drawData)
                    LuaPostEffects.draw2D(framebuffer)
                } else {
                    val colorTextures =
                        mutableListOf<FrameBufferAttachment?>(framebuffer.getColorTexture() as GlTexture?)
                    GlStateManager._glBindFramebuffer(
                        GL30C.GL_FRAMEBUFFER,
                        frameBufferCache.getFbo(directStateAccess, colorTextures, null)
                    )
                    GL11C.glViewport(0, 0, framebuffer.width, framebuffer.height)
                    imGuiImplGl3?.renderDrawData(drawData)
                    GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0)
                }
            } else {
                val textureView = framebuffer.getColorTextureView()
                if (textureView != null) {
                    // Blaze3D path: use CommandEncoder and RenderPass for GPU-agnostic rendering
                    imGuiImplBlaze3D?.newFrame()
                    imGuiImplGlfw.newFrame()
                    ImGui.newFrame()
                    LuaPostEffects.clear2D()

                    script.onImGuiRenderEvent()

                    ImGui.render()

                    textShaders.flush { canvas, data -> imGuiImplBlaze3D!!.drawMask(data, canvas) }
                    val drawData = ImGui.getDrawData()
                    if (drawData.cmdListsCount <= 0 || drawData.totalVtxCount <= 0) return
                    val device = RenderSystem.getDevice()
                    val encoder = device.createCommandEncoder()

                    // Upload vertex, index, and uniform data before creating the render pass
                    imGuiImplBlaze3D?.uploadDrawData(drawData, encoder)

                    if (LuaPostEffects.has2D()) {
                        val canvas = LuaPostEffects.prepare2D(framebuffer.width, framebuffer.height)
                        encoder.createRenderPass(
                            Supplier { "ImGui 2D" },
                            canvas.getColorTextureView()!!,
                            Optional.of(Vector4f(0f))
                        ).use { renderPass ->
                            imGuiImplBlaze3D?.renderDrawData(drawData, renderPass)
                        }
                        encoder.submit()
                        LuaPostEffects.draw2D(framebuffer)
                    } else {
                        encoder.createRenderPass(
                            Supplier { "ImGui" },
                            textureView,
                            Optional.empty()
                        ).use { renderPass ->
                            imGuiImplBlaze3D?.renderDrawData(drawData, renderPass)
                        }
                        encoder.submit()
                    }
                }
            }

            if (imGuiImplGl3 != null && ImGui.getIO().hasConfigFlags(ImGuiConfigFlags.ViewportsEnable)) {
                val pointer = GLFW.glfwGetCurrentContext()
                ImGui.updatePlatformWindows()
                ImGui.renderPlatformWindowsDefault()

                GLFW.glfwMakeContextCurrent(pointer)
            }
        } finally {
            textShaders.clear()
            LuaPostEffects.clear2D()
            ImGui.setCurrentContext(previous)
        }
    }

    private fun disposeContext(current: ImGuiContext) {
        try {
            textShaders.close()
            imGuiImplGl3?.shutdown()
            imGuiImplBlaze3D?.dispose()
            if (glfwReady) imGuiImplGlfw.shutdown()
        } finally {
            ImGui.destroyContext(current)
        }
    }

    fun cleanup() {
        val current = context ?: return
        context = null
        Minecraft.getInstance().execute {
            val previous = ImGui.getCurrentContext()
            activeContexts.remove(current)
            val restore = if (previous.ptr == current.ptr) activeContexts.lastOrNull() ?: gameContext else previous
            ImGui.setCurrentContext(current)
            try {
                disposeContext(current)
            } finally {
                if (restore != null) ImGui.setCurrentContext(restore)
            }
        }
    }
}

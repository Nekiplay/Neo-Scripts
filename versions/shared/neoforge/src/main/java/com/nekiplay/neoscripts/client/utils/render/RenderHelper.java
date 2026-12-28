package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.systems.RenderSystem;

import com.nekiplay.neoscripts.client.annotations.Init;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.nekiplay.neoscripts.client.utils.render.primitive.PrimitiveCollectorImpl;

import org.jetbrains.annotations.Nullable;

public class RenderHelper {
    // #if MC_26_2
    static final boolean DRAWS_AFTER_LEVEL = false;
    // #else
    //| static final boolean DRAWS_AFTER_LEVEL = true;
    // #endif
    private static final Minecraft CLIENT = Minecraft.getInstance();
    private static PrimitiveCollectorImpl collector;

    @Init
    public static void init() {
        NeoForge.EVENT_BUS.addListener(RenderHelper::startExtraction);
        NeoForge.EVENT_BUS.addListener(RenderHelper::submitVanillaSubmittables);
        NeoForge.EVENT_BUS.addListener(RenderHelper::executeDraws);
    }

    private static void startExtraction(ExtractLevelRenderStateEvent context) {
        var camState = context.getRenderState().cameraRenderState;
        var window = Minecraft.getInstance().getWindow();
        CameraState.capture(
            camState.viewRotationMatrix,
            camState.projectionMatrix,
            camState.pos,
            window.getWidth(),
            window.getHeight()
        );
        ProfilerFiller profiler = Profiler.get();
        profiler.push("skyblockerPrimitiveCollection");
        collector = new PrimitiveCollectorImpl(context.getRenderState(), context.getFrustum());
        LevelRenderExtractionCallback.EVENT.invoker().onExtract(collector);
        collector.endCollection();
        profiler.pop();
    }

    private static void submitVanillaSubmittables(SubmitCustomGeometryEvent context) {
        ProfilerFiller profiler = Profiler.get();
        profiler.push("skyblockerSubmitVanillaSubmittables");
        collector.dispatchVanillaSubmittables(context.getLevelRenderState(), context.getSubmitNodeCollector());
        profiler.pop();

        profiler.push("skyblockerSubmitPrimitives");
        collector.dispatchPrimitivesToRenderers(
                context.getLevelRenderState().cameraRenderState,
                context.getSubmitNodeCollector()
        );
        profiler.pop();
    }

    // #if MC_26_2
    private static void executeDraws(RenderLevelStageEvent.AfterTranslucentBlocks context) {
    // #else
    //| // 26.3 fires translucent events inside an open render pass. AfterLevel runs before the HUD.
    //| private static void executeDraws(RenderLevelStageEvent.AfterLevel context) {
    // #endif
        ProfilerFiller profiler = Profiler.get();

        collector = null;

        profiler.push("skyblockerExecuteDraws");
        // #if MC_26_2
        Renderer.executeDraws();
        profiler.pop();
        // #else
        //| // LevelRenderer has popped the view rotation before AfterLevel.
        //| // The vertices already contain the camera-relative translation.
        //| var modelView = RenderSystem.getModelViewStack();
        //| modelView.pushMatrix();
        //| try {
        //|     modelView.mul(context.getModelViewMatrix());
        //|     Renderer.executeDraws();
        //|     LuaPostEffects.drawWorldItems(CLIENT.gameRenderer.mainRenderTarget());
        //| } finally {
        //|     modelView.popMatrix();
        //|     profiler.pop();
        //| }
        // #endif
    }

    public static void runOnRenderThread(Runnable runnable) {
        if (RenderSystem.isOnRenderThread()) {
            runnable.run();
        } else {
            CLIENT.execute(runnable);
        }
    }

    /**
     * A version of {@link RenderSystem#assertOnRenderThread()} that allows for a custom error message.
     */
    public static void assertOnRenderThread(String message) {
        if (!RenderSystem.isOnRenderThread()) {
            throw new IllegalStateException(message);
        }
    }

    public static DeltaTracker getTickCounter() {
        return CLIENT.getDeltaTracker();
    }

    public static Camera getCamera() {
        return CLIENT.gameRenderer.mainCamera();
    }

    /**
     * Retrieves the bounding box of a block in the world.
     *
     * @param world The client world.
     * @param pos   The position of the block.
     * @return The bounding box of the block.
     */
    public static @Nullable AABB getBlockBoundingBox(ClientLevel world, BlockPos pos) {
        return getBlockBoundingBox(world, world.getBlockState(pos), pos);
    }

    public static @Nullable AABB getBlockBoundingBox(ClientLevel world, BlockState state, BlockPos pos) {
        VoxelShape shape = state.getShape(world, pos).singleEncompassing();

        return shape.isEmpty() ? null : shape.bounds().move(pos);
    }
}

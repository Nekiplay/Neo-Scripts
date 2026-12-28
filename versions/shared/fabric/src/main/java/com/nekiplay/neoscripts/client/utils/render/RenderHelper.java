package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.systems.RenderSystem;

import com.nekiplay.neoscripts.client.annotations.Init;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
// #if MC_26_4
//| import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderPassRenderContext;
//| import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTerrainRenderContext;
//| import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
// #else
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
// #endif
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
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
    static final boolean DRAWS_AFTER_LEVEL = false;
    private static final Minecraft CLIENT = Minecraft.getInstance();
    private static PrimitiveCollectorImpl collector;

    @Init
    public static void init() {
        LevelExtractionEvents.END_EXTRACTION.register(RenderHelper::startExtraction);
        LevelRenderEvents.COLLECT_SUBMITS.register(RenderHelper::submitVanillaSubmittables);
        // #if MC_26_4
        //| LevelRenderEvents.BEFORE_RENDER_PASS.register(RenderHelper::uploadDraws);
        // #endif
        LevelRenderEvents.END_MAIN.register(RenderHelper::executeDraws);
        // #if MC_26_4
        //| LevelRenderEvents.AFTER_RENDER_PASS.register(context -> Renderer.finishFrame());
        // #endif
    }

    private static void startExtraction(LevelExtractionContext context) {
        var camState = context.levelState().cameraRenderState;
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
        collector = new PrimitiveCollectorImpl(context.levelState(), context.levelState().cameraRenderState.cullFrustum);
        LevelRenderExtractionCallback.EVENT.invoker().onExtract(collector);
        collector.endCollection();
        profiler.pop();
    }

    // #if MC_26_4
    //| private static void submitVanillaSubmittables(LevelSubmitContext context) {
    // #else
    private static void submitVanillaSubmittables(LevelRenderContext context) {
    // #endif
        ProfilerFiller profiler = Profiler.get();
        profiler.push("skyblockerSubmitVanillaSubmittables");
        collector.dispatchVanillaSubmittables(context.levelState(), context.submitNodeCollector());
        profiler.pop();
    }

    // #if MC_26_4
    //| private static void executeDraws(LevelRenderPassRenderContext context) {
    //|     Renderer.drawUploaded(context.renderPass());
    //| }
    //|
    //| private static void uploadDraws(LevelTerrainRenderContext context) {
    // #else
    private static void executeDraws(LevelRenderContext context) {
    // #endif
        ProfilerFiller profiler = Profiler.get();

        profiler.push("skyblockerSubmitPrimitives");
        collector.dispatchPrimitivesToRenderers(context.levelState().cameraRenderState);
        collector = null;
        profiler.pop();

        profiler.push("skyblockerExecuteDraws");
        // #if MC_26_4
        //| Renderer.uploadDraws();
        // #else
        Renderer.executeDraws();
        // #endif
        profiler.pop();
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

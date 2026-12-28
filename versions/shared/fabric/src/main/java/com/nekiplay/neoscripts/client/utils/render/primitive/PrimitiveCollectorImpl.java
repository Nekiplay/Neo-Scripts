package com.nekiplay.neoscripts.client.utils.render.primitive;

import java.util.ArrayList;
import java.util.List;

import com.nekiplay.neoscripts.common.mixins.renderer.BlockEntityRenderStateAccessor;
import com.nekiplay.neoscripts.common.mixins.renderer.GpuDeviceAccessor;
import com.nekiplay.neoscripts.client.utils.render.FrustumUtils;
import com.nekiplay.neoscripts.client.utils.render.RenderHelper;
import com.nekiplay.neoscripts.client.utils.render.state.*;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vulkan.VulkanDevice;

import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.render.AltModelBlockRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import com.nekiplay.neoscripts.client.features.lua.objects.render.ModelDraw;
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BeaconRenderState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class PrimitiveCollectorImpl implements PrimitiveCollector {
    private static final Minecraft MINECRAFT = Minecraft.getInstance();
    private static final int MAX_OVERWORLD_BUILD_HEIGHT = 319;
    private final boolean isVulkan;
    private final LevelRenderState worldState;

    public LevelRenderState worldState() {
        return worldState;
    }
    private final Frustum frustum;
    private @Nullable List<VanillaSubmittable<?>> vanillaSubmittables = null;
    private @Nullable List<FilledBoxRenderState> filledBoxStates = null;
    private @Nullable List<OutlinedBoxRenderState> outlinedBoxStates = null;
    private @Nullable List<LinesRenderState> linesStates = null;
    private @Nullable List<CursorLineRenderState> cursorLineStates = null;
    private @Nullable List<QuadRenderState> quadStates = null;
    private @Nullable List<ModelDraw> models;

    private @Nullable List<TexturedQuadRenderState> texturedQuadStates = null;
    private @Nullable List<BlockHologramRenderState> blockHologramStates = null;
    private @Nullable List<TextRenderState> textStates = null;
    private @Nullable List<CylinderRenderState> cylinderStates = null;
    private @Nullable List<FilledCircleRenderState> filledCircleStates = null;
    private @Nullable List<SphereRenderState> sphereStates = null;
    private @Nullable List<OutlinedCircleRenderState> outlinedCircleStates = null;
    private LuaPostEffects.MaskEffect effect;
    private final java.util.IdentityHashMap<Object, LuaPostEffects.MaskEffect> effects = new java.util.IdentityHashMap<>();

    public LuaPostEffects.MaskEffect swapEffect(LuaPostEffects.MaskEffect next) {
        var old = effect;
        effect = next;
        return old;
    }

    private <T> T tagged(T state) {
        if (effect != null) effects.put(state, effect);
        return state;
    }

    private boolean frozen = false;

    public PrimitiveCollectorImpl(LevelRenderState worldState, Frustum frustum) {
        this.isVulkan = ((GpuDeviceAccessor) RenderSystem.getDevice()).getBackend() instanceof VulkanDevice;
        this.worldState = worldState;
        this.frustum = frustum;
    }

    @Override
    public <S> void submitVanilla(S state, VanillaRenderer<S> renderer) {
        ensureNotFrozen();

        if (this.vanillaSubmittables == null) {
            this.vanillaSubmittables = new ArrayList<>();
        }

        this.vanillaSubmittables.add(new VanillaSubmittable<>(state, renderer));
    }

    @Override
    public void submitFilledBoxWithBeaconBeam(BlockPos pos, float[] colourComponents, float alpha, boolean throughWalls) {
        submitFilledBox(pos, colourComponents, alpha, throughWalls);
        submitBeaconBeam(pos, colourComponents);
    }

    @Override
    public void submitFilledBoxWithBeaconBeam(AABB box, float[] colourComponents, float alpha, boolean throughWalls) {
        submitFilledBox(box, colourComponents, alpha, throughWalls);
        submitBeaconBeam(new BlockPos((int) box.minX, (int) box.minY, (int) box.minZ), colourComponents);
    }

    @Override
    public void submitFilledBox(BlockPos pos, float[] colourComponents, float alpha, boolean throughWalls) {
        submitFilledBox(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1, colourComponents, alpha, throughWalls);
    }

    @Override
    public void submitFilledBox(Vec3 pos, Vec3 dimensions, float[] colourComponents, float alpha, boolean throughWalls) {
        submitFilledBox(pos.x, pos.y, pos.z, pos.x + dimensions.x, pos.y + dimensions.y, pos.z + dimensions.z, colourComponents, alpha, throughWalls);
    }

    @Override
    public void submitFilledBox(AABB box, float[] colourComponents, float alpha, boolean throughWalls) {
        submitFilledBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, colourComponents, alpha, throughWalls);
    }

    private void submitFilledBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, float[] colourComponents, float alpha, boolean throughWalls) {
        ensureNotFrozen();

        // Ensure the box is in view
        if (!FrustumUtils.isVisible(this.frustum, minX, minY, minZ, maxX, maxY, maxZ)) {
            return;
        }

        if (this.filledBoxStates == null) {
            this.filledBoxStates = new ArrayList<>();
        }

        FilledBoxRenderState state = new FilledBoxRenderState(minX, minY, minZ, maxX, maxY, maxZ, colourComponents, alpha, throughWalls);
        this.filledBoxStates.add(tagged(state));
    }

    private void submitBeaconBeam(BlockPos pos, float[] colourComponents) {
        ensureNotFrozen();

        // Ensure the beacon is in view
        if (!FrustumUtils.isVisible(this.frustum, pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, MAX_OVERWORLD_BUILD_HEIGHT, pos.getZ() + 1)) {
            return;
        }

        int colour = ARGB.colorFromFloat(1f, colourComponents[0], colourComponents[1], colourComponents[2]);
        float length = (float) RenderHelper.getCamera().position().subtract(Vec3.atCenterOf(pos)).horizontalDistance();
        BeaconRenderState state = new BeaconRenderState();
        state.blockPos = pos;
        ((BlockEntityRenderStateAccessor) state).setBlockState(Blocks.BEACON.defaultBlockState());
        state.blockEntityType = BlockEntityTypes.BEACON;
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        state.breakProgress = null;
        state.animationTime = MINECRAFT.level != null ? Math.floorMod(MINECRAFT.level.getGameTime(), 40) + MINECRAFT.getDeltaTracker().getGameTimeDeltaPartialTick(true) : 0f;
        state.sections.add(new BeaconRenderState.Section(colour, MAX_OVERWORLD_BUILD_HEIGHT));
        state.beamRadiusScale = MINECRAFT.player != null && MINECRAFT.player.isScoping() ? 1.0f : Math.max(1.0f, length / 96.0f);

        this.worldState.blockEntityRenderStates.add(state);
    }

    @Override
    public void submitOutlinedBox(BlockPos pos, float[] colourComponents, float lineWidth, boolean throughWalls) {
        submitOutlinedBox(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1, colourComponents, 1f, lineWidth, throughWalls);
    }

    @Override
    public void submitOutlinedBox(AABB box, float[] colourComponents, float lineWidth, boolean throughWalls) {
        submitOutlinedBox(box, colourComponents, 1f, lineWidth, throughWalls);
    }

    @Override
    public void submitOutlinedBox(AABB box, float[] colourComponents, float alpha, float lineWidth, boolean throughWalls) {
        submitOutlinedBox(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, colourComponents, alpha, lineWidth, throughWalls);
    }

    private void submitOutlinedBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, float[] colourComponents, float alpha, float lineWidth, boolean throughWalls) {
        ensureNotFrozen();

        // Ensure the box is in view
        if (!FrustumUtils.isVisible(this.frustum, minX, minY, minZ, maxX, maxY, maxZ)) {
            return;
        }

        if (this.outlinedBoxStates == null) {
            this.outlinedBoxStates = new ArrayList<>();
        }

        OutlinedBoxRenderState state = new OutlinedBoxRenderState(minX, minY, minZ, maxX, maxY, maxZ, colourComponents, alpha, lineWidth, throughWalls);
        this.outlinedBoxStates.add(tagged(state));
    }

    @Override
    public void submitLinesFromPoints(Vec3[] points, float[] colourComponents, float alpha, float lineWidth, boolean throughWalls) {
        ensureNotFrozen();

        if (this.linesStates == null) {
            this.linesStates = new ArrayList<>();
        }

        LinesRenderState state = new LinesRenderState(points, colourComponents, alpha, lineWidth, throughWalls);
        this.linesStates.add(tagged(state));
    }

    @Override
    public void submitLineFromCursor(Vec3 point, float[] colourComponents, float alpha, float lineWidth) {
        ensureNotFrozen();

        if (this.cursorLineStates == null) {
            this.cursorLineStates = new ArrayList<>();
        }

        CursorLineRenderState state = new CursorLineRenderState(point, colourComponents, alpha, lineWidth);
        this.cursorLineStates.add(tagged(state));
    }

    @Override
    public void submitQuad(Vec3[] points, float[] colourComponents, float alpha, boolean throughWalls) {
        ensureNotFrozen();

        if (this.quadStates == null) {
            this.quadStates = new ArrayList<>();
        }

        QuadRenderState state = new QuadRenderState(points, colourComponents, alpha, throughWalls);
        this.quadStates.add(tagged(state));
    }

    @Override
    public void submitModel(ModelDraw model) {
        ensureNotFrozen();
        if (models == null) models = new ArrayList<>();
        models.add(tagged(model));
    }

    @Override
    public void submitTexturedQuad(Vec3 pos, float width, float height, float textureWidth, float textureHeight, Vec3 renderOffset, Identifier texture, float[] shaderColour, float alpha, boolean throughWalls, org.joml.Quaternionf rotation) {
        ensureNotFrozen();

        if (this.texturedQuadStates == null) {
            this.texturedQuadStates = new ArrayList<>();
        }

        TexturedQuadRenderState state = new TexturedQuadRenderState(pos, width, height, textureWidth, textureHeight, renderOffset, texture, shaderColour, alpha, throughWalls, rotation);
        this.texturedQuadStates.add(tagged(state));
    }

    @Override
    public void submitBlockHologram(BlockPos pos, BlockState state, float alpha) {
        ensureNotFrozen();

        if (!FrustumUtils.isVisible(this.frustum, pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)) {
            return;
        }

        if (this.blockHologramStates == null) {
            this.blockHologramStates = new ArrayList<>();
        }

        BlockHologramRenderState renderState = new BlockHologramRenderState(pos, state, alpha);
        this.blockHologramStates.add(tagged(renderState));
    }

    @Override
    public void submitText(Component text, Vec3 pos, int color, boolean throughWalls) {
        submitText(text, pos, color, 1, throughWalls);
    }

    @Override
    public void submitText(Component text, Vec3 pos, int color, float scale, boolean throughWalls) {
        submitText(text, pos, color, scale, 0, throughWalls);
    }

    @Override
    public void submitText(Component text, Vec3 pos, int color, float scale, float yOffset, boolean throughWalls) {
        submitText(text.getVisualOrderText(), pos, color, scale, yOffset, throughWalls);
    }

    private void submitText(FormattedCharSequence text, Vec3 pos, int color, float scale, float yOffset, boolean throughWalls) {
        ensureNotFrozen();

        Font textRenderer = MINECRAFT.font;
        float xOffset = -textRenderer.width(text) / 2f;
        Font.PreparedText glyphs = textRenderer.prepareText(text, xOffset, yOffset, color, false, false, 0);

        submitTextPrepared(glyphs, pos, scale, yOffset, throughWalls, null, null);
    }

    @Override
    public void submitTextPrepared(Font.PreparedText glyphs, Vec3 pos, float scale, float yOffset, boolean throughWalls, org.joml.Quaternionf rotation, LuaPostEffects.MaskEffect effect) {
        ensureNotFrozen();

        if (this.textStates == null) {
            this.textStates = new ArrayList<>();
        }

        TextRenderState state = new TextRenderState(glyphs, pos, scale * 0.025f, yOffset, throughWalls, rotation, effect);
        this.textStates.add(tagged(state));
    }

    @Override
    public void submitCylinder(Vec3 centre, float radius, float height, int segments, int colour, boolean throughWalls) {
        ensureNotFrozen();

        if (this.cylinderStates == null) {
            this.cylinderStates = new ArrayList<>();
        }

        CylinderRenderState state = new CylinderRenderState(centre, radius, height, segments, colour, throughWalls);
        this.cylinderStates.add(tagged(state));
    }

    @Override
    public void submitFilledCircle(Vec3 centre, float radius, int segments, int colour, boolean throughWalls) {
        ensureNotFrozen();

        if (this.filledCircleStates == null) {
            this.filledCircleStates = new ArrayList<>();
        }

        FilledCircleRenderState state = new FilledCircleRenderState(centre, radius, segments, colour, throughWalls);
        this.filledCircleStates.add(tagged(state));
    }

    @Override
    public void submitSphere(Vec3 centre, float radius, int segments, int rings, int colour, boolean throughWalls) {
        ensureNotFrozen();

        if (this.sphereStates == null) {
            this.sphereStates = new ArrayList<>();
        }

        SphereRenderState state = new SphereRenderState(centre, radius, segments, rings, colour, throughWalls);
        this.sphereStates.add(tagged(state));
    }

    @Override
    public void submitOutlinedCircle(Vec3 centre, float radius, float thickness, int segments, int colour, boolean throughWalls) {
        ensureNotFrozen();

        if (this.outlinedCircleStates == null) {
            this.outlinedCircleStates = new ArrayList<>();
        }

        OutlinedCircleRenderState state = new OutlinedCircleRenderState(centre, radius, thickness, segments, colour, throughWalls);
        this.outlinedCircleStates.add(tagged(state));
    }

    public void endCollection() {
        this.frozen = true;
    }

    /**
     * Instances of this class are used only once, and primitives should not be submitted once the collection phase has ended.
     */
    private void ensureNotFrozen() {
        if (this.frozen) {
            throw new IllegalStateException("Cannot submit primitives once the collection phase has ended!");
        }
    }

    @SuppressWarnings("unchecked")
    public void dispatchVanillaSubmittables(LevelRenderState worldState, SubmitNodeCollector commandQueue) {
        if (!this.frozen) {
            throw new IllegalStateException("Cannot dispatch vanilla submittables until the collection phase has ended!");
        }

        if (this.vanillaSubmittables != null) {
            for (VanillaSubmittable<?> submittable : this.vanillaSubmittables) {
                ((VanillaRenderer<Object>) submittable.renderer).submitVanilla(submittable.state(), worldState, commandQueue);
            }
        }
    }

    public void dispatchPrimitivesToRenderers(CameraRenderState cameraState) {
        if (!this.frozen) {
            throw new IllegalStateException("Cannot dispatch primitives until the collection phase has ended!");
        }

        if (this.filledBoxStates != null) {
            for (FilledBoxRenderState state : this.filledBoxStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(FilledBoxRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.outlinedBoxStates != null) {
            for (OutlinedBoxRenderState state : this.outlinedBoxStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(OutlinedBoxRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.linesStates != null) {
            for (LinesRenderState state : this.linesStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(LinesRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.cursorLineStates != null) {
            for (CursorLineRenderState state : this.cursorLineStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(CursorLineRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.quadStates != null) {
            for (QuadRenderState state : this.quadStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(QuadRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (models != null) {
            for (ModelDraw model : models) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(ModelDraw.Companion, model, cameraState, effects.get(model));
            }
        }

        if (this.texturedQuadStates != null) {
            for (TexturedQuadRenderState state : this.texturedQuadStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(TexturedQuadRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.blockHologramStates != null) {
            AltModelBlockRenderer altModelBlockRenderer = Renderer.get().altModelBlockRenderer(MINECRAFT.gameRenderer.gameRenderState().optionsRenderState.ambientOcclusion, false, MINECRAFT.getBlockColors());
            BlockHologramRenderer hologramRenderer = new BlockHologramRenderer(altModelBlockRenderer);

            for (BlockHologramRenderState state : this.blockHologramStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(hologramRenderer, state, cameraState, effects.get(state));
            }
        }

        if (this.textStates != null) {
            for (TextRenderState state : this.textStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(TextPrimitiveRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.cylinderStates != null) {
            for (CylinderRenderState state : this.cylinderStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(CylinderRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.filledCircleStates != null) {
            for (FilledCircleRenderState state : this.filledCircleStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(FilledCircleRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.sphereStates != null) {
            for (SphereRenderState state : this.sphereStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(SphereRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }

        if (this.outlinedCircleStates != null) {
            for (OutlinedCircleRenderState state : this.outlinedCircleStates) {
                com.nekiplay.neoscripts.client.utils.render.Renderer.submit(OutlinedCircleRenderer.INSTANCE, state, cameraState, effects.get(state));
            }
        }
    }

    private record VanillaSubmittable<S>(S state, VanillaRenderer<S> renderer) {}
}
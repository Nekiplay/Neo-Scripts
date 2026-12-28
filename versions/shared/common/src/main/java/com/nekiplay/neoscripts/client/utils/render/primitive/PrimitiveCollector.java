package com.nekiplay.neoscripts.client.utils.render.primitive;

import net.minecraft.client.gui.Font;
import com.nekiplay.neoscripts.client.features.lua.objects.render.ModelDraw;
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public interface PrimitiveCollector {
    LuaPostEffects.MaskEffect swapEffect(LuaPostEffects.MaskEffect next);

    <S> void submitVanilla(S state, VanillaRenderer<S> renderer);

    void submitFilledBoxWithBeaconBeam(BlockPos pos, float[] colourComponents, float alpha, boolean throughWalls);

    void submitFilledBoxWithBeaconBeam(AABB box, float[] colourComponents, float alpha, boolean throughWalls);

    void submitFilledBox(BlockPos pos, float[] colourComponents, float alpha, boolean throughWalls);

    void submitFilledBox(Vec3 pos, Vec3 dimensions, float[] colourComponents, float alpha, boolean throughWalls);

    void submitFilledBox(AABB box, float[] colourComponents, float alpha, boolean throughWalls);

    void submitOutlinedBox(BlockPos pos, float[] colourComponents, float lineWidth, boolean throughWalls);

    void submitOutlinedBox(AABB box, float[] colourComponents, float lineWidth, boolean throughWalls);

    void submitOutlinedBox(AABB box, float[] colourComponents, float alpha, float lineWidth, boolean throughWalls);

    /**
     * Submits lines to be drawn from point to point.<br><br>
     * <p>
     * Tip: To draw lines from the center of a block, offset the X, Y and Z each by 0.5
     * <p>
     * Note: This is super messed up when drawing long lines. Tried different normals and {@link DrawMode#LINES} but nothing worked.
     *
     * @param points    The points from which to draw lines between
     * @param lineWidth The width of the lines
     */
    void submitLinesFromPoints(Vec3[] points, float[] colourComponents, float alpha, float lineWidth, boolean throughWalls);

    void submitLineFromCursor(Vec3 point, float[] colourComponents, float alpha, float lineWidth);

    void submitQuad(Vec3[] points, float[] colourComponents, float alpha, boolean throughWalls);

    /**
     * Submits a texture in world space facing the player (like a name tag).
     *
     * @param pos           world position
     * @param width         rendered width
     * @param height        rendered height
     * @param textureWidth  amount of texture rendered width
     * @param textureHeight amount of texture rendered height
     * @param renderOffset  offset once it's been placed in the world facing the player
     * @param texture       reference to texture to render
     * @param shaderColor   colour to apply to the texture (use white if none)
     */
    void submitModel(ModelDraw model);

    void submitTexturedQuad(Vec3 pos, float width, float height, float textureWidth, float textureHeight, Vec3 renderOffset, Identifier texture, float[] shaderColour, float alpha, boolean throughWalls, org.joml.Quaternionf rotation);

    void submitBlockHologram(BlockPos pos, BlockState state, float alpha);

    void submitText(Component text, Vec3 pos, int color, boolean throughWalls);

    void submitText(Component text, Vec3 pos, int color, float scale, boolean throughWalls);

    void submitText(Component text, Vec3 pos, int color, float scale, float yOffset, boolean throughWalls);

    /**
     * Submits pre-shaped text, avoiding repeated glyph preparation for static text.
     */
    void submitTextPrepared(Font.PreparedText glyphs, Vec3 pos, float scale, float yOffset, boolean throughWalls, org.joml.Quaternionf rotation, LuaPostEffects.MaskEffect effect);

    /**
     * Submits a cylinder without the top or bottom faces.
     *
     * @param centre   The position that the circle will be centred around.
     * @param radius   The radius of the cylinder.
     * @param height   The total height of the cylinder with {@code pos} as the midpoint.
     * @param segments The number of triangles used to approximate the circle.
     */
    void submitCylinder(Vec3 centre, float radius, float height, int segments, int colour, boolean throughWalls);

    /**
     * Submits a circle filled in using the triangle fan draw mode.
     *
     * @param centre   The position that the circle will be centred around.
     * @param radius   The radius of the circle.
     * @param segments The number of triangles used to approximate the circle.
     */
    void submitFilledCircle(Vec3 centre, float radius, int segments, int colour, boolean throughWalls);

    /**
     * Submits a circle sphere in using triangle strips.
     *
     * @param centre   The position that the circle will be centred around.
     * @param radius   The radius of the sphere.
     * @param rings    The number of rings to subdivide the sphere.
     * @param segments The number of triangles used to approximate the circle.
     */
    void submitSphere(Vec3 centre, float radius, int segments, int rings, int colour, boolean throughWalls);

    /**
     * Submits a circle outline in using quads
     *
     * @param centre    The position that the circle will be centred around.
     * @param radius    The radius of the circle.
     * @param thickness The thickness of the outline in blocks.
     * @param segments  The number of triangles used to approximate the circle.
     */
    void submitOutlinedCircle(Vec3 centre, float radius, float thickness, int segments, int colour, boolean throughWalls);
}
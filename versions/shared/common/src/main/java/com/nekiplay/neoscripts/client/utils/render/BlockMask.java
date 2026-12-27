package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

final class BlockMask {
    private record Part(float x, float y, float z, int marker, List<BakedQuad> quads, float width, float height) {}
    // Vanilla dragon egg layers: horizontal inset, bottom and top in sixteenths.
    private static final int[][] EGG = {{6,15,16},{5,14,15},{4,13,14},{3,0,13},{2,1,11},{1,3,8}};
    private static final Direction[] DIRECTIONS = Direction.values();
    private final Map<Identifier, List<Part>> models = new HashMap<>();
    private final List<Part> boxes = new ArrayList<>();
    private static final int BATCH_SIZE = 2048;
    private final Matrix4f view;

    @SuppressWarnings("deprecation") // NeoForge also exposes loader-specific overloads.
    BlockMask(CameraRenderState camera, Set<Block> blocks, int radius, boolean separate, String model, BiPredicate<BlockState, BlockPos> condition) {
        view = new Matrix4f(camera.viewRotationMatrix);
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var eye = camera.pos;
        var center = BlockPos.containing(eye);
        // Bound iteration independently of Lua input and keep the spherical distance in double precision.
        int horizontal = Math.min(radius, (Minecraft.getInstance().options.getEffectiveRenderDistance() + 3) * 16);
        int x0 = center.getX() - horizontal, x1 = center.getX() + horizontal;
        int z0 = center.getZ() - horizontal, z1 = center.getZ() + horizontal;
        int y0 = (int)Math.max((long)center.getY() - radius, level.getMinSectionY() * 16L);
        int y1 = (int)Math.min((long)center.getY() + radius, level.getMaxSectionY() * 16L + 15);
        double radiusSquared = (double)radius * radius;
        int nextId = 0;
        var random = RandomSource.create();
        var parts = new ArrayList<BlockStateModelPart>();
        var modelSet = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                var chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                int top = Math.min(y1 >> 4, level.getMaxSectionY());
                for (int cy = Math.max(y0 >> 4, level.getMinSectionY()); cy <= top; cy++) {
                    var bounds = new AABB(cx*16, cy*16, cz*16, cx*16+16, cy*16+16, cz*16+16);
                    if (!camera.cullFrustum.isVisible(bounds.inflate(1))) continue;
                    var section = chunk.getSection(level.getSectionIndexFromSectionY(cy));
                    if (section.hasOnlyAir() || !section.maybeHas(s -> blocks.contains(s.getBlock()))) continue;
                    for (int y = Math.max(y0, cy*16); y <= Math.min(y1, cy*16+15); y++)
                    for (int z = Math.max(z0, cz*16); z <= Math.min(z1, cz*16+15); z++)
                    for (int x = Math.max(x0, cx*16); x <= Math.min(x1, cx*16+15); x++) {
                        var state = section.getBlockState(x & 15, y & 15, z & 15);
                        if (!blocks.contains(state.getBlock())) continue;
                        var pos = new BlockPos(x, y, z);
                        if (pos.distSqr(center) > radiusSquared || !condition.test(state, pos)) continue;

                        // Give every part of one block the same opaque 24-bit label.
                        int marker = separate ? 0xff000000 | (++nextId & 0xffffff) : -1;
                        double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z;
                        if (model.equals("vanilla") && state.is(net.minecraft.world.level.block.Blocks.DRAGON_EGG)) {
                            for (var layer : EGG) {
                                float inset = layer[0] / 16f;
                                boxes.add(new Part((float)dx + inset, (float)dy + layer[1] / 16f, (float)dz + inset,
                                        marker, null, 1 - inset * 2, (layer[2] - layer[1]) / 16f));
                            }
                            continue;
                        }
                        if (!model.equals("cube")) {
                            parts.clear();
                            random.setSeed(state.getSeed(pos));
                            var baked = modelSet.get(state);
                            var offset = state.getOffset(pos);
                            float ox = (float)(dx + offset.x), oy = (float)(dy + offset.y), oz = (float)(dz + offset.z);
                            if (model.equals("resource")) {
                                var quads = BlockModelQuads.resolve(baked, level, pos, state, random);
                                if (addQuads(quads, ox, oy, oz, marker)) continue;
                                random.setSeed(state.getSeed(pos));
                            }
                            baked.collectParts(random, parts);
                            // Include both unculled and directional faces, even behind terrain.
                            boolean found = false;
                            for (var part : parts) {
                                found |= addQuads(part.getQuads(null), ox, oy, oz, marker);
                                for (var face : DIRECTIONS)
                                    found |= addQuads(part.getQuads(face), ox, oy, oz, marker);
                            }
                            if (found) continue;
                        }
                        boxes.add(new Part((float)dx, (float)dy, (float)dz, marker, null, 1, 1));
                    }
                }
            }
        }
    }

    private boolean addQuads(List<BakedQuad> quads, float x, float y, float z, int marker) {
        if (quads.isEmpty()) return false;
        var atlas = quads.getFirst().materialInfo().sprite().atlasLocation();
        models.computeIfAbsent(atlas, ignored -> new ArrayList<>()).add(new Part(x, y, z, marker, quads, 1, 1));
        return true;
    }

    boolean empty() { return boxes.isEmpty() && models.isEmpty(); }

    // Corner bits select max X, Y and Z respectively. The mask pipeline disables culling.
    private static final int[] FACES = {
        0,1,3,2, 4,5,7,6, 0,1,5,4, 2,3,7,6, 0,2,6,4, 1,3,7,5
    };

    void draw(BiConsumer<MeshData, Identifier> submit) {
        models.forEach((atlas, parts) -> draw(parts, atlas, submit));
        if (!boxes.isEmpty()) draw(boxes, null, submit);
    }

    private void draw(List<Part> parts, Identifier atlas, BiConsumer<MeshData, Identifier> submit) {
        // Keep the same depth and color targets across batches.
        try (var bytes = new ByteBufferBuilder(16384)) {
            for (int start = 0; start < parts.size(); start += BATCH_SIZE) {
                var out = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                int end = Math.min(start + BATCH_SIZE, parts.size());
                for (int i = start; i < end; i++) emit(out, parts.get(i));
                try (var mesh = out.buildOrThrow()) {
                    submit.accept(mesh, atlas);
                }
            }
        }
    }

    private void emit(BufferBuilder out, Part part) {
        if (part.quads() == null) {
            for (int i : FACES) {
                out.addVertex(view, part.x() + (i & 1) * part.width(), part.y() + ((i >> 1) & 1) * part.height(), part.z() + ((i >> 2) & 1) * part.width())
                        .setUv(0.5f, 0.5f).setColor(part.marker());
            }
            return;
        }
        for (var quad : part.quads()) {
            for (int i = 0; i < 4; i++) {
                var p = quad.position(i);
                long uv = quad.packedUV(i);
                out.addVertex(view, part.x() + p.x(), part.y() + p.y(), part.z() + p.z())
                        .setUv(UVPair.unpackU(uv), UVPair.unpackV(uv)).setColor(part.marker());
            }
        }
    }
}

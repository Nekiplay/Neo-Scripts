package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;

final class BlockMask {
    private record Part(AABB box, int marker) {}
    private final List<Part> boxes = new ArrayList<>();
    private static final int BATCH_SIZE = 2048;
    private final Matrix4f view;

    BlockMask(CameraRenderState camera, Set<Block> blocks, int radius, boolean separate, BiPredicate<BlockState, BlockPos> condition) {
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
                        var shape = state.getShape(level, pos);
                        // Give every part of one block the same opaque 24-bit label.
                        int marker = separate ? 0xff000000 | (++nextId & 0xffffff) : -1;
                        shape.forAllBoxes((a,b,c,d,e,f) -> boxes.add(new Part(new AABB(a,b,c,d,e,f)
                                .move(pos.getX()-eye.x, pos.getY()-eye.y, pos.getZ()-eye.z), marker)));
                    }
                }
            }
        }
    }

    boolean empty() { return boxes.isEmpty(); }

    // Corner bits select max X, Y and Z respectively. The mask pipeline disables culling.
    private static final int[] FACES = {
        0,1,3,2, 4,5,7,6, 0,1,5,4, 2,3,7,6, 0,2,6,4, 1,3,7,5
    };

    void draw(Consumer<MeshData> submit) {
        // Keep the same depth and color targets across batches.
        try (var bytes = new ByteBufferBuilder(16384)) {
            for (int start = 0; start < boxes.size(); start += BATCH_SIZE) {
                var out = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                int end = Math.min(start + BATCH_SIZE, boxes.size());
                for (int i = start; i < end; i++) emit(out, boxes.get(i));
                try (var mesh = out.buildOrThrow()) {
                    submit.accept(mesh);
                }
            }
        }
    }

    private void emit(BufferBuilder out, Part part) {
        var box = part.box();
        for (int i : FACES) {
            out.addVertex(view, (float)((i & 1) == 0 ? box.minX : box.maxX),
                    (float)((i & 2) == 0 ? box.minY : box.maxY),
                    (float)((i & 4) == 0 ? box.minZ : box.maxZ)).setUv(0.5f, 0.5f).setColor(part.marker());
        }
    }
}

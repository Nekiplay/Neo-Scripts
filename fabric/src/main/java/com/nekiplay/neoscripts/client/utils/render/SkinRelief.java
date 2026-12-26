package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/** One baked height field per selected player. Render passes never call Lua. */
public final class SkinRelief {
    public interface Layer {
        void neo$relief(SkinRelief relief, float inflation);
    }

    private static final Map<Integer, SkinRelief> active = new ConcurrentHashMap<>();
    private final Object owner;
    private final Identifier texture;
    private final float[] heights;
    private final Map<ModelPart.Cube, List<Quad>> meshes = new WeakHashMap<>();

    private SkinRelief(Object owner, Identifier texture, float[] heights) {
        this.owner = owner;
        this.texture = texture;
        this.heights = heights;
    }

    public static boolean matches(Object owner, int id, Identifier texture) {
        var current = active.get(id);
        return current != null && current.owner == owner && current.texture.equals(texture);
    }

    public static void install(Object owner, int id, Identifier texture, float[] heights) {
        active.put(id, new SkinRelief(owner, texture, heights));
    }

    public static void clear(Object owner) {
        active.values().removeIf(value -> value.owner == owner);
    }

    public static SkinRelief find(AvatarRenderState state) {
        var current = active.get(state.id);
        return current != null && state.skin != null && current.texture.equals(state.skin.body().texturePath())
                ? current : null;
    }

    private record Quad(Vector3fc normal, float u, float v, Vector3f[] points) {}

    public void draw(ModelPart.Cube cube, float inflation, PoseStack.Pose pose, VertexConsumer out,
                     int light, int overlay, int color) {
        var mesh = meshes.computeIfAbsent(cube, key -> bake(key, inflation));
        var normal = new Vector3f();
        var position = new Vector3f();
        for (var quad : mesh) {
            pose.transformNormal(quad.normal, normal);
            for (var point : quad.points) {
                pose.pose().transformPosition(point, position);
                out.addVertex(position.x, position.y, position.z, color, quad.u, quad.v,
                        overlay, light, normal.x, normal.y, normal.z);
            }
        }
    }

    private List<Quad> bake(ModelPart.Cube cube, float inflation) {
        var result = new ArrayList<Quad>();
        for (var face : cube.polygons) {
            var vertices = face.vertices();
            var a = vertices[0];
            var b = vertices[1];
            var d = vertices[3];
            int w = span(a, b), h = span(a, d);
            if (w == 0 || h == 0) continue;
            var du = new Vector3f(b.worldX()-a.worldX(), b.worldY()-a.worldY(), b.worldZ()-a.worldZ()).div(w);
            var dv = new Vector3f(d.worldX()-a.worldX(), d.worldY()-a.worldY(), d.worldZ()-a.worldZ()).div(h);
            var n = face.normal();
            // The UV axes may run backwards on mirrored sleeves and bottom faces.
            var depths = new float[h+2][w+2];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int u = (int)(64 * sample(a.u(), b.u(), d.u(), x, y, w, h));
                int v = (int)(64 * sample(a.v(), b.v(), d.v(), x, y, w, h));
                if (u >= 0 && u < 64 && v >= 0 && v < 64) depths[y+1][x+1] = heights[v*64+u];
            }
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                float depth = depths[y+1][x+1];
                if (depth <= 0) continue;
                float u = sample(a.u(), b.u(), d.u(), x, y, w, h);
                float v = sample(a.v(), b.v(), d.v(), x, y, w, h);
                var p = new Vector3f(a.worldX(), a.worldY(), a.worldZ()).fma(x, du).fma(y, dv)
                        .fma((depth - inflation) / 16f, n);
                var points = new Vector3f[]{p, new Vector3f(p).add(du), new Vector3f(p).add(du).add(dv), new Vector3f(p).add(dv)};
                result.add(new Quad(n, u, v, points));
                float[] adjacent = {depths[y][x+1], depths[y+1][x+2], depths[y+2][x+1], depths[y+1][x]};
                for (int i = 0; i < 4; i++) {
                    if (adjacent[i] >= depth) continue;
                    var start = points[i];
                    var end = points[(i+1)%4];
                    float delta = (adjacent[i] - depth) / 16f;
                    var side = new Vector3f(end).sub(start).cross(n).normalize();
                    result.add(new Quad(side, u, v, new Vector3f[]{end, start,
                            new Vector3f(start).fma(delta, n), new Vector3f(end).fma(delta, n)}));
                }
            }
        }
        return result;
    }

    private static int span(ModelPart.Vertex a, ModelPart.Vertex b) {
        return Math.round(64 * (Math.abs(b.u()-a.u()) + Math.abs(b.v()-a.v())));
    }

    private static float sample(float a, float b, float d, int x, int y, int w, int h) {
        return a + (b-a)*(x+0.5f)/w + (d-a)*(y+0.5f)/h;
    }
}

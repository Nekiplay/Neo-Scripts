package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.entity.HumanoidArm;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class LuaPostEffects {
    private record Program(RenderPipeline pipeline, boolean depth) {}
    private record FileSource(long modified, String text) {}
    private static final Map<Path, FileSource> files = new HashMap<>();
    private static final Map<String, Program> programs = new HashMap<>();
    private static Program world;
    private static Program outline;
    private static TextureTarget scratch;
    private static TextureTarget handMask;
    private static Program held;
    private static Program armOutline;
    private static Program combined;
    private static boolean armCaptured;
    private static int leftMask, rightMask;
    private record HandLayer(Matrix4f pose, List<BakedQuad> quads, int color) {}
    private record SpecialHandMesh(GpuBuffer vertices, int indexCount) implements AutoCloseable {
        @Override public void close() { vertices.close(); }
    }
    private static final List<HandLayer> handLayers = new ArrayList<>();
    private static final List<SpecialHandMesh> specialHandMeshes = new ArrayList<>();
    private static DynamicTexture whiteMaskTexture;
    private static boolean missingGeometry;

    public static void beginFrame() {
        world = null;
        outline = null;
        held = null;
        armOutline = null;
        combined = null;
        armCaptured = false;
        leftMask = rightMask = 0;
        handLayers.clear();
        specialHandMeshes.forEach(SpecialHandMesh::close);
        specialHandMeshes.clear();
    }

    private static String source(String input) throws IOException {
        if (input.stripLeading().startsWith("#version") || input.contains("\n")) return input;
        Path path = Path.of(input);
        long modified = Files.getLastModifiedTime(path).toMillis();
        FileSource cached = files.get(path);
        if (cached == null || cached.modified != modified) {
            cached = new FileSource(modified, Files.readString(path));
            files.put(path, cached);
        }
        return cached.text;
    }

    public static void use(String stage, String input) throws IOException {
        String text = source(input);
        boolean depth = stage.equals("world");
        String key = stage + text;
        Program program = programs.get(key);
        if (program == null) {
            var id = Identifier.fromNamespaceAndPath("neoscripts", "post/lua_" + programs.size());
            var layout = BindGroupLayout.builder().withSampler("InSampler");
            if (depth) layout.withSampler("DepthSampler");
            var pipeline = RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
                    .withLocation(id).withVertexShader("core/screenquad").withFragmentShader(id)
                    .withBindGroupLayout(layout.build()).build();
            program = new Program(pipeline, depth);
            programs.put(key, program);
        }
        // Both backends cache the compiled pipeline. Supply the source again after resource reloads.
        var manager = Minecraft.getInstance().getShaderManager();
        var compiled = RenderSystem.getDevice().precompilePipeline(program.pipeline,
                (id, type) -> id.getNamespace().equals("neoscripts") ? text : manager.getShader(id, type));
        if (!compiled.isValid()) throw new IOException("GLSL compilation failed for " + stage + " (see client log)");
        if (depth) world = program;
        else if (stage.equals("hand_item_outline")) combined = program;
        else if (stage.equals("hand_outline")) armOutline = program;
        else if (stage.equals("held_outline")) held = program;
        else outline = program;
    }

    public static void selectHands(int main, int off) {
        var player = Minecraft.getInstance().player;
        boolean right = player != null && player.getMainArm() == HumanoidArm.RIGHT;
        rightMask = right ? main : off;
        leftMask = right ? off : main;
    }

    public static void captureHand(ItemDisplayContext context, PoseStack pose, List<BakedQuad> quads) {
        if ((held == null && combined == null) || quads.isEmpty()) return;
        int color = switch (context) {
            case FIRST_PERSON_LEFT_HAND -> combined != null ? -1 : leftMask;
            case FIRST_PERSON_RIGHT_HAND -> combined != null ? -1 : rightMask;
            default -> 0;
        };
        if (color != 0) {
            // The caller pops the layer transform immediately after submission.
            handLayers.add(new HandLayer(new Matrix4f(pose.last().pose()), List.copyOf(quads), color));
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void captureSpecialHandModel(Model model, Object state, PoseStack pose, int light, int overlay) {
        ItemDisplayContext context = WorldShaders.itemContext();
        if (context == null || held == null) return;
        int color = switch (context) {
            case FIRST_PERSON_LEFT_HAND -> leftMask;
            case FIRST_PERSON_RIGHT_HAND -> rightMask;
            case THIRD_PERSON_LEFT_HAND -> {
                Identifier image = WorldShaders.get("third_person_held");
                yield image == null ? 0 : -1;
            }
            case THIRD_PERSON_RIGHT_HAND -> {
                Identifier image = WorldShaders.get("third_person_held");
                yield image == null ? 0 : -1;
            }
            default -> 0;
        };
        if (color == 0) return;
        var format = DefaultVertexFormat.POSITION_TEX_COLOR;
        try (var bytes = new ByteBufferBuilder(4096)) {
            var out = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
            model.setupAnim(state);
            model.renderToBuffer(pose, out, light, overlay, color);
            try (MeshData mesh = out.build()) {
                if (mesh != null) {
                    int count = mesh.drawState().indexCount();
                    // Copy the mesh into a GPU-owned buffer before ByteBufferBuilder closes.
                    GpuBuffer vertices = RenderSystem.getDevice().createBuffer(
                            () -> "Held special model mask vertices", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                    specialHandMeshes.add(new SpecialHandMesh(vertices, count));
                }
            }
        }
    }

    private static Identifier whiteTexture() {
        if (whiteMaskTexture == null) {
            var pixels = new com.mojang.blaze3d.platform.NativeImage(1, 1, false);
            pixels.setPixel(0, 0, -1);
            whiteMaskTexture = new DynamicTexture(() -> "NeoScripts hand mask white", pixels);
            var id = Identifier.fromNamespaceAndPath("neoscripts", "hand_mask_white");
            Minecraft.getInstance().getTextureManager().register(id, whiteMaskTexture);
            return id;
        }
        return Identifier.fromNamespaceAndPath("neoscripts", "hand_mask_white");
    }

    public static void drawHands(FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage) {
        dispatcher.renderAllFeatures(storage);
        // Combined mode takes priority over separate outlines. Do not clear the
        // arm between draws: the shader must see a single alpha silhouette.
        if (combined != null) {
            if (!armCaptured && handLayers.isEmpty() && specialHandMeshes.isEmpty()) return;
            if (!armCaptured) clearHandMask();
            for (var layer : handLayers) drawLayer(layer);
            handLayers.clear();
            drawSpecialHandMeshes();
            armCaptured = false;
            compositeHand(combined);
            return;
        }
        if (armCaptured && armOutline != null) {
            compositeHand(armOutline);
            armCaptured = false;
        }
        if (held == null) return;
        if (handLayers.isEmpty() && specialHandMeshes.isEmpty()) {
            if (!missingGeometry) com.mojang.logging.LogUtils.getLogger().warn(
                    "held_outline selected an item but no first-person baked quads were submitted");
            missingGeometry = true;
            return;
        }
        missingGeometry = false;
        clearHandMask();
        for (var layer : handLayers) drawLayer(layer);
        handLayers.clear();
        drawSpecialHandMeshes();
        compositeHand(held);
    }

    // Capture while the player model still has the pose and sleeve visibility of this arm.
    public static void captureArm(PoseStack pose, ModelPart arm, Identifier skin, int light) {
        if (armOutline == null && combined == null) return;
        try (var bytes = new ByteBufferBuilder(4096)) {
            var out = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            arm.render(pose, out, light, OverlayTexture.NO_OVERLAY);
            try (var mesh = out.build()) {
                if (mesh == null) return;
                if (!armCaptured) clearHandMask();
                drawMaskMesh(mesh, skin);
                armCaptured = true;
            }
        }
    }

    private static void clearHandMask() {
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (handMask == null)
            handMask = new TextureTarget("Lua held item mask", main.width, main.height, true, GpuFormat.RGBA8_UNORM);
        else if (handMask.width != main.width || handMask.height != main.height)
            handMask.resize(main.width, main.height);

        // JOML's no-arg Vector4f has w=1. The edge shader needs zero alpha outside the model.
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                handMask.getColorTexture(), new Vector4f(0.0f), handMask.getDepthTexture(), 0.0);
    }

    private static void compositeHand(Program program) {
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        drawPass(program, handMask);
        scratch.blitAndBlendToTexture(main.getColorTextureView(), main.getDepthTextureView());
    }

    // Render directly into our mask with the hand projection still active. The vanilla
    // world outline phase has already finished and its target is no longer available.
    private static void drawLayer(HandLayer layer) {
        var format = DefaultVertexFormat.POSITION_TEX_COLOR;
        var atlas = layer.quads.getFirst().materialInfo().sprite().atlasLocation();
        try (var bytes = ByteBufferBuilder.exactlySized(layer.quads.size() * 4 * format.getVertexSize())) {
            var out = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
            for (var quad : layer.quads) {
                for (int i = 0; i < 4; i++) {
                    var p = quad.position(i);
                    long uv = quad.packedUV(i);
                    out.addVertex(layer.pose, p.x(), p.y(), p.z())
                            .setUv(UVPair.unpackU(uv), UVPair.unpackV(uv)).setColor(layer.color);
                }
            }
            try (var mesh = out.buildOrThrow()) {
                drawMaskMesh(mesh, atlas);
            }
        }
    }

    private static void drawSpecialHandMeshes() {
        Identifier white = whiteTexture();
        try {
            for (var mesh : specialHandMeshes) {
                drawMaskBuffer(mesh.vertices(), mesh.indexCount(), white);
            }
        } finally {
            specialHandMeshes.forEach(SpecialHandMesh::close);
            specialHandMeshes.clear();
        }
    }

    private static void drawMaskMesh(MeshData mesh, Identifier textureId) {
        try (var vertices = RenderSystem.getDevice().createBuffer(() -> "Hand mask vertices",
                GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer())) {
            drawMaskBuffer(vertices, mesh.drawState().indexCount(), textureId);
        }
    }

    private static void drawMaskBuffer(GpuBuffer vertices, int count, Identifier textureId) {
        var texture = Minecraft.getInstance().getTextureManager().getTexture(textureId);
        var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        var indexBuffer = indices.getBuffer(count);
        var transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                     () -> "Hand silhouette", handMask.getColorTextureView(), Optional.empty(),
                     handMask.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(RenderPipelines.OUTLINE_NO_CULL);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            pass.bindTexture("Sampler0", texture.getTextureView(), texture.getSampler());
            pass.setVertexBuffer(0, vertices.slice());
            pass.setIndexBuffer(indexBuffer, indices.type());
            pass.drawIndexed(count, 1, 0, 0, 0);
        }
    }

    public static boolean hasOutline() {
        return outline != null;
    }

    public static void draw(RenderTarget main, RenderTarget mask, boolean hasMask) {
        if (world != null) drawPass(world, main);
        if (hasMask && outline != null) drawPass(outline, mask);
    }

    private static void drawPass(Program program, RenderTarget target) {
        int w = target.width, h = target.height;
        if (scratch == null) scratch = new TextureTarget("Lua post effects", w, h, false, GpuFormat.RGBA8_UNORM);
        else if (scratch.width != w || scratch.height != h) scratch.resize(w, h);
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = encoder.createRenderPass(() -> "Lua post effect", scratch.getColorTextureView(), Optional.of(new Vector4f(0.0f)))) {
            pass.setPipeline(program.pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", target.getColorTextureView(), sampler);
            if (program.depth) pass.bindTexture("DepthSampler", target.getDepthTextureView(), sampler);
            pass.draw(3, 1, 0, 0);
        }
        // The hand pass composites scratch directly. Preserve its input mask for the whole frame.
        if (target != handMask) {
            encoder.copyTextureToTexture(scratch.getColorTexture(), target.getColorTexture(), 0, 0, 0, 0, 0, w, h);
        }
    }

    public static void close() {
        if (scratch != null) scratch.destroyBuffers();
        scratch = null;
        if (handMask != null) handMask.destroyBuffers();
        handMask = null;
        files.clear();
        beginFrame();
    }
}

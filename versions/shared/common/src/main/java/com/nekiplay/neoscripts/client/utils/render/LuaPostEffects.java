package com.nekiplay.neoscripts.client.utils.render;

import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.vertex.*;
// #if MC_26_3
//| import com.mojang.renderpearl.api.pipeline.*;
// #endif
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.rendertype.RenderType;
import com.nekiplay.neoscripts.common.mixins.renderer.RenderTypeAccessor;
import com.nekiplay.neoscripts.common.mixins.renderer.RenderSetupAccessor;
import com.nekiplay.neoscripts.common.mixins.renderer.TextureBindingAccessor;
// #if MC_26_2
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
// #else
//| import net.minecraft.client.renderer.texture.UvMapping;
// #endif
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.CommandEncoder;
import net.minecraft.client.renderer.texture.AbstractTexture;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.util.function.BiPredicate;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.shaders.UniformType;
import org.luaj.vm2.LuaValue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class LuaPostEffects {
    // #if MC_26_3
    //| private static final Map<Program, CompiledRenderPipeline> compiledPrograms = new IdentityHashMap<>();
    // #endif
    private record Program(RenderPipeline pipeline, boolean depth, boolean scene, boolean params, LuaNativeStages extra, LuaComputePass compute) {
        void close() {
            // #if MC_26_3
            //| var compiled = compiledPrograms.remove(this);
            //| if (compiled != null) compiled.close();
            // #endif
            if (extra != null) extra.close();
            if (compute != null) compute.close();
        }
    }
    private record Compiled(Program program, Map<String, AbstractTexture> images) {}
    private record UiPass(Program program, Map<String, AbstractTexture> images, float[] params, float[] color) {}
    private record UiEffect(Program program, Map<String, AbstractTexture> images, float[] rect, float radius,
                            float margin, float[] params, float[] color, boolean under) {}
    private static final String RESOLVE_2D_FRAGMENT = """
            #version 330
            uniform sampler2D InSampler;
            in vec2 texCoord;
            out vec4 fragColor;
            void main() {
                vec4 color = texture(InSampler, texCoord);
                vec3 rgb = color.a > 0.0001 ? min(color.rgb / color.a, vec3(1.0)) : vec3(0.0);
                fragColor = vec4(rgb, color.a);
            }
            """;
    private static final String BLIT_FRAGMENT = """
            #version 330
            uniform sampler2D InSampler;
            in vec2 texCoord;
            out vec4 fragColor;
            void main() {
                fragColor = texture(InSampler, texCoord);
            }
            """;
    private static int serial;
    private record FileSource(long modified, String text) {}
    private static final Map<Path, FileSource> files = new HashMap<>();
    private static final Map<LuaShaderStages, Program> programs = new HashMap<>();
    private static final Map<LuaShaderStages, String> failedPrograms = new HashMap<>();
    private static final Map<String, Program> surfaces = new HashMap<>();
    // Texture paths can change per frame without recompiling the sampler layout.
    private static final Map<Program, Map<String, AbstractTexture>> imagesByProgram = new IdentityHashMap<>();
    private static Program blockProgram;
    private static BlockMask blockMask;
    private static OutlineDepth blockDepth = OutlineDepth.ALWAYS, entityDepth = OutlineDepth.ALWAYS;
    private static boolean blockDepthReady, entityDepthReady;
    private static Program world;
    private static Program outline;
    private static UiPass ui;
    private static final List<UiEffect> uiEffects = new ArrayList<>();
    private static Program uiResolve;
    private static Program uiBlit;
    private static TextureTarget scratch;
    private static TextureTarget silhouetteMask;
    private static TextureTarget uiCanvas;
    private static TextureTarget uiLayer;
    private static TextureTarget uiComposite;
    private static TextureTarget uiResolved;
    private static GpuBuffer uiParams;
    private static final ByteBuffer UI_PARAMS_BYTES = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
    private static Program held;
    private static Program heldPrepass;
    private static TextureTarget heldIntermediate;
    private static Program armOutline;
    private static Program combined;
    private static boolean armCaptured;
    private static int leftMask, rightMask;
    private record HandLayer(Matrix4f pose, List<BakedQuad> quads, int color) {}
    private record SpecialHandMesh(GpuBuffer vertices, int indexCount, Identifier texture) implements AutoCloseable {
        @Override public void close() { vertices.close(); }
    }
    private static final List<HandLayer> handLayers = new ArrayList<>();
    private static final List<SpecialHandMesh> specialHandMeshes = new ArrayList<>();
    private static DynamicTexture whiteMaskTexture;
    private static boolean missingGeometry;

    public static void beginFrame() {
        clearWorldItems();
        surfaces.clear();
        imagesByProgram.clear();
        blockProgram = null;
        blockMask = null;
        blockDepth = entityDepth = OutlineDepth.ALWAYS;
        blockDepthReady = entityDepthReady = false;
        world = null;
        outline = null;
        ui = null;
        uiEffects.clear();
        held = null;
        heldPrepass = null;
        armOutline = null;
        combined = null;
        armCaptured = false;
        leftMask = rightMask = 0;
        handLayers.clear();
        specialHandMeshes.forEach(SpecialHandMesh::close);
        specialHandMeshes.clear();
    }

    static String source(String input) throws IOException {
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

    private static Program create(LuaShaderStages key) {
        var stages = key.stages();
        if (stages.containsKey("compute")) {
            var vk = LuaNativeStages.backend();
            String code = stages.get("compute");
            LuaComputePass compute = vk == null ? new LuaGlCompute(code) : new LuaVkCompute(vk, code);
            return new Program(null, false, false, false, null, compute);
        }
        String target = key.target();
        boolean mask = target.equals("draw_mask") || target.equals("draw_mask_prepass");
        boolean depth = target.equals("world") || mask;
        boolean ui = target.equals("2d") || target.equals("2d_effect");
        boolean params = mask || ui || target.equals("imgui_text");
        boolean scene = mask || ui || target.equals("held_composite");
        boolean blend = target.equals("draw_mask") || target.equals("2d_effect") || target.equals("2d_blend");
        var id = Identifier.fromNamespaceAndPath("neoscripts", "post/lua_" + serial++);
        // #if MC_26_2
        var layout = BindGroupLayout.builder().withSampler("InSampler");
        if (depth) layout.withSampler("DepthSampler");
        if (scene) layout.withSampler("SceneSampler");
        // #else
        //| var layout = BindGroupLayout.builder().withUniform("InSampler", com.mojang.renderpearl.api.pipeline.UniformType.COMBINED_IMAGE_SAMPLER);
        //| if (depth) layout.withUniform("DepthSampler", com.mojang.renderpearl.api.pipeline.UniformType.COMBINED_IMAGE_SAMPLER);
        //| if (scene) layout.withUniform("SceneSampler", com.mojang.renderpearl.api.pipeline.UniformType.COMBINED_IMAGE_SAMPLER);
        // #endif
        if (params) layout.withUniform("Shader2D", UniformType.UNIFORM_BUFFER);
        // #if MC_26_2
        for (String sampler : key.samplers()) layout.withSampler(sampler);
        // #else
        //| for (String sampler : key.samplers()) layout.withUniform(sampler, com.mojang.renderpearl.api.pipeline.UniformType.COMBINED_IMAGE_SAMPLER);
        // #endif
        var builder = RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
                .withLocation(id).withFragmentShader(id).withBindGroupLayout(layout.build());
        // Every Lua post pass writes one RGBA8 attachment, including passes without blending.
        builder.withColorTargetState(blend ? new ColorTargetState(BlendFunction.TRANSLUCENT) : ColorTargetState.DEFAULT);
        if (stages.containsKey("vertex")) builder.withVertexShader(id);
        // #if MC_26_4
        //| else builder.withVertexShader("core/screentriangle");
        // #else
        else builder.withVertexShader("core/screenquad");
        // #endif
        return new Program(builder.build(), depth, scene, params, new LuaNativeStages(key), null);
    }

    private static void bindImages(RenderPass pass, Map<String, AbstractTexture> images) {
        if (images == null) return;
        // #if MC_26_2
        images.forEach((name, texture) -> pass.bindTexture(name, texture.getTextureView(), texture.getSampler()));
        // #elif MC_26_4
        //| images.forEach((name, texture) -> pass.setUniform(name, texture.textureView(), texture.sampler()));
        // #else
        //| images.forEach((name, texture) -> pass.setUniform(name, texture.getTextureView(), texture.getSampler()));
        // #endif
    }

    private static void bindImages(RenderPass pass, Program program) {
        bindImages(pass, imagesByProgram.get(program));
    }

    private static void precompile(LuaShaderStages key, Program program) {
        if (program.compute != null) return;
        // #if MC_26_3
        //| // The compiled pipeline belongs to Program until close(), across render callbacks.
        //| if (compiledPrograms.containsKey(program)) return;
        // #endif
        // #if MC_26_2
        var manager = Minecraft.getInstance().getShaderManager();
        // #endif
        program.extra.beginLink();
        // #if MC_26_2
        try {
            var compiled = RenderSystem.getDevice().precompilePipeline(program.pipeline,
                    (id, type) -> id.getNamespace().equals("neoscripts")
                            ? key.stages().get(type == ShaderType.VERTEX ? "vertex" : "fragment")
                            : manager.getShader(id, type));
            if (!compiled.isValid()) throw new IllegalArgumentException("Invalid pipeline, see client log");
        // #elif MC_26_4
        //| try (var source = new ScriptShaderSource(key.stages())) {
        //|     var compiled = RenderSystem.getPipelineBuilder().compilePipeline(program.pipeline, net.minecraft.client.renderer.RenderPassLayouts.COLOR_ONLY.subpass(0), source, Runnable::run)
        //|             .join().finishCompile();
        //|     if (compiled == null) throw new IllegalArgumentException("Invalid pipeline, see client log");
        //|     var previous = compiledPrograms.put(program, compiled);
        //|     if (previous != null) previous.close();
        // #else
        //| try (var source = new ScriptShaderSource(key.stages())) {
        //|     var compiled = RenderSystem.getDevice().compilePipeline(program.pipeline, source, Runnable::run)
        //|             .join().finishCompile();
        //|     if (compiled == null) throw new IllegalArgumentException("Invalid pipeline, see client log");
        //|     var previous = compiledPrograms.put(program, compiled);
        //|     if (previous != null) previous.close();
        // #endif
        } finally {
            program.extra.endLink();
        }
    }

    private static Compiled compile(String stage, LuaValue input, Map<String, String> images) throws IOException {
        var key = LuaShaderStages.read(stage, input, images.keySet().stream().sorted().toList());
        if (!images.isEmpty() && key.stages().containsKey("compute"))
            throw new IOException("Named textures require a graphics pass");
        if (WorldShaders.isSurface(stage) && key.stages().containsKey("compute"))
            throw new IOException("Surface shaders require a fragment stage");
        if (key.stages().containsKey("compute") &&
                (stage.equals("2d_effect") || stage.equals("imgui_text") || stage.startsWith("draw_mask")))
            throw new IOException("Mask and rectangle effects require a graphics pass");
        String previousFailure = failedPrograms.get(key);
        if (previousFailure != null) throw new IOException(previousFailure);
        Map<String, AbstractTexture> loaded = new LinkedHashMap<>();
        for (String name : key.samplers()) loaded.put(name, WorldShaders.samplerImage(images.get(name)));
        Program program = null;
        try {
            program = programs.computeIfAbsent(key, LuaPostEffects::create);
            precompile(key, program);
        } catch (RuntimeException e) {
            if (program != null) {
                programs.remove(key);
                program.close();
            }
            String message = "GLSL compilation/link failed for '" + stage + "': " + e.getMessage();
            failedPrograms.put(key, message);
            com.mojang.logging.LogUtils.getLogger().error("{} Shader stages: {}", message, key.stages(), e);
            throw new IOException(message, e);
        }
        return new Compiled(program, loaded);
    }

    public static void use(String stage, LuaValue input, Map<String, String> images) throws IOException {
        var compiled = compile(stage, input, images);
        var program = compiled.program;
        if (!compiled.images.isEmpty()) imagesByProgram.put(program, compiled.images);
        if (stage.equals("world")) world = program;
        else if (stage.equals("block_outline")) blockProgram = program;
        else if (stage.equals("hand_item_outline")) combined = program;
        else if (stage.equals("hand_outline")) armOutline = program;
        else if (stage.equals("held_outline")) {
            heldPrepass = null;
            held = program;
        }
        else if (WorldShaders.isSurface(stage)) surfaces.put(stage, program);
        else outline = program;
    }

    public static void useHeldPasses(LuaValue prepass, LuaValue source, Map<String, String> images) throws IOException {
        var first = compile("held_prepass", prepass, Map.of());
        var second = compile("held_composite", source, images);
        if (!second.images.isEmpty()) imagesByProgram.put(second.program, second.images);
        heldPrepass = first.program;
        held = second.program;
    }

    static void resetSurface(String stage) { surfaces.remove(stage); }
    static boolean hasSurface(String stage) { return surfaces.containsKey(stage); }

    static void drawSurface(String stage, net.minecraft.client.renderer.texture.AbstractTexture input,
                            net.minecraft.client.renderer.texture.AbstractTexture output) {
        var program = surfaces.get(stage);
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        // #if MC_26_4
        //| try (var pass = encoder.createRenderPass(() -> "Lua " + stage, net.minecraft.client.renderer.RenderPassLayouts.COLOR_ONLY, output.textureView(), Optional.of(new Vector4f(0f)))) {
        // #else
        try (var pass = encoder.createRenderPass(() -> "Lua " + stage, output.getTextureView(), Optional.of(new Vector4f(0f)))) {
        // #endif
            // #if MC_26_2
            pass.setPipeline(program.pipeline);
            // #else
            //| pass.setPipeline(compiledPrograms.get(program));
            // #endif
            RenderSystem.bindDefaultUniforms(pass);
            // #if MC_26_2
            pass.bindTexture("InSampler", input.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            // #elif MC_26_4
            //| pass.setUniform("InSampler", input.textureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            // #else
            //| pass.setUniform("InSampler", input.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            // #endif
            bindImages(pass, program);
            program.extra.draw(() -> pass.draw(3, 1, 0, 0));
        }
    }

    public static final class MaskEffect {
        private final UiEffect effect;
        private final List<HandLayer> layers = new ArrayList<>();
        private final List<SpecialHandMesh> meshes = new ArrayList<>();
        private GuiItemAtlas.SlotView atlas;
        private float x, y, width, height;
        private boolean hotbar, carried;
        private Matrix4f view;
        private TextMask text;
        private List<Renderer.Draw> draws;
        private List<GuiVertex> vertices;

        public void quad(org.joml.Matrix3x2fc pose, int x, int y, int right, int bottom, int color,
                         Identifier image, float u, float v, float u1, float v1) {
            vertex(pose, x, y, color, image, u, v);
            vertex(pose, x, bottom, color, image, u, v1);
            vertex(pose, right, bottom, color, image, u1, v1);
            vertex(pose, right, y, color, image, u1, v);
        }

        private void vertex(org.joml.Matrix3x2fc pose, int px, int py, int color, Identifier image, float u, float v) {
            float vx = pose.m00() * px + pose.m10() * py + pose.m20();
            float vy = pose.m01() * px + pose.m11() * py + pose.m21();
            if (vertices == null) {
                vertices = new ArrayList<>();
                x = vx;
                y = vy;
            }
            float right = Math.max(x + width, vx), bottom = Math.max(y + height, vy);
            x = Math.min(x, vx);
            y = Math.min(y, vy);
            width = right - x;
            height = bottom - y;
            vertices.add(new GuiVertex(vx, vy, color, u, v, image));
        }
        private Program prepass;

        private MaskEffect(UiEffect effect) {
            this.effect = effect;
        }

        private void release() {
            meshes.forEach(SpecialHandMesh::close);
            meshes.clear();
            layers.clear();
        }
    }

    private static final List<MaskEffect> guiItems = new ArrayList<>();
    private static final List<MaskEffect> worldItems = new ArrayList<>();
    private static MaskEffect capturing;
    public static MaskEffect maskEffect(LuaValue source, Map<String, String> images, float[] params,
                                        float[] color, float radius, float margin, boolean under,
                                        LuaValue prepass) throws IOException {
        var pass = compile("draw_mask", source, images);
        var effect = new MaskEffect(new UiEffect(pass.program, pass.images, new float[4], radius, margin, params, color, under));
        if (!prepass.isnil())
            effect.prepass = compile("draw_mask_prepass", prepass, images).program;
        return effect;
    }

    private record GuiVertex(float x, float y, int color, float u, float v, Identifier texture) {}

    public static void guiShape(MaskEffect effect) {
        if (effect.vertices != null) guiItems.add(effect);
    }

    static void worldShape(MaskEffect effect, org.joml.Matrix4fc view, List<Renderer.Draw> draws) {
        if (effect.draws == null) {
            effect.draws = new ArrayList<>();
            effect.view = new Matrix4f(view);
            worldItems.add(effect);
        }
        effect.draws.addAll(draws);
    }

    private static final Map<RenderPipeline, RenderPipeline> maskPipelines = new IdentityHashMap<>();

    // Even through-wall geometry must write depth in its own cleared mask.
    static RenderPipeline maskPipeline(RenderPipeline original) {
        return maskPipelines.computeIfAbsent(original, pipeline -> {
            var format = pipeline.getVertexFormatBinding(0);
            var snippet = pipeline == SkyblockerRenderPipelines.TEXTURE || pipeline == SkyblockerRenderPipelines.TEXTURE_THROUGH_WALLS ? RenderPipelines.GUI_TEXTURED_SNIPPET
                    : pipeline.getPrimitiveTopology() == PrimitiveTopology.LINES ? RenderPipelines.LINES_SNIPPET
                    : RenderPipelines.DEBUG_FILLED_SNIPPET;
            if (pipeline == RenderPipelines.TRANSLUCENT_BLOCK) return pipeline;
            return RenderPipeline.builder(snippet)
                    .withLocation(Identifier.fromNamespaceAndPath("neoscripts", "mask/shape_" + serial++))
                    .withVertexBinding(0, format)
                    .withPrimitiveTopology(pipeline.getPrimitiveTopology())
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(DepthStencilState.DEFAULT)
                    .withCull(false).build();
        });
    }

    private static void drawGuiShape(MaskEffect item) {
        if (item.atlas != null) {
            drawGuiBatch(item, List.of(), null);
            return;
        }
        // Keep face order and use a single shader mask across texture changes.
        for (int first = 0; first < item.vertices.size();) {
            var texture = item.vertices.get(first).texture;
            int end = first + 4;
            while (end < item.vertices.size() && java.util.Objects.equals(texture, item.vertices.get(end).texture))
                end += 4;
            drawGuiBatch(item, item.vertices.subList(first, end), texture);
            first = end;
        }
    }

    private static void drawGuiBatch(MaskEffect item, List<GuiVertex> batch, Identifier texture) {
        var pipeline = maskPipeline(SkyblockerRenderPipelines.TEXTURE);
        try (var bytes = new ByteBufferBuilder(4096)) {
            var out = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            var slot = item.atlas;
            if (slot != null) {
                float x = item.x, y = item.y, r = x + item.width, b = y + item.height;
                out.addVertex(x, y, 0).setUv(slot.u0(), slot.v0()).setColor(-1);
                out.addVertex(x, b, 0).setUv(slot.u0(), slot.v1()).setColor(-1);
                out.addVertex(r, b, 0).setUv(slot.u1(), slot.v1()).setColor(-1);
                out.addVertex(r, y, 0).setUv(slot.u1(), slot.v0()).setColor(-1);
            } else {
                for (var vertex : batch)
                    out.addVertex(vertex.x, vertex.y, 0).setUv(vertex.u, vertex.v).setColor(vertex.color);
            }
            try (var mesh = out.build()) {
                if (mesh == null) return;
                try (var vertices = RenderSystem.getDevice().createBuffer(() -> "Lua GUI shape",
                        GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer())) {
                    var view = new Matrix4f().translation(0, 0, -6000);
                    if (slot != null) {
                        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                        drawMaskBuffer(vertices, mesh.drawState().indexCount(),
                                TextureSetup.singleTexture(slot.textureView(), sampler), pipeline, view);
                    } else {
                        drawMaskBuffer(vertices, mesh.drawState().indexCount(),
                                texture == null ? whiteTexture() : texture, pipeline, view);
                    }
                }
            }
        }
    }

    private record TextMask(Font.PreparedText glyphs, Matrix4f pose, boolean gui, boolean throughWalls) {}

    public static void guiText(MaskEffect effect, Font font, String text, org.joml.Matrix3x2fc gui,
                               int x, int y, float scale, int color, boolean shadow) {
        var pose = new Matrix4f().m00(gui.m00()).m01(gui.m01()).m10(gui.m10()).m11(gui.m11())
                .m30(gui.m20()).m31(gui.m21()).translate(x, y, 0).scale(scale, scale, 1);
        effect.text = new TextMask(font.prepareText(text, 0, 0, color, shadow, 0), pose, true, true);
        float w = (font.width(text) + (shadow ? 1 : 0)) * pose.m00();
        float h = (font.lineHeight + (shadow ? 1 : 0)) * pose.m11();
        effect.x = Math.min(pose.m30(), pose.m30() + w);
        effect.y = Math.min(pose.m31(), pose.m31() + h);
        effect.width = Math.abs(w);
        effect.height = Math.abs(h);
        guiItems.add(effect);
    }

    public static void worldText(MaskEffect effect, Font.PreparedText glyphs, Matrix4f pose,
                                 org.joml.Matrix4fc view, boolean throughWalls) {
        effect.text = new TextMask(glyphs, pose, false, throughWalls);
        effect.view = new Matrix4f(view);
        worldItems.add(effect);
    }

    // The mask is a separate pass after level rendering. Use the font atlas
    // directly so it doesn't depend on world fog, lightmap or transparency passes.
    private static final class WorldGlyphPipelines {
        static final RenderPipeline COLOR = create(false);
        static final RenderPipeline GRAY = create(true);

        private static RenderPipeline create(boolean grayscale) {
            var builder = RenderPipeline.builder()
                    .withLocation(Identifier.fromNamespaceAndPath("neoscripts",
                            grayscale ? "mask/text_gray" : "mask/text_color"))
                    // #if MC_26_2
                    .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                    // #else
                    //| .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    //| .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    // #endif
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                    .withVertexShader("core/text").withFragmentShader("core/text")
                    .withShaderDefine("IS_GUI")
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(DepthStencilState.DEFAULT)
                    .withCull(false);
            if (grayscale) builder.withShaderDefine("IS_GRAYSCALE");
            return builder.build();
        }
    }

    // Batch consecutive glyphs that share a font atlas and pipeline, preserving
    // shadow, formatting and decoration order across atlas changes.
    private static void drawTextMask(TextMask text) {
        try (var bytes = new ByteBufferBuilder(4096)) {
            class GlyphBatch implements Font.GlyphVisitor {
                private RenderPipeline pipeline;
                private GpuTextureView atlas;
                private BufferBuilder buffer;

                public void acceptGlyph(TextRenderable.Styled glyph) { append(glyph); }
                public void acceptEffect(TextRenderable glyph) { append(glyph); }

                private void append(TextRenderable glyph) {
                    RenderPipeline next;
                    if (text.gui) {
                        // #if MC_26_4
                        //| next = glyph.guiPipeline().pipeline();
                        // #else
                        next = glyph.guiPipeline();
                        // #endif
                    } else {
                        next = glyph.guiPipeline() == RenderPipelines.GUI_TEXT_GRAYSCALE
                                ? WorldGlyphPipelines.GRAY : WorldGlyphPipelines.COLOR;
                    }
                    if (next != pipeline || atlas != glyph.textureView()) {
                        flush();
                        pipeline = next;
                        atlas = glyph.textureView();
                        buffer = new BufferBuilder(bytes, PrimitiveTopology.QUADS, pipeline.getVertexFormatBinding(0));
                    }
                    glyph.render(text.pose, buffer, LightCoordsUtil.FULL_BRIGHT, text.gui);
                }

                void flush() {
                    if (buffer == null) return;
                    try (var mesh = buffer.build()) {
                        if (mesh == null) return;
                        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                        var textures = TextureSetup.singleTexture(atlas, sampler);
                        try (var vertices = RenderSystem.getDevice().createBuffer(() -> "Lua text mask",
                                GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer())) {
                            var view = text.gui ? new Matrix4f().translation(0, 0, -6000)
                                    : RenderSystem.getModelViewMatrixCopy();
                            drawMaskBuffer(vertices, mesh.drawState().indexCount(), textures, pipeline, view);
                        }
                    }
                }
            }
            var batch = new GlyphBatch();
            text.glyphs.visit(batch);
            batch.flush();
        }
    }

    public static void guiItem(MaskEffect item, float x, float y, float scale) {
        item.x = x;
        item.y = y;
        item.width = item.height = 16f * scale;
        guiItems.add(item);
    }

    public static void hotbarItem(MaskEffect item, int x, int y) {
        item.hotbar = true;
        guiItem(item, x, y, 1);
    }

    // HUD extraction and container extraction can run in either order. Match
    // the carried icon by identity even when it exactly overlaps another slot.
    private static boolean extractingCarried;
    private static GuiItemRenderState carriedState;

    public static void extractingCarried(boolean active) {
        extractingCarried = active;
    }

    public static void captureGuiItem(GuiItemRenderState state) {
        if (extractingCarried) carriedState = state;
    }

    public static void carriedItem(MaskEffect effect) {
        effect.carried = true;
        guiItems.add(effect);
    }

    public static void matchGuiItem(GuiItemRenderState state, GuiItemAtlas.SlotView slot) {
        if (guiItems.isEmpty()) return;
        var pose = state.pose();
        float x = pose.m00() * state.x() + pose.m10() * state.y() + pose.m20();
        float y = pose.m01() * state.x() + pose.m11() * state.y() + pose.m21();
        for (var item : guiItems) {
            if (item.text != null || item.vertices != null) continue;
            if (item.carried != (state == carriedState)) continue;
            if (item.hotbar || item.carried) {
                if (item.carried || (item.atlas == null && state.x() == item.x && state.y() == item.y)) {
                    item.atlas = slot;
                    item.x = x;
                    item.y = y;
                    item.width = 16f * pose.m00();
                    item.height = 16f * pose.m11();
                }
                continue;
            }
            if (Math.abs(item.x - x) < .01f && Math.abs(item.y - y) < .01f &&
                    Math.abs(item.width - 16f * pose.m00()) < .016f) item.atlas = slot;
        }
    }

    private static final List<float[]> tooltipBounds = new ArrayList<>();

    private static final List<float[]> countBounds = new ArrayList<>();

    public static void itemCount(float x, float y, float width, float height) {
        countBounds.add(new float[]{x, y, width, height});
    }

    public static void tooltip(float x, float y, float width, float height) {
        tooltipBounds.add(new float[]{x, y, width, height});
    }

    public static void drawGuiItems(boolean under) {
        if (guiItems.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var main = mc.gameRenderer.mainRenderTarget();
        // Match GuiRenderer's orthographic projection. Rounded GUI dimensions
        // shift the mask when the window size isn't divisible by the GUI scale.
        var window = mc.gameRenderer.gameRenderState().windowRenderState;
        if (window.width <= 0 || window.height <= 0 || window.guiScale <= 0) return;
        float sx = (float) main.width * window.guiScale / window.width;
        float sy = (float) main.height * window.guiScale / window.height;
        try {
            List<int[]> occluders = new ArrayList<>();
            if (!under) {
                for (var box : tooltipBounds) {
                    var bounds = clipRect(new float[]{box[0] * sx, main.height - (box[1] + box[3]) * sy,
                            box[2] * sx, box[3] * sy}, 0, main);
                    if (bounds != null) occluders.add(bounds);
                }
            }
            var itemOccluders = new ArrayList<>(occluders);
            if (!under) {
                for (var box : countBounds) {
                    var bounds = clipRect(new float[]{box[0] * sx, main.height - (box[1] + box[3]) * sy,
                            box[2] * sx, box[3] * sy}, 0, main);
                    if (bounds != null) itemOccluders.add(bounds);
                }
            }
            boolean snapshot = false;
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            for (var item : guiItems) {
                var slot = item.atlas;
                var e = item.effect;
                if ((slot == null && item.text == null && item.vertices == null) || e.under != under) continue;
                if (!snapshot) {
                    snapshotItems(main, encoder);
                    snapshot = true;
                }
                float unit = (sx + sy) * .5f;
                float[] rect = {item.x * sx, main.height - (item.y + item.height) * sy,
                        item.width * sx, item.height * sy};
                var effect = new UiEffect(e.program, e.images, rect, e.radius * unit,
                        e.margin * unit, e.params, e.color, under);
                clearSilhouette();
                if (item.text != null) drawTextMask(item.text);
                else drawGuiShape(item);
                var exclusions = slot == null ? occluders : itemOccluders;
                if (item.prepass == null) {
                    renderEffect(encoder, effect, silhouetteMask, main, scratch, exclusions);
                } else {
                    heldIntermediate = ensureColorTarget(heldIntermediate, "Lua mask prepass", main.width, main.height);
                    renderInto(encoder, item.prepass, silhouetteMask, heldIntermediate, scratch, e.images,
                            uniformData(rect, effect.radius, e.params, e.color), true);
                    renderEffect(encoder, effect, silhouetteMask, main, silhouetteMask, exclusions,
                            heldIntermediate.getColorTextureView());
                }
            }
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("GUI mask shader failed", e);
        }
    }

    private static void snapshotItems(RenderTarget main, CommandEncoder encoder) {
        prepareScratch(main.width, main.height);
        encoder.copyTextureToTexture(main.getColorTexture(), scratch.getColorTexture(),
                0, 0, 0, 0, 0, main.width, main.height);
    }

    public static void submitWorldItem(MaskEffect item, ItemStackRenderState model, PoseStack pose,
                                       SubmitNodeCollector queue, org.joml.Matrix4fc view) {
        var previous = capturing;
        capturing = item;
        try {
            if (item != null) {
                item.view = new Matrix4f(view);
                worldItems.add(item);
            }
            model.submit(pose, queue, 0xF000F0, OverlayTexture.NO_OVERLAY, 0);
        } finally {
            capturing = previous;
        }
    }

    static void drawWorldItems(RenderTarget main) {
        if (worldItems.isEmpty()) return;
        try {
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            snapshotItems(main, encoder);
            for (var item : worldItems) {
                if (item.draws == null && item.text == null && item.layers.isEmpty() && item.meshes.isEmpty()) continue;
                clearSilhouette();
                // The level pass has popped the camera rotation. The pose already
                // contains the camera-relative translation, so restore rotation only.
                var modelView = RenderSystem.getModelViewStack();
                modelView.pushMatrix();
                try {
                    modelView.set(item.view);
                    if (item.draws != null) {
                        Renderer.applyViewOffsetZLayering(modelView);
                        if (!throughWalls(item.draws.getFirst().pipeline())) silhouetteMask.copyDepthFrom(main);
                        Renderer.drawMask(item.draws, silhouetteMask);
                    }
                    if (item.text != null) {
                        // The copied depth already includes the label. Match the original
                        // draw's view offset so the glyphs pass the equal-depth test.
                        Renderer.applyViewOffsetZLayering(modelView);
                        if (!item.text.throughWalls) silhouetteMask.copyDepthFrom(main);
                        drawTextMask(item.text);
                    }
                    item.layers.forEach(LuaPostEffects::drawLayer);
                    for (var mesh : item.meshes) {
                        drawMaskBuffer(mesh.vertices(), mesh.indexCount(),
                                mesh.texture() != null ? mesh.texture() : whiteTexture(), RenderPipelines.OUTLINE_NO_CULL);
                    }
                } finally {
                    modelView.popMatrix();
                }
                var e = item.effect;
                float[] rect = {0, 0, main.width, main.height};
                var uniforms = uniformData(rect, e.radius, e.params, e.color);
                if (item.prepass == null) {
                    renderInto(encoder, e.program, silhouetteMask, main, scratch, e.images, uniforms, false);
                } else {
                    // Same two-pass contract as held_outline. Only swap the color
                    // input so both passes keep the original mask depth.
                    heldIntermediate = ensureColorTarget(heldIntermediate, "Lua mask prepass", main.width, main.height);
                    renderInto(encoder, item.prepass, silhouetteMask, heldIntermediate, scratch, e.images, uniforms, true);
                    renderInto(encoder, e.program, silhouetteMask, main, silhouetteMask, e.images,
                            uniforms, false, null, heldIntermediate.getColorTextureView());
                }
            }
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("World mask shader failed", e);
        } finally {
            clearWorldItems();
        }
    }

    private static boolean throughWalls(RenderPipeline p) {
        return p == SkyblockerRenderPipelines.LINES_THROUGH_WALLS || p == SkyblockerRenderPipelines.FILLED_THROUGH_WALLS
                || p == SkyblockerRenderPipelines.QUADS_THROUGH_WALLS || p == SkyblockerRenderPipelines.TEXTURE_THROUGH_WALLS
                || p == SkyblockerRenderPipelines.CYLINDER_THROUGH_WALLS || p == SkyblockerRenderPipelines.CIRCLE_THROUGH_WALLS
                || p == SkyblockerRenderPipelines.CIRCLE_LINES_THROUGH_WALLS;
    }

    private static void clearWorldItems() {
        Renderer.releaseMasks();
        worldItems.forEach(MaskEffect::release);
        worldItems.clear();
    }

    public static void selectHands(int main, int off) {
        var player = Minecraft.getInstance().player;
        boolean right = player != null && player.getMainArm() == HumanoidArm.RIGHT;
        rightMask = right ? main : off;
        leftMask = right ? off : main;
    }

    public static void captureHand(ItemDisplayContext context, PoseStack pose, List<BakedQuad> quads) {
        if (quads.isEmpty()) return;
        if (capturing != null) {
            capturing.layers.add(new HandLayer(new Matrix4f(pose.last().pose()), List.copyOf(quads), -1));
            return;
        }
        if (held == null && combined == null) return;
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
    public static void captureSpecialHandModel(Model model, Object state, PoseStack pose, RenderType type,
                                               // #if MC_26_2
                                               TextureAtlasSprite sprite,
                                               // #else
                                               //| UvMapping sprite,
                                               // #endif
                                               int light, int overlay) {
        ItemDisplayContext context = WorldShaders.itemContext();
        if (capturing == null && (context == null || (held == null && combined == null))) return;
        int color = capturing != null ? -1 : switch (context) {
            case FIRST_PERSON_LEFT_HAND -> combined != null ? -1 : leftMask;
            case FIRST_PERSON_RIGHT_HAND -> combined != null ? -1 : rightMask;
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
            model.renderToBuffer(pose, sprite == null ? out : sprite.wrap(out), light, overlay, color);
            try (MeshData mesh = out.build()) {
                if (mesh != null) {
                    // The outline shader discards transparent texels, including the empty hat layer of a skull.
                    var setup = ((RenderTypeAccessor) type).neo$state();
                    var binding = ((RenderSetupAccessor) (Object) setup).neo$textures().get("Sampler0");
                    Identifier texture = binding instanceof TextureBindingAccessor b ? b.neo$location() : null;
                    int count = mesh.drawState().indexCount();
                    // Copy the mesh into a GPU-owned buffer before ByteBufferBuilder closes.
                    GpuBuffer vertices = RenderSystem.getDevice().createBuffer(
                            () -> "Held special model mask vertices", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                    (capturing == null ? specialHandMeshes : capturing.meshes).add(new SpecialHandMesh(vertices, count, texture));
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
            // #if MC_26_4
            //| whiteMaskTexture.register(Minecraft.getInstance().getTextureManager(), id);
            // #else
            Minecraft.getInstance().getTextureManager().register(id, whiteMaskTexture);
            // #endif
            return id;
        }
        return Identifier.fromNamespaceAndPath("neoscripts", "hand_mask_white");
    }

    // #if MC_26_2
    public static void drawHands(FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage) {
        dispatcher.renderAllFeatures(storage);
    // #else
    //| public static void drawHands() {
    // #endif
        // Combined mode takes priority over separate outlines. Do not clear the
        // arm between draws: the shader must see a single alpha silhouette.
        if (combined != null) {
            if (!armCaptured && handLayers.isEmpty() && specialHandMeshes.isEmpty()) return;
            if (!armCaptured) clearSilhouette();
            for (var layer : handLayers) drawLayer(layer);
            handLayers.clear();
            drawSpecialHandMeshes();
            armCaptured = false;
            compositeSilhouette(combined);
            return;
        }
        if (armCaptured && armOutline != null) {
            compositeSilhouette(armOutline);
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
        clearSilhouette();
        for (var layer : handLayers) drawLayer(layer);
        handLayers.clear();
        drawSpecialHandMeshes();
        if (heldPrepass == null) {
            compositeSilhouette(held);
        } else {
            var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
            heldIntermediate = ensureColorTarget(heldIntermediate, "Lua held prepass", main.width, main.height);
            prepareScratch(main.width, main.height);
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            renderInto(encoder, heldPrepass, silhouetteMask, heldIntermediate, null, null, null, true);
            renderInto(encoder, held, heldIntermediate, scratch, silhouetteMask, imagesByProgram.get(held), null, true);
            // #if MC_26_4
            //| scratch.blitAndBlendToTexture(main.getColorTextureView());
            // #else
            scratch.blitAndBlendToTexture(main.getColorTextureView(), main.getDepthTextureView());
            // #endif
        }
    }

    // Capture while the player model still has the pose and sleeve visibility of this arm.
    public static void captureArm(PoseStack pose, ModelPart arm, Identifier skin, int light) {
        if (armOutline == null && combined == null) return;
        try (var bytes = new ByteBufferBuilder(4096)) {
            var out = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            arm.render(pose, out, light, OverlayTexture.NO_OVERLAY);
            try (var mesh = out.build()) {
                if (mesh == null) return;
                if (!armCaptured) clearSilhouette();
                drawMaskMesh(mesh, skin);
                armCaptured = true;
            }
        }
    }

    private static void clearSilhouette() {
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (silhouetteMask == null)
            // #if MC_26_2
            silhouetteMask = new TextureTarget("Lua silhouette mask", main.width, main.height, true, GpuFormat.RGBA8_UNORM);
            // #else
            //| silhouetteMask = new TextureTarget("Lua silhouette mask", main.width, main.height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
            // #endif
        else if (silhouetteMask.width != main.width || silhouetteMask.height != main.height)
            silhouetteMask.resize(main.width, main.height);

        // JOML's no-arg Vector4f has w=1. The edge shader needs zero alpha outside the model.
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                silhouetteMask.getColorTexture(), new Vector4f(0.0f), silhouetteMask.getDepthTexture(), 0.0);
    }

    private static void compositeSilhouette(Program program) {
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        drawPass(program, silhouetteMask);
        // #if MC_26_4
        //| scratch.blitAndBlendToTexture(main.getColorTextureView());
        // #else
        scratch.blitAndBlendToTexture(main.getColorTextureView(), main.getDepthTextureView());
        // #endif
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
        try {
            for (var mesh : specialHandMeshes) {
                drawMaskBuffer(mesh.vertices(), mesh.indexCount(),
                        mesh.texture() != null ? mesh.texture() : whiteTexture(), RenderPipelines.OUTLINE_NO_CULL);
            }
        } finally {
            specialHandMeshes.forEach(SpecialHandMesh::close);
            specialHandMeshes.clear();
        }
    }

    private static void drawMaskMesh(MeshData mesh, Identifier textureId) {
        drawMaskMesh(mesh, textureId, RenderPipelines.OUTLINE_NO_CULL);
    }

    private static void drawMaskMesh(MeshData mesh, Identifier textureId, RenderPipeline pipeline) {
        try (var vertices = RenderSystem.getDevice().createBuffer(() -> "Silhouette vertices",
                GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer())) {
            drawMaskBuffer(vertices, mesh.drawState().indexCount(), textureId, pipeline);
        }
    }

    private static void drawMaskBuffer(GpuBuffer vertices, int count, Identifier textureId, RenderPipeline pipeline) {
        drawMaskBuffer(vertices, count, textureId, pipeline, RenderSystem.getModelViewMatrixCopy());
    }

    private static void drawMaskBuffer(GpuBuffer vertices, int count, Identifier textureId, RenderPipeline pipeline, Matrix4f view) {
        var texture = Minecraft.getInstance().getTextureManager().getTexture(textureId);
        // #if MC_26_4
        //| var setup = TextureSetup.singleTexture(texture.textureView(), texture.sampler());
        // #else
        var setup = TextureSetup.singleTexture(texture.getTextureView(), texture.getSampler());
        // #endif
        drawMaskBuffer(vertices, count, setup, pipeline, view);
    }

    private static void drawMaskBuffer(GpuBuffer vertices, int count, TextureSetup setup,
                                       RenderPipeline pipeline, Matrix4f view) {
        var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        var indexBuffer = indices.getBuffer(count);
        var transforms = RenderSystem.getDynamicUniforms().writeTransform(view);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                     // #if MC_26_4
                     //| () -> "Lua silhouette", net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH, silhouetteMask.getColorTextureView(), Optional.empty(),
                     // #else
                     () -> "Lua silhouette", silhouetteMask.getColorTextureView(), Optional.empty(),
                     // #endif
                     silhouetteMask.getDepthTextureView(), OptionalDouble.empty())) {
            // #if MC_26_2
            pass.setPipeline(pipeline);
            // #elif MC_26_4
            //| pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
            // #else
            //| pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            // #endif
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            // #if MC_26_2
            pass.bindTexture("Sampler0", setup.texure0(), setup.sampler0());
            // #else
            //| pass.setUniform("Sampler0", setup.texure0(), setup.sampler0());
            // #endif
            pass.setVertexBuffer(0, vertices.slice());
            pass.setIndexBuffer(indexBuffer, indices.type());
            pass.drawIndexed(count, 1, 0, 0, 0);
        }
    }

    public static void selectBlocks(LuaValue source, Map<String, String> images, CameraRenderState camera, Set<Block> blocks,
                                    int radius, boolean separate, String model, OutlineDepth depth, BiPredicate<BlockState, BlockPos> condition) throws IOException {
        var selection = new BlockMask(camera, blocks, radius, separate, model, condition);
        use("block_outline", source, images);
        blockMask = selection;
        blockDepth = depth;
    }

    public static void useOutline(LuaValue source, Map<String, String> images, OutlineDepth depth) throws IOException {
        use("outline", source, images);
        entityDepth = depth;
    }

    // Called after the outline clear and opaque terrain, before translucent terrain.
    public static void prepareDepth(RenderTarget main, RenderTarget entities) {
        if (entityDepth != OutlineDepth.ALWAYS && entities != null) {
            entities.copyDepthFrom(main);
            entityDepthReady = true;
        }
        if (blockDepth != OutlineDepth.ALWAYS && blockMask != null && !blockMask.empty()) {
            clearSilhouette();
            silhouetteMask.copyDepthFrom(main);
            blockDepthReady = true;
        }
    }

    public static RenderPipeline entityPipeline(RenderPipeline original) {
        return entityDepthReady ? entityDepth.apply(original) : original;
    }


    public static boolean hasOutline() {
        return outline != null;
    }

    // A 2D program applies to the ImGui draw data rendered by the script that
    // requests it. Its InSampler is the finished 2D layer with straight alpha;
    // SceneSampler is the frame already underneath it. Alpha blends over the main
    // framebuffer, so zero alpha leaves the screen untouched. Rect effects use the
    // Shader2D uniform block and blend either below or above that UI layer.
    public static void clear2D() {
        ui = null;
        uiEffects.clear();
    }

    public static boolean has2D() { return ui != null || !uiEffects.isEmpty(); }

    public static void use2D(LuaValue input, Map<String, String> images, float[] params, float[] color) throws IOException {
        var compiled = compile("2d", input, images);
        ui = new UiPass(compiled.program, compiled.images, copy4(params, 0f), copy4(color, 1f));
    }

    public static void add2DEffect(LuaValue input, Map<String, String> images, float[] rect, float radius,
                                   float margin, float[] params, float[] color, boolean under) throws IOException {
        var compiled = compile("2d_effect", input, images);
        uiEffects.add(new UiEffect(compiled.program, compiled.images, copy4(rect, 0f), Math.max(radius, 0f),
                Math.max(margin, 0f), copy4(params, 0f), copy4(color, 1f), under));
    }

    // HUD extraction precedes GUI rendering. Keep these requests independent of
    // ImGui's per-script layer and the world renderer's beginFrame reset.
    private static final List<UiEffect> hudShaders = new ArrayList<>();

    public static void addHudShader(LuaValue input, Map<String, String> images, float[] rect, float radius,
                                    float margin, float[] params, float[] color, boolean under) throws IOException {
        var compiled = compile(rect == null ? "2d" : "2d_effect", input, images);
        hudShaders.add(new UiEffect(compiled.program, compiled.images, rect, radius, margin, params, color, under));
    }

    public static void clearHudShaders() {
        tooltipBounds.clear();
        countBounds.clear();
        extractingCarried = false;
        carriedState = null;
        guiItems.clear();
        hudShaders.clear();
    }

    public static void drawHudShaders(RenderTarget main, boolean under) {
        if (main == null || hudShaders.isEmpty()) return;
        for (var effect : hudShaders) {
            if (effect.under != under) continue;
            try {
                prepareScratch(main.width, main.height);
                var encoder = RenderSystem.getDevice().createCommandEncoder();
                if (effect.rect == null) {
                    var rect = new float[]{0f, 0f, main.width, main.height};
                    renderInto(encoder, effect.program, main, scratch, main, effect.images,
                            uniformData(rect, 0f, effect.params, effect.color), true);
                    // #if MC_26_4
                    //| scratch.blitAndBlendToTexture(main.getColorTextureView());
                    // #else
                    scratch.blitAndBlendToTexture(main.getColorTextureView(), main.getDepthTextureView());
                    // #endif
                } else {
                    // Snapshot before blending so neither sampler reads the active attachment.
                    encoder.copyTextureToTexture(main.getColorTexture(), scratch.getColorTexture(),
                            0, 0, 0, 0, 0, main.width, main.height);
                    renderEffect(encoder, effect, scratch, main, scratch);
                }
            } catch (RuntimeException e) {
                com.mojang.logging.LogUtils.getLogger().error("HUD shader pass failed", e);
            }
        }
    }

    private static float[] copy4(float[] values, float fallback) {
        var result = new float[]{fallback, fallback, fallback, fallback};
        if (values != null) for (int i = 0; i < 4 && i < values.length; i++) result[i] = values[i];
        return result;
    }

    private static TextureTarget ensureColorTarget(TextureTarget target, String label, int width, int height) {
        LuaNativeStages.allocatingStorage = true;
        try {
            // #if MC_26_2
            if (target == null) return new TextureTarget(label, width, height, false, GpuFormat.RGBA8_UNORM);
            // #else
            //| if (target == null) return new TextureTarget(label, width, height, GpuFormat.RGBA8_UNORM, null);
            // #endif
            if (target.width != width || target.height != height) target.resize(width, height);
            return target;
        } finally {
            LuaNativeStages.allocatingStorage = false;
        }
    }

    // Each script finishes drawing before the next one starts. Reuse this pair
    // across scripts and keep the regular 2D layer free for whole-UI effects.
    private static TextureTarget textMask, textAtlas;

    public static final class TextPass {
        private final Compiled compiled;
        private final float[] uniforms;
        private final int[] clip;

        public TextPass(LuaValue source, Map<String, String> images, float[] params, float[] color,
                        int width, int height, int margin) throws IOException {
            compiled = compile("imgui_text", source, images);
            uniforms = uniformData(new float[]{0, 0, width, height}, margin, params, color);
            clip = new int[]{0, 0, width + 2 * margin, height + 2 * margin};
        }

        public void place(int left, int bottom) {
            clip[0] = left;
            clip[1] = bottom;
            uniforms[0] = left + uniforms[12];
            uniforms[1] = bottom + uniforms[12];
        }
    }

    public static TextureTarget prepareText(int width, int height) {
        textMask = ensureColorTarget(textMask, "ImGui glyph mask", width, height);
        textAtlas = ensureColorTarget(textAtlas, "ImGui shaded labels", width, height);
        return textAtlas;
    }

    public static TextureTarget textMask() { return textMask; }

    public static void shadeText(List<TextPass> passes) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorTexture(textAtlas.getColorTexture(), new Vector4f(0f));
        for (var pass : passes) {
            // ImGui performs the alpha blend when it draws the resulting image.
            renderInto(encoder, pass.compiled.program, textMask, textAtlas, null,
                    pass.compiled.images, pass.uniforms, false, pass.clip);
        }
        encoder.submit();
    }

    public static TextureTarget prepare2D(int width, int height) {
        uiCanvas = ensureColorTarget(uiCanvas, "Lua 2D layer", width, height);
        uiLayer = ensureColorTarget(uiLayer, "Lua 2D input", width, height);
        return uiCanvas;
    }

    public static void draw2D(RenderTarget main) {
        UiPass pass = ui;
        var effects = new ArrayList<>(uiEffects);
        ui = null;
        uiEffects.clear();
        if ((pass == null && effects.isEmpty()) || uiCanvas == null || uiLayer == null) return;
        if (uiCanvas.width != main.width || uiCanvas.height != main.height) return;
        try {
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            renderInto(encoder, resolve2D(), uiCanvas, uiLayer, null, null, null, true);
            var fullRect = new float[]{0f, 0f, main.width, main.height};
            if (effects.isEmpty()) {
                prepareScratch(main.width, main.height);
                renderInto(encoder, pass.program, uiLayer, scratch, main, pass.images,
                        uniformData(fullRect, 0f, pass.params, pass.color), true);
                // Keep the straight-alpha result in scratch so alpha blends over the frame.
                // #if MC_26_4
                //| scratch.blitAndBlendToTexture(main.getColorTextureView());
                // #else
                scratch.blitAndBlendToTexture(main.getColorTextureView(), main.getDepthTextureView());
                // #endif
                return;
            }
            TextureTarget base = uiLayer;
            if (pass != null) {
                uiResolved = ensureColorTarget(uiResolved, "Lua 2D base", main.width, main.height);
                renderInto(encoder, pass.program, uiLayer, uiResolved, main, pass.images,
                        uniformData(fullRect, 0f, pass.params, pass.color), true);
                base = uiResolved;
            }
            uiComposite = ensureColorTarget(uiComposite, "Lua 2D composite", main.width, main.height);
            encoder.clearColorTexture(uiComposite.getColorTexture(), new Vector4f(0.0f));
            for (var effect : effects) if (effect.under)
                renderEffect(encoder, effect, base, uiComposite, main);
            renderInto(encoder, uiBlit(), base, uiComposite, null, null, null, false);
            for (var effect : effects) if (!effect.under)
                renderEffect(encoder, effect, base, uiComposite, main);
            renderInto(encoder, resolve2D(), uiComposite, uiLayer, null, null, null, true);
            // #if MC_26_4
            //| uiLayer.blitAndBlendToTexture(main.getColorTextureView());
            // #else
            uiLayer.blitAndBlendToTexture(main.getColorTextureView(), main.getDepthTextureView());
            // #endif
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("2D shader pass failed", e);
        }
    }

    private static Program resolve2D() {
        if (uiResolve != null) return uiResolve;
        try {
            var key = LuaShaderStages.read("2d_resolve", LuaValue.valueOf(RESOLVE_2D_FRAGMENT), List.of());
            var program = create(key);
            precompile(key, program);
            uiResolve = program;
            return program;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Cannot compile 2D resolve shader", e);
        }
    }

    private static Program uiBlit() {
        if (uiBlit != null) return uiBlit;
        try {
            var key = LuaShaderStages.read("2d_blend", LuaValue.valueOf(BLIT_FRAGMENT), List.of());
            var program = create(key);
            precompile(key, program);
            uiBlit = program;
            return program;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Cannot compile 2D blend shader", e);
        }
    }

    private static float[] uniformData(float[] rect, float radius, float[] params, float[] color) {
        return new float[]{rect[0], rect[1], rect[2], rect[3], params[0], params[1], params[2], params[3],
                color[0], color[1], color[2], color[3], radius, 0f, 0f, 0f};
    }

    private static void renderEffect(CommandEncoder encoder, UiEffect effect, RenderTarget base,
                                     RenderTarget composite, RenderTarget main) {
        renderEffect(encoder, effect, base, composite, main, List.of());
    }

    private static void renderEffect(CommandEncoder encoder, UiEffect effect, RenderTarget base,
                                     RenderTarget composite, RenderTarget main, List<int[]> occluders) {
        renderEffect(encoder, effect, base, composite, main, occluders, base.getColorTextureView());
    }

    private static void renderEffect(CommandEncoder encoder, UiEffect effect, RenderTarget base,
                                     RenderTarget composite, RenderTarget main, List<int[]> occluders, GpuTextureView input) {
        int[] clip = clipRect(effect.rect, effect.margin, composite);
        if (clip == null) return;
        List<int[]> regions = List.of(clip);
        for (var box : occluders) {
            if (box[0] >= clip[0] + clip[2] || box[1] >= clip[1] + clip[3]
                    || box[0] + box[2] <= clip[0] || box[1] + box[3] <= clip[1]) continue;
            var visible = new ArrayList<int[]>();
            for (var region : regions) subtractTooltip(region, box, visible);
            regions = visible;
        }
        for (var region : regions) {
            renderInto(encoder, effect.program, base, composite, main, effect.images,
                    uniformData(effect.rect, effect.radius, effect.params, effect.color), false, region, input);
        }
    }

    // The GUI is already composited. Leave tooltip pixels untouched, including
    // where only the outline margin overlaps the tooltip.
    private static void subtractTooltip(int[] r, int[] box, List<int[]> out) {
        int right = r[0] + r[2], top = r[1] + r[3];
        int x0 = Math.max(r[0], box[0]), y0 = Math.max(r[1], box[1]);
        int x1 = Math.min(right, box[0] + box[2]), y1 = Math.min(top, box[1] + box[3]);
        if (x1 <= x0 || y1 <= y0) {
            out.add(r);
            return;
        }
        if (y0 > r[1]) out.add(new int[]{r[0], r[1], r[2], y0 - r[1]});
        if (y1 < top) out.add(new int[]{r[0], y1, r[2], top - y1});
        if (x0 > r[0]) out.add(new int[]{r[0], y0, x0 - r[0], y1 - y0});
        if (x1 < right) out.add(new int[]{x1, y0, right - x1, y1 - y0});
    }

    private static int[] clipRect(float[] rect, float m, RenderTarget composite) {
        int x0 = Math.max(0, (int)Math.floor(rect[0] - m));
        int y0 = Math.max(0, (int)Math.floor(rect[1] - m));
        int x1 = Math.min(composite.width, (int)Math.ceil(rect[0] + rect[2] + m));
        int y1 = Math.min(composite.height, (int)Math.ceil(rect[1] + rect[3] + m));
        if (x1 <= x0 || y1 <= y0) return null;
        return new int[]{x0, y0, x1 - x0, y1 - y0};
    }

    private static void write2DParams(CommandEncoder encoder, float[] data) {
        if (uiParams == null) uiParams = RenderSystem.getDevice().createBuffer(
                () -> "Lua 2D params", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 64);
        UI_PARAMS_BYTES.clear();
        for (int i = 0; i < 16; i++) UI_PARAMS_BYTES.putFloat(data[i]);
        UI_PARAMS_BYTES.flip();
        encoder.writeToBuffer(uiParams.slice(), UI_PARAMS_BYTES);
    }

    public static void draw(RenderTarget main, RenderTarget mask, boolean hasMask) {
        if (world != null) drawPass(world, main);
        // The hand pass runs later and clears this private target before its first draw.
        if (blockMask != null && !blockMask.empty()) {
            if (!blockDepthReady) clearSilhouette();
            var pipeline = blockDepth.blockPipeline();
            blockMask.draw((mesh, atlas) -> drawMaskMesh(mesh, atlas != null ? atlas : whiteTexture(), pipeline));
            compositeSilhouette(blockProgram);
        }
        if (hasMask && outline != null) drawPass(outline, mask);
        // NeoForge 26.3+ uploads its vertices later in GameRenderer.AfterLevel.
        if (!RenderHelper.DRAWS_AFTER_LEVEL) drawWorldItems(main);
    }

    private static void prepareScratch(int w, int h) {
        LuaNativeStages.allocatingStorage = true;
        try {
            // #if MC_26_2
            if (scratch == null) scratch = new TextureTarget("Lua post effects", w, h, false, GpuFormat.RGBA8_UNORM);
            // #else
            //| if (scratch == null) scratch = new TextureTarget("Lua post effects", w, h, GpuFormat.RGBA8_UNORM, null);
            // #endif
            else if (scratch.width != w || scratch.height != h) scratch.resize(w, h);
        } finally {
            LuaNativeStages.allocatingStorage = false;
        }
    }

    private static void renderInto(CommandEncoder encoder, Program program, RenderTarget input, RenderTarget output,
                                   RenderTarget scene, Map<String, AbstractTexture> images, float[] params, boolean clear) {
        renderInto(encoder, program, input, output, scene, images, params, clear, null);
    }

    private static void renderInto(CommandEncoder encoder, Program program, RenderTarget input, RenderTarget output,
                                   RenderTarget scene, Map<String, AbstractTexture> images, float[] params,
                                   boolean clear, int[] scissor) {
        renderInto(encoder, program, input, output, scene, images, params, clear, scissor, input.getColorTextureView());
    }

    private static void renderInto(CommandEncoder encoder, Program program, RenderTarget input, RenderTarget output,
                                   RenderTarget scene, Map<String, AbstractTexture> images, float[] params,
                                   boolean clear, int[] scissor, GpuTextureView sourceView) {
        if (program.compute != null) {
            program.compute.dispatch(input, output);
            return;
        }
        if (program.params) write2DParams(encoder, params);
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        Optional<Vector4fc> clearColor = clear ? Optional.of(new Vector4f(0.0f)) : Optional.empty();
        // #if MC_26_4
        //| try (var pass = encoder.createRenderPass(() -> "Lua post effect", net.minecraft.client.renderer.RenderPassLayouts.COLOR_ONLY, output.getColorTextureView(), clearColor)) {
        // #else
        try (var pass = encoder.createRenderPass(() -> "Lua post effect", output.getColorTextureView(), clearColor)) {
        // #endif
            // #if MC_26_2
            pass.setPipeline(program.pipeline);
            // #else
            //| pass.setPipeline(compiledPrograms.get(program));
            // #endif
            RenderSystem.bindDefaultUniforms(pass);
            // #if MC_26_2
            pass.bindTexture("InSampler", sourceView, sampler);
            if (program.depth) pass.bindTexture("DepthSampler", input.getDepthTextureView(), sampler);
            if (program.scene && scene != null) pass.bindTexture("SceneSampler", scene.getColorTextureView(), sampler);
            // #else
            //| pass.setUniform("InSampler", sourceView, sampler);
            //| if (program.depth) pass.setUniform("DepthSampler", input.getDepthTextureView(), sampler);
            //| if (program.scene && scene != null) pass.setUniform("SceneSampler", scene.getColorTextureView(), sampler);
            // #endif
            if (program.params) pass.setUniform("Shader2D", uiParams);
            bindImages(pass, images);
            if (scissor != null) pass.enableScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
            program.extra.draw(() -> pass.draw(3, 1, 0, 0));
        }
    }

    private static void drawPass(Program program, RenderTarget target) {
        prepareScratch(target.width, target.height);
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        renderInto(encoder, program, target, scratch, null, imagesByProgram.get(program), null, true);
        // The hand pass composites scratch directly. Preserve its input mask for the whole frame.
        if (target != silhouetteMask) {
            encoder.copyTextureToTexture(scratch.getColorTexture(), target.getColorTexture(), 0, 0, 0, 0, 0, target.width, target.height);
        }
    }

    public static void close() {
        clearHudShaders();
        clearWorldItems();
        maskPipelines.clear();
        if (scratch != null) scratch.destroyBuffers();
        scratch = null;
        if (silhouetteMask != null) silhouetteMask.destroyBuffers();
        silhouetteMask = null;
        if (heldIntermediate != null) heldIntermediate.destroyBuffers();
        heldIntermediate = null;
        if (textMask != null) textMask.destroyBuffers();
        textMask = null;
        if (textAtlas != null) textAtlas.destroyBuffers();
        textAtlas = null;
        if (uiCanvas != null) uiCanvas.destroyBuffers();
        uiCanvas = null;
        if (uiLayer != null) uiLayer.destroyBuffers();
        uiLayer = null;
        if (uiComposite != null) uiComposite.destroyBuffers();
        uiComposite = null;
        if (uiResolved != null) uiResolved.destroyBuffers();
        uiResolved = null;
        if (uiParams != null) uiParams.close();
        uiParams = null;
        if (uiResolve != null) uiResolve.close();
        uiResolve = null;
        if (uiBlit != null) uiBlit.close();
        uiBlit = null;
        programs.values().forEach(Program::close);
        WorldShaders.releaseSurfaces();
        programs.clear();
        files.clear();
        failedPrograms.clear();
        beginFrame();
    }
}

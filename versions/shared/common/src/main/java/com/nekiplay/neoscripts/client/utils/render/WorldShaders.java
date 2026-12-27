package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.luaj.vm2.LuaValue;
import java.io.*;
import java.util.*;

public final class WorldShaders {
    private static final Set<String> GROUPS = Set.of("hands", "players", "mobs", "items", "held", "third_person_held", "ground", "sky", "map",
            "player_armor", "horse_armor", "saddle");
    private static final Map<File, Asset> cache = new HashMap<>();
    private static final Map<Object, Identifier> bindings = new HashMap<>();
    public interface DroppedItem {
        net.minecraft.world.item.ItemStack neo$stack();
    }

    private static final Map<String, Set<ItemStack>> equipmentFilters = new HashMap<>();

    private record SurfaceKey(String target, Identifier original, boolean cross) {}
    private static final Map<SurfaceKey, Surface> surfaces = new HashMap<>();

    // #if MC_26_4
    //| private static final class Surface extends DynamicTexture {
    //|     final Identifier id = Identifier.fromNamespaceAndPath("neoscripts", "surface/" + serial++);
    //|     long used = -1;
    //|     Surface(int width, int height) { super(surfaceResources(width, height)); }
    //| }
    // #else
    private static final class Surface extends AbstractTexture {
        final Identifier id = Identifier.fromNamespaceAndPath("neoscripts", "surface/" + serial++);
        long used = -1;
        Surface(int width, int height) {
            var device = RenderSystem.getDevice();
            texture = device.createTexture(id::toString, GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                    GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            textureView = device.createTextureView(texture);
        }
    }
    // #endif

    static boolean isSurface(String target) {
        return switch (target) {
            case "player_armor", "horse_armor", "saddle", "sky" -> true;
            default -> false;
        };
    }

    private static Identifier surface(String target, Identifier original) {
        boolean sky = target.equals("sky");
        var key = new SurfaceKey(target, original, sky && cross);
        var manager = Minecraft.getInstance().getTextureManager();
        var output = surfaces.get(key);
        if (output == null) {
            output = new Surface(sky ? (cross ? 1024 : 512) : 512, sky ? (cross ? 768 : 512) : 256);
            // #if MC_26_4
            //| output.register(manager, output.id);
            // #else
            manager.register(output.id, output);
            // #endif
            surfaces.put(key, output);
        }
        if (output.used != frame) {
            LuaPostEffects.drawSurface(target, manager.getTexture(original), output);
            output.used = frame;
        }
        return output.id;
    }

    static void releaseSurfaces() {
        for (var output : surfaces.values()) Minecraft.getInstance().getTextureManager().release(output.id);
        surfaces.clear();
    }

    public static void bindSurface(String target, LuaValue source, String layout, Set<ItemStack> selected, Map<String, String> images) throws IOException {
        if (!layout.equals("auto") && !layout.equals("repeat") && !layout.equals("cross"))
            throw new IOException("Expected auto, repeat or cross");
        String text = source.istable() ? "" : source.checkjstring();
        String lower = text.toLowerCase(Locale.ROOT);
        if (source.istable() || text.stripLeading().startsWith("#version") || text.contains("\n")
                || lower.endsWith(".frag") || lower.endsWith(".fsh") || lower.endsWith(".glsl")) {
            LuaPostEffects.use(target, source, images);
            bindings.remove(target);
            if (target.equals("sky")) {
                cross = layout.equals("cross");
                // Sky requests draw immediately, so a later request in this frame must refresh the output.
                var original = Identifier.withDefaultNamespace("textures/environment/end_sky.png");
                var existing = surfaces.get(new SurfaceKey(target, original, cross));
                if (existing != null) existing.used = -1;
                bindings.put(target, surface(target, original));
            }
        } else {
            if (!images.isEmpty()) throw new IOException("Named textures require a GLSL source");
            bind(target, text, layout);
            LuaPostEffects.resetSurface(target);
        }
        if (selected == null) equipmentFilters.remove(target);
        else equipmentFilters.put(target, selected);
    }

    public static Identifier equipmentImage(String target, ItemStack stack, Identifier original) {
        var selected = equipmentFilters.get(target);
        if (selected != null && !selected.contains(stack)) return null;
        return LuaPostEffects.hasSurface(target) ? surface(target, original) : get(target);
    }

    private static long frame;
    private static int serial;

    private static final class Asset {
        final ShaderImage image;
        final Identifier id = Identifier.fromNamespaceAndPath("neoscripts", "world_shader/" + serial++);
        final DynamicTexture texture;
        final long start = System.nanoTime();
        long used;
        int current;

        Asset(File file) throws IOException {
            image = ShaderImage.read(file);
            var pixels = new NativeImage(image.width(), image.height(), false);
            copy(pixels, image.frames().getFirst());
            texture = new DynamicTexture(id::toString, pixels);
            // #if MC_26_4
            //| texture.register(Minecraft.getInstance().getTextureManager(), id);
            // #else
            Minecraft.getInstance().getTextureManager().register(id, texture);
            // #endif
        }

        void copy(NativeImage pixels, int[] colors) {
            for (int y = 0, i = 0; y < image.height(); y++)
                for (int x = 0; x < image.width(); x++)
                    pixels.setPixel(x, y, colors[i++]);
        }

        void update() {
            if (used == frame) return;
            used = frame;
            int next = image.frame((System.nanoTime() - start) / 1_000_000);
            if (next != current) {
                copy(texture.getPixels(), image.frames().get(next));
                texture.upload();
                current = next;
            }
        }
    }

    public static void beginFrame() {
        LuaPostEffects.beginFrame();
        frame++;
        bindings.clear();
        equipmentFilters.clear();
        surfaces.values().removeIf(output -> {
            if (frame - output.used <= 3) return false;
            Minecraft.getInstance().getTextureManager().release(output.id);
            return true;
        });
        cache.values().removeIf(asset -> {
            if (frame - asset.used <= 3) return false;
            Minecraft.getInstance().getTextureManager().release(asset.id);
            return true;
        });
    }

    private static final ThreadLocal<ItemDisplayContext> itemContext = new ThreadLocal<>();

    public static void setItemContext(ItemDisplayContext context) { itemContext.set(context); }
    public static void clearItemContext() { itemContext.remove(); }
    public static ItemDisplayContext itemContext() { return itemContext.get(); }

    public static Identifier specialItemImage() {
        ItemDisplayContext context = itemContext.get();
        if (context == null) return null;
        boolean thirdPerson = context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        boolean firstPerson = context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        if (!thirdPerson && !firstPerson) return null;
        Identifier id = thirdPerson ? get("third_person_held") : null;
        return id != null ? id : get("held");
    }

    private static final ThreadLocal<Boolean> mapPlane = ThreadLocal.withInitial(() -> false);

    public static void beginMapPlane() {
        mapPlane.set(true);
    }

    public static Identifier consumeMapPlane() {
        if (!mapPlane.get()) return null;
        mapPlane.set(false);
        return get("map");
    }

    public static void endMapPlane() {
        mapPlane.set(false);
    }

    private static boolean cross;

    public static boolean isCross() {
        return cross;
    }

    static AbstractTexture samplerImage(String path) throws IOException {
        return loadImage(path).texture;
    }

    private static Asset loadImage(String path) throws IOException {
        File file = new File(path).getAbsoluteFile();
        Asset asset = cache.get(file);
        if (asset == null) {
            asset = new Asset(file);
            cache.put(file, asset);
        }
        asset.update();
        return asset;
    }

    public static void bind(Object target, String path, String layout) throws IOException {
        if (!(target instanceof Integer) && !GROUPS.contains(target))
            throw new IOException("Unknown shader target " + target);
        if (!layout.equals("auto") && !layout.equals("repeat") && !layout.equals("cross"))
            throw new IOException("Expected auto, repeat or cross");
        Asset asset = loadImage(path);
        if ("sky".equals(target)) {
            boolean matches = asset.image.width() * 3 == asset.image.height() * 4;
            if (layout.equals("cross") && !matches) throw new IOException("Expected a 4:3 skybox");
            cross = matches && !layout.equals("repeat");
        }
        bindings.put(target, asset.id);
    }

    public static Identifier get(Object key) {
        return bindings.get(key);
    }

    public static void unbind(Object target) {
        bindings.remove(target);
    }
}

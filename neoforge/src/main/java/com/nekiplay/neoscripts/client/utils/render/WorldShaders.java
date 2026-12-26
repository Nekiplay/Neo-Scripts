package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.Identifier;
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

    public static void bindEquipment(String target, String path, String layout, Set<ItemStack> selected) throws IOException {
        bind(target, path, layout);
        if (selected == null) equipmentFilters.remove(target);
        else equipmentFilters.put(target, selected);
    }

    public static Identifier equipmentImage(String target, ItemStack stack) {
        var selected = equipmentFilters.get(target);
        return selected == null || selected.contains(stack) ? get(target) : null;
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
            Minecraft.getInstance().getTextureManager().register(id, texture);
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

    public static void bind(Object target, String path, String layout) throws IOException {
        if (!(target instanceof Integer) && !GROUPS.contains(target))
            throw new IOException("Unknown shader target " + target);
        if (!layout.equals("auto") && !layout.equals("repeat") && !layout.equals("cross"))
            throw new IOException("Expected auto, repeat or cross");
        File file = new File(path).getAbsoluteFile();
        Asset asset = cache.get(file);
        if (asset == null) {
            asset = new Asset(file);
            cache.put(file, asset);
        }
        asset.update();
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

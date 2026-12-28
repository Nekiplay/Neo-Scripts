package com.nekiplay.neoscripts.client.imgui;

import imgui.ImGui;
import imgui.type.ImInt;

/** Run with imgui-java-binding and the matching platform natives. No window or GPU required. */
public class GlyphAtlasTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        var main = ImGui.createContext();
        ImGui.getIO().setIniFilename(null);
        ImGui.getIO().setDisplaySize(1280, 720);
        var fonts = ImGui.getIO().getFonts();
        fonts.getTexDataAsRGBA32(new ImInt(), new ImInt());
        fonts.setTexID(1);
        try (var atlas = new GlyphAtlas()) {
            for (int frame = 0; frame < 5; frame++) {
                ImGui.newFrame();
                var font = ImGui.getFont();
                ImGui.getBackgroundDrawList().addImage(2L, 3, 5, 80, 60);
                var a = atlas.add(font, 24, "ORBIT", 95, 24, 4);
                var b = atlas.add(font, 15, "ON", 23, 15, 2);
                check(a.left() == 0 && a.top() == 0 && a.bottom() == GlyphAtlas.HEIGHT - 32);
                check(b.left() == 103 && b.top() == 0 && b.height() == 19);
                var c = atlas.add(font, 19, "LEVEL", GlyphAtlas.WIDTH, 20, 0);
                check(c.left() == 0 && c.top() == 32);
                try {
                    atlas.add(font, 13, "full", 1, GlyphAtlas.HEIGHT, 0);
                    throw new AssertionError("Atlas overflow accepted");
                } catch (IllegalArgumentException expected) {
                    check(expected.getMessage().contains("full"));
                }
                ImGui.render();
                if (frame != 2) {
                    var mask = atlas.draw();
                    check(ImGui.getCurrentContext().ptr == main.ptr);
                    check(ImGui.getDrawData().getTotalVtxCount() == 4);
                    check(mask.getTotalVtxCount() == 12 * 4);
                    check(mask.getCmdListCmdBufferSize(0) == 3);
                    check(mask.getCmdListCmdBufferTextureId(0, 0) == 1);
                    var clip = mask.getCmdListCmdBufferClipRect(0, 1);
                    check(clip.x == b.left() && clip.y == b.top() && clip.z == b.left() + b.width());
                }
                atlas.clear();
            }
        } finally {
            ImGui.destroyContext(main);
        }
    }
}

import imgui.ImGui;

public class FontTest {
    public static void main(String[] args) {
        ImGui.createContext();
        try {
            var io = ImGui.getIO();
            io.setIniFilename(null);
            io.setDisplaySize(941, 508);
            io.setDeltaTime(1f / 60);
            var atlas = io.getFonts();
            atlas.addFontDefault();
            var font = atlas.addFontFromFileTTF(args[0], 24f);
            if (!atlas.build()) throw new AssertionError("Atlas build failed");
            ImGui.newFrame();
            ImGui.begin("Font test");
            float before = ImGui.getFontSize();
            ImGui.pushFont(font, font.getLegacySize());
            ImGui.text("24 px");
            if (ImGui.getFontSize() != 24f) throw new AssertionError("Unexpected font size");
            ImGui.popFont();
            if (ImGui.getFontSize() != before) throw new AssertionError("Font not restored");
            ImGui.end();
            ImGui.render();
        } finally {
            ImGui.destroyContext();
        }
    }
}

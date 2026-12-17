import com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui.*;
import com.nekiplay.neoscripts.common.features.lua.*;
import imgui.ImGui;
import java.io.File;
import java.nio.file.Files;
import kotlin.Unit;
import org.luaj.vm2.*;
import org.luaj.vm2.lib.ZeroArgFunction;

public class ValidationTest {
    static void rejects(Runnable action) {
        try { action.run(); }
        catch (LuaError expected) { return; }
        throw new AssertionError("Invalid input accepted");
    }

    static LuaValue function(Runnable action) {
        return new ZeroArgFunction() {
            public LuaValue call() { action.run(); return NIL; }
        };
    }

    // Execute the in-game smoke test with real guards and a minimal LuaJ host.
    static void smoke(ImGuiGuard guard) {
        var globals = org.luaj.vm2.lib.jse.JsePlatform.standardGlobals();
        var api = new LuaTable();
        var dl = new LuaTable();
        api.set("dl", dl);
        var unexpected = function(() -> { throw new AssertionError("Reached native target"); });
        for (String name : new String[]{"popFont", "newFrame", "beginTable", "pushStyleVar", "sliderInt"})
            api.set(name, guard.wrap(name, unexpected));
        dl.set("popClipRect", guard.wrap("popClipRect", unexpected));
        api.set("createFontObject", guard.wrap("createFontObject", new org.luaj.vm2.lib.VarArgFunction() {
            public Varargs invoke(Varargs a) {
                ScriptAssets.INSTANCE.font(a.checkjstring(1), (float) a.checkdouble(4));
                return NIL;
            }
        }));
        api.set("begin", guard.wrap("begin", new ZeroArgFunction() {
            public LuaValue call() { return valueOf(ImGui.begin("Smoke")); }
        }));
        api.set("endBegin", guard.wrap("endBegin", function(ImGui::end)));
        api.set("text", guard.wrap("text", new org.luaj.vm2.lib.OneArgFunction() {
            public LuaValue call(LuaValue msg) {
                globals.set("result", msg);
                ImGui.text(msg.checkjstring());
                return NIL;
            }
        }));
        globals.get("package").get("loaded").set("imgui", api);
        globals.load("function registerImGuiInitEvent(f) init=f end function registerImGuiRenderEvent(f) draw=f end").call();
        globals.loadfile("tests/imgui26/validation.lua").call();
        guard.callback(true, () -> { globals.get("init").call(); return Unit.INSTANCE; });
        guard.callback(false, () -> { globals.get("draw").call(); return Unit.INSTANCE; });
        if (!globals.get("result").tojstring().equals("PASS  10/10")) throw new AssertionError(globals.get("result"));
    }

    public static void main(String[] args) throws Exception {
        var path = Files.createTempFile("validation", ".lua");
        try {
            var assets = ScriptAssets.INSTANCE;
            Files.writeString(path, "return 42");
            rejects(() -> assets.font(path.toString(), 16));
            rejects(() -> assets.font(path + ".missing", 16));
            rejects(() -> assets.font(args[0], Float.NaN));
            rejects(() -> assets.image(path.toFile()));
            assets.font(args[0], 16);
            assets.image(new File(args[1]));
            LuaTable ranges = new LuaTable();
            ranges.set(1, LuaValue.valueOf(50));
            rejects(() -> assets.ranges(ranges));
            ranges.set(2, LuaValue.valueOf(30));
            rejects(() -> assets.ranges(ranges));
            ranges.set(2, LuaValue.valueOf(60));
            if (assets.ranges(ranges)[2] != 0) throw new AssertionError();

            var manager = new LuaManager(path.getParent().toFile());
            var original = new Script("test", manager);
            manager.executeScript(path.toFile(), original);
            Files.writeString(path, "local =");
            rejects(() -> manager.executeScript(path.toFile(), new Script("test", manager)));
            if (manager.getScripts().get("test") != original || original.getScriptGlobals() == null)
                throw new AssertionError("Failed parse removed working script");
            Files.writeString(path, "error('startup')");
            var broken = new Script("test", manager);
            rejects(() -> manager.executeScript(path.toFile(), broken));
            if (!manager.getScripts().isEmpty() || broken.getScriptGlobals() != null)
                throw new AssertionError("Failed startup leaked a script");
        } finally { Files.deleteIfExists(path); }

        var guard = new ImGuiGuard();
        var begin = guard.wrap("begin", function(() -> ImGui.begin("Validation")));
        var end = guard.wrap("endBegin", function(ImGui::end));
        var pop = guard.wrap("popFont", function(ImGui::popFont));
        rejects(() -> begin.call("outside"));
        ImGui.createContext();
        try {
            var io = ImGui.getIO();
            io.setIniFilename(null);
            io.setDisplaySize(640, 480);
            io.setDeltaTime(1f / 60);
            io.getFonts().addFontDefault();
            io.getFonts().build();
            ImGui.newFrame();
            rejects(() -> guard.callback(false, () -> { begin.call("missing end"); return Unit.INSTANCE; }));
            guard.callback(false, () -> {
                rejects(pop::call);
                rejects(end::call);
                rejects(() -> guard.wrap("newFrame", function(ImGui::newFrame)).call());
                begin.call("valid");
                ImGui.text("Recovered");
                end.call();
                return Unit.INSTANCE;
            });
            smoke(guard);
            ImGui.render();
        } finally { ImGui.destroyContext(); }
        System.out.println("Validation passed");
    }
}

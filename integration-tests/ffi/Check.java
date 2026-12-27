import com.nekiplay.neoscripts.common.features.lua.objects.misc.FFILib;
import org.luaj.vm2.Globals;
import org.luaj.vm2.lib.jse.JsePlatform;

// Run from the repository root with the compiled mod, LuaJ, JNA and Kotlin on the classpath.
// java --enable-native-access=ALL-UNNAMED -cp <classpath> integration-tests/ffi/Check.java <absolute-library-path>
public class Check {
    public static void main(String[] args) {
        Globals globals = JsePlatform.standardGlobals();
        globals.get("package").get("loaded").set("ffi", new FFILib());
        globals.set("fixture_path", args[0]);
        globals.set("fixture_arch", System.getProperty("os.arch"));
        globals.loadfile("integration-tests/ffi/check.lua").call();
    }
}

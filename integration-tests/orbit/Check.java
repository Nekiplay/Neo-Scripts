import org.luaj.vm2.lib.jse.JsePlatform;

// Run from the repository root with java -cp libs/luaj-jse-3.0.2.jar integration-tests/orbit/Check.java
public class Check {
    public static void main(String[] args) {
        JsePlatform.standardGlobals().loadfile("integration-tests/orbit/check.lua").call();
    }
}

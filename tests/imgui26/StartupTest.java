import com.nekiplay.neoscripts.client.events.main.EventBus;
import java.util.Set;

public class StartupTest {
    public static void main(String[] args) throws Exception {
        String pkg = "com.nekiplay.neoscripts.client.features.lua.objects.misc.";
        EventBus.INSTANCE.init(Set.of(
            Class.forName(pkg + "ImGuiLib$Companion"),
            Class.forName(pkg + "imgui.ImGuiGuard$Companion"),
            Class.forName(pkg + "imgui.ScriptAssets")
        ));
        System.out.println("ImGui event discovery passed");
    }
}

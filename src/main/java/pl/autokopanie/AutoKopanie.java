package pl.autokopanie;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class AutoKopanie implements ClientModInitializer {
    public static Config config;
    public static final Miner miner = new Miner();
    private static KeyMapping gui, toggle, pause;

    /** Aktualnie przypisane klawisze, prosto z ustawień sterowania. */
    public static String guiKey() { return gui.getTranslatedKeyMessage().getString(); }
    public static String toggleKey() { return toggle.getTranslatedKeyMessage().getString(); }
    public static String pauseKey() { return pause.getTranslatedKeyMessage().getString(); }

    @Override
    public void onInitializeClient() {
        config = Config.load();
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("autokopanie", "main"));
        gui = key("gui", GLFW.GLFW_KEY_RIGHT_SHIFT, cat);
        toggle = key("toggle", GLFW.GLFW_KEY_K, cat);
        pause = key("pause", GLFW.GLFW_KEY_P, cat);

        ClientTickEvents.START_CLIENT_TICK.register(mc -> miner.applyKeys());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (gui.consumeClick()) mc.gui.setScreen(new MinerScreen());
            while (toggle.consumeClick()) miner.toggle();
            while (pause.consumeClick()) miner.togglePause();
            miner.onTick();
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("autokopanie", "hud"), (g, delta) -> Hud.draw(g));
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category cat) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.autokopanie." + name, InputConstants.Type.KEYSYM, code, cat));
    }
}

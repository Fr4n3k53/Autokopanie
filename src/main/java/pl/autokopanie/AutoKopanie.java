package pl.autokopanie;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class AutoKopanie implements ClientModInitializer {
    public static Config config;
    public static final Miner miner = new Miner();

    @Override
    public void onInitializeClient() {
        config = Config.load();
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("autokopanie", "main"));
        KeyMapping gui = key("gui", GLFW.GLFW_KEY_RIGHT_SHIFT, cat);
        KeyMapping toggle = key("toggle", GLFW.GLFW_KEY_K, cat);
        KeyMapping pause = key("pause", GLFW.GLFW_KEY_P, cat);

        ClientTickEvents.START_CLIENT_TICK.register(mc -> miner.applyKeys());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (gui.consumeClick()) mc.gui.setScreen(new MinerScreen());
            while (toggle.consumeClick()) miner.toggle();
            while (pause.consumeClick()) miner.togglePause();
            miner.onTick();
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("autokopanie", "hud"), (g, delta) -> {
            if (!config.hud || !miner.isRunning()) return;
            var font = Minecraft.getInstance().font;
            g.fill(4, 4, 174, 46, 0xB0101014);
            g.fill(4, 4, 6, 46, miner.paused ? 0xFFFFB020 : 0xFF40E070);
            g.text(font, "AutoKopanie " + miner.time(), 11, 9, 0xFFFFD84A);
            g.text(font, miner.paused ? "PAUZA" : miner.status, 11, 21, 0xFFFFFFFF);
            g.text(font, "Zdobyte: " + miner.gained, 11, 33, 0xFFAAAAAA);
        });
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category cat) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.autokopanie." + name, InputConstants.Type.KEYSYM, code, cat));
    }
}

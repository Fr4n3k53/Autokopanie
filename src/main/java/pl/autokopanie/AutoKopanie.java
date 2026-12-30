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
            Minecraft mc = Minecraft.getInstance();
            if (!config.hud || !miner.isRunning() || mc.player == null) return;
            var font = mc.font;
            int w = 180, h = 82;
            int x = config.hudCorner % 2 == 0 ? 4 : g.guiWidth() - w - 4;
            int y = config.hudCorner < 2 ? 4 : g.guiHeight() - h - 4;
            int accent = miner.paused ? 0xFFFFB020 : 0xFF40E070;
            g.fill(x, y, x + w, y + h, 0xC0101014);
            g.fill(x, y, x + w, y + 2, accent);
            g.text(font, "⛏ AutoKopanie", x + 6, y + 7, 0xFFFFD84A);
            g.text(font, miner.time(), x + w - 6 - font.width(miner.time()), y + 7, 0xFFAAAAAA);
            g.text(font, miner.paused ? "PAUZA" : miner.status, x + 6, y + 19, accent);
            g.text(font, "Zdobyte: " + miner.gained + "  (" + miner.perHour() + "/h)", x + 6, y + 31, 0xFFFFFFFF);
            var tool = mc.player.getMainHandItem();
            float dur = tool.isDamageableItem() ? 1f - tool.getDamageValue() / (float) tool.getMaxDamage() : 0;
            bar(g, font, x + 6, y + 46, "Kilof", dur);
            bar(g, font, x + 6, y + 58, "Głód", mc.player.getFoodData().getFoodLevel() / 20f);
            g.text(font, "K stop · P pauza", x + 6, y + 70, 0xFF777777);
        });
    }

    private static void bar(net.minecraft.client.gui.GuiGraphicsExtractor g, net.minecraft.client.gui.Font font,
                            int x, int y, String name, float value) {
        int color = value > 0.6f ? 0xFF40E070 : value > 0.3f ? 0xFFFFB020 : 0xFFFF5050;
        g.text(font, name, x, y, 0xFFAAAAAA);
        g.fill(x + 34, y + 1, x + 134, y + 7, 0xFF333338);
        g.fill(x + 34, y + 1, x + 34 + Math.round(100 * value), y + 7, color);
        g.text(font, Math.round(value * 100) + "%", x + 139, y, 0xFFFFFFFF);
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category cat) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.autokopanie." + name, InputConstants.Type.KEYSYM, code, cat));
    }
}

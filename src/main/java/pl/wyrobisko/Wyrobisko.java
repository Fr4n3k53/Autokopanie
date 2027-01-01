package pl.wyrobisko;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class Wyrobisko implements ClientModInitializer {
    public static final int ACCENT = 0xFF4FD8FF;
    public static Config config;
    public static final Miner miner = new Miner();
    private static KeyMapping gui, toggle, pause;

    public static String keys() {
        return "[" + toggle.getTranslatedKeyMessage().getString() + "] start/stop  ["
                + pause.getTranslatedKeyMessage().getString() + "] pauza  ["
                + gui.getTranslatedKeyMessage().getString() + "] panel";
    }

    @Override
    public void onInitializeClient() {
        config = Config.load();
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("wyrobisko", "main"));
        gui = key("gui", GLFW.GLFW_KEY_H, cat);
        toggle = key("toggle", GLFW.GLFW_KEY_J, cat);
        pause = key("pause", GLFW.GLFW_KEY_U, cat);

        ClientTickEvents.START_CLIENT_TICK.register(mc -> miner.applyKeys());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (gui.consumeClick()) mc.gui.setScreen(new PanelScreen());
            while (toggle.consumeClick()) miner.toggle();
            while (pause.consumeClick()) miner.togglePause();
            miner.onTick();
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("wyrobisko", "hud"), (g, delta) -> hud(g));
    }

    private static void hud(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (!config.hud || !miner.isRunning() || mc.player == null) return;
        var font = mc.font;
        int x = 5, y = 5, w = 178;
        g.fill(x, y, x + w, y + 70, 0xD0101016);
        g.fill(x, y, x + w, y + 2, ACCENT);
        g.text(font, "wyrobisko", x + 7, y + 8, ACCENT);
        g.text(font, miner.paused ? "PAUZA" : miner.status, x + 7, y + 20, 0xFFFFFFFF);
        g.text(font, "Postęp: " + miner.done + "/" + miner.total + " pól", x + 7, y + 32, 0xFFCCCCD6);
        g.fill(x + 7, y + 43, x + w - 7, y + 47, 0xFF2C2C36);
        g.fill(x + 7, y + 43, x + 7 + (w - 14) * miner.done / Math.max(1, miner.total), y + 47, ACCENT);
        var tool = mc.player.getMainHandItem();
        if (tool.isDamageableItem()) {
            int left = 100 * (tool.getMaxDamage() - tool.getDamageValue()) / tool.getMaxDamage();
            g.text(font, "Kilof: " + left + "%", x + 7, y + 53, left <= config.fixPercent ? 0xFFFF5050 : 0xFF40E070);
        }
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category cat) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.wyrobisko." + name, InputConstants.Type.KEYSYM, code, cat));
    }
}

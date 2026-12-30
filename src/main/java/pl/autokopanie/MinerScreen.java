package pl.autokopanie;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

public class MinerScreen extends Screen {
    private static final int W = 320, H = 224;
    private int left, top;

    public MinerScreen() {
        super(Component.literal("AutoKopanie"));
    }

    @Override
    protected void init() {
        Config c = AutoKopanie.config;
        left = (width - W) / 2;
        top = (height - H) / 2;
        int y = top + 48;
        toggle(y, "Zejście + tunel 2x2", () -> c.tunnel, () -> c.tunnel = !c.tunnel);
        toggle(y + 22, "Auto Ender Chest", () -> c.enderChest, () -> c.enderChest = !c.enderChest);
        toggle(y + 44, "Rozładunek do skrzyń", () -> c.unload, () -> c.unload = !c.unload);
        toggle(y + 66, "Auto /feed", () -> c.feed, () -> c.feed = !c.feed);
        toggle(y + 88, "Auto /fix all", () -> c.fix, () -> c.fix = !c.fix);
        toggle(y + 110, "Nakładka HUD", () -> c.hud, () -> c.hud = !c.hud);
        slider(y, "Głębokość", 1, 30, c.dropDepth, v -> c.dropDepth = v);
        slider(y + 22, "Długość tunelu", 4, 128, c.corridor, v -> c.corridor = v);
        slider(y + 44, "Pas w bok (ticki)", 20, 300, c.sideTicks, v -> c.sideTicks = v);
        slider(y + 66, "Pas w przód (ticki)", 20, 300, c.lineTicks, v -> c.lineTicks = v);
        slider(y + 88, "Próg feed/fix %", 10, 90, c.threshold, v -> c.threshold = v);

        addRenderableWidget(Button.builder(Component.literal("§aSTART"), b -> {
            AutoKopanie.miner.start();
            onClose();
        }).bounds(left + 10, top + H - 30, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§ePAUZA / WZNÓW"), b -> AutoKopanie.miner.togglePause())
                .bounds(left + 112, top + H - 30, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§cSTOP"), b -> AutoKopanie.miner.stop())
                .bounds(left + 214, top + H - 30, 96, 20).build());
    }

    private void toggle(int y, String name, BooleanSupplier get, Runnable flip) {
        addRenderableWidget(Button.builder(label(name, get.getAsBoolean()), b -> {
            flip.run();
            b.setMessage(label(name, get.getAsBoolean()));
        }).bounds(left + 10, y, 147, 20).build());
    }

    private static Component label(String name, boolean on) {
        return Component.literal(name + ": " + (on ? "§aTAK" : "§cNIE"));
    }

    private void slider(int y, String name, int min, int max, int start, IntConsumer set) {
        double initial = Math.clamp((start - min) / (double) (max - min), 0.0, 1.0);
        addRenderableWidget(new AbstractSliderButton(left + 163, y, 147, 20, Component.literal(name + ": " + start), initial) {
            private int get() {
                return (int) Math.round(min + value * (max - min));
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal(name + ": " + get()));
            }

            @Override
            protected void applyValue() {
                set.accept(get());
            }
        });
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractBackground(g, mx, my, delta);
        g.fill(left, top, left + W, top + H, 0xE0141418);
        g.fill(left, top, left + W, top + 24, 0xFF2A2218);
        g.fill(left, top + 24, left + W, top + 26, 0xFFFFB828);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        Miner m = AutoKopanie.miner;
        g.centeredText(font, "⛏ AUTOKOPANIE ⛏", width / 2, top + 8, 0xFFFFD84A);
        String state = !m.isRunning() ? "§7Wyłączone" : (m.paused ? "§ePauza" : "§a" + m.status);
        g.text(font, "Status: " + state, left + 10, top + 33, 0xFFFFFFFF);
        g.text(font, "Zdobyte: " + m.gained, left + 230, top + 33, 0xFFAAAAAA);
    }

    @Override
    public void onClose() {
        AutoKopanie.config.save();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

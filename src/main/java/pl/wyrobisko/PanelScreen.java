package pl.wyrobisko;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

public class PanelScreen extends Screen {
    private static final int W = 310, H = 226;
    private int left, top;

    public PanelScreen() {
        super(Component.literal("Wyrobisko"));
    }

    @Override
    protected void init() {
        Config c = Wyrobisko.config;
        left = (width - W) / 2;
        top = (height - H) / 2;
        int x1 = left + 8, x2 = left + 158, y = top + 30;
        slider(x1, y, "Szerokość", "", 1, 64, c.width, v -> c.width = v);
        slider(x1, y + 22, "Długość", "", 1, 64, c.length, v -> c.length = v);
        slider(x1, y + 44, "Wysokość", "", 2, 5, c.height, v -> c.height = v);
        slider(x1, y + 66, "Napraw przy", "%", 1, 60, c.fixPercent, v -> c.fixPercent = v);
        toggle(x2, y, "Rozszerzaj w lewo", () -> c.toLeft, () -> c.toLeft = !c.toLeft);
        toggle(x2, y + 22, "Auto naprawa", () -> c.autoFix, () -> c.autoFix = !c.autoFix);
        toggle(x2, y + 44, "Obrys obszaru", () -> c.outline, () -> c.outline = !c.outline);
        toggle(x2, y + 66, "HUD", () -> c.hud, () -> c.hud = !c.hud);

        EditBox box = new EditBox(font, x1, top + 134, W - 16, 16, Component.literal("Komenda naprawy"));
        box.setMaxLength(100);
        box.setValue(c.fixCommand);
        box.setResponder(v -> c.fixCommand = v);
        addRenderableWidget(box);

        button(left + 8, "§aSTART", () -> {
            Wyrobisko.miner.start();
            onClose();
        });
        button(left + 108, "§ePAUZA", () -> Wyrobisko.miner.togglePause());
        button(left + 208, "§cSTOP", () -> Wyrobisko.miner.stop());
    }

    private void button(int x, String text, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(text), b -> action.run()).bounds(x, top + H - 26, 94, 20).build());
    }

    private void toggle(int x, int y, String name, BooleanSupplier get, Runnable flip) {
        addRenderableWidget(Button.builder(label(name, get.getAsBoolean()), b -> {
            flip.run();
            b.setMessage(label(name, get.getAsBoolean()));
        }).bounds(x, y, 144, 20).build());
    }

    private static Component label(String name, boolean on) {
        return Component.literal(name + ": " + (on ? "§aTAK" : "§cNIE"));
    }

    private void slider(int x, int y, String name, String unit, int min, int max, int start, IntConsumer set) {
        double initial = Math.clamp((start - min) / (double) (max - min), 0.0, 1.0);
        addRenderableWidget(new AbstractSliderButton(x, y, 144, 20, Component.literal(name + ": " + start + unit), initial) {
            private int get() {
                return (int) Math.round(min + value * (max - min));
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal(name + ": " + get() + unit));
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
        g.fill(left, top, left + W, top + H, 0xEC121218);
        g.fill(left, top, left + W, top + 2, Wyrobisko.ACCENT);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        Config c = Wyrobisko.config;
        Miner m = Wyrobisko.miner;
        g.centeredText(font, "W Y R O B I S K O", width / 2, top + 11, Wyrobisko.ACCENT);
        g.text(font, "Komenda naprawy", left + 8, top + 123, 0xFFCCCCD6);
        g.centeredText(font, "Obszar " + c.width + " x " + c.length + " x " + c.height + " = "
                + c.width * c.length * c.height + " bloków", width / 2, top + 156, 0xFFFFFFFF);
        g.centeredText(font, "Stań w rogu i patrz wzdłuż długości", width / 2, top + 168, 0xFF9A9AA8);
        g.centeredText(font, m.isRunning() ? m.status : "wyłączone", width / 2, top + 180, 0xFF9A9AA8);
        g.centeredText(font, Wyrobisko.keys(), width / 2, top + H - 38, 0xFF6E6E7A);
    }

    @Override
    public void onClose() {
        Wyrobisko.config.save();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

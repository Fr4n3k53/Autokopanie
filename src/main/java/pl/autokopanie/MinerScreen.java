package pl.autokopanie;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public class MinerScreen extends Screen {
    private static final int W = 320, H = 224;
    private static final String[] TABS = {"Kopanie", "Automaty", "Komendy"};
    private static final String[] CORNERS = {"lewy górny", "prawy górny", "lewy dolny", "prawy dolny"};
    private static int tab;
    private final List<String[]> labels = new ArrayList<>(); // {tekst, x, y}
    private int left, top;

    public MinerScreen() {
        super(Component.literal("AutoKopanie"));
    }

    @Override
    protected void init() {
        Config c = AutoKopanie.config;
        left = (width - W) / 2;
        top = (height - H) / 2;
        labels.clear();
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            Button t = Button.builder(Component.literal(TABS[i]), x -> {
                tab = n;
                rebuildWidgets();
            }).bounds(left + 10 + i * 101, top + 30, 98, 18).build();
            t.active = i != tab;
            addRenderableWidget(t);
        }
        int y = top + 68;
        if (tab == 0) {
            toggle(left + 10, y, "Zejście + tunel", () -> c.tunnel, () -> c.tunnel = !c.tunnel);
            toggle(left + 10, y + 24, "Nakładka HUD", () -> c.hud, () -> c.hud = !c.hud);
            addRenderableWidget(Button.builder(Component.literal("HUD: " + CORNERS[c.hudCorner & 3]), x -> {
                c.hudCorner = (c.hudCorner + 1) & 3;
                x.setMessage(Component.literal("HUD: " + CORNERS[c.hudCorner]));
            }).bounds(left + 10, y + 48, 147, 20).build());
            slider(y, "Głębokość", 1, 30, c.dropDepth, v -> c.dropDepth = v);
            slider(y + 24, "Długość tunelu", 4, 128, c.corridor, v -> c.corridor = v);
            slider(y + 48, "Maks. pas (bloki)", 4, 64, c.maxLane, v -> c.maxLane = v);
        } else if (tab == 1) {
            toggle(left + 10, y, "Auto Ender Chest", () -> c.enderChest, () -> c.enderChest = !c.enderChest);
            toggle(left + 10, y + 24, "Rozładunek do skrzyń", () -> c.unload, () -> c.unload = !c.unload);
            toggle(left + 10, y + 48, "Auto /feed", () -> c.feed, () -> c.feed = !c.feed);
            toggle(left + 10, y + 72, "Auto /fix all", () -> c.fix, () -> c.fix = !c.fix);
            slider(y, "Fix co min (0=wył)", 0, 30, c.fixMinutes, v -> c.fixMinutes = v);
            slider(y + 24, "Próg feed/fix %", 10, 90, c.threshold, v -> c.threshold = v);
        } else {
            field(0, 0, "Ender chest", c.cmdEc, v -> c.cmdEc = v);
            field(1, 0, "Na działkę", c.cmdPlot, v -> c.cmdPlot = v);
            field(0, 1, "Zapis domu", c.cmdSetHome, v -> c.cmdSetHome = v);
            field(1, 1, "Powrót", c.cmdHome, v -> c.cmdHome = v);
            field(0, 2, "Usunięcie domu", c.cmdDelHome, v -> c.cmdDelHome = v);
            field(1, 2, "Naprawa", c.cmdFix, v -> c.cmdFix = v);
            field(0, 3, "Jedzenie", c.cmdFeed, v -> c.cmdFeed = v);
            field(1, 3, "Przedmiot (ID)", c.item, v -> c.item = v);
            field(0, 4, "Skrzynia (ID)", c.chestBlock, v -> c.chestBlock = v);
        }

        addRenderableWidget(Button.builder(Component.literal("§aSTART"), b -> {
            AutoKopanie.miner.start();
            onClose();
        }).bounds(left + 10, top + H - 30, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§ePAUZA / WZNÓW"), b -> AutoKopanie.miner.togglePause())
                .bounds(left + 112, top + H - 30, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§cSTOP"), b -> AutoKopanie.miner.stop())
                .bounds(left + 214, top + H - 30, 96, 20).build());
    }

    private void toggle(int x, int y, String name, BooleanSupplier get, Runnable flip) {
        addRenderableWidget(Button.builder(label(name, get.getAsBoolean()), b -> {
            flip.run();
            b.setMessage(label(name, get.getAsBoolean()));
        }).bounds(x, y, 147, 20).build());
    }

    private void field(int col, int row, String name, String value, Consumer<String> set) {
        int x = left + 10 + col * 153, y = top + 52 + row * 27;
        labels.add(new String[]{name, String.valueOf(x), String.valueOf(y)});
        EditBox box = new EditBox(font, x, y + 10, 147, 15, Component.literal(name));
        box.setMaxLength(100);
        box.setValue(value);
        box.setResponder(set);
        addRenderableWidget(box);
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
        for (String[] l : labels)
            g.text(font, l[0], Integer.parseInt(l[1]), Integer.parseInt(l[2]), 0xFFAAAAAA);
        if (tab == 2) return;
        String state = !m.isRunning() ? "§7Wyłączone" : (m.paused ? "§ePauza" : "§a" + m.status);
        g.text(font, "Status: " + state, left + 10, top + 53, 0xFFFFFFFF);
        if (m.isRunning()) {
            g.text(font, "Czas: " + m.time() + "   Zdobyte: " + m.gained + "   Na godzinę: " + m.perHour(),
                    left + 10, top + H - 46, 0xFFAAAAAA);
        }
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

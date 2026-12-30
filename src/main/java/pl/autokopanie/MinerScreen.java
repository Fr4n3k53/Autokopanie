package pl.autokopanie;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public class MinerScreen extends Screen {
    private static final int W = 320, H = 240;
    private static final String[] TABS = {"Sektor", "Kopanie", "Trasa", "Skrzynie", "Komendy", "Wygląd"};
    private static final String[] CORNERS = {"lewy górny", "prawy górny", "lewy dolny", "prawy dolny"};
    private static int tab;
    private final List<String[]> labels = new ArrayList<>(); // {tekst, x, y}
    private int left, top;
    private final long opened = System.currentTimeMillis();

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
            }).bounds(left + 10 + i * 50, top + 30, 49, 18).build();
            t.active = i != tab;
            addRenderableWidget(t);
        }
        int x1 = left + 10, x2 = left + 163, y = top + 68;
        if (tab == 0) {
            sectorGrid();
        } else if (tab == 1) {
            toggle(x1, y, "Zejście + tunel", () -> c.tunnel, () -> c.tunnel = !c.tunnel);
            toggle(x1, y + 22, "Etap 1 (w bok)", () -> c.phase1, () -> c.phase1 = !c.phase1);
            toggle(x1, y + 44, "Etap 2 (w górę)", () -> c.phase2, () -> c.phase2 = !c.phase2);
            toggle(x1, y + 66, "Kucanie w zejściu", () -> c.sneak, () -> c.sneak = !c.sneak);
            toggle(x1, y + 88, "Start w prawo", () -> c.startRight, () -> c.startRight = !c.startRight);
            slider(x2, y, "Stop po min (0=wył)", 0, 240, c.stopMinutes, v -> c.stopMinutes = v);
            slider(x2, y + 22, "Stop po szt. (0=wył)", 0, 5000, c.stopItems, v -> c.stopItems = v);
            slider(x2, y + 44, "Stop: kilof % (0=wył)", 0, 50, c.stopDurability, v -> c.stopDurability = v);
        } else if (tab == 2) {
            slider(x1, y, "Głębokość", 1, 30, c.dropDepth, v -> c.dropDepth = v);
            slider(x1, y + 22, "Długość tunelu", 4, 128, c.corridor, v -> c.corridor = v);
            slider(x1, y + 44, "Maks. pas (bloki)", 4, 64, c.maxLane, v -> c.maxLane = v);
            slider(x1, y + 66, "Skok pasa etap 2", 1, 3, c.laneWidth, v -> c.laneWidth = v);
            slider(x2, y, "Brak " + Sector.current().name() + " ms", 250, 3000, c.noGainMs, v -> c.noGainMs = v);
            slider(x2, y + 22, "Rozgrzewka (ticki)", 0, 60, c.warmupTicks, v -> c.warmupTicks = v);
            slider(x2, y + 44, "Krok w przód (ticki)", 1, 20, c.stepTicks, v -> c.stepTicks = v);
            slider(x2, y + 66, "Przerwa po kroku", 0, 20, c.settleTicks, v -> c.settleTicks = v);
        } else if (tab == 3) {
            toggle(x1, y, "Auto Ender Chest", () -> c.enderChest, () -> c.enderChest = !c.enderChest);
            toggle(x1, y + 22, "Rozładunek", () -> c.unload, () -> c.unload = !c.unload);
            slider(x2, y, "Zasięg szukania", 4, 24, c.unloadRadius, v -> c.unloadRadius = v);
            slider(x2, y + 22, "Cooldown skrzyni min", 1, 30, c.chestCooldownMin, v -> c.chestCooldownMin = v);
        } else if (tab == 4) {
            field(0, 0, "Ender chest", c.cmdEc, v -> c.cmdEc = v);
            field(1, 0, "Na działkę", c.cmdPlot, v -> c.cmdPlot = v);
            field(0, 1, "Zapis domu", c.cmdSetHome, v -> c.cmdSetHome = v);
            field(1, 1, "Powrót", c.cmdHome, v -> c.cmdHome = v);
            field(0, 2, "Usunięcie domu", c.cmdDelHome, v -> c.cmdDelHome = v);
            field(0, 3, "Własny przedmiot (ID)", c.item, v -> { c.item = v; c.sector = "*"; });
            field(1, 3, "Skrzynia (ID)", c.chestBlock, v -> c.chestBlock = v);
        } else if (tab == 5) {
            toggle(x1, y, "Nakładka HUD", () -> c.hud, () -> c.hud = !c.hud);
            toggle(x1, y + 22, "Wykres", () -> c.graph, () -> c.graph = !c.graph);
            toggle(x1, y + 44, "Powiadomienia", () -> c.notices, () -> c.notices = !c.notices);
            toggle(x1, y + 66, "Dźwięki", () -> c.sounds, () -> c.sounds = !c.sounds);
            cycle(x2, y, "HUD", CORNERS, c.hudCorner, v -> c.hudCorner = v);
            cycle(x2, y + 22, "Motyw", Hud.THEMES, c.theme, v -> c.theme = v);
        }

        addRenderableWidget(Button.builder(Component.literal("§aSTART"), b -> {
            AutoKopanie.miner.start();
            onClose();
        }).bounds(left + 10, top + H - 28, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§ePAUZA / WZNÓW"), b -> AutoKopanie.miner.togglePause())
                .bounds(left + 112, top + H - 28, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§cSTOP"), b -> AutoKopanie.miner.stop())
                .bounds(left + 214, top + H - 28, 96, 20).build());
    }

    private void toggle(int x, int y, String name, BooleanSupplier get, Runnable flip) {
        addRenderableWidget(Button.builder(label(name, get.getAsBoolean()), b -> {
            flip.run();
            b.setMessage(label(name, get.getAsBoolean()));
        }).bounds(x, y, 147, 20).build());
    }

    private void sectorGrid() {
        for (int i = 0; i < Sector.ALL.size(); i++) {
            Sector sec = Sector.ALL.get(i);
            Button b = Button.builder(Component.empty(), x -> AutoKopanie.config.sector = sec.key())
                    .bounds(cellX(i), cellY(i), 41, 26).build();
            b.setTooltip(Tooltip.create(Component.literal(sec.key() + " - " + sec.name())));
            addRenderableWidget(b);
        }
    }

    private int cellX(int i) { return left + 10 + i % 7 * 43; }

    private int cellY(int i) { return top + 53 + i / 7 * 28; }

    /** Ikony i litery na przyciskach oraz podgląd wybranego sektora. */
    private void drawSectors(GuiGraphicsExtractor g) {
        Sector selected = Sector.current();
        for (int i = 0; i < Sector.ALL.size(); i++) {
            Sector sec = Sector.ALL.get(i);
            int x = cellX(i), y = cellY(i);
            if (sec.key().equals(selected.key())) {
                g.fill(x, y, x + 41, y + 2, Hud.accent());
                g.fill(x, y + 24, x + 41, y + 26, Hud.accent());
                g.fill(x, y, x + 2, y + 26, Hud.accent());
                g.fill(x + 39, y, x + 41, y + 26, Hud.accent());
            }
            g.text(font, sec.key(), x + 4, y + 9, 0xFFFFFFFF);
            g.item(Sector.stack(sec.block()), x + 22, y + 5);
        }
        int y = top + 168;
        g.item(Sector.stack(selected.block()), left + 10, y);
        g.text(font, "Kopiesz: " + selected.name(), left + 30, y, Hud.accent());
        g.text(font, "Zbiera i odkłada:", left + 30, y + 11, 0xFF9A9AA8);
        for (int i = 0; i < selected.drops().size(); i++)
            g.item(Sector.stack(selected.drops().get(i)), left + 125 + i * 18, y + 7);
        if (AutoKopanie.miner.isRunning()) g.text(font, "zmiana po restarcie", left + 205, y + 11, 0xFFFFB020);
    }

    private void cycle(int x, int y, String name, String[] values, int start, IntConsumer set) {
        int[] i = {Math.floorMod(start, values.length)};
        addRenderableWidget(Button.builder(Component.literal(name + ": " + values[i[0]]), b -> {
            i[0] = (i[0] + 1) % values.length;
            set.accept(i[0]);
            b.setMessage(Component.literal(name + ": " + values[i[0]]));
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

    private void slider(int x, int y, String name, int min, int max, int start, IntConsumer set) {
        double initial = Math.clamp((start - min) / (double) (max - min), 0.0, 1.0);
        addRenderableWidget(new AbstractSliderButton(x, y, 147, 20, Component.literal(name + ": " + start), initial) {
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

    /** Przesunięcie panelu przy otwieraniu (ease-out, 220 ms). */
    private float slide() {
        float t = Math.min(1f, (System.currentTimeMillis() - opened) / 220f);
        return (1 - t) * (1 - t) * (1 - t) * 40;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractBackground(g, mx, my, delta);
        g.pose().pushMatrix();
        g.pose().translate(0, slide());
        Hud.card(g, left, top, W, H);
        g.fill(left + 1, top + 2, left + W - 1, top + 26, 0xFF1D1D26);
        g.fill(left + 1, top + 26, left + W - 1, top + 27, Hud.accent());
        int shine = (int) (System.currentTimeMillis() / 8 % (W + 80)) - 80; // błysk na linii
        g.fill(left + Math.max(1, shine), top + 26, left + Math.max(1, Math.min(W - 1, shine + 60)), top + 27, 0xFFFFFFFF);
        g.item(new ItemStack(Items.GOLDEN_PICKAXE), left + 8, top + 5);
        g.item(Sector.stack(Sector.current().drops().get(0)), left + W - 24, top + 5);
        g.pose().popMatrix();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.pose().pushMatrix();
        g.pose().translate(0, slide());
        super.extractRenderState(g, mx, my, delta);
        Miner m = AutoKopanie.miner;
        if (tab == 0) drawSectors(g);
        String keys = "[" + AutoKopanie.toggleKey() + "] start/stop   [" + AutoKopanie.pauseKey()
                + "] pauza   [" + AutoKopanie.guiKey() + "] panel";
        g.centeredText(font, keys, width / 2, top + H - 41, 0xFF8A8A96);
        g.centeredText(font, "A U T O K O P A N I E", width / 2, top + 9, Hud.accent());
        for (String[] l : labels)
            g.text(font, l[0], Integer.parseInt(l[1]), Integer.parseInt(l[2]), 0xFFAAAAAA);
        if (tab != 4 && tab != 0) {
        String state = !m.isRunning() ? "§7Wyłączone" : (m.paused ? "§ePauza" : "§a" + m.status);
        g.text(font, "Status: " + state, left + 10, top + 53, 0xFFFFFFFF);
        if (m.isRunning()) {
            g.text(font, "Czas: " + m.time() + "   Zdobyte: " + m.gained + "   Na godzinę: " + m.perHour(),
                    left + 10, top + H - 57, 0xFFAAAAAA);
        }
        }
        g.pose().popMatrix();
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

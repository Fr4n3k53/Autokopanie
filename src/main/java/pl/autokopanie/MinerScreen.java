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
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public class MinerScreen extends Screen {
    private static final int H = 236, SIDE = 84;
    private static final String[] TABS = {"Sektor", "Tunel", "Etap 1", "Etap 2", "Stop", "Skrzynie", "Komendy", "Wygląd", "Profile", "Statystyki"};
    private static final String[] HINTS = {"Wybierz, co kopiesz", "Zejście i korytarz", "Pasy w bok i obszar", "Róg i pasy przód/tył", "Kiedy się zatrzymać",
            "Ender chest i rozładunek", "Komendy i ID", "HUD, motyw, dźwięki", "Zapisz i wczytaj ustawienia", "Ile już wykopałeś"};
    private static final String[] DIR1 = {"północ", "wschód", "południe", "zachód", "gdzie patrzę"};
    private static final String[] DIR2 = {"auto", "północ", "wschód", "południe", "zachód"};
    private static int tab;

    private record Label(String text, int x, int y) {}

    private final List<Label> labels = new ArrayList<>();
    private final long opened = System.currentTimeMillis();
    private int w, left, top, cx, cw, col; // cx/cw: obszar treści, col: szerokość kolumny

    public MinerScreen() {
        super(Component.literal("AutoKopanie"));
    }

    @Override
    protected void init() {
        Config c = AutoKopanie.config;
        w = Math.min(390, width - 4);
        left = (width - w) / 2;
        top = (height - H) / 2;
        cx = left + SIDE + 8;
        cw = w - SIDE - 16;
        col = (cw - 6) / 2;
        labels.clear();

        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            Button t = Button.builder(Component.literal(TABS[i]), x -> {
                tab = n;
                rebuildWidgets();
            }).bounds(left + 6, top + 28 + i * 20, SIDE - 10, 18).build();
            t.active = i != tab;
            addRenderableWidget(t);
        }

        int x1 = cx, x2 = cx + col + 6, y = top + 48;
        switch (tab) {
            case 0 -> sectorGrid();
            case 1 -> {
                toggle(x1, y, "Tunel", "Zejście w dół i korytarz na start", () -> c.tunnel, () -> c.tunnel = !c.tunnel);
                toggle(x1, y + 22, "Kucanie", "Kucaj podczas schodzenia", () -> c.sneak, () -> c.sneak = !c.sneak);
                cycle(x1, y + 44, "Kierunek", DIR1, c.tunnelDir, v -> c.tunnelDir = v);
                toggle(x1, y + 66, "Poszerzaj w prawo", "NIE = w lewo od osi korytarza", () -> c.tunnelRight, () -> c.tunnelRight = !c.tunnelRight);
                slider(x2, y, "W dół", " bl.", "Ile bloków zejść (0 = bez schodzenia)", 0, 30, c.dropDepth, v -> c.dropDepth = v);
                slider(x2, y + 22, "Długość", " bl.", "Długość korytarza", 1, 128, c.corridor, v -> c.corridor = v);
                slider(x2, y + 44, "Szerokość", " bl.", "Szerokość korytarza", 1, 3, c.tunnelWidth, v -> c.tunnelWidth = v);
                slider(x2, y + 66, "Wysokość", " bl.", "Wysokość korytarza", 1, 4, c.tunnelHeight, v -> c.tunnelHeight = v);
            }
            case 2 -> {
                toggle(x1, y, "Etap 1", "Pasy w bok, aż przestanie wpadać przedmiot", () -> c.phase1, () -> c.phase1 = !c.phase1);
                cycle(x1, y + 22, "Patrzy na", DIR1, c.dir1, v -> c.dir1 = v);
                toggle(x1, y + 44, "Start w prawo", "Pierwszy pas w prawo", () -> c.startRight, () -> c.startRight = !c.startRight);
                slider(x1, y + 66, "Pochylenie", "°", "Kąt patrzenia: ujemny w górę, dodatni w dół", -90, 90, c.pitch1, v -> c.pitch1 = v);
                slider(x1, y + 88, "Liczba pasów", "", "0 = do końca obszaru lub braku dropu", 0, 64, c.lanes1, v -> c.lanes1 = v);
                slider(x2, y, "Szerokość", " bl.", "Szerokość obszaru (w bok)", 2, 64, c.maxLane, v -> c.maxLane = v);
                slider(x2, y + 22, "Długość", " bl.", "Długość obszaru (w przód)", 2, 64, c.depth, v -> c.depth = v);
                slider(x2, y + 44, "Krok", " bl.", "Krok w przód w blokach (0 = według ticków)", 0, 5, c.stepBlocks, v -> c.stepBlocks = v);
                slider(x2, y + 66, "Krok", " t", "Używane, gdy krok w blokach = 0", 1, 20, c.stepTicks, v -> c.stepTicks = v);
                slider(x2, y + 88, "Brak dropu", " ms", "Bez nowego przedmiotu (" + Sector.current().name() + ") przez tyle ms: koniec etapu", 250, 3000, c.noGainMs, v -> c.noGainMs = v);
            }
            case 3 -> {
                toggle(x1, y, "Etap 2", "Pasy przód/tył", () -> c.phase2, () -> c.phase2 = !c.phase2);
                cycle(x1, y + 22, "Patrzy na", DIR2, c.dir2, v -> c.dir2 = v);
                toggle(x1, y + 44, "Pasy w lewo", "NIE = kolejne pasy w prawo", () -> c.sideLeft2, () -> c.sideLeft2 = !c.sideLeft2);
                toggle(x1, y + 66, "Idź do rogu", "NIE = zacznij tam, gdzie stoisz", () -> c.corner, () -> c.corner = !c.corner);
                toggle(x1, y + 88, "Stop na końcu", "NIE = wracaj pasami w kółko", () -> c.stopAtEnd, () -> c.stopAtEnd = !c.stopAtEnd);
                slider(x2, y, "Pochylenie", "°", "-90 = prosto w górę", -90, 90, c.pitch2, v -> c.pitch2 = v);
                slider(x2, y + 22, "Skok pasa", " bl.", "Odstęp między pasami", 1, 5, c.laneWidth, v -> c.laneWidth = v);
                slider(x2, y + 44, "Liczba pasów", "", "0 = bez limitu", 0, 128, c.lanes2, v -> c.lanes2 = v);
                slider(x2, y + 66, "Rozgrzewka", " t", "Ticki kopania przed ruszeniem (20 t = 1 s)", 0, 60, c.warmupTicks, v -> c.warmupTicks = v);
                slider(x2, y + 88, "Po kroku", " t", "Przerwa po kroku w etapie 1", 0, 20, c.settleTicks, v -> c.settleTicks = v);
            }
            case 4 -> {
                slider(x1, y, "Czas", " min", "0 = bez limitu czasu", 0, 240, c.stopMinutes, v -> c.stopMinutes = v);
                slider(x1, y + 22, "Cel", " szt.", "Zatrzymaj po tylu sztukach (0 = wył)", 0, 5000, c.stopItems, v -> c.stopItems = v);
                slider(x1, y + 44, "Kilof min", "%", "Zatrzymaj, gdy kilof spadnie poniżej (0 = wył)", 0, 50, c.stopDurability, v -> c.stopDurability = v);
            }
            case 5 -> {
                toggle(x1, y, "Ender Chest", "Odkładaj do ender chesta, gdy ekwipunek pełny", () -> c.enderChest, () -> c.enderChest = !c.enderChest);
                toggle(x1, y + 22, "Rozładunek", "Do skrzyń, gdy ender chest pełny", () -> c.unload, () -> c.unload = !c.unload);
                slider(x2, y, "Zasięg", "", "Promień szukania skrzyń", 4, 24, c.unloadRadius, v -> c.unloadRadius = v);
                slider(x2, y + 22, "Powrót", " min", "Po ilu minutach znów otworzyć tę samą skrzynię", 1, 30, c.chestCooldownMin, v -> c.chestCooldownMin = v);
            }
            case 6 -> {
                Sector sector = Sector.current();
                field(0, 0, "Ender chest", c.cmdEc, v -> c.cmdEc = v);
                field(1, 0, "Na działkę", c.cmdPlot, v -> c.cmdPlot = v);
                field(0, 1, "Zapis domu", c.cmdSetHome, v -> c.cmdSetHome = v);
                field(1, 1, "Powrót", c.cmdHome, v -> c.cmdHome = v);
                field(0, 2, "Usunięcie domu", c.cmdDelHome, v -> c.cmdDelHome = v);
                field(1, 2, "Skrzynia (ID)", c.chestBlock, v -> c.chestBlock = v);
                // pokazuje główny drop wybranego sektora; wpisanie czegoś innego ustawia sektor własny
                field(0, 3, "Przedmiot (sektor " + sector.key() + ")", sector.drops().get(0), v -> {
                    c.item = v;
                    c.sector = "*";
                });
            }
            case 7 -> {
                toggle(x1, y, "HUD", "Nakładka w grze", () -> c.hud, () -> c.hud = !c.hud);
                toggle(x1, y + 22, "Wykres", "Wykres zdobyczy na HUD", () -> c.graph, () -> c.graph = !c.graph);
                toggle(x1, y + 44, "Powiadomienia", "Banery na górze ekranu", () -> c.notices, () -> c.notices = !c.notices);
                toggle(x1, y + 66, "Dźwięki", "Sygnał przy powiadomieniu", () -> c.sounds, () -> c.sounds = !c.sounds);
                button(x2, y, col, "Ustaw pozycję HUD", "Przeciągnij nakładkę myszką", () -> {
                    c.save();
                    minecraft.gui.setScreen(new HudEditScreen());
                });
                cycle(x2, y + 22, "Motyw", Hud.THEMES, c.theme, v -> c.theme = v);
            }
            case 8 -> profiles(y);
            default -> button(cx, top + 164, col, "Wyczyść statystyki", "Usuwa całą historię", () -> Stats.clear());
        }

        int third = (cw - 8) / 3;
        button(cx, top + H - 26, third, "§aSTART", "Klawisz: " + AutoKopanie.toggleKey(), () -> {
            AutoKopanie.miner.start();
            onClose();
        });
        button(cx + third + 4, top + H - 26, third, "§ePAUZA", "Klawisz: " + AutoKopanie.pauseKey(), () -> AutoKopanie.miner.togglePause());
        button(cx + 2 * (third + 4), top + H - 26, third, "§cSTOP", "Klawisz: " + AutoKopanie.toggleKey(), () -> AutoKopanie.miner.stop());
    }

    // ---------- elementy ----------
    private Button button(int x, int y, int bw, String text, String hint, Runnable action) {
        Button b = Button.builder(Component.literal(text), n -> action.run()).bounds(x, y, bw, 20).build();
        b.setTooltip(Tooltip.create(Component.literal(hint)));
        return addRenderableWidget(b);
    }

    private void toggle(int x, int y, String name, String hint, BooleanSupplier get, Runnable flip) {
        Button b = Button.builder(label(name, get.getAsBoolean()), n -> {
            flip.run();
            n.setMessage(label(name, get.getAsBoolean()));
        }).bounds(x, y, col, 20).build();
        b.setTooltip(Tooltip.create(Component.literal(hint)));
        addRenderableWidget(b);
    }

    private static Component label(String name, boolean on) {
        return Component.literal(name + ": " + (on ? "§aTAK" : "§cNIE"));
    }

    private void cycle(int x, int y, String name, String[] values, int start, IntConsumer set) {
        int[] i = {Math.floorMod(start, values.length)};
        addRenderableWidget(Button.builder(Component.literal(name + ": " + values[i[0]]), b -> {
            i[0] = (i[0] + 1) % values.length;
            set.accept(i[0]);
            b.setMessage(Component.literal(name + ": " + values[i[0]]));
        }).bounds(x, y, col, 20).build());
    }

    private void field(int column, int row, String name, String value, Consumer<String> set) {
        int x = cx + column * (col + 6), y = top + 46 + row * 29;
        labels.add(new Label(name, x, y));
        EditBox box = new EditBox(font, x, y + 10, col, 15, Component.literal(name));
        box.setMaxLength(100);
        box.setValue(value);
        box.setResponder(set);
        addRenderableWidget(box);
    }

    private void slider(int x, int y, String name, String unit, String hint, int min, int max, int start, IntConsumer set) {
        double initial = Math.clamp((start - min) / (double) (max - min), 0.0, 1.0);
        AbstractSliderButton s = new AbstractSliderButton(x, y, col, 20, Component.literal(name + ": " + start + unit), initial) {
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
        };
        s.setTooltip(Tooltip.create(Component.literal(hint)));
        addRenderableWidget(s);
    }

    private void profiles(int y) {
        for (int n = 1; n <= 3; n++) {
            int slot = n, row = y + (n - 1) * 26;
            labels.add(new Label("Profil " + n + ": " + Config.profileInfo(n), cx, row + 6));
            int bw = 56;
            button(cx + cw - 2 * bw - 4, row, bw, "Zapisz", "Zapisz obecne ustawienia w profilu " + n, () -> {
                AutoKopanie.config.saveProfile(slot);
                rebuildWidgets();
            });
            button(cx + cw - bw, row, bw, "Wczytaj", "Działa, gdy bot jest wyłączony", () -> {
                if (!AutoKopanie.miner.isRunning() && Config.loadProfile(slot)) rebuildWidgets();
            });
        }
        button(cx, y + 90, col, "Domyślne ustawienia", "Działa, gdy bot jest wyłączony", () -> {
            if (AutoKopanie.miner.isRunning()) return;
            AutoKopanie.config = new Config();
            AutoKopanie.config.save();
            rebuildWidgets();
        });
    }

    // ---------- sektory ----------
    private int cellW() { return cw / 7; }

    private int cellX(int i) { return cx + i % 7 * cellW(); }

    private int cellY(int i) { return top + 45 + i / 7 * 29; }

    private void sectorGrid() {
        for (int i = 0; i < Sector.ALL.size(); i++) {
            Sector sec = Sector.ALL.get(i);
            Button b = Button.builder(Component.empty(), x -> AutoKopanie.config.sector = sec.key())
                    .bounds(cellX(i), cellY(i), cellW() - 1, 28).build();
            b.setTooltip(Tooltip.create(Component.literal("Sektor " + sec.key() + ": " + sec.name())));
            addRenderableWidget(b);
        }
    }

    private void drawSectors(GuiGraphicsExtractor g) {
        Sector selected = Sector.current();
        int bw = cellW() - 1;
        for (int i = 0; i < Sector.ALL.size(); i++) {
            Sector sec = Sector.ALL.get(i);
            int x = cellX(i), y = cellY(i);
            if (sec.key().equals(selected.key())) {
                g.fill(x, y, x + bw, y + 2, Hud.accent());
                g.fill(x, y + 26, x + bw, y + 28, Hud.accent());
                g.fill(x, y, x + 2, y + 28, Hud.accent());
                g.fill(x + bw - 2, y, x + bw, y + 28, Hud.accent());
            }
            g.text(font, sec.key(), x + 3, y + 3, 0xFFFFFFFF);
            g.item(Sector.stack(sec.block()), x + bw - 18, y + 10);
        }
        int y = top + 164;
        Hud.card(g, cx, y, cw, 26);
        g.item(Sector.stack(selected.block()), cx + 6, y + 6);
        g.text(font, fit(selected.name(), cw - 80), cx + 26, y + 6, Hud.accent());
        g.text(font, AutoKopanie.miner.isRunning() ? "§ezmiana po restarcie" : "§7zbiera:", cx + 26, y + 16, 0xFFFFFFFF);
        for (int i = 0; i < selected.drops().size(); i++)
            g.item(Sector.stack(selected.drops().get(i)), cx + cw - 22 - i * 18, y + 6);
    }

    private void drawStats(GuiGraphicsExtractor g) {
        Stats stats = Stats.get();
        g.text(font, "Łącznie", cx, top + 46, Hud.accent());
        g.text(font, "Ostatnie sesje", cx + col + 6, top + 46, Hud.accent());
        List<Map.Entry<String, Long>> best = stats.totals.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(8).toList();
        for (int i = 0; i < best.size(); i++)
            g.text(font, "Sektor " + best.get(i).getKey() + ": " + best.get(i).getValue(), cx, top + 60 + i * 12, 0xFFFFFFFF);
        for (int i = 0; i < stats.sessions.size(); i++) {
            Stats.Session s = stats.sessions.get(i);
            int y = top + 60 + i * 20;
            g.text(font, s.date + "  [" + s.sector + "]", cx + col + 6, y, 0xFF9A9AA8);
            g.text(font, s.gained + " szt. w " + (s.seconds / 60) + " min", cx + col + 6, y + 9, 0xFFFFFFFF);
        }
        if (best.isEmpty()) g.text(font, "Jeszcze nic", cx, top + 60, 0xFF9A9AA8);
    }

    private String fit(String text, int max) {
        return font.width(text) <= max ? text : font.plainSubstrByWidth(text, max - 6) + "..";
    }

    // ---------- rysowanie ----------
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
        Hud.card(g, left, top, w, H);
        g.fill(left + 1, top + 2, left + w - 1, top + 25, 0xFF1D1D26);
        g.fill(left + 1, top + 25, left + w - 1, top + 26, Hud.accent());
        g.fill(left + 1, top + 26, left + SIDE, top + H - 1, 0xFF0C0C11);
        g.fill(left + 1, top + 28 + tab * 20, left + 4, top + 46 + tab * 20, Hud.accent());
        g.item(new ItemStack(Items.GOLDEN_PICKAXE), left + 6, top + 5);
        g.item(Sector.stack(Sector.current().drops().get(0)), left + w - 22, top + 5);
        g.pose().popMatrix();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.pose().pushMatrix();
        g.pose().translate(0, slide());
        super.extractRenderState(g, mx, my, delta);
        Miner m = AutoKopanie.miner;
        g.text(font, "AutoKopanie", left + 26, top + 9, Hud.accent());
        String state = !m.isRunning() ? "§7● wyłączone" : (m.paused ? "§e● pauza" : "§a● " + m.status);
        g.text(font, state, left + w - 30 - font.width(state), top + 9, 0xFFFFFFFF);
        g.text(font, fit(TABS[tab] + " §7- " + HINTS[tab], cw), cx, top + 31, 0xFFFFFFFF);

        for (Label l : labels) g.text(font, fit(l.text(), cw - 120 > col ? cw - 120 : col), l.x(), l.y(), 0xFFCCCCD6);
        if (tab == 0) drawSectors(g);
        if (tab == 9) drawStats(g);
        if (m.isRunning() && tab != 0 && tab != 9)
            g.text(font, "Czas " + m.time() + "  ·  " + m.gained + " szt.  ·  " + m.perHour() + "/h", cx, top + H - 50, 0xFF9A9AA8);

        String keys = "[" + AutoKopanie.toggleKey() + "] start/stop  [" + AutoKopanie.pauseKey()
                + "] pauza  [" + AutoKopanie.guiKey() + "] panel";
        g.centeredText(font, fit(keys, cw), cx + cw / 2, top + H - 38, 0xFF6E6E7A);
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

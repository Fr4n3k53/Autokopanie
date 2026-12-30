package pl.autokopanie;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/** Cały wygląd nakładki: karta w grze, baner powiadomień i podsumowanie. */
public final class Hud {
    public static final String[] THEMES = {"Złoto", "Szmaragd", "Diament", "Ametyst"};
    private static final int[] ACCENTS = {0xFFFFC233, 0xFF3BE38A, 0xFF4FD8FF, 0xFFC38BFF};

    public static final int W = 196;

    public static int height() { return AutoKopanie.config.graph ? 144 : 116; }

    public static int x(int screenWidth) { return 5 + Math.round(AutoKopanie.config.hudX * Math.max(0, screenWidth - W - 10)); }

    public static int y(int screenHeight) { return 5 + Math.round(AutoKopanie.config.hudY * Math.max(0, screenHeight - height() - 11)); }

    public static int accent() {
        return ACCENTS[AutoKopanie.config.theme & 3];
    }

    public static void card(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x60000000); // cień
        g.fill(x + 1, y, x + w - 1, y + h, 0xE8121218);
        g.fill(x, y + 1, x + 1, y + h - 1, 0xE8121218);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, 0xE8121218);
        g.fill(x + 1, y, x + w - 1, y + 2, accent());
    }

    /** Znak modu: trzy warstwy w głąb i złota bryłka. */
    public static void logo(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 14, y + 2, 0xFFECECF2);
        g.fill(x + 2, y + 4, x + 12, y + 6, 0xFFB2B2BE);
        g.fill(x + 4, y + 8, x + 10, y + 10, 0xFF6E6E7C);
        g.fill(x + 6, y + 12, x + 8, y + 16, accent());
        g.fill(x + 5, y + 13, x + 9, y + 15, accent());
    }

    private static void bar(GuiGraphicsExtractor g, Font font, int x, int y, String name, float value, int color) {
        value = Math.clamp(value, 0f, 1f);
        g.text(font, name, x, y, 0xFF9A9AA8);
        g.fill(x + 40, y + 1, x + 140, y + 7, 0xFF2C2C36);
        g.fill(x + 40, y + 1, x + 40 + Math.round(100 * value), y + 7, color);
        g.text(font, Math.round(value * 100) + "%", x + 146, y, 0xFFFFFFFF);
    }

    private static int health(float v) {
        return v > 0.6f ? 0xFF40E070 : v > 0.3f ? 0xFFFFB020 : 0xFFFF5050;
    }

    public static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Config c = AutoKopanie.config;
        Miner m = AutoKopanie.miner;
        if (!c.hud || mc.player == null) return;
        Font font = mc.font;
        long now = System.currentTimeMillis();

        if (c.notices && now < m.noticeUntil) {
            int w = font.width(m.notice) + 24, x = (g.guiWidth() - w) / 2;
            card(g, x, 24, w, 22);
            g.centeredText(font, m.notice, g.guiWidth() / 2, 32, 0xFFFFFFFF);
        }

        boolean summary = !m.isRunning() && now < m.summaryUntil;
        if (!m.isRunning() && !summary) return;
        if (m.isRunning() && c.radar) {
            int rx = c.hudX < 0.5f ? x(g.guiWidth()) + W + 4 : x(g.guiWidth()) - Radar.SIZE - 4;
            int ry = c.hudY < 0.5f ? y(g.guiHeight()) : y(g.guiHeight()) + height() - Radar.SIZE;
            if (rx >= 0 && rx + Radar.SIZE <= g.guiWidth()) Radar.draw(g, rx, ry);
        }
        if (mc.gui.screen() instanceof HudEditScreen) return;

        int w = W, h = summary ? 66 : height();
        int x = x(g.guiWidth()), y = y(g.guiHeight());
        card(g, x, y, w, h);
        logo(g, x + 7, y + 6);
        g.text(font, summary ? "Podsumowanie" : "sztolnia", x + 26, y + 10, accent());
        g.text(font, m.time(), x + w - 7 - font.width(m.time()), y + 10, 0xFFCCCCD6);

        Sector sector = Sector.current();
        g.item(Sector.stack(sector.drops().get(0)), x + 6, y + 24);
        g.text(font, sector.key() + " · " + m.gained + " szt.", x + 26, y + 29, 0xFFFFFFFF);
        String rate = m.perHour() + "/h";
        g.text(font, rate, x + w - 7 - font.width(rate), y + 29, accent());
        String counters = "Rozładunki: " + m.unloads;
        if (summary) {
            g.text(font, counters, x + 7, y + 48, 0xFF9A9AA8);
            return;
        }

        g.text(font, m.paused ? "⏸ PAUZA" : "▶ " + m.status, x + 7, y + 44, m.paused ? 0xFFFFB020 : 0xFFFFFFFF);
        if (m.progress >= 0) bar(g, font, x + 7, y + 56, "Etap", m.progress, accent());
        else if (c.stopItems > 0) bar(g, font, x + 7, y + 56, "Cel", m.gained / (float) c.stopItems, accent());
        else g.text(font, counters, x + 7, y + 56, 0xFF9A9AA8);
        ItemStack tool = mc.player.getMainHandItem();
        float dur = tool.isDamageableItem() ? 1f - tool.getDamageValue() / (float) tool.getMaxDamage() : 0;
        bar(g, font, x + 7, y + 68, "Kilof", dur, health(dur));
        float used = mc.player.getInventory().getNonEquipmentItems().stream().filter(s -> !s.isEmpty()).count() / 36f;
        bar(g, font, x + 7, y + 80, "Ekw.", used, health(1 - used));
        String keys = "[" + AutoKopanie.toggleKey() + "] start/stop  [" + AutoKopanie.pauseKey() + "] pauza";
        g.text(font, keys, x + 7, y + h - 22, 0xFF8A8A96);
        g.text(font, "[" + AutoKopanie.guiKey() + "] panel", x + 7, y + h - 11, 0xFF8A8A96);
        if (!c.graph) return;

        // wykres: przyrost w kolejnych 10-sekundowych przedziałach (ostatnie 5 minut)
        int[] data = m.history();
        int max = 1;
        for (int v : data) max = Math.max(max, v);
        g.fill(x + 7, y + 92, x + w - 9, y + 116, 0xFF1B1B23);
        for (int i = 0; i < data.length; i++) {
            int bh = Math.round(22f * data[i] / max);
            g.fill(x + 7 + i * 6, y + 115 - bh, x + 12 + i * 6, y + 115, accent());
        }
    }
}

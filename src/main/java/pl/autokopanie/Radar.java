package pl.autokopanie;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;

/** Mapa z góry: gdzie bot już był, zagrożenia i skrzynie. Północ u góry. */
public final class Radar {
    public static final int SIZE = 107;
    private static final int R = 17, CELL = 3;

    public static void draw(GuiGraphicsExtractor g, int x, int y) {
        Minecraft mc = Minecraft.getInstance();
        Miner m = AutoKopanie.miner;
        if (mc.player == null) return;
        Hud.card(g, x, y, SIZE, SIZE);
        BlockPos p = mc.player.blockPosition();
        int accent = Hud.accent();
        for (int dx = -R + 1; dx < R; dx++) {
            for (int dz = -R + 1; dz < R; dz++) {
                long key = Miner.column(p.getX() + dx, p.getZ() + dz);
                int color = 0;
                if (m.visited.contains(key)) color = (accent & 0x00FFFFFF) | 0x80000000;
                if (m.chestMarks.contains(key)) color = 0xFFD07A4A;
                if (m.hazards.contains(key)) color = 0xFFFF4040;
                if (color == 0) continue;
                int px = x + 52 + dx * CELL, py = y + 53 + dz * CELL;
                g.fill(px, py, px + CELL, py + CELL, color);
            }
        }
        // gracz i kierunek patrzenia
        double yaw = Math.toRadians(mc.player.getYRot());
        for (int i = 2; i <= 4; i++) {
            int px = x + 53 + (int) Math.round(-Math.sin(yaw) * i * 2), py = y + 54 + (int) Math.round(Math.cos(yaw) * i * 2);
            g.fill(px, py, px + 1, py + 1, 0xFFFFFFFF);
        }
        g.fill(x + 51, y + 52, x + 56, y + 57, 0xFFFFFFFF);
        g.text(mc.font, "N", x + 50, y + 5, 0xFF9A9AA8);
    }
}

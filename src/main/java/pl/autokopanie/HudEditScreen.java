package pl.autokopanie;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Ustawianie HUD-u: złap ramkę lewym przyciskiem i przeciągnij. */
public class HudEditScreen extends Screen {
    private boolean dragging, wasPressed;
    private int grabX, grabY;

    public HudEditScreen() {
        super(Component.literal("Pozycja HUD"));
    }

    @Override
    protected void init() {
        int y = height / 2 + 14;
        preset(width / 2 - 154, y, "Lewy górny", 0, 0);
        preset(width / 2 - 76, y, "Prawy górny", 1, 0);
        preset(width / 2 + 2, y, "Lewy dolny", 0, 1);
        preset(width / 2 + 80, y, "Prawy dolny", 1, 1);
        addRenderableWidget(Button.builder(Component.literal("§aGotowe"), b -> onClose())
                .bounds(width / 2 - 50, y + 24, 100, 20).build());
    }

    private void preset(int x, int y, String name, float px, float py) {
        addRenderableWidget(Button.builder(Component.literal(name), b -> {
            AutoKopanie.config.hudX = px;
            AutoKopanie.config.hudY = py;
        }).bounds(x, y, 74, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        Config c = AutoKopanie.config;
        int w = Hud.W, h = Hud.height();
        int x = Hud.x(width), y = Hud.y(height);
        boolean pressed = minecraft.mouseHandler.isLeftPressed();
        if (pressed && !wasPressed && mx >= x && mx < x + w && my >= y && my < y + h) {
            dragging = true;
            grabX = mx - x;
            grabY = my - y;
        }
        if (!pressed) dragging = false;
        wasPressed = pressed;
        if (dragging) {
            c.hudX = Math.clamp((mx - grabX - 5) / (float) Math.max(1, width - w - 10), 0f, 1f);
            c.hudY = Math.clamp((my - grabY - 5) / (float) Math.max(1, height - h - 11), 0f, 1f);
            x = Hud.x(width);
            y = Hud.y(height);
        }
        super.extractRenderState(g, mx, my, delta);
        g.centeredText(font, "Przeciągnij ramkę HUD w wybrane miejsce", width / 2, height / 2 - 2, 0xFFFFFFFF);
        Hud.card(g, x, y, w, h);
        g.centeredText(font, "HUD", x + w / 2, y + h / 2 - 4, Hud.accent());
    }

    @Override
    public void onClose() {
        AutoKopanie.config.save();
        minecraft.gui.setScreen(new MinerScreen());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

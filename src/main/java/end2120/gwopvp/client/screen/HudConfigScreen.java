package end2120.gwopvp.client.screen;

import end2120.gwopvp.client.ClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * Settings > Mods > GWO PvP > Config. Moves the match status panel up / down (for minimaps etc.).
 * Works with Sodium, which replaces the vanilla video settings screen.
 */
public final class HudConfigScreen extends Screen {
    private final Screen parent;
    private int value;
    private NumberControl control;

    public HudConfigScreen(Screen parent) {
        super(Component.translatable("gwopvp.config.title"));
        this.parent = parent;
        this.value = ClientConfig.hudOffsetY();
    }

    @Override
    protected void init() {
        control = new NumberControl(() -> 0, () -> ClientConfig.MAX_OFFSET, 1, () -> value, v -> value = v,
                v -> Component.translatable("gwopvp.options.hud_y", v).getString());
        int cx = width / 2, y = height / 2 - 10;
        control.slider.setRectangle(200, 20, cx - 124, y);
        control.box.setRectangle(44, 20, cx + 80, y);
        addRenderableWidget(control.slider);
        addRenderableWidget(control.box);
        addRenderableWidget(Button.builder(Component.translatable("gwopvp.config.reset"), b -> {
            value = 0;
            control.sync();
        }).bounds(cx - 124, y + 26, 120, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(cx + 4, y + 26, 120, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("gwopvp.config.hint"), width / 2, height / 2 - 28, 0xA0A0A0);
        // preview of where the top-left panel will be
        int x = 8, y = 8 + value;
        g.fill(x, y, x + 160, y + 40, 0x6040C0D0);
        g.renderOutline(x, y, 160, 40, 0xFF4FE3F0);
        g.drawString(font, Component.translatable("gwopvp.config.preview"), x + 4, y + 4, 0xFFFFFFFF, true);
    }

    @Override
    public void onClose() {
        ClientConfig.setHudOffsetY(value);
        minecraft.setScreen(parent);
    }
}

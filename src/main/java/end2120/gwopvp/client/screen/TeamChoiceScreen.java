package end2120.gwopvp.client.screen;

import end2120.gwopvp.net.Net;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/** Free team selection at match start. Teams are capped so they stay even; leftovers are auto-balanced. */
public final class TeamChoiceScreen extends Screen {
    private static CompoundTag data = new CompoundTag();
    private static long receivedAt;
    private static boolean dismissed;
    private Button a, b;

    private TeamChoiceScreen() {
        super(Component.translatable("gwopvp.team_choice.title"));
    }

    public static void update(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        data = t;
        receivedAt = System.currentTimeMillis();
        if (!t.getBoolean("open")) {
            dismissed = false;
            if (mc.screen instanceof TeamChoiceScreen) mc.setScreen(null);
            return;
        }
        if (mc.screen instanceof TeamChoiceScreen s) {
            s.refresh();
        } else if (!dismissed && (mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) {
            mc.setScreen(new TeamChoiceScreen());
        }
    }

    @Override
    protected void init() {
        int bw = Math.min(180, width / 2 - 20), bh = 60;
        a = addRenderableWidget(Button.builder(Component.empty(), btn -> pick(0))
                .bounds(width / 2 - bw - 8, height / 2 - bh / 2, bw, bh).build());
        b = addRenderableWidget(Button.builder(Component.empty(), btn -> pick(1))
                .bounds(width / 2 + 8, height / 2 - bh / 2, bw, bh).build());
        refresh();
    }

    private void pick(int team) {
        CompoundTag t = new CompoundTag();
        t.putInt("team", team);
        Net.toServer("team_pick", t);
    }

    void refresh() {
        if (a == null) return;
        int cap = data.getInt("cap");
        int ca = data.getInt("countA"), cb = data.getInt("countB");
        int mine = data.getInt("mine");
        a.setMessage(Component.literal((mine == 0 ? "> " : "") + data.getString("a").toUpperCase(Locale.ROOT) + "  " + ca + "/" + cap));
        b.setMessage(Component.literal((mine == 1 ? "> " : "") + data.getString("b").toUpperCase(Locale.ROOT) + "  " + cb + "/" + cap));
        a.active = mine == 0 || ca < cap;
        b.active = mine == 1 || cb < cap;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, height / 2 - 60, 0xFFFFFF);
        int left = (int) Math.ceil(Math.max(0, data.getInt("left") - (System.currentTimeMillis() - receivedAt) / 50f) / 20f);
        g.drawCenteredString(font, Component.translatable("gwopvp.team_choice.time", left), width / 2, height / 2 + 40, 0xFFD84A);
        g.drawCenteredString(font, Component.translatable("gwopvp.team_choice.hint"), width / 2, height / 2 + 54, 0xA0A0A0);
    }

    @Override
    public void onClose() {
        dismissed = true;
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

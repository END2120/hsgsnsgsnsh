package end2120.gwopvp.client.screen;

import end2120.gwopvp.net.Net;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * /gwopvp teamset: drag player cards between Unassigned / Team A / Team B / Spectator.
 * Right click (or tap without dragging) moves a card to the next column.
 */
public final class TeamSetScreen extends Screen {
    private static final int CARD_H = 16;

    private static final class Card {
        final UUID id;
        final String name;
        int team; // -1 unassigned, 0 A, 1 B, 2 spectator

        Card(UUID id, String name, int team) {
            this.id = id;
            this.name = name;
            this.team = team;
        }
    }

    private final List<Card> cards = new ArrayList<>();
    private final String nameA, nameB;
    private Card dragging;
    private double dragX, dragY, pressX, pressY;
    private boolean moved;

    public TeamSetScreen(CompoundTag t) {
        super(Component.translatable("gwopvp.teamset.title"));
        ListTag l = t.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompound(i);
            cards.add(new Card(e.getUUID("id"), e.getString("name"), e.getInt("team")));
        }
        nameA = t.getString("a");
        nameB = t.getString("b");
    }

    @Override
    protected void init() {
        int bw = 120;
        addRenderableWidget(Button.builder(Component.translatable("gwopvp.settings.save"), b -> save())
                .bounds(width / 2 - bw - 4, height - 28, bw, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(width / 2 + 4, height - 28, bw, 20).build());
    }

    private int columns() { return 4; }

    private int colWidth() { return Math.min(110, (width - 20) / columns() - 6); }

    private int colX(int col) {
        int total = columns() * (colWidth() + 6) - 6;
        return width / 2 - total / 2 + col * (colWidth() + 6);
    }

    private static int colOfTeam(int team) { return team < 0 ? 0 : team + 1; }

    private static int teamOfCol(int col) { return col == 0 ? -1 : col - 1; }

    private int top() { return 44; }

    private String header(int col) {
        return switch (col) {
            case 0 -> Component.translatable("gwopvp.teamset.unassigned").getString();
            case 1 -> nameA.toUpperCase(Locale.ROOT);
            case 2 -> nameB.toUpperCase(Locale.ROOT);
            default -> Component.translatable("gwopvp.teamset.spectator").getString();
        };
    }

    private int headerColor(int col) {
        return switch (col) {
            case 1 -> 0xFF4FA3FF;
            case 2 -> 0xFFFF4A4A;
            case 3 -> 0xFFB0B0B0;
            default -> 0xFFFFFFFF;
        };
    }

    /** Card position inside its column. */
    private int[] cardPos(Card c) {
        int col = colOfTeam(c.team);
        int idx = 0;
        for (Card o : cards) {
            if (o == c) break;
            if (colOfTeam(o.team) == col) idx++;
        }
        return new int[]{colX(col) + 3, top() + 16 + idx * (CARD_H + 2)};
    }

    private Card cardAt(double mx, double my) {
        for (Card c : cards) {
            int[] p = cardPos(c);
            if (mx >= p[0] && mx < p[0] + colWidth() - 6 && my >= p[1] && my < p[1] + CARD_H) return c;
        }
        return null;
    }

    private int colAt(double mx) {
        for (int i = 0; i < columns(); i++) if (mx >= colX(i) && mx < colX(i) + colWidth()) return i;
        return -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        Card c = cardAt(mx, my);
        if (c == null) return false;
        if (button == 1) {
            c.team = teamOfCol((colOfTeam(c.team) + 1) % columns());
            return true;
        }
        dragging = c;
        pressX = dragX = mx;
        pressY = dragY = my;
        moved = false;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != null) {
            dragX = mx;
            dragY = my;
            if (Math.abs(mx - pressX) > 3 || Math.abs(my - pressY) > 3) moved = true;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging != null) {
            if (moved) {
                int col = colAt(mx);
                if (col >= 0) dragging.team = teamOfCol(col);
            } else {
                // tap: next column (useful on touch screens)
                dragging.team = teamOfCol((colOfTeam(dragging.team) + 1) % columns());
            }
            dragging = null;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void save() {
        CompoundTag t = new CompoundTag();
        ListTag l = new ListTag();
        for (Card c : cards) {
            if (c.team < 0) continue;
            CompoundTag e = new CompoundTag();
            e.putUUID("id", c.id);
            e.putInt("team", c.team);
            l.add(e);
        }
        t.put("teams", l);
        Net.toServer("teamset_save", t);
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("gwopvp.teamset.hint"), width / 2, 24, 0xA0A0A0);
        int cw = colWidth();
        for (int i = 0; i < columns(); i++) {
            int x = colX(i);
            int hover = dragging != null && moved && colAt(mouseX) == i ? 0x60FFFFFF : 0x40000000;
            g.fill(x, top(), x + cw, height - 36, hover);
            g.fill(x, top(), x + cw, top() + 13, (headerColor(i) & 0x00FFFFFF) | 0x90000000);
            int count = 0;
            for (Card c : cards) if (colOfTeam(c.team) == i) count++;
            g.drawCenteredString(font, header(i) + " (" + count + ")", x + cw / 2, top() + 3, 0xFFFFFFFF);
        }
        for (Card c : cards) {
            if (c == dragging && moved) continue;
            int[] p = cardPos(c);
            drawCard(g, c, p[0], p[1], cw - 6);
        }
        if (dragging != null && moved) {
            drawCard(g, dragging, (int) dragX - (cw - 6) / 2, (int) dragY - CARD_H / 2, cw - 6);
        }
    }

    private void drawCard(GuiGraphics g, Card c, int x, int y, int w) {
        int col = colOfTeam(c.team);
        g.fill(x, y, x + w, y + CARD_H, 0xE0202830);
        g.fill(x, y, x + 2, y + CARD_H, headerColor(col));
        String n = font.plainSubstrByWidth(c.name, w - 8);
        g.drawString(font, n, x + 5, y + 4, 0xFFFFFFFF, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

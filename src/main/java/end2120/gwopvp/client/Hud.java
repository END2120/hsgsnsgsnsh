package end2120.gwopvp.client;

import end2120.gwopvp.Mode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** In-match HUD: status panel (top left), S&D / Gunfight bar (top centre), countdown, actions, scoreboard. */
public final class Hud {
    private Hud() {}

    private static final int CYAN = Overlay.CYAN, RED = Overlay.RED, YELLOW = Overlay.YELLOW, WHITE = Overlay.WHITE;

    public static void render(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientState.pvpOn() || !ClientState.active || mc.options.hideGui || mc.player == null) return;
        if (ClientState.phase == ClientState.PHASE_TEAM_SELECT) return;
        statusPanel(g, mc);
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY || ClientState.mode == Mode.GUN_FIGHT) topCenter(g, mc);
        Overlay.renderAliveCounter(g, mc);
        centerTexts(g, mc);
        Overlay.renderPopups(g, mc);
    }

    // ------------------------------------------------------------------ top-left status panel
    private static void statusPanel(GuiGraphics g, Minecraft mc) {
        Font f = mc.font;
        int x = 8, y = 8 + ClientConfig.hudOffsetY();
        Mode mode = ClientState.mode;
        int my = ClientState.viewTeam();
        int mine, theirs, target;
        String status;
        if (mode == Mode.FREE_FOR_ALL) {
            ClientState.Entry me = ClientState.me();
            mine = me == null ? 0 : me.points();
            List<ClientState.Entry> rank = ffaRanking();
            theirs = 0;
            for (ClientState.Entry e : rank) if (me == null || !e.id().equals(me.id())) { theirs = e.points(); break; }
            int best = Math.max(1, Math.max(mine, theirs));
            target = best;
            int place = 1;
            if (me != null) for (ClientState.Entry e : rank) if (e.points() > me.points()) place++;
            status = Overlay.ordinal(place);
        } else {
            mine = ClientState.score[my];
            theirs = ClientState.score[1 - my];
            target = mode == Mode.DEATHMATCH ? ClientState.killTarget : ClientState.rounds;
            status = mine > theirs ? Overlay.tr("gwopvp.hud.winning") : mine < theirs ? Overlay.tr("gwopvp.hud.losing") : Overlay.tr("gwopvp.hud.tied");
        }
        int statusColor = mine > theirs ? CYAN : mine < theirs ? RED : WHITE;

        // mode emblem
        Overlay.emblem(g, x + 12, y + 18, 15, 0xFF000000, CYAN);
        String letter = switch (mode) {
            case DEATHMATCH -> "TDM";
            case FREE_FOR_ALL -> "FFA";
            case GUN_FIGHT -> "GF";
            case SEARCH_AND_DESTROY -> "S&D";
        };
        g.pose().pushPose();
        g.pose().translate(x + 12 - f.width(letter) * 0.35f, y + 15.5f, 0);
        g.pose().scale(0.7f, 0.7f, 1f);
        g.drawString(f, letter, 0, 0, WHITE, false);
        g.pose().popPose();

        int nx = x + 30;
        // my score
        big(g, f, String.valueOf(mine), nx, y + 2, 2f, CYAN);
        int barX = nx + 26, barW = 96;
        boolean rounds = mode.rounds();
        if (rounds) Overlay.pips(g, barX, y + 8, Math.max(1, target), mine, false, CYAN);
        else Overlay.bar(g, barX, y + 8, barX + barW, mine / (float) Math.max(1, target), CYAN, false);
        g.drawString(f, status, barX + barW - f.width(status), y - 1, statusColor, true);
        // enemy score
        big(g, f, String.valueOf(theirs), nx, y + 22, 2f, RED);
        if (rounds) Overlay.pips(g, barX, y + 28, Math.max(1, target), theirs, false, RED);
        else Overlay.bar(g, barX, y + 28, barX + barW, theirs / (float) Math.max(1, target), RED, false);
        // clock
        String time = clockText();
        int timeColor = ClientState.bomb == ClientState.BOMB_PLANTED ? RED : WHITE;
        g.drawString(f, time, barX + barW - f.width(time), y + 15, timeColor, true);
        if (mode.rounds()) {
            String r = Component.translatable("gwopvp.hud.round", ClientState.round).getString().toUpperCase(Locale.ROOT);
            g.drawString(f, r, barX, y + 15, 0xFFB0B0B0, true);
        }
        int ly = y + 42;
        if (ClientState.boost > 0) {
            String b = Component.translatable("gwopvp.hud.boost", ClientState.boost / 20).getString();
            g.drawString(f, b, x, ly, CYAN, true);
            ly += 10;
        }
        if (ClientState.myTeam < 0) g.drawString(f, Overlay.tr("gwopvp.hud.spectating"), x, ly, 0xFFB0B0B0, true);
    }

    private static void big(GuiGraphics g, Font f, String s, int x, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(f, s, 0, 0, color, true);
        g.pose().popPose();
    }

    static String clockText() {
        float ticks = ClientState.phase == ClientState.PHASE_COUNTDOWN || ClientState.phase == ClientState.PHASE_PREPARE
                ? ClientState.clock : ClientState.clockTicks();
        int tenths = (int) (ticks / 2f);
        int sec = tenths / 10;
        return String.format(Locale.ROOT, "%d:%02d.%d", sec / 60, sec % 60, tenths % 10);
    }

    static List<ClientState.Entry> ffaRanking() {
        List<ClientState.Entry> l = new ArrayList<>();
        for (ClientState.Entry e : ClientState.roster) if (e.team() >= 0) l.add(e);
        l.sort(Comparator.comparingInt((ClientState.Entry e) -> -e.points()).thenComparingInt(e -> -e.score()));
        return l;
    }

    // ------------------------------------------------------------------ S&D / gunfight top centre
    private static void topCenter(GuiGraphics g, Minecraft mc) {
        Font f = mc.font;
        int cx = g.guiWidth() / 2, y = 6;
        int my = ClientState.viewTeam();
        int[] total = ClientState.total, alive = ClientState.alive;
        // background strip
        int perSide = Math.max(total[0], total[1]);
        int span = 14 + perSide * 11;
        g.fill(cx - span - 8, y - 2, cx + span + 8, y + 16, 0x50000000);
        // centre badge
        g.fill(cx - 8, y - 1, cx + 8, y + 15, 0xFF2A6F8C);
        g.fill(cx - 7, y, cx + 7, y + 14, 0xFF143848);
        String centre;
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY) {
            centre = ClientState.bomb == ClientState.BOMB_PLANTED && ClientState.site != 0 ? String.valueOf(ClientState.site) : "B";
        } else {
            centre = String.valueOf(ClientState.round);
        }
        g.drawCenteredString(f, centre, cx, y + 4, ClientState.bomb == ClientState.BOMB_PLANTED ? RED : WHITE);
        // team icons: left = mine, right = enemy
        for (int i = 0; i < total[my]; i++) person(g, cx - 14 - i * 11, y, i < alive[my], CYAN);
        for (int i = 0; i < total[1 - my]; i++) person(g, cx + 14 + i * 11 - 8, y, i < alive[1 - my], RED);
        // role + clock
        String time = clockText();
        String line;
        int color = WHITE;
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY) {
            if (ClientState.bomb == ClientState.BOMB_PLANTED) {
                line = Component.translatable("gwopvp.hud.bomb_timer", time).getString();
                color = RED;
            } else {
                String role = ClientState.myTeam < 0 ? "gwopvp.hud.spectate" : ClientState.amAttacker() ? "gwopvp.hud.attack" : "gwopvp.hud.defend";
                line = Component.translatable(role, time).getString();
            }
        } else {
            line = time;
        }
        g.drawCenteredString(f, line.toUpperCase(Locale.ROOT), cx, y + 20, color);
        // bomb carrier
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY && ClientState.bomb != ClientState.BOMB_PLANTED) {
            String carry = null;
            int c = YELLOW;
            if (ClientState.iCarryBomb()) carry = Overlay.tr("gwopvp.hud.you_have_bomb");
            else if (ClientState.amAttacker()) {
                String n = ClientState.carrierName();
                carry = n != null ? Component.translatable("gwopvp.hud.carrier", n).getString()
                        : ClientState.bomb == ClientState.BOMB_DROPPED ? Overlay.tr("gwopvp.hud.bomb_dropped") : null;
            }
            if (carry != null) {
                bombIcon(g, cx - f.width(carry) / 2 - 10, y + 30);
                g.drawString(f, carry, cx - f.width(carry) / 2, y + 31, c, true);
            }
        }
    }

    /** Small player icon, or a skull when dead. */
    private static void person(GuiGraphics g, int x, int y, boolean alive, int color) {
        if (alive) {
            g.fill(x + 2, y + 1, x + 6, y + 5, color);
            g.fill(x + 1, y + 6, x + 7, y + 13, color);
        } else {
            g.fill(x + 1, y + 2, x + 7, y + 9, 0xFFE8E8E8);
            g.fill(x + 2, y + 9, x + 6, y + 12, 0xFFE8E8E8);
            g.fill(x + 2, y + 4, x + 4, y + 6, 0xFF202020);
            g.fill(x + 5, y + 4, x + 7, y + 6, 0xFF202020);
        }
    }

    private static void bombIcon(GuiGraphics g, int x, int y) {
        g.fill(x, y + 2, x + 8, y + 9, 0xFFB03030);
        g.fill(x + 1, y + 3, x + 7, y + 8, 0xFF303030);
        g.fill(x + 3, y, x + 5, y + 2, 0xFFFFD84A);
    }

    // ------------------------------------------------------------------ centre texts
    private static void centerTexts(GuiGraphics g, Minecraft mc) {
        Font f = mc.font;
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
        if (ClientState.phase == ClientState.PHASE_COUNTDOWN) {
            int sec = (int) Math.ceil(ClientState.phaseTicks() / 20f);
            if (sec > 0) {
                String head = Overlay.tr(ClientState.round <= 1 ? "gwopvp.hud.match_starts" : "gwopvp.hud.round_starts").toUpperCase(Locale.ROOT);
                g.drawCenteredString(f, head, cx, cy - 46, WHITE);
                String n = String.valueOf(sec);
                g.pose().pushPose();
                g.pose().translate(cx - f.width(n) * 2f, cy - 34, 0);
                g.pose().scale(4f, 4f, 1f);
                g.drawString(f, n, 0, 0, YELLOW, true);
                g.pose().popPose();
            }
        }
        if (ClientState.action > 0) {
            String label = Overlay.tr(ClientState.action == 1 ? "gwopvp.hud.planting" : "gwopvp.hud.defusing").toUpperCase(Locale.ROOT);
            int w = 120, y = cy + 26;
            g.drawCenteredString(f, label, cx, y - 11, WHITE);
            g.fill(cx - w / 2 - 1, y - 1, cx + w / 2 + 1, y + 5, 0x90000000);
            float prog = ClientState.progress + (System.currentTimeMillis() - ClientState.receivedAt) / 50f / 200f;
            g.fill(cx - w / 2, y, cx - w / 2 + (int) (w * Mth.clamp(prog, 0f, 1f)), y + 4, YELLOW);
            g.drawCenteredString(f, Overlay.tr("gwopvp.hud.jump_cancel"), cx, y + 8, 0xFFB0B0B0);
        } else if (ClientState.phase == ClientState.PHASE_PLAYING && ClientState.mode == Mode.SEARCH_AND_DESTROY && mc.player != null) {
            String hint = null;
            if (ClientState.iCarryBomb() && nearObjective(mc)) hint = Component.translatable("gwopvp.hud.plant_hint", KeyBinds.interactName()).getString();
            else if (!ClientState.amAttacker() && ClientState.myTeam >= 0 && ClientState.bomb == ClientState.BOMB_PLANTED
                    && ClientState.bombPos != null && mc.player.position().distanceTo(ClientState.bombPos) <= 3.0) {
                hint = Component.translatable("gwopvp.hud.defuse_hint", KeyBinds.interactName()).getString();
            }
            if (hint != null) g.drawCenteredString(f, hint, cx, cy + 22, YELLOW);
        }
        if (ClientState.respawn > 0 && ClientState.myTeam >= 0) {
            int sec = (int) Math.ceil(ClientState.respawn / 20f);
            g.drawCenteredString(f, Component.translatable("gwopvp.hud.respawn", sec).getString(), cx, cy + 30, WHITE);
        }
    }

    private static boolean nearObjective(Minecraft mc) {
        for (var m : ClientState.objectives.values()) {
            if (!m.dim().equals(mc.player.level().dimension())) continue;
            double dx = Math.abs(mc.player.getX() - (m.pos().getX() + 0.5)), dz = Math.abs(mc.player.getZ() - (m.pos().getZ() + 0.5));
            if (dx <= 3.0 && dz <= 3.0) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ scoreboard (TAB)
    public static void renderScoreboard(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientState.pvpOn() || !ClientState.active || !mc.options.keyPlayerList.isDown() || ClientState.phase == ClientState.PHASE_TEAM_SELECT) return;
        Font f = mc.font;
        int w = Math.min(380, g.guiWidth() - 20);
        int x0 = g.guiWidth() / 2 - w / 2;
        int y = 30;
        String title = Component.translatable(ClientState.mode.key()).getString().toUpperCase(Locale.ROOT);
        g.fill(x0 - 4, y - 18, x0 + w + 4, y - 2, 0xC0101820);
        g.drawString(f, title, x0, y - 13, WHITE, false);
        String right = clockText();
        g.drawString(f, right, x0 + w - f.width(right), y - 13, WHITE, false);
        int[] cols = {w - 150, w - 110, w - 75, w - 45, w - 15};
        if (ClientState.mode == Mode.FREE_FOR_ALL) {
            y = section(g, f, x0, w, y, Overlay.tr("gwopvp.score.players"), -1, ffaRanking(), CYAN, cols, true);
        } else {
            int my = ClientState.viewTeam();
            y = section(g, f, x0, w, y, ClientState.teamName(my), ClientState.score[my], teamList(my), CYAN, cols, false);
            y = section(g, f, x0, w, y + 6, ClientState.teamName(1 - my), ClientState.score[1 - my], teamList(1 - my), RED, cols, false);
        }
        List<ClientState.Entry> spec = new ArrayList<>();
        for (ClientState.Entry e : ClientState.roster) if (e.team() < 0 && e.online()) spec.add(e);
        if (!spec.isEmpty()) {
            StringBuilder sb = new StringBuilder(Overlay.tr("gwopvp.score.spectators")).append(": ");
            for (int i = 0; i < spec.size(); i++) sb.append(i > 0 ? ", " : "").append(spec.get(i).name());
            g.fill(x0 - 4, y + 4, x0 + w + 4, y + 16, 0x90000000);
            g.drawString(f, sb.toString(), x0, y + 6, 0xFFB0B0B0, false);
        }
    }

    private static List<ClientState.Entry> teamList(int team) {
        List<ClientState.Entry> l = new ArrayList<>();
        for (ClientState.Entry e : ClientState.roster) if (e.team() == team) l.add(e);
        l.sort(Comparator.comparingInt((ClientState.Entry e) -> -e.score()).thenComparingInt(e -> -e.kills()));
        return l;
    }

    private static int section(GuiGraphics g, Font f, int x0, int w, int y, String name, int teamScore,
                               List<ClientState.Entry> list, int color, int[] cols, boolean ranks) {
        g.fill(x0 - 4, y, x0 + w + 4, y + 13, (color & 0x00FFFFFF) | 0xA0000000);
        g.fill(x0 - 4, y, x0 - 2, y + 13, color);
        String head = name.toUpperCase(Locale.ROOT) + (teamScore >= 0 ? "   " + teamScore : "");
        g.drawString(f, head, x0 + 2, y + 3, WHITE, false);
        String[] labels = {"gwopvp.score.score", "gwopvp.score.kills", "gwopvp.score.deaths", "gwopvp.score.assists",
                ClientState.mode == Mode.FREE_FOR_ALL ? "gwopvp.score.points" : "gwopvp.score.status"};
        for (int i = 0; i < labels.length; i++) {
            String l = Overlay.tr(labels[i]);
            g.drawString(f, l, x0 + cols[i] - f.width(l) / 2, y + 3, 0xFFD0D0D0, false);
        }
        y += 14;
        Minecraft mc = Minecraft.getInstance();
        int rank = 1;
        for (ClientState.Entry e : list) {
            boolean me = mc.player != null && e.id().equals(mc.player.getUUID());
            g.fill(x0 - 4, y, x0 + w + 4, y + 12, me ? 0xB0304050 : 0x90000000);
            int nameColor = !e.online() ? 0xFF707070 : (e.alive() || ClientState.mode.respawn ? WHITE : 0xFF909090);
            String n = (ranks ? rank + ". " : "") + e.name() + (e.bomb() && (ClientState.amAttacker() || ClientState.myTeam < 0) ? "  [B]" : "");
            g.drawString(f, n, x0 + 2, y + 2, nameColor, false);
            String last = ClientState.mode == Mode.FREE_FOR_ALL ? String.valueOf(e.points())
                    : (ClientState.mode.respawn ? "" : (e.alive() ? "" : Overlay.tr("gwopvp.score.dead")));
            String[] vals = {String.valueOf(e.score()), String.valueOf(e.kills()), String.valueOf(e.deaths()), String.valueOf(e.assists()), last};
            for (int i = 0; i < vals.length; i++) g.drawString(f, vals[i], x0 + cols[i] - f.width(vals[i]) / 2, y + 2, WHITE, false);
            y += 13;
            rank++;
        }
        return y;
    }
}

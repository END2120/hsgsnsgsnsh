package end2120.gwopvp.client;

import end2120.gwopvp.ArenaData;
import end2120.gwopvp.Mode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** In-match HUD in the style of the reference: status (top left), S&D bar (top centre), waypoints, actions, scoreboard. */
public final class Hud {
    private Hud() {}

    private static final int CYAN = Overlay.CYAN, RED = Overlay.RED, YELLOW = Overlay.YELLOW, WHITE = Overlay.WHITE,
            GREY = Overlay.GREY, PINK = Overlay.PINK;

    public static void render(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientState.pvpOn() || !ClientState.active || mc.options.hideGui || mc.player == null) return;
        if (ClientState.phase == ClientState.PHASE_TEAM_SELECT) return;
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY) waypoints(g, mc);
        statusPanel(g);
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY || ClientState.mode == Mode.GUN_FIGHT) topCenter(g);
        Overlay.renderAliveCounter(g, mc);
        centerTexts(g, mc);
        Overlay.renderPopups(g, mc);
    }

    // ------------------------------------------------------------------ top-left status panel
    private static void statusPanel(GuiGraphics g) {
        int x = 8, y = 8 + ClientConfig.hudOffsetY();
        Mode mode = ClientState.mode;
        int my = ClientState.viewTeam();
        int mine, theirs, target;
        String status;
        if (mode == Mode.FREE_FOR_ALL) {
            ClientState.Entry me = ClientState.me();
            mine = me == null ? 0 : me.points();
            theirs = 0;
            for (ClientState.Entry e : ffaRanking()) if (me == null || !e.id().equals(me.id())) { theirs = e.points(); break; }
            target = Math.max(1, Math.max(mine, theirs));
            int place = 1;
            if (me != null) for (ClientState.Entry e : ffaRanking()) if (e.points() > me.points()) place++;
            status = Overlay.ordinal(place);
        } else {
            mine = ClientState.score[my];
            theirs = ClientState.score[1 - my];
            target = mode == Mode.DEATHMATCH ? ClientState.killTarget : ClientState.rounds;
            status = Overlay.tr(mine > theirs ? "gwopvp.hud.winning" : mine < theirs ? "gwopvp.hud.losing" : "gwopvp.hud.tied");
        }
        int statusColor = mine > theirs ? CYAN : mine < theirs ? RED : WHITE;
        // emblem on the left edge
        Draw.emblem(g, x + 9, y + 20, 13, 1f, mode == Mode.SEARCH_AND_DESTROY);
        float nx = x + 26;
        // my score + progress, enemy score
        Draw.text(g, Draw.num(String.valueOf(mine)), nx, y, 2.0f, WHITE, -1, true);
        float barX = nx, barW = 60, barY = y + 20;
        if (mode.rounds()) Draw.segments(g, barX, barY, barW, Math.max(1, target), mine, false, CYAN, 0x404FE3F0);
        else Overlay.bar(g, Math.round(barX), Math.round(barY), Math.round(barX + barW), mine / (float) Math.max(1, target), CYAN, false);
        Draw.text(g, Draw.num(String.valueOf(theirs)), nx, y + 25, 2.0f, 0xFFE0E0E0, -1, true);
        if (!mode.rounds()) {
            Overlay.bar(g, Math.round(barX), Math.round(y + 45), Math.round(barX + barW), theirs / (float) Math.max(1, target), RED, false);
        }
        // status word and clock to the right
        float sx = barX + barW + 26;
        Draw.text(g, Draw.hud(status.toUpperCase(Locale.ROOT)), sx, y + 9, 1f, statusColor, 0, true);
        int timeColor = ClientState.bomb == ClientState.BOMB_PLANTED ? RED : WHITE;
        Draw.text(g, Draw.hud(clockText(false)), sx, y + 33, 1f, timeColor, 0, true);
        int ly = y + 52;
        if (mode.rounds()) {
            String r = Component.translatable("gwopvp.hud.round", ClientState.round).getString().toUpperCase(Locale.ROOT);
            Draw.text(g, Draw.hud(r), x, ly, 0.8f, GREY, -1, true);
            ly += 9;
        }
        if (ClientState.boost > 0) {
            Draw.text(g, Draw.hud(Component.translatable("gwopvp.hud.boost", ClientState.boost / 20).getString()), x, ly, 0.85f, CYAN, -1, true);
            ly += 10;
        }
        if (ClientState.myTeam < 0) Draw.text(g, Draw.hud(Overlay.tr("gwopvp.hud.spectating")), x, ly, 0.85f, GREY, -1, true);
    }

    /** m:ss, or m:ss.t for the bomb / last minute (like "DEFUSE: 0:24.6"). */
    static String clockText(boolean tenths) {
        float ticks = ClientState.phase == ClientState.PHASE_COUNTDOWN || ClientState.phase == ClientState.PHASE_PREPARE
                ? ClientState.clock : ClientState.clockTicks();
        int t10 = (int) (ticks / 2f);
        int sec = t10 / 10;
        if (tenths || sec < 60) return String.format(Locale.ROOT, "%d:%02d.%d", sec / 60, sec % 60, t10 % 10);
        return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
    }

    static List<ClientState.Entry> ffaRanking() {
        List<ClientState.Entry> l = new ArrayList<>();
        for (ClientState.Entry e : ClientState.roster) if (e.team() >= 0) l.add(e);
        l.sort(Comparator.comparingInt((ClientState.Entry e) -> -e.points()).thenComparingInt(e -> -e.score()));
        return l;
    }

    // ------------------------------------------------------------------ top centre (S&D / Gunfight)
    private static void topCenter(GuiGraphics g) {
        int cx = g.guiWidth() / 2, y = 6;
        int my = ClientState.viewTeam();
        int[] total = ClientState.total, alive = ClientState.alive;
        float icon = 9, step = 9;
        int perSide = Math.max(1, Math.max(total[0], total[1]));
        float half = 14 + perSide * step;
        // translucent strip
        g.fill(Math.round(cx - half - 6), y - 2, Math.round(cx + half + 6), y + 13, 0x55B4C3CE);
        // centre: bomb case, or the planted site diamond
        boolean planted = ClientState.bomb == ClientState.BOMB_PLANTED;
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY) {
            if (planted && ClientState.site != 0) {
                Draw.diamond(g, cx, y + 5.5f, 8, 0xFFFFFFFF);
                Draw.diamond(g, cx, y + 5.5f, 6.8f, 0xFFE0303E);
                Draw.text(g, Draw.hud(String.valueOf(ClientState.site)), cx, y + 1.5f, 0.85f, WHITE, 0, false);
            } else {
                g.fill(cx - 9, y - 1, cx + 9, y + 12, 0x70202830);
                Draw.bombCase(g, cx - 7, y + 1, 14, 9, ClientState.iCarryBomb() ? YELLOW : 0xFFD6DEE4, 0xFF2C3A44);
            }
        } else {
            Draw.text(g, Draw.num(String.valueOf(ClientState.round)), cx, y - 1, 1.2f, WHITE, 0, false);
        }
        // own team left (cyan busts / white skulls), enemies right (red)
        for (int i = 0; i < total[my]; i++) {
            float ix = cx - 14 - (i + 1) * step;
            if (i < alive[my]) Draw.bust(g, ix, y, icon, CYAN);
            else Draw.skull(g, ix, y + 1, icon, 0xFFEDEDED);
        }
        for (int i = 0; i < total[1 - my]; i++) {
            float ix = cx + 14 + i * step;
            if (i < alive[1 - my]) Draw.bust(g, ix, y, icon, RED);
            else Draw.skull(g, ix, y + 1, icon, 0xFFEDEDED);
        }
        // role + clock under the strip
        String line;
        int color = WHITE;
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY) {
            if (planted) {
                String key = ClientState.myTeam < 0 ? "gwopvp.hud.bomb_timer" : ClientState.amAttacker() ? "gwopvp.hud.defend" : "gwopvp.hud.defuse";
                line = Component.translatable(key, clockText(true)).getString();
                color = ClientState.amAttacker() ? WHITE : RED;
            } else {
                String role = ClientState.myTeam < 0 ? "gwopvp.hud.spectate" : ClientState.amAttacker() ? "gwopvp.hud.attack" : "gwopvp.hud.defend";
                line = Component.translatable(role, clockText(false)).getString();
            }
        } else {
            line = clockText(false);
        }
        Component lc = Draw.hud(line.toUpperCase(Locale.ROOT));
        float lw = Draw.width(lc) + 16;
        g.fill(Math.round(cx - lw / 2), y + 14, Math.round(cx + lw / 2), y + 26, 0x40202A34);
        Draw.text(g, lc, cx, y + 16, 1f, color, 0, true);
        // bomb carrier info
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY && !planted) {
            String carry = null;
            if (ClientState.iCarryBomb()) carry = Overlay.tr("gwopvp.hud.you_have_bomb");
            else if (ClientState.amAttacker()) {
                String n = ClientState.carrierName();
                carry = n != null ? Component.translatable("gwopvp.hud.carrier", n).getString()
                        : ClientState.bomb == ClientState.BOMB_DROPPED ? Overlay.tr("gwopvp.hud.bomb_dropped") : null;
            }
            if (carry != null) Draw.text(g, Draw.hud(carry.toUpperCase(Locale.ROOT)), cx, y + 30, 0.85f, YELLOW, 0, true);
        }
    }

    // ------------------------------------------------------------------ objective waypoints
    private static void waypoints(GuiGraphics g, Minecraft mc) {
        if (ClientState.phase < ClientState.PHASE_PREPARE) return;
        int w = g.guiWidth(), h = g.guiHeight();
        boolean attacker = ClientState.amAttacker();
        boolean planted = ClientState.bomb == ClientState.BOMB_PLANTED;
        for (var en : ClientState.objectives.entrySet()) {
            ArenaData.Marker m = en.getValue();
            if (!m.dim().equals(mc.player.level().dimension())) continue;
            boolean thisPlanted = planted && ClientState.site == en.getKey();
            if (planted && !thisPlanted) continue; // only the armed site matters once planted
            Vec3 pos = Vec3.atBottomCenterOf(m.pos()).add(0, 1.2, 0);
            float[] s = Projection.toScreen(pos, w, h, 18);
            if (s == null) return;
            boolean red = attacker ? !thisPlanted : thisPlanted;
            String label;
            if (thisPlanted) label = attacker ? "gwopvp.wp.defend" : "gwopvp.wp.defuse";
            else label = attacker ? "gwopvp.wp.target" : "gwopvp.wp.defend";
            float pulse = thisPlanted ? (float) (0.6 + 0.4 * Math.sin(System.currentTimeMillis() / 110.0)) : 1f;
            float x = s[0], y = s[1];
            String letter = String.valueOf(en.getKey());
            if (red) {
                Draw.diamond(g, x, y, 8, Draw.alpha(0xFFFFFFFF, pulse));
                Draw.diamond(g, x, y, 6.8f, Draw.alpha(0xFFE0303E, pulse));
            } else {
                Draw.disc(g, x, y, 7.5f, 0xFFFFFFFF);
                Draw.disc(g, x, y, 6.5f, 0xFF1E8FA8);
            }
            Draw.text(g, Draw.hud(letter), x, y - 4, 0.9f, WHITE, 0, false);
            int dist = (int) Math.round(Projection.distance(pos));
            if (s[2] > 0) {
                Draw.text(g, Draw.hud(Overlay.tr(label).toUpperCase(Locale.ROOT)), x, y - 19, 0.8f, 0xFFF0F0F0, 0, true);
                Draw.text(g, Draw.hud(dist + "m"), x, y + 10, 0.75f, 0xFFE0E0E0, 0, true);
            } else {
                // small arrow pointing outwards at the screen edge
                float ang = (float) Math.atan2(y - h / 2f, x - w / 2f);
                Draw.chevron(g, x + (float) Math.cos(ang) * 12, y + (float) Math.sin(ang) * 12, 3, ang, 1.2f, WHITE);
                Draw.text(g, Draw.hud(dist + "m"), x, y + 10, 0.7f, 0xFFE0E0E0, 0, true);
            }
        }
    }

    // ------------------------------------------------------------------ centre texts
    private static void centerTexts(GuiGraphics g, Minecraft mc) {
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
        if (ClientState.phase == ClientState.PHASE_COUNTDOWN) {
            int sec = (int) Math.ceil(ClientState.phaseTicks() / 20f);
            if (sec > 0) {
                Component head = Draw.hud(Overlay.tr(ClientState.round <= 1 ? "gwopvp.hud.match_starts" : "gwopvp.hud.round_starts")
                        .toUpperCase(Locale.ROOT) + ": ");
                Component n = Draw.hud(String.valueOf(sec));
                float s = 1.4f, tw = (Draw.width(head) + Draw.width(n)) * s;
                float y = g.guiHeight() * 0.52f;
                Draw.text(g, head, cx - tw / 2, y, s, WHITE, -1, true);
                Draw.text(g, n, cx - tw / 2 + Draw.width(head) * s, y, s, PINK, -1, true);
            }
        }
        if (ClientState.action > 0) {
            // "PLANTING" with the site icon and a cyan bar, above the crosshair
            String label = Overlay.tr(ClientState.action == 1 ? "gwopvp.hud.planting" : "gwopvp.hud.defusing").toUpperCase(Locale.ROOT);
            float prog = ClientState.progress + (System.currentTimeMillis() - ClientState.receivedAt) / 50f / 200f;
            int bw = 120;
            float y = cy - 58;
            Draw.text(g, Draw.hud(label), cx + 6, y, 1f, WHITE, 0, true);
            if (ClientState.site != 0 || ClientState.action == 1) {
                float ix = cx - bw / 2f + 5;
                Draw.diamond(g, ix, y + 10, 5, 0xFFFFFFFF);
                Draw.diamond(g, ix, y + 10, 4.2f, 0xFFE0303E);
            }
            g.fill(cx - bw / 2 + 12, Math.round(y + 10), cx + bw / 2, Math.round(y + 13), 0x60000000);
            g.fill(cx - bw / 2 + 12, Math.round(y + 10), cx - bw / 2 + 12 + (int) ((bw - 12) * Mth.clamp(prog, 0f, 1f)), Math.round(y + 13), CYAN);
            Draw.text(g, Draw.hud(Overlay.tr("gwopvp.hud.jump_cancel")), cx, y + 17, 0.75f, GREY, 0, true);
        } else if (ClientState.phase == ClientState.PHASE_PLAYING && ClientState.mode == Mode.SEARCH_AND_DESTROY && mc.player != null) {
            String hint = null;
            if (ClientState.iCarryBomb() && nearObjective(mc)) hint = Component.translatable("gwopvp.hud.plant_hint", KeyBinds.interactName()).getString();
            else if (!ClientState.amAttacker() && ClientState.myTeam >= 0 && ClientState.bomb == ClientState.BOMB_PLANTED
                    && ClientState.bombPos != null && mc.player.position().distanceTo(ClientState.bombPos) <= 3.0) {
                hint = Component.translatable("gwopvp.hud.defuse_hint", KeyBinds.interactName()).getString();
            }
            if (hint != null) {
                Component c = Draw.hud(hint.toUpperCase(Locale.ROOT));
                float hw = Draw.width(c) + 12;
                g.fill(Math.round(cx - hw / 2), cy + 34, Math.round(cx + hw / 2), cy + 47, 0x80101820);
                Draw.text(g, c, cx, cy + 37, 1f, WHITE, 0, false);
            }
        }
        if (ClientState.respawn > 0 && ClientState.myTeam >= 0) {
            int sec = (int) Math.ceil(ClientState.respawn / 20f);
            Draw.text(g, Draw.hud(Component.translatable("gwopvp.hud.respawn", sec).getString().toUpperCase(Locale.ROOT)), cx, cy + 30, 1f, WHITE, 0, true);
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
        int w = Math.min(400, g.guiWidth() - 20);
        int x0 = g.guiWidth() / 2 - w / 2;
        int y = 34;
        // header: mode + clock
        g.fill(x0 - 4, y - 22, x0 + w + 4, y - 4, 0xD0101820);
        g.fill(x0 - 4, y - 5, x0 + w + 4, y - 4, CYAN);
        Draw.text(g, Draw.title(Component.translatable(ClientState.mode.key()).getString().toUpperCase(Locale.ROOT)), x0 + 2, y - 18, 1f, WHITE, -1, false);
        Draw.text(g, Draw.hud(clockText(false)), x0 + w - 2, y - 17, 1f, WHITE, 1, false);
        int[] cols = {w - 150, w - 112, w - 80, w - 50, w - 18};
        if (ClientState.mode == Mode.FREE_FOR_ALL) {
            y = section(g, x0, w, y, Overlay.tr("gwopvp.score.players"), -1, ffaRanking(), CYAN, cols, true);
        } else {
            int my = ClientState.viewTeam();
            y = section(g, x0, w, y, ClientState.teamName(my), ClientState.score[my], teamList(my), CYAN, cols, false);
            y = section(g, x0, w, y + 6, ClientState.teamName(1 - my), ClientState.score[1 - my], teamList(1 - my), RED, cols, false);
        }
        List<ClientState.Entry> spec = new ArrayList<>();
        for (ClientState.Entry e : ClientState.roster) if (e.team() < 0 && e.online()) spec.add(e);
        if (!spec.isEmpty()) {
            StringBuilder sb = new StringBuilder(Overlay.tr("gwopvp.score.spectators").toUpperCase(Locale.ROOT)).append(": ");
            for (int i = 0; i < spec.size(); i++) sb.append(i > 0 ? ", " : "").append(spec.get(i).name());
            g.fill(x0 - 4, y + 4, x0 + w + 4, y + 17, 0x90101820);
            Draw.text(g, Draw.hud(sb.toString()), x0, y + 7, 0.85f, GREY, -1, false);
        }
    }

    private static List<ClientState.Entry> teamList(int team) {
        List<ClientState.Entry> l = new ArrayList<>();
        for (ClientState.Entry e : ClientState.roster) if (e.team() == team) l.add(e);
        l.sort(Comparator.comparingInt((ClientState.Entry e) -> -e.score()).thenComparingInt(e -> -e.kills()));
        return l;
    }

    private static int section(GuiGraphics g, int x0, int w, int y, String name, int teamScore,
                               List<ClientState.Entry> list, int color, int[] cols, boolean ranks) {
        g.fill(x0 - 4, y, x0 + w + 4, y + 15, (color & 0x00FFFFFF) | 0x50000000);
        g.fill(x0 - 4, y, x0 - 1, y + 15, color);
        Draw.text(g, Draw.hud(name.toUpperCase(Locale.ROOT)), x0 + 3, y + 4, 1f, WHITE, -1, false);
        if (teamScore >= 0) Draw.text(g, Draw.num(String.valueOf(teamScore)), x0 + 12 + Draw.width(Draw.hud(name.toUpperCase(Locale.ROOT))), y + 2, 1.2f, color, -1, false);
        String[] labels = {"gwopvp.score.score", "gwopvp.score.kills", "gwopvp.score.deaths", "gwopvp.score.assists",
                ClientState.mode == Mode.FREE_FOR_ALL ? "gwopvp.score.points" : "gwopvp.score.status"};
        for (int i = 0; i < labels.length; i++) {
            Draw.text(g, Draw.hud(Overlay.tr(labels[i]).toUpperCase(Locale.ROOT)), x0 + cols[i], y + 4, 0.8f, 0xFFD0D8DE, 0, false);
        }
        y += 16;
        Minecraft mc = Minecraft.getInstance();
        int rank = 1;
        for (ClientState.Entry e : list) {
            boolean me = mc.player != null && e.id().equals(mc.player.getUUID());
            g.fill(x0 - 4, y, x0 + w + 4, y + 13, me ? 0xB0305468 : (rank % 2 == 0 ? 0x90141C24 : 0x90101820));
            int nameColor = !e.online() ? 0xFF707070 : (e.alive() || ClientState.mode.respawn ? WHITE : 0xFF8A9298);
            String n = (ranks ? rank + "  " : "") + e.name() + (e.bomb() && (ClientState.amAttacker() || ClientState.myTeam < 0) ? "  [BOMB]" : "");
            Draw.text(g, Draw.hud(n), x0 + 3, y + 3, 0.9f, nameColor, -1, false);
            String last = ClientState.mode == Mode.FREE_FOR_ALL ? String.valueOf(e.points())
                    : (ClientState.mode.respawn ? "" : (e.alive() ? "" : Overlay.tr("gwopvp.score.dead")));
            String[] vals = {String.valueOf(e.score()), String.valueOf(e.kills()), String.valueOf(e.deaths()), String.valueOf(e.assists()), last};
            for (int i = 0; i < vals.length; i++) Draw.text(g, Draw.hud(vals[i].toUpperCase(Locale.ROOT)), x0 + cols[i], y + 3, 0.9f, WHITE, 0, false);
            y += 14;
            rank++;
        }
        return y;
    }
}

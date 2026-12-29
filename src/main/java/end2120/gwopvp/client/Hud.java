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
        if (ClientState.phase == ClientState.PHASE_TEAM_SELECT || Overlay.bannerCovers()) return;
        if (ClientState.mode == Mode.SEARCH_AND_DESTROY) waypoints(g, mc);
        boolean board = mc.options.keyPlayerList.isDown(); // the scoreboard takes the top of the screen
        if (!board) statusPanel(g);
        if (!board && (ClientState.mode == Mode.SEARCH_AND_DESTROY || ClientState.mode == Mode.GUN_FIGHT)) topCenter(g);
        Overlay.renderAliveCounter(g, mc);
        centerTexts(g, mc);
        Overlay.renderPopups(g, mc);
    }

    // ------------------------------------------------------------------ top-left status panel
    private static void statusPanel(GuiGraphics g) {
        int x = 8, y = 6 + ClientConfig.hudOffsetY();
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
        // two rows like the reference: [my score] status / bar, [their score] clock / bar; round under them
        float numCap = 8.6f, textCap = 6.2f;
        Component mc = Draw.num(String.valueOf(mine)), tc = Draw.num(String.valueOf(theirs));
        float col = x + Math.max(10, Math.max(Draw.capWidth(mc, numCap), Draw.capWidth(tc, numCap))) + 7;
        float barW = 50;
        boolean rounds = mode.rounds() && mode != Mode.FREE_FOR_ALL;
        // the number and its label share one middle line
        Draw.cap(g, mc, x, y + 6, numCap, WHITE, -1, true);
        Draw.cap(g, Draw.hud(status.toUpperCase(Locale.ROOT)), col, y + 6, textCap, statusColor, -1, true);
        if (rounds) Draw.segments(g, x, y + 14, barW, Math.max(1, target), mine, false, CYAN, 0x664FE3F0);
        else Draw.bar(g, x, y + 15, x + barW, mine / (float) Math.max(1, target), CYAN, false);
        int y2 = y + 21;
        int timeColor = ClientState.bomb == ClientState.BOMB_PLANTED ? RED : WHITE;
        Draw.cap(g, tc, x, y2 + 6, numCap, WHITE, -1, true);
        Draw.cap(g, Draw.hud(clockText(false)), col, y2 + 6, textCap, timeColor, -1, true);
        if (rounds) Draw.segments(g, x, y2 + 14, barW, Math.max(1, target), theirs, false, RED, 0x66FF4A4A);
        else Draw.bar(g, x, y2 + 15, x + barW, theirs / (float) Math.max(1, target), RED, false);
        int ly = y2 + 21;
        if (rounds) {
            String r = Component.translatable("gwopvp.hud.round", ClientState.round).getString().toUpperCase(Locale.ROOT);
            Draw.cap(g, Draw.hud(r), x, ly + 3.5f, 5.4f, GREY, -1, true);
            ly += 9;
        }
        if (ClientState.boost > 0) {
            Draw.cap(g, Draw.hud(Component.translatable("gwopvp.hud.boost", ClientState.boost / 20).getString()), x, ly + 3.5f, 5.4f, CYAN, -1, true);
            ly += 10;
        }
        if (ClientState.myTeam < 0) Draw.cap(g, Draw.hud(Overlay.tr("gwopvp.hud.spectating")), x, ly + 3.5f, 5.4f, GREY, -1, true);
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
        float cx = g.guiWidth() / 2f;
        int y = 6;
        int my = ClientState.viewTeam();
        int[] total = ClientState.total, alive = ClientState.alive;
        boolean snd = ClientState.mode == Mode.SEARCH_AND_DESTROY;
        boolean planted = ClientState.bomb == ClientState.BOMB_PLANTED;
        // role + clock line
        String line;
        int color = WHITE;
        if (snd) {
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
        // one dark panel behind the icons and the clock, sized to whichever is wider
        float ih = 9, iw = Draw.iconWidth(ih), step = iw + 3.5f, centre = 9;
        int perSide = Math.max(1, Math.max(total[0], total[1]));
        float half = centre + 5 + perSide * step;
        float bw = Math.max(half, Draw.capWidth(lc, 6.2f) / 2f + 10) * 2 + 70;
        Tex.band(g, cx - bw / 2f, y - 13, bw, 46, 0.85f); // soft band whose middle is between the icons and the clock
        // own team to the left, enemies to the right; fallen players (skulls) nearest the centre, as in the reference
        for (int side = 0; side < 2; side++) {
            int team = side == 0 ? my : 1 - my;
            int dead = Math.max(0, total[team] - alive[team]);
            for (int i = 0; i < total[team]; i++) {
                float ix = side == 0 ? cx - centre - 5 - iw - i * step : cx + centre + 5 + i * step;
                boolean down = i < dead;
                Tex.icon(g, down ? "skull" : "person", ix + iw / 2 - ih / 2, y, ih, down ? 0xF2F2F2 : (side == 0 ? CYAN : RED) & 0xFFFFFF, 1f);
            }
        }
        // centre: bomb case, the armed site, or the Gunfight round
        if (!snd) {
            Draw.cap(g, Draw.num(String.valueOf(ClientState.round)), cx, y + ih / 2f, 8f, WHITE, 0, true);
        } else if (planted && ClientState.site != 0) {
            Tex.site(g, cx, y + 4.5f, 7.5f, String.valueOf(ClientState.site), 1f, true);
        } else {
            Tex.icon(g, "bomb", cx - 6.5f, y - 2f, 13, ClientState.iCarryBomb() ? YELLOW & 0xFFFFFF : 0xE6ECF0, 1f);
        }
        Draw.cap(g, lc, cx, y + 16.5f, 6.2f, color, 0, true);
        // bomb carrier info under the panel
        if (snd && !planted && !Overlay.introVisible()) {
            String carry = null;
            if (ClientState.iCarryBomb()) carry = Overlay.tr("gwopvp.hud.you_have_bomb");
            else if (ClientState.amAttacker()) {
                String n = ClientState.carrierName();
                carry = n != null ? Component.translatable("gwopvp.hud.carrier", n).getString()
                        : ClientState.bomb == ClientState.BOMB_DROPPED ? Overlay.tr("gwopvp.hud.bomb_dropped") : null;
            }
            if (carry != null) Draw.cap(g, Draw.hud(carry.toUpperCase(Locale.ROOT)), cx, y + 27.5f, 5.8f, YELLOW, 0, true);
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
                Tex.site(g, x, y, 7.5f, letter, pulse);
            } else {
                Tex.defend(g, x, y, 7f, letter, 1f);
            }
            int dist = (int) Math.round(Projection.distance(pos));
            if (s[2] > 0) {
                Draw.cap(g, Draw.hud(Overlay.tr(label).toUpperCase(Locale.ROOT)), x, y - 13f, 5.4f, 0xFFF4F4F4, 0, true);
                Draw.cap(g, Draw.hud(dist + "m"), x, y + 13f, 5.2f, 0xFFF0F0F0, 0, true);
            } else {
                // small arrow pointing outwards at the screen edge
                float ang = (float) Math.atan2(y - h / 2f, x - w / 2f);
                Draw.chevron(g, x + (float) Math.cos(ang) * 12, y + (float) Math.sin(ang) * 12, 3, ang, 1.2f, WHITE);
                Draw.cap(g, Draw.hud(dist + "m"), x, y + 13f, 5f, 0xFFF0F0F0, 0, true);
            }
        }
    }

    // ------------------------------------------------------------------ centre texts
    private static void centerTexts(GuiGraphics g, Minecraft mc) {
        float cx = g.guiWidth() / 2f, cy = g.guiHeight() / 2f;
        if (ClientState.phase == ClientState.PHASE_COUNTDOWN) {
            int sec = (int) Math.ceil(ClientState.phaseTicks() / 20f);
            if (sec > 0) {
                Component head = Draw.hud(Overlay.tr(ClientState.round <= 1 ? "gwopvp.hud.match_starts" : "gwopvp.hud.round_starts")
                        .toUpperCase(Locale.ROOT) + ": ");
                Component n = Draw.hud(String.valueOf(sec));
                float cap = 7.6f, tw = Draw.capWidth(head, cap) + Draw.capWidth(n, cap);
                float y = cy + 27;
                Draw.cap(g, head, cx - tw / 2, y, cap, WHITE, -1, true);
                Draw.cap(g, n, cx - tw / 2 + Draw.capWidth(head, cap), y, cap, PINK, -1, true);
            }
        }
        if (ClientState.action > 0) {
            // under the crosshair: [site] PLANTING, the progress bar, then the cancel hint
            String label = Overlay.tr(ClientState.action == 1 ? "gwopvp.hud.planting" : "gwopvp.hud.defusing").toUpperCase(Locale.ROOT);
            float prog = ClientState.progress + (System.currentTimeMillis() - ClientState.receivedAt) / 50f / 200f;
            // as in the reference: the label, a long cyan bar on a dark track, and the cancel hint
            float bw = 110, y = cy + 20;
            Draw.cap(g, Draw.hud(label), cx, y + 5f, 6.8f, WHITE, 0, true);
            float by = Math.round(y + 12);
            Draw.fillF(g, cx - bw / 2, by, cx + bw / 2, by + 3, 0x90101418);
            Draw.fillF(g, cx - bw / 2, by, cx - bw / 2 + bw * Mth.clamp(prog, 0f, 1f), by + 3, 0xFF35D6F2);
            Draw.cap(g, Draw.hud(Overlay.tr("gwopvp.hud.jump_cancel")), cx, by + 10f, 5.2f, 0xFFC8D0D6, 0, true);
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
                int hy = Math.round(cy + 30);
                g.fill(Math.round(cx - hw / 2), hy, Math.round(cx + hw / 2), hy + 13, 0x8C0E161D);
                Draw.cap(g, c, cx, hy + 6.5f, 6.1f, WHITE, 0, false);
            }
        }
        if (ClientState.respawn > 0 && ClientState.myTeam >= 0) {
            int sec = (int) Math.ceil(ClientState.respawn / 20f);
            Draw.cap(g, Draw.hud(Component.translatable("gwopvp.hud.respawn", sec).getString().toUpperCase(Locale.ROOT)), cx, cy + 34, 6.4f, WHITE, 0, true);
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
        Draw.cap(g, Draw.title(Component.translatable(ClientState.mode.key()).getString().toUpperCase(Locale.ROOT)), x0 + 2, y - 11, 7f, WHITE, -1, false);
        Draw.cap(g, Draw.hud(clockText(false)), x0 + w - 2, y - 11, 6.1f, WHITE, 1, false);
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
            Draw.cap(g, Draw.hud(sb.toString()), x0, y + 10.5f, 5.4f, GREY, -1, false);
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
        g.fill(x0 - 4, y, x0 + w + 4, y + 15, 0xC8101820);
        g.fill(x0 - 4, y, x0 + w + 4, y + 15, (color & 0x00FFFFFF) | 0x48000000);
        g.fill(x0 - 4, y, x0 - 1, y + 15, color);
        Component nc = Draw.hud(name.toUpperCase(Locale.ROOT));
        Draw.cap(g, nc, x0 + 3, y + 7.5f, 6.2f, WHITE, -1, false);
        if (teamScore >= 0) Draw.cap(g, Draw.num(String.valueOf(teamScore)), x0 + 12 + Draw.capWidth(nc, 6.2f), y + 7.5f, 9f, color, -1, false);
        String[] labels = {"gwopvp.score.score", "gwopvp.score.kills", "gwopvp.score.deaths", "gwopvp.score.assists",
                ClientState.mode == Mode.FREE_FOR_ALL ? "gwopvp.score.points" : "gwopvp.score.status"};
        for (int i = 0; i < labels.length; i++) {
            Draw.cap(g, Draw.hud(Overlay.tr(labels[i]).toUpperCase(Locale.ROOT)), x0 + cols[i], y + 7.5f, 5f, 0xFFD0D8DE, 0, false);
        }
        y += 16;
        Minecraft mc = Minecraft.getInstance();
        int rank = 1;
        for (ClientState.Entry e : list) {
            boolean me = mc.player != null && e.id().equals(mc.player.getUUID());
            g.fill(x0 - 4, y, x0 + w + 4, y + 13, me ? 0xB0305468 : (rank % 2 == 0 ? 0x90141C24 : 0x90101820));
            int nameColor = !e.online() ? 0xFF707070 : (e.alive() || ClientState.mode.respawn ? WHITE : 0xFF8A9298);
            String n = (ranks ? rank + "  " : "") + e.name() + (e.bomb() && (ClientState.amAttacker() || ClientState.myTeam < 0) ? "  [BOMB]" : "");
            Draw.cap(g, Draw.hud(n), x0 + 3, y + 6.5f, 5.6f, nameColor, -1, false);
            String last = ClientState.mode == Mode.FREE_FOR_ALL ? String.valueOf(e.points())
                    : (ClientState.mode.respawn ? "" : (e.alive() ? "" : Overlay.tr("gwopvp.score.dead")));
            String[] vals = {String.valueOf(e.score()), String.valueOf(e.kills()), String.valueOf(e.deaths()), String.valueOf(e.assists()), last};
            for (int i = 0; i < vals.length; i++) Draw.cap(g, Draw.hud(vals[i].toUpperCase(Locale.ROOT)), x0 + cols[i], y + 6.5f, 5.6f, WHITE, 0, false);
            y += 14;
            rank++;
        }
        return y;
    }
}

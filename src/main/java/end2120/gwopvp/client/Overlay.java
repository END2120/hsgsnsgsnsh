package end2120.gwopvp.client;

import end2120.gwopvp.Mode;
import end2120.gwopvp.Sounds;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;

/** Full-screen overlays: result banners (blurred background), round intro, score popups, "2 V 1", teleport fades. */
public final class Overlay {
    private Overlay() {}

    public static final int CYAN = 0xFF4FE3F0;
    public static final int RED = 0xFFFF4A4A;
    public static final int DIM_RED = 0xFFB8323C;
    public static final int YELLOW = 0xFFFFD84A;
    public static final int BLUE = 0xFF4FA3FF;
    public static final int WHITE = 0xFFFFFFFF;
    public static final int GREY = 0xFFB4BEC8;
    public static final int PINK = 0xFFFF5A6E;

    // ------------------------------------------------------------------ banner
    private static CompoundTag banner;
    private static long bannerStart;

    public static void banner(CompoundTag t) {
        banner = t;
        bannerStart = System.currentTimeMillis();
        intro = null;
        String kind = t.getString("kind");
        boolean win = kind.equals("round_win") || kind.equals("victory") || (kind.equals("place") && t.getInt("place") == 1);
        ui(win ? Sounds.RESULT.get() : Sounds.RESULT_LOSS.get(), 1.0f); // wins / everything else (loss, draw, switching sides)
    }

    static void ui(SoundEvent sound, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f, volume));
    }

    /** Kind of the banner last shown ("" if none): round_win, switching_sides, ... */
    public static String bannerKind() {
        return banner == null ? "" : banner.getString("kind");
    }

    public static boolean bannerVisible() {
        return banner != null && System.currentTimeMillis() - bannerStart < banner.getInt("duration") * 50L;
    }

    // ------------------------------------------------------------------ round intro ("SEARCH AND DESTROY / Protect targets A and B.")
    private static String[] intro;
    private static long introStart;
    private static final long INTRO_MS = 4200;

    /** Shown when a round's countdown starts. */
    public static void intro(Mode mode, String descKey, Object... args) {
        intro = new String[]{Component.translatable(mode.key()).getString().toUpperCase(Locale.ROOT),
                Component.translatable(descKey, args).getString(), String.valueOf(mode.ordinal())};
        introStart = System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ popups
    private record Popup(int amount, String label, long at) {}

    private static final Deque<Popup> popups = new ArrayDeque<>();

    public static void popup(CompoundTag t) {
        popups.addFirst(new Popup(t.getInt("amount"), t.getString("label"), System.currentTimeMillis()));
        while (popups.size() > 5) popups.removeLast();
    }

    // ------------------------------------------------------------------ fade
    private static long fadeStart = -1;
    private static int fadeOut, fadeHold, fadeIn;

    public static void fade(CompoundTag t) {
        fadeOut = Math.max(1, t.getInt("out"));
        fadeHold = Math.max(0, t.getInt("hold"));
        fadeIn = Math.max(1, t.getInt("in"));
        fadeStart = System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ alive counter
    private static long aliveShownAt = -1;

    public static void aliveChanged() {
        aliveShownAt = System.currentTimeMillis();
    }

    public static void reset() {
        banner = null;
        intro = null;
        popups.clear();
        fadeStart = -1;
        aliveShownAt = -1;
    }

    private static float fadeAlpha(long age, long total, long in, long out) {
        if (age < in) return age / (float) in;
        if (age > total - out) return Math.max(0f, (total - age) / (float) out);
        return 1f;
    }

    // =====================================================================
    // layers
    // =====================================================================

    /** "+100  KILL" right of the crosshair. */
    public static void renderPopups(GuiGraphics g, Minecraft mc) {
        long now = System.currentTimeMillis();
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
        int i = 0;
        for (Popup p : new ArrayList<>(popups)) {
            long age = now - p.at();
            if (age > 2200) {
                popups.remove(p);
                continue;
            }
            float a = fadeAlpha(age, 2200, 120, 500);
            float rise = Math.min(age, 250) / 250f * 3f;
            float y = cy - 4 + i * 10 - rise;
            Component amount = Draw.hud(p.amount() > 0 ? "+" + p.amount() : "");
            Component label = Draw.hud(Component.translatable("gwopvp.popup." + p.label()).getString().toUpperCase(Locale.ROOT));
            float x = cx + 14;
            if (p.amount() > 0) {
                Draw.text(g, amount, x, y, 1f, Draw.alpha(YELLOW, a), -1, true);
                x += Draw.width(amount) + 4;
            }
            Draw.text(g, label, x, y, 0.9f, Draw.alpha(YELLOW, a), -1, true);
            i++;
        }
    }

    /** "2 V 1" above the centre after someone is eliminated. */
    public static void renderAliveCounter(GuiGraphics g, Minecraft mc) {
        if (aliveShownAt < 0 || !ClientState.active || ClientState.mode.respawn) return;
        long age = System.currentTimeMillis() - aliveShownAt;
        if (age > 3000) return;
        float a = fadeAlpha(age, 3000, 120, 500);
        int my = ClientState.viewTeam();
        Component l = Draw.num(String.valueOf(ClientState.alive[my]));
        Component v = Draw.num(" V ");
        Component r = Draw.num(String.valueOf(ClientState.alive[1 - my]));
        float s = 1.5f;
        float w = (Draw.width(l) + Draw.width(v) + Draw.width(r)) * s;
        // below the top-centre panel and the bomb carrier line, well above the crosshair
        float x = g.guiWidth() / 2f - w / 2f, y = Math.max(48f, g.guiHeight() * 0.25f);
        Draw.text(g, l, x, y, s, Draw.alpha(CYAN, a), -1, true);
        x += Draw.width(l) * s;
        Draw.text(g, v, x, y, s, Draw.alpha(WHITE, a), -1, true);
        x += Draw.width(v) * s;
        Draw.text(g, r, x, y, s, Draw.alpha(RED, a), -1, true);
    }

    /** Mode banner shown at the start of each round. */
    public static void renderIntro(GuiGraphics g) {
        if (intro == null || bannerVisible()) return;
        long age = System.currentTimeMillis() - introStart;
        if (age > INTRO_MS) {
            intro = null;
            return;
        }
        float a = fadeAlpha(age, INTRO_MS, 180, 450);
        float slide = age < 180 ? (1f - a) * 18f : 0f;
        int w = g.guiWidth(), h = g.guiHeight();
        float cx = w / 2f + slide;
        // proportions of the reference: bar ~7% of the screen height, title cap height ~half the bar,
        // logo 2.8 bars tall resting on the bar, a wide translucent strip with the objective under it
        int barH = Math.max(16, Math.round(h * 0.068f)), barY = Math.round(h * 0.30f);
        Component title = Draw.title(intro[0]);
        float ts = 0.52f * barH / 6.32f;
        float tw = Draw.width(title) * ts;
        float topW = Math.max(tw + 3.1f * barH, 3.4f * barH);
        Tex.introBar(g, cx, barY, topW, barH, a);
        Draw.text(g, title, cx, barY + barH / 2f - 9 * ts / 2f + 0.3f * ts, ts, Draw.alpha(WHITE, a), 0, false);
        Component desc = Draw.body(intro[1]);
        int subH = Math.max(12, Math.round(barH * 0.76f));
        float sw = Math.max(topW - 0.4f * barH, Draw.width(desc) * 1.1f + 1.6f * barH);
        Tex.introStrip(g, cx - sw / 2f, barY + barH, sw, subH, a);
        Draw.text(g, desc, cx, barY + barH + subH / 2f - 4.7f, 1.1f, Draw.alpha(0xFFF0F2F4, a), 0, false);
        float r = 1.4f * barH;
        Tex.emblem(g, Mode.byOrdinal(Integer.parseInt(intro[2])), cx, barY - r + 0.1f * r, r, a);
    }

    /** ROUND WIN / ROUND LOSS / SWITCHING SIDES / VICTORY / DEFEAT / DRAW / 2ND PLACE. */
    public static void renderBanner(GuiGraphics g, DeltaTracker dt) {
        if (!bannerVisible()) {
            renderIntro(g);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        long age = System.currentTimeMillis() - bannerStart;
        long dur = banner.getInt("duration") * 50L;
        float a = fadeAlpha(age, dur, 300, 400);
        g.flush();
        if (a > 0.05f) strongBlur(mc, dt.getGameTimeDeltaPartialTick(false), a);
        int w = g.guiWidth(), h = g.guiHeight();
        float cx = w / 2f;
        // light teal tint over the (heavily) blurred world, darker towards the edges
        g.fill(0, 0, w, h, Draw.alpha(0x3A141C22, a));
        Tex.vignette(g, w, h, a);

        String kind = banner.getString("kind");
        int place = banner.getInt("place");
        boolean ffa = banner.getInt("mode") == Mode.FREE_FOR_ALL.ordinal();
        String title;
        int color;
        switch (kind) {
            case "round_win" -> { title = tr("gwopvp.banner.round_win"); color = CYAN; }
            case "round_loss" -> { title = tr("gwopvp.banner.round_loss"); color = RED; }
            case "round_draw" -> { title = tr("gwopvp.banner.round_draw"); color = YELLOW; }
            case "switching_sides" -> { title = tr("gwopvp.banner.switching_sides"); color = YELLOW; }
            case "victory" -> { title = tr("gwopvp.banner.victory"); color = ffa ? BLUE : CYAN; }
            case "defeat" -> { title = tr("gwopvp.banner.defeat"); color = RED; }
            case "place" -> { title = ordinal(place) + " " + tr("gwopvp.banner.place"); color = place <= 3 ? YELLOW : RED; }
            default -> { title = tr("gwopvp.banner.draw"); color = YELLOW; }
        }
        title = title.toUpperCase(Locale.ROOT);

        boolean showRound = !ffa && banner.getInt("round") > 0 && kind.startsWith("round");
        Tex.dots(g, w, h, a);
        Component tc = Draw.banner(title);
        float ts = Mth.clamp(w * 0.44f / Math.max(1, Draw.width(tc)), 1.5f, 7f);
        float titleY = h * 0.30f - 9 * ts / 2f;
        float emY = h * 0.63f, er = Math.min(h * 0.15f, w * 0.1f);

        // thin guide lines converging behind the title, and a double rail under the emblem (below the round label)
        int deco = Draw.alpha(0x24CFEFFF, a);
        Draw.line(g, cx - er * 1.3f, 0, cx - 3, titleY + 9 * ts * 0.55f, 1f, deco);
        Draw.line(g, cx + er * 1.3f, 0, cx + 3, titleY + 9 * ts * 0.55f, 1f, deco);
        float railY = emY + er + (showRound ? 16 : 4);
        for (float off : new float[]{4f, 9f}) {
            Draw.line(g, cx - off * 0.5f, railY, cx - off - er * 0.5f, h, 1f, deco);
            Draw.line(g, cx + off * 0.5f, railY, cx + off + er * 0.5f, h, 1f, deco);
        }

        // soft glows in the result colour behind the title and the emblem
        Tex.glow(g, cx, titleY + 9 * ts * 0.5f, Draw.width(tc) * ts * 1.25f, 9 * ts * 3.2f, color, 0.13f * a);
        Tex.glow(g, cx, emY, er * 4.6f, er * 3.4f, color, 0.2f * a);

        // title + reason ("BOMB DEFUSED")
        float drop = age < 300 ? (1f - a) * 14f : 0f;
        Draw.text(g, tc, cx + 1f, titleY + drop + 1f, ts, Draw.alpha(0x50000000, a), 0, false);
        Draw.text(g, tc, cx, titleY + drop, ts, Draw.alpha(color, a), 0, false);
        ListTag argsTag = banner.getList("args", Tag.TAG_STRING);
        Object[] args = new Object[argsTag.size()];
        for (int i = 0; i < args.length; i++) args[i] = argsTag.getString(i).toUpperCase(Locale.ROOT);
        String reason = Component.translatable(banner.getString("reason"), args).getString().toUpperCase(Locale.ROOT);
        Draw.text(g, Draw.hud(reason), cx, titleY + 9 * ts + 3, 1.15f, Draw.alpha(0xFFE8ECEF, a), 0, true);

        // emblem; each score is a big number sitting on a thin line, the team name under the line, progress under the name
        Tex.emblem(g, Mode.byOrdinal(banner.getInt("mode")), cx, emY, er, a);
        int left = banner.getInt("left"), right = banner.getInt("right"), target = banner.getInt("target");
        // as in the reference: thin numbers (cap height about 2/3 of the emblem's half height), well clear of the emblem
        float ns = er * 0.66f / 7.3f;
        float gap = er * 1.6f, span = Math.min(w * 0.16f, er * 2.4f);
        float lineY = emY + er * 0.12f, numY = lineY - 4 - 9f * ns;
        Draw.text(g, Draw.score(String.valueOf(left)), cx - gap, numY, ns, Draw.alpha(CYAN, a), 1, false);
        Draw.text(g, Draw.score(String.valueOf(right)), cx + gap, numY, ns, Draw.alpha(DIM_RED, a), -1, false);
        Draw.line(g, cx - gap - span, lineY, cx - gap, lineY, 1f, Draw.alpha(0x804FE3F0, a));
        Draw.line(g, cx + gap, lineY, cx + gap + span, lineY, 1f, Draw.alpha(0x80B8323C, a));
        Component ln = Draw.hud(banner.getString("leftName").toUpperCase(Locale.ROOT));
        Component rn = Draw.hud(banner.getString("rightName").toUpperCase(Locale.ROOT));
        Draw.text(g, ln, cx - gap, lineY + 4, 1.05f, Draw.alpha(CYAN, a), 1, false);
        Draw.text(g, rn, cx + gap, lineY + 4, 1.05f, Draw.alpha(DIM_RED, a), -1, false);
        float segY = lineY + 16, segW = span * 0.75f;
        if (!ffa && target > 0) {
            boolean roundsMode = banner.getInt("mode") != Mode.DEATHMATCH.ordinal();
            if (roundsMode) {
                Draw.flatSegments(g, cx - gap - segW, segY, segW, target, left, true, Draw.alpha(CYAN, a), Draw.alpha(0x504FE3F0, a));
                Draw.flatSegments(g, cx + gap, segY, segW, target, right, false, Draw.alpha(DIM_RED, a), Draw.alpha(0x50B8323C, a));
            } else {
                Draw.bar(g, cx - gap - segW, segY, cx - gap, left / (float) target, Draw.alpha(CYAN, a), true);
                Draw.bar(g, cx + gap, segY, cx + gap + segW, right / (float) target, Draw.alpha(DIM_RED, a), false);
            }
        }
        if (ffa) {
            Draw.text(g, Draw.hud(tr("gwopvp.banner.your_kills")), cx - gap, segY, 0.85f, Draw.alpha(GREY, a), 1, false);
            Draw.text(g, Draw.hud(tr("gwopvp.banner.best_rival")), cx + gap, segY, 0.85f, Draw.alpha(GREY, a), -1, false);
        } else if (showRound) {
            String rn2 = Component.translatable("gwopvp.banner.round_n", banner.getInt("round")).getString().toUpperCase(Locale.ROOT);
            Draw.text(g, Draw.hud(rn2), cx, emY + er + 5, 0.9f, Draw.alpha(GREY, a), 0, false);
        }
    }

    private static java.lang.reflect.Field blurField;
    private static boolean blurFieldMissing;

    /**
     * Much stronger blur than the menu one: the game's blur shader with a large radius, run twice.
     * Falls back to the normal menu blur if the shader chain cannot be reached.
     */
    private static void strongBlur(Minecraft mc, float partial, float strength) {
        net.minecraft.client.renderer.PostChain chain = null;
        if (!blurFieldMissing) {
            try {
                if (blurField == null) {
                    blurField = net.minecraft.client.renderer.GameRenderer.class.getDeclaredField("blurEffect");
                    blurField.setAccessible(true);
                }
                chain = (net.minecraft.client.renderer.PostChain) blurField.get(mc.gameRenderer);
            } catch (ReflectiveOperationException | RuntimeException e) {
                blurFieldMissing = true;
            }
        }
        if (chain == null) {
            mc.gameRenderer.processBlurEffect(partial);
        } else {
            chain.setUniform("Radius", 4f + 16f * strength);
            chain.process(partial);
            chain.process(partial);
        }
        mc.getMainRenderTarget().bindWrite(false);
    }

    public static void renderFade(GuiGraphics g, DeltaTracker dt) {
        if (fadeStart < 0) return;
        float t = (System.currentTimeMillis() - fadeStart) / 50f;
        float a;
        if (t < fadeOut) a = t / fadeOut;
        else if (t < fadeOut + fadeHold) a = 1f;
        else if (t < fadeOut + fadeHold + fadeIn) a = 1f - (t - fadeOut - fadeHold) / fadeIn;
        else {
            fadeStart = -1;
            return;
        }
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), Mth.clamp((int) (a * 255), 0, 255) << 24);
    }

    // =====================================================================
    // helpers
    // =====================================================================

    static String tr(String key) { return Component.translatable(key).getString(); }

    static String ordinal(int n) {
        int m100 = n % 100, m10 = n % 10;
        String suf = (m100 >= 11 && m100 <= 13) ? "TH" : m10 == 1 ? "ST" : m10 == 2 ? "ND" : m10 == 3 ? "RD" : "TH";
        return n + suf;
    }

    static void bar(GuiGraphics g, int x0, int y, int x1, float frac, int color, boolean rightAlign) {
        Draw.bar(g, x0, y, x1, frac, color, rightAlign);
    }
}

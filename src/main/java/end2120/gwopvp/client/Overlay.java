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

    /** Time source of all overlays in ms (the UI test replaces it to take pictures at exact moments). */
    public static java.util.function.LongSupplier clock = System::currentTimeMillis;

    // ------------------------------------------------------------------ banner
    private static CompoundTag banner;
    private static long bannerStart;

    public static void banner(CompoundTag t) {
        banner = t;
        bannerStart = clock.getAsLong();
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
        return banner != null && clock.getAsLong() - bannerStart < banner.getInt("duration") * 50L;
    }

    // ------------------------------------------------------------------ round intro ("SEARCH AND DESTROY / Protect targets A and B.")
    private static String[] intro;
    private static long introStart;
    private static final long INTRO_MS = 4200;

    /** Shown when a round's countdown starts. */
    public static void intro(Mode mode, String descKey, Object... args) {
        intro = new String[]{Component.translatable(mode.key()).getString().toUpperCase(Locale.ROOT),
                Component.translatable(descKey, args).getString(), String.valueOf(mode.ordinal())};
        introStart = clock.getAsLong();
    }

    // ------------------------------------------------------------------ popups
    private record Popup(int amount, String label, long at) {}

    private static final Deque<Popup> popups = new ArrayDeque<>();

    public static void popup(CompoundTag t) {
        popups.addFirst(new Popup(t.getInt("amount"), t.getString("label"), clock.getAsLong()));
        while (popups.size() > 5) popups.removeLast();
    }

    // ------------------------------------------------------------------ fade
    private static long fadeStart = -1;
    private static int fadeOut, fadeHold, fadeIn;

    public static void fade(CompoundTag t) {
        fadeOut = Math.max(1, t.getInt("out"));
        fadeHold = Math.max(0, t.getInt("hold"));
        fadeIn = Math.max(1, t.getInt("in"));
        fadeStart = clock.getAsLong();
    }

    // ------------------------------------------------------------------ alive counter
    private static long aliveShownAt = -1;

    public static void aliveChanged() {
        aliveShownAt = clock.getAsLong();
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
        long now = clock.getAsLong();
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
                Draw.cap(g, amount, x, y + 4, 6.1f, Draw.alpha(YELLOW, a), -1, true);
                x += Draw.capWidth(amount, 6.1f) + 4;
            }
            Draw.cap(g, label, x, y + 4, 5.6f, Draw.alpha(YELLOW, a), -1, true);
            i++;
        }
    }

    /** "2 V 1" above the centre after someone is eliminated. */
    public static void renderAliveCounter(GuiGraphics g, Minecraft mc) {
        if (aliveShownAt < 0 || !ClientState.active || ClientState.mode.respawn) return;
        long age = clock.getAsLong() - aliveShownAt;
        if (age > 3000) return;
        float a = fadeAlpha(age, 3000, 120, 500);
        int my = ClientState.viewTeam();
        Component l = Draw.num(String.valueOf(ClientState.alive[my]));
        Component v = Draw.num(" V ");
        Component r = Draw.num(String.valueOf(ClientState.alive[1 - my]));
        float cap = 11f, s = Draw.capScale(l, cap);
        float w = (Draw.width(l) + Draw.width(v) + Draw.width(r)) * s;
        // below the top-centre panel and the bomb carrier line, well above the crosshair
        float x = g.guiWidth() / 2f - w / 2f, y = Math.max(48f, g.guiHeight() * 0.25f);
        y += cap / 2f;
        Draw.cap(g, l, x, y, cap, Draw.alpha(CYAN, a), -1, true);
        x += Draw.width(l) * s;
        Draw.cap(g, v, x, y, cap, Draw.alpha(WHITE, a), -1, true);
        x += Draw.width(v) * s;
        Draw.cap(g, r, x, y, cap, Draw.alpha(RED, a), -1, true);
    }

    /** Mode banner shown at the start of each round. */
    public static void renderIntro(GuiGraphics g) {
        if (intro == null || bannerVisible()) return;
        long age = clock.getAsLong() - introStart;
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
        float cap = 0.50f * barH;
        float topW = Math.max(Draw.capWidth(title, cap) + 3.1f * barH, 3.4f * barH);
        Tex.introBar(g, cx, barY, topW, barH, a);
        Draw.cap(g, title, cx, barY + barH / 2f, cap, Draw.alpha(WHITE, a), 0, false);
        Component desc = Draw.body(intro[1]);
        int subH = Math.max(12, Math.round(barH * 0.76f));
        float subCap = Math.max(5.6f, subH * 0.44f);
        float sw = Math.max(topW - 0.4f * barH, Draw.capWidth(desc, subCap) + 1.6f * barH);
        Tex.introStrip(g, cx - sw / 2f, barY + barH, sw, subH, a);
        Draw.cap(g, desc, cx, barY + barH + subH / 2f, subCap, Draw.alpha(0xFFF0F2F4, a), 0, false);
        float r = 1.4f * barH;
        Tex.emblem(g, Mode.byOrdinal(Integer.parseInt(intro[2])), cx, barY - r + 0.1f * r, r, a);
    }

    /** The scores appear this many ms before the picture blurs and the logo drops in. */
    private static final long PRE_MS = 130;
    private static final int SCORE_CYAN = 0xFF21F4FF, SCORE_RED = 0xFFFF3A48, SCORE_SAND = 0xFFC4C5B3;
    private static final int NAME_CYAN = 0xFF38B6D2, NAME_RED = 0xFFD2323F;

    /** True while the mode name is shown at the start of a round. */
    public static boolean introVisible() {
        return intro != null && clock.getAsLong() - introStart < INTRO_MS;
    }

    /** True once the result screen covers the picture: the normal HUD is hidden then. */
    public static boolean bannerCovers() {
        return bannerVisible() && clock.getAsLong() - bannerStart >= PRE_MS;
    }

    private static float clamp01(float v) { return Mth.clamp(v, 0f, 1f); }

    /**
     * Result screen: ROUND WIN / ROUND LOSS / SWITCHING SIDES / VICTORY / DEFEAT / DRAW / 2ND PLACE.
     * Layout, sizes and timing are fractions of the screen height measured on the reference video:
     * scores first, then a pale flash with the logo dropping from about twice its size, title and reason, guide lines
     * sliding in, the logo glitching after 0.2 s and again after 3 s, and a hard cut at the end.
     */
    public static void renderBanner(GuiGraphics g, DeltaTracker dt) {
        if (!bannerVisible()) {
            renderIntro(g);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        long age = clock.getAsLong() - bannerStart, dur = banner.getInt("duration") * 50L;
        float out = clamp01((dur - age) / 90f);             // nearly a cut
        long t = age - PRE_MS;                                // time since the drop
        boolean covered = t >= 0;
        int w = g.guiWidth(), h = g.guiHeight();
        float cx = w / 2f, hair = (float) (1.0 / mc.getWindow().getGuiScale());

        // ---- background
        g.flush();
        float partial = dt.getGameTimeDeltaPartialTick(false);
        float strength = (covered ? 1f : 0.55f * clamp01(age / (float) PRE_MS)) * out;
        if (!ResultFx.apply(partial, covered ? 0.0105f * out : 0f, strength)) {
            if (covered) strongBlur(mc, partial, out);
            g.fill(0, 0, w, h, Draw.alpha(0x5A141C22, strength));
            Tex.vignette(g, w, h, strength);
            Tex.dots(g, w, h, strength);
        }

        // ---- what to say, in which colours
        String kind = banner.getString("kind");
        int place = banner.getInt("place");
        boolean ffa = banner.getInt("mode") == Mode.FREE_FOR_ALL.ordinal();
        int left = banner.getInt("left"), right = banner.getInt("right"), target = banner.getInt("target");
        int white = 0xDCF1F4F6;
        String title;
        int color, glow;
        switch (kind) {
            case "round_win" -> { title = tr("gwopvp.banner.round_win"); color = white; glow = CYAN; }
            case "switching_sides" -> { title = tr("gwopvp.banner.switching_sides"); color = white; glow = 0; }
            case "round_loss" -> { title = tr("gwopvp.banner.round_loss"); color = 0xE6FF4A4A; glow = RED; }
            case "round_draw" -> { title = tr("gwopvp.banner.round_draw"); color = 0xE6FFD84A; glow = YELLOW; }
            case "victory" -> { title = tr("gwopvp.banner.victory"); color = ffa ? 0xE65FB0FF : 0xE64FE3F0; glow = ffa ? BLUE : CYAN; }
            case "defeat" -> { title = tr("gwopvp.banner.defeat"); color = 0xE6FF4A4A; glow = RED; }
            case "place" -> { title = ordinal(place) + " " + tr("gwopvp.banner.place"); color = place <= 3 ? 0xE6FFD84A : 0xE6FF4A4A; glow = place <= 3 ? YELLOW : RED; }
            default -> { title = tr("gwopvp.banner.draw"); color = 0xE6FFD84A; glow = YELLOW; }
        }
        title = title.toUpperCase(Locale.ROOT);
        // the winner's score is bright, the loser's dimmed; both sand-coloured when nobody won
        boolean won = kind.equals("round_win") || kind.equals("victory") || (kind.equals("place") && left >= right);
        boolean lost = kind.equals("round_loss") || kind.equals("defeat") || (kind.equals("place") && left < right);
        int leftColor = won ? SCORE_CYAN : lost ? 0x9921F4FF : SCORE_SAND;
        int rightColor = lost ? SCORE_RED : won ? 0x99E23644 : SCORE_SAND;
        float nameA = won || lost ? 0.80f : 1f;

        float a = out;
        float sa = out * clamp01(age / 100f);                 // scores fade in first

        // ---- scores: number, hairline fading outwards, team name, rounds won
        // the digits carry a side bearing of 4 % of their height
        float scoreCap = 0.113f * h, gap = 0.257f * h - 0.04f * scoreCap, nameGap = 0.250f * h;
        float scoreMid = 0.597f * h, lineY = 0.6704f * h;
        Draw.cap(g, Draw.score(String.valueOf(left)), cx - gap, scoreMid, scoreCap, Draw.alpha(leftColor, sa), 1, false);
        Draw.cap(g, Draw.score(String.valueOf(right)), cx + gap, scoreMid, scoreCap, Draw.alpha(rightColor, sa), -1, false);
        float lineEnd = Math.min(0.486f * h, w * 0.46f);
        Draw.fadeLine(g, cx - 0.2407f * h, cx - lineEnd, lineY, hair * 2, Draw.alpha(0x9038B6D2, sa));
        Draw.fadeLine(g, cx + 0.2407f * h, cx + lineEnd, lineY, hair * 2, Draw.alpha(0x90D2323F, sa));
        float nameCap = Math.max(4.8f, 0.0170f * h), nameMid = lineY + 0.0205f * h;
        String ln = banner.getString("leftName").toUpperCase(Locale.ROOT), rn = banner.getString("rightName").toUpperCase(Locale.ROOT);
        Draw.cap(g, Draw.label(ln), cx - nameGap, nameMid, nameCap, Draw.alpha(NAME_CYAN, sa * nameA), 1, false);
        Draw.cap(g, Draw.label(rn), cx + nameGap, nameMid, nameCap, Draw.alpha(NAME_RED, sa * nameA), -1, false);
        float segY = 0.7157f * h, segW = 0.2194f * h, segH = Math.max(1.25f, 0.0055f * h);
        if (ffa) {
            Draw.cap(g, Draw.label(tr("gwopvp.banner.your_kills")), cx - nameGap, segY + 0.008f * h, nameCap * 0.85f, Draw.alpha(GREY, sa), 1, false);
            Draw.cap(g, Draw.label(tr("gwopvp.banner.best_rival")), cx + nameGap, segY + 0.008f * h, nameCap * 0.85f, Draw.alpha(GREY, sa), -1, false);
        } else if (target > 0) {
            int on1 = Draw.alpha(0xFF2FB4D4, sa), off1 = Draw.alpha(0x3C6FB6C6, sa), on2 = Draw.alpha(0xFFC4303C, sa), off2 = Draw.alpha(0x3CC46A70, sa);
            if (banner.getInt("mode") != Mode.DEATHMATCH.ordinal()) {
                Draw.flatSegments(g, cx - nameGap - segW, segY, segW, segH, target, left, on1, off1);
                Draw.flatSegments(g, cx + nameGap, segY, segW, segH, target, right, on2, off2);
            } else {
                Draw.flatSegments(g, cx - nameGap - segW, segY, segW, segH, 1, 0, on1, off1);
                Draw.flatSegments(g, cx + nameGap, segY, segW, segH, 1, 0, on2, off2);
                Draw.fillF(g, cx - nameGap - segW, segY, cx - nameGap - segW + segW * clamp01(left / (float) target), segY + segH, on1);
                Draw.fillF(g, cx + nameGap, segY, cx + nameGap + segW * clamp01(right / (float) target), segY + segH, on2);
            }
        }
        if (!covered) return;

        // ---- guide lines: outlined arrow shapes pointing at the logo from above and below, sliding into place
        float p = 1f - clamp01(t / 1100f);
        p = p * p * p;
        int deco = Draw.alpha(0x4A9CDDE8, a * clamp01(t / 500f));
        guides(g, cx, h, p * 0.13f * h, hair, deco);

        // ---- title and reason
        Component tc = Draw.banner(title);
        float titleCap = 0.0898f * h;
        titleCap *= Math.min(1f, 0.86f * w / Draw.capWidth(tc, titleCap));
        float titleMid = 0.3384f * h, ta = a * (glow == 0 ? clamp01((t + 20) / 110f) : clamp01((t + 60) / 80f));
        if (glow != 0) Tex.glow(g, cx, titleMid, Draw.capWidth(tc, titleCap) * 1.25f, titleCap * 3.4f, glow, 0.16f * ta);
        // the font's tight letter spacing leaves its last letter short by 0.07 cap heights: centre the visible letters
        Draw.cap(g, tc, cx - 0.036f * titleCap, titleMid, titleCap, Draw.alpha(color, ta), 0, false);
        ListTag argsTag = banner.getList("args", Tag.TAG_STRING);
        Object[] args = new Object[argsTag.size()];
        for (int i = 0; i < args.length; i++) args[i] = argsTag.getString(i).toUpperCase(Locale.ROOT);
        if (!kind.equals("switching_sides")) {
            String reason = Component.translatable(banner.getString("reason"), args).getString().toUpperCase(Locale.ROOT);
            Draw.cap(g, Draw.caption(reason), cx, 0.4083f * h, Math.max(4.8f, 0.0165f * h), Draw.alpha(0xFFF4F7F8, a * clamp01((t - 40) / 90f)), 0, false);
        }

        // ---- logo: drops from ~1.95x, glitches at 0.2 s and 3 s
        Mode mode = Mode.byOrdinal(banner.getInt("mode"));
        float er = 0.1546f * h, ey = 0.6574f * h;
        float scale = 1f + 0.95f * (float) Math.exp(-t / 24.0);
        boolean g1 = t >= 200 && t < 590, g2 = dur > 4300 && t >= 3050 && t < 3560;
        long frame = t / 34;
        float power = g1 ? 1f : g2 ? 0.9f : 0f;
        // it does not break up on every frame: now and then it snaps back for a moment
        if (power > 0 && new java.util.Random(frame * 7919L + 13).nextFloat() < 0.22f) power = 0f;
        if (power > 0) Tex.emblemGlitch(g, mode, cx, ey, er, a, frame + bannerStart / 1000, power);
        else Tex.emblem(g, mode, cx, ey, er * scale, a);

        // ---- pale flash at the drop
        float flash = 0.52f * (float) Math.exp(-t / 55.0) * out;
        if (flash > 0.01f) {
            g.flush();
            g.fill(0, 0, w, h, Draw.alpha(0xFFC9CCCF, flash * 0.55f));
        }
    }

    /** The outlined arrows above and below the logo, mirrored left / right; slide = how far they still are from their place. */
    private static void guides(GuiGraphics g, float cx, float h, float slide, float thick, int color) {
        for (int side = -1; side <= 1; side += 2) {
            // below: apex under the logo, outer edge to the side and down, inner edge down and to the side
            float x0 = cx + side * 0.0139f * h, x1 = cx + side * 0.150f * h;
            float y0 = 0.8204f * h + slide;
            Draw.line(g, x0, y0, x1, y0 + 0.1435f * h, thick, color);
            Draw.line(g, x1, y0 + 0.1435f * h, x1, h, thick, color);
            Draw.line(g, x0, y0, x0, y0 + 0.0879f * h, thick, color);
            Draw.line(g, x0, y0 + 0.0879f * h, x0 + side * 0.12f * h, y0 + 0.2079f * h, thick, color);
            float q = cx + side * 0.0204f * h, qy = y0 + 0.1398f * h;
            Draw.line(g, q, qy, q + side * 0.08f * h, qy + 0.08f * h, thick, color);
            Draw.line(g, q, qy, q, h, thick, color);
            // above: the same shape upside down, its tip under the reason line
            float y1 = 0.4537f * h - slide;
            Draw.line(g, x0, y1, x1, y1 - 0.1435f * h, thick, color);
            Draw.line(g, x1, y1 - 0.1435f * h, x1, 0, thick, color);
            Draw.line(g, x0, y1, x0, y1 - 0.0879f * h, thick, color);
            Draw.line(g, x0, y1 - 0.0879f * h, x0 + side * 0.24f * h, y1 - 0.3279f * h, thick, color);
        }
    }

    private static java.lang.reflect.Field blurField;
    private static boolean blurFieldMissing;

    /** Fallback without our own shader: the game's menu blur with a large radius. */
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
            chain.setUniform("Radius", 4f + 12f * strength);
            chain.process(partial);
        }
        mc.getMainRenderTarget().bindWrite(false);
    }

    public static void renderFade(GuiGraphics g, DeltaTracker dt) {
        if (fadeStart < 0) return;
        float t = (clock.getAsLong() - fadeStart) / 50f;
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

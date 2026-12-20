package end2120.gwopvp.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import end2120.gwopvp.Mode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Full-screen overlays: result banners (with blur), score popups, the "4 V 6" counter and teleport fades. */
public final class Overlay {
    private Overlay() {}

    public static final int CYAN = 0xFF4FE3F0;
    public static final int RED = 0xFFFF4A4A;
    public static final int YELLOW = 0xFFFFD84A;
    public static final int BLUE = 0xFF4FA3FF;
    public static final int WHITE = 0xFFFFFFFF;

    // ------------------------------------------------------------------ banner
    private static CompoundTag banner;
    private static long bannerStart;

    public static void banner(CompoundTag t) {
        banner = t;
        bannerStart = System.currentTimeMillis();
        int place = t.getInt("place");
        var snd = switch (t.getString("kind")) {
            case "round_win" -> end2120.gwopvp.Sounds.ROUND_WIN;
            case "round_loss" -> end2120.gwopvp.Sounds.ROUND_LOSS;
            case "switching_sides" -> end2120.gwopvp.Sounds.SWITCH_SIDES;
            case "victory" -> end2120.gwopvp.Sounds.VICTORY;
            case "defeat" -> end2120.gwopvp.Sounds.DEFEAT;
            case "place" -> place <= 3 ? end2120.gwopvp.Sounds.DRAW : end2120.gwopvp.Sounds.DEFEAT;
            default -> end2120.gwopvp.Sounds.DRAW;
        };
        ui(snd.get(), 1.0f);
    }

    static void ui(net.minecraft.sounds.SoundEvent sound, float volume) {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, 1.0f, volume));
    }

    public static boolean bannerVisible() {
        return banner != null && System.currentTimeMillis() - bannerStart < banner.getInt("duration") * 50L;
    }

    // ------------------------------------------------------------------ popups
    private record Popup(int amount, String label, long at) {}

    private static final Deque<Popup> popups = new ArrayDeque<>();

    public static void popup(CompoundTag t) {
        popups.addFirst(new Popup(t.getInt("amount"), t.getString("label"), System.currentTimeMillis()));
        ui(end2120.gwopvp.Sounds.SCORE.get(), 0.8f);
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
        popups.clear();
        fadeStart = -1;
        aliveShownAt = -1;
    }

    // =====================================================================
    // layers
    // =====================================================================

    /** Score popups and the alive counter (part of the game HUD layer). */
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
            float a = age < 150 ? age / 150f : (age > 1700 ? 1f - (age - 1700) / 500f : 1f);
            int alpha = Mth.clamp((int) (a * 255), 8, 255);
            String txt = (p.amount() > 0 ? "+" + p.amount() + "  " : "") + Component.translatable("gwopvp.popup." + p.label()).getString();
            g.pose().pushPose();
            g.pose().translate(cx + 14, cy - 4 + i * 10 - Math.min(age, 300) / 60f, 0);
            g.pose().scale(0.85f, 0.85f, 1f);
            g.drawString(mc.font, txt, 0, 0, (alpha << 24) | (YELLOW & 0xFFFFFF), true);
            g.pose().popPose();
            i++;
        }
    }

    public static void renderAliveCounter(GuiGraphics g, Minecraft mc) {
        if (aliveShownAt < 0 || !ClientState.active || ClientState.mode.respawn) return;
        long age = System.currentTimeMillis() - aliveShownAt;
        if (age > 3000) return;
        float a = age < 150 ? age / 150f : (age > 2500 ? 1f - (age - 2500) / 500f : 1f);
        int alpha = Mth.clamp((int) (a * 255), 8, 255) << 24;
        int my = ClientState.viewTeam();
        String left = String.valueOf(ClientState.alive[my]);
        String right = String.valueOf(ClientState.alive[1 - my]);
        Font f = mc.font;
        float scale = 2.2f;
        int w = f.width(left) + f.width(" V ") + f.width(right);
        g.pose().pushPose();
        g.pose().translate(g.guiWidth() / 2f - w * scale / 2f, g.guiHeight() * 0.27f, 0);
        g.pose().scale(scale, scale, 1f);
        int x = 0;
        g.drawString(f, left, x, 0, alpha | (CYAN & 0xFFFFFF), true);
        x += f.width(left);
        g.drawString(f, " V ", x, 0, alpha | 0xFFFFFF, true);
        x += f.width(" V ");
        g.drawString(f, right, x, 0, alpha | (RED & 0xFFFFFF), true);
        g.pose().popPose();
    }

    public static void renderBanner(GuiGraphics g, DeltaTracker dt) {
        if (!bannerVisible()) return;
        Minecraft mc = Minecraft.getInstance();
        Font f = mc.font;
        long age = System.currentTimeMillis() - bannerStart;
        long dur = banner.getInt("duration") * 50L;
        float a = age < 300 ? age / 300f : (age > dur - 400 ? Math.max(0f, (dur - age) / 400f) : 1f);
        // blur what is behind (world + HUD), like the CoD result screens
        g.flush();
        if (a > 0.05f) {
            mc.gameRenderer.processBlurEffect(dt.getGameTimeDeltaPartialTick(false));
            mc.getMainRenderTarget().bindWrite(false);
        }
        int w = g.guiWidth(), h = g.guiHeight();
        g.fill(0, 0, w, h, ((int) (a * 0x50)) << 24);
        int alpha = Mth.clamp((int) (a * 255), 8, 255) << 24;

        String kind = banner.getString("kind");
        int place = banner.getInt("place");
        String title;
        int color;
        switch (kind) {
            case "round_win" -> { title = tr("gwopvp.banner.round_win"); color = CYAN; }
            case "round_loss" -> { title = tr("gwopvp.banner.round_loss"); color = RED; }
            case "round_draw" -> { title = tr("gwopvp.banner.round_draw"); color = YELLOW; }
            case "switching_sides" -> { title = tr("gwopvp.banner.switching_sides"); color = YELLOW; }
            case "victory" -> { title = tr("gwopvp.banner.victory"); color = banner.getInt("mode") == Mode.FREE_FOR_ALL.ordinal() ? BLUE : CYAN; }
            case "defeat" -> { title = tr("gwopvp.banner.defeat"); color = RED; }
            case "place" -> { title = ordinal(place) + " " + tr("gwopvp.banner.place"); color = place <= 3 ? YELLOW : RED; }
            default -> { title = tr("gwopvp.banner.draw"); color = YELLOW; }
        }
        title = title.toUpperCase(Locale.ROOT);
        int cx = w / 2;
        int titleY = (int) (h * 0.30f);

        // title: big, with a soft glow behind it
        float ts = Math.min(5f, (w * 0.8f) / Math.max(1, f.width(title)));
        ts = Math.max(2.5f, ts);
        float slide = age < 300 ? (1f - a) * 12f : 0f;
        g.pose().pushPose();
        g.pose().translate(cx - f.width(title) * ts / 2f, titleY + slide, 0);
        g.pose().scale(ts, ts, 1f);
        g.drawString(f, title, 1, 1, (alpha & 0x60000000) | (color & 0xFFFFFF), false);
        g.drawString(f, title, 0, 0, alpha | 0xFFFFFF, false);
        g.pose().popPose();
        // tinted under-line glow
        int lineY = (int) (titleY + 9 * ts + 4);
        hline(g, cx - (int) (f.width(title) * ts / 2), cx + (int) (f.width(title) * ts / 2), lineY, (alpha & 0xA0000000) | (color & 0xFFFFFF));

        // reason line ("SPETSNAZ ELIMINATED")
        ListTag argsTag = banner.getList("args", Tag.TAG_STRING);
        Object[] args = new Object[argsTag.size()];
        for (int i = 0; i < args.length; i++) args[i] = argsTag.getString(i).toUpperCase(Locale.ROOT);
        String reason = Component.translatable(banner.getString("reason"), args).getString().toUpperCase(Locale.ROOT);
        g.drawCenteredString(f, reason, cx, lineY + 6, alpha | 0xE0E0E0);

        // score line: emblem in the middle, scores either side
        int rowY = lineY + 36;
        boolean ffa = banner.getInt("mode") == Mode.FREE_FOR_ALL.ordinal();
        int left = banner.getInt("left"), right = banner.getInt("right"), target = banner.getInt("target");
        String leftName = banner.getString("leftName").toUpperCase(Locale.ROOT);
        String rightName = banner.getString("rightName").toUpperCase(Locale.ROOT);
        emblem(g, cx, rowY + 12, 22, alpha, color);
        drawBig(g, f, String.valueOf(left), cx - 42, rowY, 4f, alpha | (CYAN & 0xFFFFFF), true);
        drawBig(g, f, String.valueOf(right), cx + 42, rowY, 4f, alpha | (RED & 0xFFFFFF), false);
        // names and thin lines
        int nameY = rowY + 40;
        hline(g, cx - 160, cx - 34, nameY - 3, (alpha & 0x90000000) | (CYAN & 0xFFFFFF));
        hline(g, cx + 34, cx + 160, nameY - 3, (alpha & 0x90000000) | (RED & 0xFFFFFF));
        g.drawString(f, leftName, cx - 36 - f.width(leftName), nameY, alpha | (CYAN & 0xFFFFFF), false);
        g.drawString(f, rightName, cx + 36, nameY, alpha | (RED & 0xFFFFFF), false);
        // progress pips (rounds / score towards the target)
        if (!ffa && target > 0) {
            boolean roundsMode = target <= 12 && banner.getInt("mode") != Mode.DEATHMATCH.ordinal();
            if (roundsMode) {
                pips(g, cx - 36, nameY + 12, target, left, true, alpha | (CYAN & 0xFFFFFF));
                pips(g, cx + 36, nameY + 12, target, right, false, alpha | (RED & 0xFFFFFF));
            } else {
                bar(g, cx - 160, nameY + 12, cx - 36, left / (float) target, alpha | (CYAN & 0xFFFFFF), true);
                bar(g, cx + 36, nameY + 12, cx + 160, right / (float) target, alpha | (RED & 0xFFFFFF), false);
            }
        }
        if (ffa) {
            g.drawCenteredString(f, tr("gwopvp.banner.your_kills"), cx - 80, nameY + 14, alpha | 0xB0B0B0);
            g.drawCenteredString(f, tr("gwopvp.banner.best_rival"), cx + 80, nameY + 14, alpha | 0xB0B0B0);
        } else if (banner.getInt("round") > 0 && kind.startsWith("round")) {
            g.drawCenteredString(f, Component.translatable("gwopvp.banner.round_n", banner.getInt("round")).getString().toUpperCase(Locale.ROOT),
                    cx, nameY + 24, alpha | 0xB0B0B0);
        }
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
        int alpha = Mth.clamp((int) (a * 255), 0, 255);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha << 24);
    }

    // =====================================================================
    // drawing helpers
    // =====================================================================

    static String tr(String key) { return Component.translatable(key).getString(); }

    static String ordinal(int n) {
        int m100 = n % 100, m10 = n % 10;
        String suf = (m100 >= 11 && m100 <= 13) ? "TH" : m10 == 1 ? "ST" : m10 == 2 ? "ND" : m10 == 3 ? "RD" : "TH";
        return n + suf;
    }

    static void hline(GuiGraphics g, int x0, int x1, int y, int color) {
        g.fill(x0, y, x1, y + 1, color);
    }

    private static void drawBig(GuiGraphics g, Font f, String s, int anchorX, int y, float scale, int color, boolean rightAlign) {
        g.pose().pushPose();
        float x = rightAlign ? anchorX - f.width(s) * scale : anchorX;
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(f, s, 0, 0, color, true);
        g.pose().popPose();
    }

    /** Diamond emblem with a frame, like the CoD mode icon. */
    static void emblem(GuiGraphics g, int cx, int cy, int r, int alpha, int accent) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(45));
        int s = (int) (r / 1.4142f);
        g.fill(-s - 2, -s - 2, s + 2, s + 2, (alpha & 0xFF000000) | 0xC8D7E2);
        g.fill(-s, -s, s, s, (alpha & 0xE0000000) | 0x1B3A4C);
        g.fill(-s + 3, -s + 3, s - 3, s - 3, (alpha & 0xFF000000) | (accent & 0xFFFFFF));
        g.fill(-s + 5, -s + 5, s - 5, s - 5, (alpha & 0xE0000000) | 0x10202C);
        g.pose().popPose();
        RenderSystem.enableBlend();
    }

    static void pips(GuiGraphics g, int anchorX, int y, int count, int filled, boolean rightAlign, int color) {
        int pw = 8, gap = 2;
        int total = count * pw + (count - 1) * gap;
        int x = rightAlign ? anchorX - total : anchorX;
        for (int i = 0; i < count; i++) {
            int idx = rightAlign ? count - 1 - i : i;
            boolean on = idx < filled;
            g.fill(x, y, x + pw, y + 3, on ? color : (color & 0x40FFFFFF));
            x += pw + gap;
        }
    }

    static void bar(GuiGraphics g, int x0, int y, int x1, float frac, int color, boolean rightAlign) {
        frac = Mth.clamp(frac, 0f, 1f);
        g.fill(x0, y, x1, y + 3, (color & 0x30FFFFFF));
        int len = (int) ((x1 - x0) * frac);
        if (rightAlign) g.fill(x1 - len, y, x1, y + 3, color);
        else g.fill(x0, y, x0 + len, y + 3, color);
    }

    static List<String> wrap(String s) {
        List<String> l = new ArrayList<>();
        l.add(s);
        return l;
    }
}

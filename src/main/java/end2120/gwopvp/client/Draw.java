package end2120.gwopvp.client;

import com.mojang.math.Axis;
import end2120.gwopvp.GwoPvp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Fonts and small vector shapes for the CoD-style HUD. */
public final class Draw {
    private Draw() {}

    /** Geometric bold (Montserrat Bold + Japanese subset): mode names, screen titles. */
    public static final ResourceLocation TITLE = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "title");
    /** Heavy geometric (Montserrat Black): ROUND WIN / VICTORY banners. */
    public static final ResourceLocation BANNER = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "banner");
    /** Condensed semibold (Roboto Condensed): HUD labels and timers. */
    public static final ResourceLocation HUD = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "hud");
    /** Condensed medium (Roboto Condensed): sentences such as the mode description. */
    public static final ResourceLocation BODY = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "body");
    /** Thin condensed numerals for the big result scores (Roboto Condensed Regular). */
    public static final ResourceLocation SCORE = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "score");
    /** Condensed bold numerals (Roboto Condensed Bold). */
    public static final ResourceLocation NUM = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "num");

    public static Component title(String s) { return Component.literal(s).withStyle(st -> st.withFont(TITLE)); }

    public static Component banner(String s) { return Component.literal(s).withStyle(st -> st.withFont(BANNER)); }

    public static Component hud(String s) { return Component.literal(s).withStyle(st -> st.withFont(HUD)); }

    public static Component body(String s) { return Component.literal(s).withStyle(st -> st.withFont(BODY)); }

    public static Component num(String s) { return Component.literal(s).withStyle(st -> st.withFont(NUM)); }

    public static Component score(String s) { return Component.literal(s).withStyle(st -> st.withFont(SCORE)); }

    public static Font font() { return Minecraft.getInstance().font; }

    public static int width(Component c) { return font().width(c); }

    /** Text at (x, y) scaled; align -1 left, 0 centre, 1 right. */
    public static void text(GuiGraphics g, Component c, float x, float y, float scale, int color, int align, boolean shadow) {
        int w = font().width(c);
        float dx = align < 0 ? 0 : align == 0 ? -w * scale / 2f : -w * scale;
        g.pose().pushPose();
        g.pose().translate(x + dx, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font(), c, 0, 0, color, shadow);
        g.pose().popPose();
    }

    /** Sub-pixel steps per GUI pixel used by {@link #fillF} (smooth small icons on high GUI scales). */
    private static final int Q = 4;

    /** Rectangle with quarter-pixel precision (GuiGraphics.fill only takes whole GUI pixels). */
    public static void fillF(GuiGraphics g, float x0, float y0, float x1, float y1, int color) {
        g.pose().pushPose();
        g.pose().scale(1f / Q, 1f / Q, 1f);
        g.fill(Math.round(x0 * Q), Math.round(y0 * Q), Math.round(x1 * Q), Math.round(y1 * Q), color);
        g.pose().popPose();
    }

    public static int alpha(int color, float a) {
        int base = (color >>> 24) == 0 ? 255 : color >>> 24;
        return (Mth.clamp((int) (base * a), 0, 255) << 24) | (color & 0xFFFFFF);
    }

    /** Thin straight line of any angle. */
    public static void line(GuiGraphics g, float x0, float y0, float x1, float y1, float thick, int color) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.01f) return;
        g.pose().pushPose();
        g.pose().translate(x0, y0, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        g.pose().scale(1f, thick, 1f);
        g.fill(0, 0, Math.round(len), 1, color);
        g.pose().popPose();
    }

    /** Filled diamond (square rotated 45 degrees) with half-diagonal r. */
    public static void diamond(GuiGraphics g, float cx, float cy, float r, int color) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(45));
        float s = r / 1.41421f;
        g.pose().scale(s, s, 1f);
        g.fill(-1, -1, 1, 1, color);
        g.pose().popPose();
    }

    /** Diamond outline. */
    public static void diamondOutline(GuiGraphics g, float cx, float cy, float r, float thick, int color) {
        line(g, cx, cy - r, cx + r, cy, thick, color);
        line(g, cx + r, cy, cx, cy + r, thick, color);
        line(g, cx, cy + r, cx - r, cy, thick, color);
        line(g, cx - r, cy, cx, cy - r, thick, color);
    }

    /** Arrow bracket ">" pointing in direction angle (radians), centred at (cx, cy). */
    public static void chevron(GuiGraphics g, float cx, float cy, float size, float angle, float thick, int color) {
        float ax = (float) Math.cos(angle), ay = (float) Math.sin(angle);
        float px = -ay, py = ax;
        float tipX = cx + ax * size * 0.5f, tipY = cy + ay * size * 0.5f;
        line(g, tipX - ax * size + px * size, tipY - ay * size + py * size, tipX, tipY, thick, color);
        line(g, tipX - ax * size - px * size, tipY - ay * size - py * size, tipX, tipY, thick, color);
    }

    /** Filled circle, drawn in quarter-pixel rows so it stays round on any GUI scale. */
    public static void disc(GuiGraphics g, float cx, float cy, float r, int color) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(1f / Q, 1f / Q, 1f);
        int rr = Math.max(1, Math.round(r * Q));
        for (int dy = -rr; dy < rr; dy++) {
            double yc = dy + 0.5;
            int dx = (int) Math.round(Math.sqrt(Math.max(0, rr * rr - yc * yc)));
            if (dx > 0) g.fill(-dx, dy, dx, dy + 1, color);
        }
        g.pose().popPose();
    }

    /** Width of the person / skull HUD icons for a given height. */
    public static float iconWidth(float h) {
        return h * 0.62f;
    }

    /** Slanted score segments (rounds won etc.), evenly spaced, 3 px tall. */
    public static void segments(GuiGraphics g, float x, float y, float width, int count, int filled, boolean fromRight, int on, int off) {
        if (count <= 0) return;
        float gap = count <= 12 ? 2f : 1f, seg = (width - gap * (count - 1)) / count;
        for (int i = 0; i < count; i++) {
            int idx = fromRight ? count - 1 - i : i;
            float sx = x + i * (seg + gap);
            Tex.segment(g, sx, y, seg, 3, idx < filled ? on : off);
        }
    }

    /** Flat thin segments (result screen), evenly spaced, 2 px tall. */
    public static void flatSegments(GuiGraphics g, float x, float y, float width, int count, int filled, boolean fromRight, int on, int off) {
        if (count <= 0) return;
        float gap = count <= 12 ? 2.5f : 1f, seg = (width - gap * (count - 1)) / count;
        for (int i = 0; i < count; i++) {
            int idx = fromRight ? count - 1 - i : i;
            float sx = x + i * (seg + gap);
            fillF(g, sx, y, sx + seg, y + 2, idx < filled ? on : off);
        }
    }

    /** Thin progress bar (track + fill), filling from the left or from the right. */
    public static void bar(GuiGraphics g, float x0, float y, float x1, float frac, int color, boolean fromRight) {
        frac = Mth.clamp(frac, 0f, 1f);
        fillF(g, x0, y, x1, y + 2, (color & 0x00FFFFFF) | ((Math.max(0x30, (color >>> 24) / 3)) << 24));
        float len = (x1 - x0) * frac;
        if (fromRight) fillF(g, x1 - len, y, x1, y + 2, color);
        else fillF(g, x0, y, x0 + len, y + 2, color);
    }

    /** Parallelogram h tall and w wide: its top edge starts at x, its bottom edge at x + lean. */
    public static void stripe(GuiGraphics g, float x, float y, float h, float lean, float w, int color) {
        int steps = Math.max(1, Math.round(h * Q));
        for (int i = 0; i < steps; i++) {
            float off = lean * (i + 0.5f) / steps;
            fillF(g, x + off, y + (float) i / Q, x + off + w, y + (float) (i + 1) / Q, color);
        }
    }
}

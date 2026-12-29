package end2120.gwopvp.client;

import com.mojang.math.Axis;
import end2120.gwopvp.GwoPvp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.NeoForgeRenderTypes;

/** Fonts and small vector shapes for the CoD-style HUD. */
public final class Draw {
    private Draw() {}

    /** Geometric bold (Montserrat Bold + Japanese subset): mode names, screen titles. */
    public static final ResourceLocation TITLE = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "title");
    /** Wide heavy grotesque (Saira): ROUND WIN / VICTORY banners. */
    public static final ResourceLocation BANNER = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "banner");
    /** Condensed semibold (Roboto Condensed): HUD labels and timers. */
    public static final ResourceLocation HUD = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "hud");
    /** Condensed medium (Roboto Condensed): sentences such as the mode description. */
    public static final ResourceLocation BODY = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "body");
    /** Narrow label (Saira condensed): team names on the result screen. */
    public static final ResourceLocation LABEL = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "label");
    /** Slightly wider label (Saira): the reason line on the result screen. */
    public static final ResourceLocation CAPTION = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "caption");
    /** Tall square numerals with a slashed zero (Teko): the big result scores. */
    public static final ResourceLocation SCORE = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "score");
    /** Condensed bold numerals (Roboto Condensed Bold). */
    public static final ResourceLocation NUM = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "num");

    public static Component title(String s) { return Component.literal(s).withStyle(st -> st.withFont(TITLE)); }

    public static Component banner(String s) { return Component.literal(s).withStyle(st -> st.withFont(BANNER)); }

    public static Component hud(String s) { return Component.literal(s).withStyle(st -> st.withFont(HUD)); }

    public static Component body(String s) { return Component.literal(s).withStyle(st -> st.withFont(BODY)); }

    public static Component num(String s) { return Component.literal(s).withStyle(st -> st.withFont(NUM)); }

    public static Component score(String s) { return Component.literal(s).withStyle(st -> st.withFont(SCORE)); }

    public static Component label(String s) { return Component.literal(s).withStyle(st -> st.withFont(LABEL)); }

    public static Component caption(String s) { return Component.literal(s).withStyle(st -> st.withFont(CAPTION)); }

    /** Capital height at scale 1 of our fonts; keep in step with assets/gwopvp/font/*.json. */
    private static float capHeight(ResourceLocation font) {
        if (font.equals(HUD) || font.equals(BODY)) return 6.1f;
        if (font.equals(TITLE)) return 6.6f;
        if (font.equals(NUM)) return 7.5f;
        return 7f;
    }

    /** Baseline below the text's y at scale 1 (Minecraft puts it at 7, plus the font's shift). */
    private static float baseline(ResourceLocation font) {
        return font.equals(TITLE) ? 7.6f : font.equals(NUM) ? 8.6f : 7f;
    }

    /** Scale that gives the text the wanted capital height. */
    public static float capScale(Component c, float cap) {
        return cap / capHeight(c.getStyle().getFont());
    }

    /**
     * Text placed by its capitals: cap = height of a capital letter, midY = the middle of the capitals.
     * Use this instead of guessing offsets; it is exact for every font and scale.
     */
    public static void cap(GuiGraphics g, Component c, float x, float midY, float cap, int color, int align, boolean shadow) {
        ResourceLocation f = c.getStyle().getFont();
        float s = cap / capHeight(f);
        text(g, c, x, midY - (baseline(f) - capHeight(f) / 2f) * s, s, color, align, shadow);
    }

    /** Width of the text when drawn with the given capital height. */
    public static float capWidth(Component c, float cap) {
        return exactWidth(c) * capScale(c, cap);
    }

    /** Horizontal hairline that is solid at x0 and fades out towards x1. */
    public static void fadeLine(GuiGraphics g, float x0, float x1, float y, float thick, int color) {
        // one quad with a colour gradient: pieces next to each other would show seams
        float l = Math.min(x0, x1), r = Math.max(x0, x1), t = y - thick / 2f, b = y + thick / 2f;
        int cl = x0 < x1 ? color : color & 0xFFFFFF, cr = x0 < x1 ? color & 0xFFFFFF : color;
        org.joml.Matrix4f m = g.pose().last().pose();
        com.mojang.blaze3d.vertex.VertexConsumer v = g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        v.addVertex(m, l, t, 0).setColor(cl);
        v.addVertex(m, l, b, 0).setColor(cl);
        v.addVertex(m, r, b, 0).setColor(cr);
        v.addVertex(m, r, t, 0).setColor(cr);
        g.flush();
    }

    public static Font font() { return Minecraft.getInstance().font; }

    public static int width(Component c) { return font().width(c); }

    /** Width without rounding up to whole pixels (the rounding shows on large text). */
    public static float exactWidth(Component c) { return font().getSplitter().stringWidth(c); }

    /** Text at (x, y) scaled; align -1 left, 0 centre, 1 right. */
    public static void text(GuiGraphics g, Component c, float x, float y, float scale, int color, int align, boolean shadow) {
        float w = exactWidth(c);
        float dx = align < 0 ? 0 : align == 0 ? -w * scale / 2f : -w * scale;
        g.pose().pushPose();
        g.pose().translate(x + dx, y, 0);
        g.pose().scale(scale, scale, 1f);
        // smooth glyph edges at any size (the default nearest sampling makes slanted strokes jagged)
        boolean before = NeoForgeRenderTypes.enableTextTextureLinearFiltering;
        g.flush();
        NeoForgeRenderTypes.enableTextTextureLinearFiltering = true;
        g.drawString(font(), c, 0, 0, color, shadow);
        g.flush();
        NeoForgeRenderTypes.enableTextTextureLinearFiltering = before;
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

    /** Flat thin segments (result screen), evenly spaced, filling from the left. */
    public static void flatSegments(GuiGraphics g, float x, float y, float width, float height, int count, int filled, int on, int off) {
        if (count <= 0) return;
        float gap = count <= 1 ? 0 : Math.min(0.75f, width / count * 0.12f), seg = (width - gap * (count - 1)) / count;
        for (int i = 0; i < count; i++) {
            float sx = x + i * (seg + gap);
            fillF(g, sx, y, sx + seg, y + height, i < filled ? on : off);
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

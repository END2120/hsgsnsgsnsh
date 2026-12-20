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

    /** Wide heavy title font (Archivo Black). */
    public static final ResourceLocation TITLE = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "title");
    /** Squared tech font for labels and timers (Tektur). */
    public static final ResourceLocation HUD = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "hud");
    /** Condensed numerals (Big Shoulders). */
    public static final ResourceLocation NUM = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "num");

    public static Component title(String s) { return Component.literal(s).withStyle(st -> st.withFont(TITLE)); }

    public static Component hud(String s) { return Component.literal(s).withStyle(st -> st.withFont(HUD)); }

    public static Component num(String s) { return Component.literal(s).withStyle(st -> st.withFont(NUM)); }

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

    /** Small filled circle. */
    public static void disc(GuiGraphics g, float cx, float cy, float r, int color) {
        int ri = Math.max(1, Math.round(r));
        for (int dy = -ri; dy <= ri; dy++) {
            int dx = (int) Math.round(Math.sqrt(Math.max(0, r * r - dy * dy)));
            g.fill(Math.round(cx) - dx, Math.round(cy) + dy, Math.round(cx) + dx, Math.round(cy) + dy + 1, color);
        }
    }

    public static void ring(GuiGraphics g, float cx, float cy, float r, float thick, int color) {
        int seg = 28;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
            line(g, cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r, cx + (float) Math.cos(a1) * r,
                    cy + (float) Math.sin(a1) * r, thick, color);
        }
    }

    /** Head-and-shoulders player icon (h tall). */
    public static void bust(GuiGraphics g, float x, float y, float h, int color) {
        float hr = h * 0.2f;
        disc(g, x + h * 0.28f, y + hr + 0.5f, hr, color);
        g.fill(Math.round(x + h * 0.06f), Math.round(y + h * 0.5f), Math.round(x + h * 0.5f), Math.round(y + h), color);
    }

    /** Small skull for eliminated players. */
    public static void skull(GuiGraphics g, float x, float y, float h, int color) {
        float w = h * 0.56f;
        disc(g, x + w / 2f, y + h * 0.36f, w / 2f, color);
        g.fill(Math.round(x + w * 0.22f), Math.round(y + h * 0.6f), Math.round(x + w * 0.78f), Math.round(y + h * 0.9f), color);
        int eye = 0xFF1A1E22;
        g.fill(Math.round(x + w * 0.18f), Math.round(y + h * 0.3f), Math.round(x + w * 0.44f), Math.round(y + h * 0.48f), eye);
        g.fill(Math.round(x + w * 0.56f), Math.round(y + h * 0.3f), Math.round(x + w * 0.82f), Math.round(y + h * 0.48f), eye);
    }

    /** Bomb case icon (w x h). */
    public static void bombCase(GuiGraphics g, float x, float y, float w, float h, int frame, int screen) {
        g.fill(Math.round(x), Math.round(y + h * 0.18f), Math.round(x + w), Math.round(y + h), frame);
        g.fill(Math.round(x + w * 0.12f), Math.round(y + h * 0.3f), Math.round(x + w * 0.6f), Math.round(y + h * 0.72f), screen);
        g.fill(Math.round(x + w * 0.68f), Math.round(y + h * 0.3f), Math.round(x + w * 0.88f), Math.round(y + h * 0.5f), screen);
        g.fill(Math.round(x + w * 0.3f), Math.round(y), Math.round(x + w * 0.7f), Math.round(y + h * 0.18f), frame);
    }

    /** Open bomb case (lid with a screen, keypad base) centred at (cx, cy), half-width s. */
    public static void openCase(GuiGraphics g, float cx, float cy, float s, int light, int dark) {
        // lid
        g.fill(Math.round(cx - s * 0.8f), Math.round(cy - s * 0.95f), Math.round(cx + s * 0.8f), Math.round(cy + s * 0.15f), light);
        g.fill(Math.round(cx - s * 0.6f), Math.round(cy - s * 0.75f), Math.round(cx + s * 0.25f), Math.round(cy - s * 0.05f), dark);
        disc(g, cx + s * 0.5f, cy - s * 0.45f, Math.max(1f, s * 0.13f), dark);
        // base (wider, flattened)
        g.fill(Math.round(cx - s), Math.round(cy + s * 0.3f), Math.round(cx + s), Math.round(cy + s * 0.85f), light);
        g.fill(Math.round(cx - s * 0.75f), Math.round(cy + s * 0.42f), Math.round(cx + s * 0.75f), Math.round(cy + s * 0.62f), dark);
    }

    /** Crosshair glyph used as the emblem icon of the kill modes. */
    public static void crosshair(GuiGraphics g, float cx, float cy, float r, int color) {
        ring(g, cx, cy, r * 0.62f, Math.max(1f, r * 0.12f), color);
        float t = Math.max(1f, r * 0.12f);
        line(g, cx - r, cy, cx - r * 0.35f, cy, t, color);
        line(g, cx + r * 0.35f, cy, cx + r, cy, t, color);
        line(g, cx, cy - r, cx, cy - r * 0.35f, t, color);
        line(g, cx, cy + r * 0.35f, cx, cy + r, t, color);
    }

    /**
     * The mode emblem: framed diamond, red arrow brackets inside, mode icon in the middle.
     * @param r half-diagonal
     */
    public static void emblem(GuiGraphics g, float cx, float cy, float r, float a, boolean bombMode) {
        diamond(g, cx, cy, r, alpha(0xFFE6F0F6, a));
        diamond(g, cx, cy, r * 0.9f, alpha(0xFF1E2E3A, a));
        diamond(g, cx, cy, r * 0.84f, alpha(0xFF2B4658, a));
        int red = alpha(0xFFFF3344, a);
        float t = Math.max(1f, r * 0.07f);
        float d = r * 0.62f, s = r * 0.16f;
        chevron(g, cx, cy - d, s, (float) -Math.PI / 2, t, red);
        chevron(g, cx, cy + d, s, (float) Math.PI / 2, t, red);
        chevron(g, cx - d, cy, s, (float) Math.PI, t, red);
        chevron(g, cx + d, cy, s, 0f, t, red);
        int icon = alpha(0xFFDDF4FF, a);
        if (bombMode) {
            openCase(g, cx, cy, r * 0.42f, icon, alpha(0xFF2C4A5E, a));
        } else {
            crosshair(g, cx, cy, r * 0.36f, icon);
        }
    }

    /** Horizontal segmented progress (rounds won etc.). */
    public static void segments(GuiGraphics g, float x, float y, float width, int count, int filled, boolean fromRight, int on, int off) {
        if (count <= 0) return;
        float gap = 2f, seg = (width - gap * (count - 1)) / count;
        for (int i = 0; i < count; i++) {
            int idx = fromRight ? count - 1 - i : i;
            float sx = x + i * (seg + gap);
            g.fill(Math.round(sx), Math.round(y), Math.round(sx + seg), Math.round(y + 2), idx < filled ? on : off);
        }
    }

    /** Parallelogram cap (slanted end of the mode banner). */
    public static void slant(GuiGraphics g, float x, float y, float w, float h, boolean leanRight, int color) {
        int steps = Math.max(1, Math.round(h));
        for (int i = 0; i < steps; i++) {
            float off = (leanRight ? (steps - i) : i) * (w * 0.5f / steps);
            g.fill(Math.round(x + off), Math.round(y + i), Math.round(x + off + w * 0.5f), Math.round(y + i + 1), color);
        }
    }
}

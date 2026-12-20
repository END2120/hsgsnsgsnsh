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

    public static void ring(GuiGraphics g, float cx, float cy, float r, float thick, int color) {
        int seg = 28;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
            line(g, cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r, cx + (float) Math.cos(a1) * r,
                    cy + (float) Math.sin(a1) * r, thick, color);
        }
    }

    /** Width of the {@link #bust} / {@link #skull} icons for a given height. */
    public static float iconWidth(float h) {
        return h * 0.62f;
    }

    /** Person icon, h tall and {@link #iconWidth} wide: round head over rounded shoulders. */
    public static void bust(GuiGraphics g, float x, float y, float h, int color) {
        float w = iconWidth(h);
        disc(g, x + w / 2f, y + h * 0.22f, h * 0.21f, color);
        float top = y + h * 0.5f, r = h * 0.14f;
        fillF(g, x + r, top, x + w - r, top + r * 0.5f, color);
        fillF(g, x + r * 0.35f, top + r * 0.5f, x + w - r * 0.35f, top + r, color);
        fillF(g, x, top + r, x + w, y + h, color);
    }

    /** Skull for eliminated players, same size as {@link #bust}. */
    public static void skull(GuiGraphics g, float x, float y, float h, int color) {
        float w = iconWidth(h);
        disc(g, x + w / 2f, y + h * 0.4f, w / 2f, color);
        fillF(g, x + w * 0.2f, y + h * 0.62f, x + w * 0.8f, y + h, color);
        int eye = 0xFF1A1E22;
        fillF(g, x + w * 0.14f, y + h * 0.36f, x + w * 0.44f, y + h * 0.58f, eye);
        fillF(g, x + w * 0.56f, y + h * 0.36f, x + w * 0.86f, y + h * 0.58f, eye);
        fillF(g, x + w * 0.44f, y + h * 0.8f, x + w * 0.56f, y + h, eye);
    }

    /** Closed bomb case icon (w x h) with a handle on top. */
    public static void bombCase(GuiGraphics g, float x, float y, float w, float h, int frame, int screen) {
        fillF(g, x + w * 0.3f, y, x + w * 0.7f, y + h * 0.08f, frame);
        fillF(g, x + w * 0.3f, y, x + w * 0.38f, y + h * 0.22f, frame);
        fillF(g, x + w * 0.62f, y, x + w * 0.7f, y + h * 0.22f, frame);
        fillF(g, x + w * 0.06f, y + h * 0.2f, x + w * 0.94f, y + h * 0.22f, frame);
        fillF(g, x, y + h * 0.22f, x + w, y + h * 0.94f, frame);
        fillF(g, x + w * 0.06f, y + h * 0.94f, x + w * 0.94f, y + h, frame);
        fillF(g, x + w * 0.12f, y + h * 0.34f, x + w * 0.6f, y + h * 0.76f, screen);
        fillF(g, x + w * 0.68f, y + h * 0.34f, x + w * 0.88f, y + h * 0.52f, screen);
    }

    /** Open bomb case (lid with a screen, keypad base) centred at (cx, cy), half-width s. */
    public static void openCase(GuiGraphics g, float cx, float cy, float s, int light, int dark) {
        // lid with screen and knob
        fillF(g, cx - s * 0.8f, cy - s * 0.95f, cx + s * 0.8f, cy + s * 0.12f, light);
        fillF(g, cx - s * 0.62f, cy - s * 0.77f, cx + s * 0.22f, cy - s * 0.08f, dark);
        disc(g, cx + s * 0.48f, cy - s * 0.43f, Math.max(0.75f, s * 0.14f), dark);
        // hinge, then the wider base with the keypad slot
        fillF(g, cx - s * 0.7f, cy + s * 0.12f, cx + s * 0.7f, cy + s * 0.26f, dark);
        fillF(g, cx - s, cy + s * 0.26f, cx + s, cy + s * 0.88f, light);
        fillF(g, cx - s * 0.74f, cy + s * 0.42f, cx + s * 0.74f, cy + s * 0.64f, dark);
    }

    /** Objective marker: white-rimmed red diamond with the site letter (r = half-diagonal). */
    public static void site(GuiGraphics g, float cx, float cy, float r, String letter, float a) {
        diamond(g, cx, cy, r, alpha(0xFFFFFFFF, a));
        diamond(g, cx, cy, r * 0.84f, alpha(0xFFE0303E, a));
        float s = r / 8f;
        text(g, hud(letter), cx, cy - 3.6f * s, 0.85f * s, alpha(0xFFFFFFFF, a), 0, false);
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

    /** Horizontal segmented progress (rounds won etc.), evenly spaced. */
    public static void segments(GuiGraphics g, float x, float y, float width, int count, int filled, boolean fromRight, int on, int off) {
        if (count <= 0) return;
        float gap = count <= 12 ? 2f : 1f, seg = (width - gap * (count - 1)) / count;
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

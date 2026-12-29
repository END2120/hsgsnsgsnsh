package end2120.gwopvp.client;

import com.mojang.blaze3d.systems.RenderSystem;
import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.Mode;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Pre-rendered GUI textures (assets/gwopvp/textures/gui, painted by tools/paint_textures.py).
 * Each texture exists in several sizes; the one closest to the size on screen is used, with linear filtering,
 * so the logos and icons stay smooth at every GUI scale.
 */
public final class Tex {
    private Tex() {}

    private static final int[] EMBLEM_SIZES = {64, 128, 256, 512};
    private static final int[] ICON_SIZES = {16, 32, 64, 128};
    /** Half-diagonal of the emblem's diamond relative to half the texture size. */
    private static final float EMBLEM_R = 0.86f;
    /** Half-diagonal of the objective diamond (and radius of the defend disc) relative to half the texture size. */
    private static final float SITE_R = 0.86f;
    private static final int[] BAR_SIZES = {32, 64, 128};
    private static final int[] BAR_SIZES_SMALL = {8, 16, 32};
    private static final Map<String, ResourceLocation> CACHE = new HashMap<>();
    private static final ResourceLocation DOTS = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "textures/gui/dots.png");

    /** Mode logo centred at (cx, cy); r = half-diagonal of the diamond. */
    public static void emblem(GuiGraphics g, Mode mode, float cx, float cy, float r, float alpha) {
        String name = switch (mode) {
            case SEARCH_AND_DESTROY -> "emblem_snd";
            case FREE_FOR_ALL -> "emblem_ffa";
            case GUN_FIGHT -> "emblem_gf";
            default -> "emblem_tdm";
        };
        float half = r / EMBLEM_R;
        draw(g, name, EMBLEM_SIZES, cx - half, cy - half, half * 2, half * 2, 0xFFFFFF, alpha);
    }

    /** Square HUD icon (person, skull, bomb, site, defend) of the given size, tinted with rgb. */
    public static void icon(GuiGraphics g, String name, float x, float y, float size, int rgb, float alpha) {
        draw(g, "icon_" + name, ICON_SIZES, x, y, size, size, rgb, alpha);
    }

    /** Objective marker: flat crimson diamond with the letter (r = half-diagonal); planted adds the white slash. */
    public static void site(GuiGraphics g, float cx, float cy, float r, String letter, float alpha) {
        site(g, cx, cy, r, letter, alpha, false);
    }

    public static void site(GuiGraphics g, float cx, float cy, float r, String letter, float alpha, boolean planted) {
        float half = r / SITE_R;
        icon(g, planted ? "site_planted" : "site", cx - half, cy - half, half * 2, 0xFFFFFF, alpha);
        float s = r / 8f;
        Draw.text(g, Draw.hud(letter), cx, cy - 4.4f * s, 1.2f * s, Draw.alpha(0xFFFFFFFF, alpha), 0, false);
    }

    /** Defend marker: flat teal disc with the letter (r = radius). */
    public static void defend(GuiGraphics g, float cx, float cy, float r, String letter, float alpha) {
        float half = r / SITE_R;
        icon(g, "defend", cx - half, cy - half, half * 2, 0xFFFFFF, alpha);
        float s = r / 7f;
        Draw.text(g, Draw.hud(letter), cx, cy - 4.4f * s, 1.15f * s, Draw.alpha(0xFFFFFFFF, alpha), 0, false);
    }

    /** One slanted score segment (w x h), tinted with argb. */
    public static void segment(GuiGraphics g, float x, float y, float w, float h, int argb) {
        rect(g, "segment", BAR_SIZES_SMALL, 4f, x, y, w, h, argb & 0xFFFFFF, ((argb >>> 24) & 255) / 255f);
    }

    /** Soft dark band behind the top-centre icons. */
    public static void band(GuiGraphics g, float x, float y, float w, float h, float alpha) {
        rect(g, "top_band", new int[]{32, 64}, 8f, x, y, w, h, 0xFFFFFF, alpha);
    }

    /**
     * Mode intro title bar: slanted dark bar with cyan stripes, drawn as left cap + stretched middle + right cap.
     * topW = length of the bar's top edge, barH = its height; returns nothing, draws at (cx, y).
     */
    public static void introBar(GuiGraphics g, float cx, float y, float topW, float barH, float alpha) {
        float capW = 2 * barH, inset = 0.35f * barH;
        float xl = cx - topW / 2f - inset, xr = cx + topW / 2f + inset - capW;
        rect(g, "intro_cap", BAR_SIZES, 2f, xl, y, capW, barH, 0xFFFFFF, alpha);
        // the pieces share exact edges (no overlap: the bar is slightly translucent and an overlap would show as a line)
        rect(g, "intro_mid", BAR_SIZES, 0.125f, xl + capW, y, xr - xl - capW, barH, 0xFFFFFF, alpha);
        rect(g, "intro_cap_r", BAR_SIZES, 2f, xr, y, capW, barH, 0xFFFFFF, alpha);
    }

    /** Translucent strip under the intro bar (fades out at both ends). */
    public static void introStrip(GuiGraphics g, float x, float y, float w, float h, float alpha) {
        rect(g, "intro_sub", new int[]{16, 32, 64}, 8f, x, y, w, h, 0xFFFFFF, alpha);
    }

    /** Soft radial glow (w x h) centred at (cx, cy), tinted with rgb. */
    public static void glow(GuiGraphics g, float cx, float cy, float w, float h, int rgb, float alpha) {
        rect(g, "glow", new int[]{64, 128}, 1f, cx - w / 2f, cy - h / 2f, w, h, rgb & 0xFFFFFF, alpha);
    }

    /** Darkened screen edges. */
    public static void vignette(GuiGraphics g, int w, int h, float alpha) {
        rect(g, "vignette", new int[]{64, 128}, 1f, 0, 0, w, h, 0xFFFFFF, alpha);
    }

    /** Fine dot grid over the whole screen (result banner), tiled at half GUI pixels. */
    public static void dots(GuiGraphics g, int w, int h, float alpha) {
        if (alpha <= 0.01f) return;
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1f, 1f, 1f, alpha);
        g.pose().pushPose();
        g.pose().scale(0.5f, 0.5f, 1f);
        g.blit(DOTS, 0, 0, 0f, 0f, w * 2, h * 2, 4, 4);
        g.pose().popPose();
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    private static void draw(GuiGraphics g, String name, int[] sizes, float x, float y, float w, float h, int rgb, float alpha) {
        rect(g, name, sizes, 1f, x, y, w, h, rgb, alpha);
    }

    /**
     * Draws a texture of the given aspect (width / height) stretched to w x h. sizes are the available heights;
     * the smallest one at least ~90% of the on-screen height is used (textures/gui/name_height.png).
     */
    private static void rect(GuiGraphics g, String name, int[] sizes, float aspect, float x, float y, float w, float h, int rgb, float alpha) {
        if (alpha <= 0.01f || w <= 0 || h <= 0) return;
        Matrix4f m = g.pose().last().pose();
        float poseScale = (float) Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01());
        double onScreen = (aspect == 1f ? Math.max(w, h) : h) * Minecraft.getInstance().getWindow().getGuiScale() * poseScale;
        int th = sizes[sizes.length - 1];
        for (int s : sizes) {
            if (s >= onScreen * 0.9) {
                th = s;
                break;
            }
        }
        int tw = Math.max(1, Math.round(th * aspect));
        ResourceLocation tex = CACHE.computeIfAbsent(name + "_" + th,
                k -> ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "textures/gui/" + k + ".png"));
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, Math.min(1f, alpha));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(w / tw, h / th, 1f);
        g.blit(tex, 0, 0, 0f, 0f, tw, th, tw, th);
        g.pose().popPose();
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }
}

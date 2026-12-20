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
    /** Half-diagonal of the objective diamond relative to half the texture size. */
    private static final float SITE_R = 0.94f;
    private static final Map<String, ResourceLocation> CACHE = new HashMap<>();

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

    /** Objective marker: red diamond with the letter (r = half-diagonal). */
    public static void site(GuiGraphics g, float cx, float cy, float r, String letter, float alpha) {
        float half = r / SITE_R;
        icon(g, "site", cx - half, cy - half, half * 2, 0xFFFFFF, alpha);
        float s = r / 8f;
        Draw.text(g, Draw.hud(letter), cx, cy - 3.6f * s, 0.85f * s, Draw.alpha(0xFFFFFFFF, alpha), 0, false);
    }

    /** Defend marker: teal disc with the letter (r = radius). */
    public static void defend(GuiGraphics g, float cx, float cy, float r, String letter, float alpha) {
        float half = r / 0.9f;
        icon(g, "defend", cx - half, cy - half, half * 2, 0xFFFFFF, alpha);
        float s = r / 7f;
        Draw.text(g, Draw.hud(letter), cx, cy - 3.4f * s, 0.85f * s, Draw.alpha(0xFFFFFFFF, alpha), 0, false);
    }

    private static void draw(GuiGraphics g, String name, int[] sizes, float x, float y, float w, float h, int rgb, float alpha) {
        if (alpha <= 0.01f || w <= 0 || h <= 0) return;
        Matrix4f m = g.pose().last().pose();
        float poseScale = (float) Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01());
        double onScreen = Math.max(w, h) * Minecraft.getInstance().getWindow().getGuiScale() * poseScale;
        int size = sizes[sizes.length - 1];
        for (int s : sizes) {
            if (s >= onScreen * 0.9) {
                size = s;
                break;
            }
        }
        ResourceLocation tex = CACHE.computeIfAbsent(name + "_" + size,
                k -> ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "textures/gui/" + k + ".png"));
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, Math.min(1f, alpha));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(w / size, h / size, 1f);
        g.blit(tex, 0, 0, 0f, 0f, size, size, size, size);
        g.pose().popPose();
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }
}

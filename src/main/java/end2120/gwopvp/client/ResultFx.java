package end2120.gwopvp.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import end2120.gwopvp.GwoPvp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;

/**
 * Background treatment of the result screen (blur, grey-out, light top / dark bottom, pixel grid) as one post chain
 * over everything drawn so far. If the shader cannot be used, the caller falls back to the menu blur.
 */
final class ResultFx {
    private ResultFx() {}

    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "shaders/post/result.json");
    private static PostChain chain;
    private static boolean failed;
    private static int width, height;

    /** Forget the compiled shaders (resource reload). */
    static void reset() {
        if (chain != null) {
            try {
                chain.close();
            } catch (Throwable ignored) {
            }
        }
        chain = null;
        failed = false;
    }

    /** sigma = blur radius as a fraction of the screen height, strength = 0..1 colour treatment. */
    static boolean apply(float partial, float sigma, float strength) {
        if (failed) return false;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        try {
            if (chain == null) {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), main, ID);
                width = height = 0;
            }
            if (width != main.width || height != main.height) {
                width = main.width;
                height = main.height;
                chain.resize(width, height);
            }
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            chain.setUniform("Sigma", sigma);
            chain.setUniform("Strength", strength);
            chain.process(partial);
            return true;
        } catch (Throwable t) {
            GwoPvp.LOGGER.warn("GWO PvP: result screen shader unavailable, using the menu blur", t);
            failed = true;
            return false;
        } finally {
            main.bindWrite(false);
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }
    }
}

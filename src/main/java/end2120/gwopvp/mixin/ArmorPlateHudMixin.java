package end2120.gwopvp.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import end2120.gwopvp.client.ModernHudBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** With Modern HUD installed, GWO's plate panel moves to just above the health bar. */
@Mixin(targets = "com.sgr792.gwo.client.armor.ArmorPlateHud", remap = false)
public abstract class ArmorPlateHudMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private static void gwopvp$position(PoseStack pose, float x, float y, float z) {
        if (ModernHudBridge.active()) pose.translate(ModernHudBridge.plateX(), ModernHudBridge.plateY(), z);
        else pose.translate(x, y, z);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
    private static void gwopvp$scale(PoseStack pose, float x, float y, float z) {
        if (ModernHudBridge.active()) pose.scale(ModernHudBridge.plateScale(), ModernHudBridge.plateScale(), z);
        else pose.scale(x, y, z);
    }
}

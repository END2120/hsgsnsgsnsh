package end2120.gwopvp.mixin;

import end2120.gwopvp.client.ModernHudBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Moves Modern HUD's food and armor rows up to make room for the plate panel above the health bar. */
@Mixin(targets = "com.example.modernhud.HudRenderer", remap = false)
public abstract class ModernHudStatusMixin {
    private static final String ROW = "Lcom/example/modernhud/HudRenderer;row(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;IFLnet/minecraft/resources/ResourceLocation;IFIFIFLjava/lang/String;)V";

    @ModifyArg(method = "renderStatus", at = @At(value = "INVOKE", target = ROW, ordinal = 1), index = 2)
    private static int gwopvp$foodRow(int y) {
        return y - ModernHudBridge.ROW_SHIFT;
    }

    @ModifyArg(method = "renderStatus", at = @At(value = "INVOKE", target = ROW, ordinal = 2), index = 2)
    private static int gwopvp$armorRow(int y) {
        return y - ModernHudBridge.ROW_SHIFT;
    }
}

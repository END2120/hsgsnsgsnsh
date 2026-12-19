package end2120.gwopvp.mixin;

import end2120.gwopvp.client.ClientState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While PvP is on, the refit screen offers every attachment, owned or not. */
@Mixin(targets = "com.sgr792.gwo.client.gui.GunRefitScreen", remap = false)
public abstract class GunRefitScreenMixin {
    @Inject(method = "availableToSurvivalPlayer", at = @At("HEAD"), cancellable = true)
    private void gwopvp$freeAttachments(CallbackInfoReturnable<Boolean> cir) {
        if (ClientState.inMatch() || ClientState.pvpOn()) cir.setReturnValue(true);
    }
}

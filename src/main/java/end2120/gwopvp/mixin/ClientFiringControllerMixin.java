package end2120.gwopvp.mixin;

import end2120.gwopvp.client.ClientState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No shooting during the countdown, round banners or while planting / defusing. */
@Mixin(targets = "com.sgr792.gwo.client.ClientFiringController", remap = false)
public abstract class ClientFiringControllerMixin {
    @Inject(method = {"triggerClientShot", "triggerDualShot"}, at = @At("HEAD"), cancellable = true)
    private void gwopvp$blockWhileFrozen(CallbackInfoReturnable<Boolean> cir) {
        if (ClientState.frozen()) cir.setReturnValue(false);
    }
}

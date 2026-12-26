package end2120.halleffect.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.KeySynth;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
	@Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
	private void hallEffect$onKey(long window, int action, KeyEvent event, CallbackInfo ci) {
		KeySynth.onKeyEvent(event.key(), action);
		// Releases always pass, so nothing can get stuck.
		if (action != InputConstants.RELEASE && AnalogHub.INSTANCE.isTaken(event.key())) ci.cancel();
	}
}

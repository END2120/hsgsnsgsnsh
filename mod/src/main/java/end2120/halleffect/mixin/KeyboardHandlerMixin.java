package end2120.halleffect.mixin;

import end2120.halleffect.input.KeySynth;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
	@Inject(method = "keyPress", at = @At("HEAD"))
	private void hallEffect$onKey(long window, int action, KeyEvent event, CallbackInfo ci) {
		KeySynth.onKeyEvent(event.key(), action);
	}
}

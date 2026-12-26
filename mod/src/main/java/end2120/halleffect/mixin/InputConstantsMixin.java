package end2120.halleffect.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.platform.InputConstants;
import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.KeySynth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(InputConstants.class)
abstract class InputConstantsMixin {
	@ModifyReturnValue(method = "isKeyDown", at = @At("RETURN"))
	private static boolean hallEffect$state(boolean down, int key) {
		return (down || KeySynth.isDown(key)) && !AnalogHub.INSTANCE.isTaken(key);
	}
}

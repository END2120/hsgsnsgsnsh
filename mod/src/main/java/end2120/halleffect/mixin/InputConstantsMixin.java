package end2120.halleffect.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.InputConstants;
import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.KeySynth;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(InputConstants.class)
abstract class InputConstantsMixin {
	/** Wraps the whole method, so it also holds when another mod answers early. */
	@WrapMethod(method = "isKeyDown")
	private static boolean hallEffect$state(int key, Operation<Boolean> original) {
		return !AnalogHub.INSTANCE.isTaken(key) && (KeySynth.isDown(key) || original.call(key));
	}
}

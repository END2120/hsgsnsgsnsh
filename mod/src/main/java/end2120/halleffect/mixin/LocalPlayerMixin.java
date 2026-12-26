package end2120.halleffect.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import end2120.halleffect.input.AnalogMovement;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
	/**
	 * Vanilla corrects diagonals here on the assumption that keys are fully down. It gets the full-length vector
	 * it expects and the result is shortened afterwards, so speed follows the keys exactly in every direction,
	 * sneaking and item use included.
	 */
	@WrapMethod(method = "modifyInput")
	private Vec2 hallEffect$scaleAfterVanilla(Vec2 input, Operation<Vec2> original) {
		float amount = input.length();
		if (!AnalogMovement.isActive() || amount <= 0f || amount >= 0.999f) return original.call(input);
		return original.call(input.scale(1f / amount)).scale(amount);
	}

	@Inject(method = "canStartSprinting", at = @At("HEAD"), cancellable = true)
	private void hallEffect$noSprintWhileCreeping(CallbackInfoReturnable<Boolean> cir) {
		if (AnalogMovement.blocksSprint()) cir.setReturnValue(false);
	}

	@ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Abilities;getFlyingSpeed()F"))
	private float hallEffect$analogClimb(float speed) {
		return speed * AnalogMovement.flightFactor();
	}
}

package end2120.halleffect.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import end2120.halleffect.input.AnalogMovement;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Scales the fixed turning and paddling strengths by how far the keys are down. */
@Mixin(AbstractBoat.class)
abstract class AbstractBoatMixin {
	@ModifyExpressionValue(method = "controlBoat", at = @At(value = "CONSTANT", args = "floatValue=1.0", ordinal = 0))
	private float hallEffect$left(float turn) {
		return hallEffect$mine() ? turn * AnalogMovement.left() : turn;
	}

	@ModifyExpressionValue(method = "controlBoat", at = @At(value = "CONSTANT", args = "floatValue=1.0", ordinal = 1))
	private float hallEffect$right(float turn) {
		return hallEffect$mine() ? turn * AnalogMovement.right() : turn;
	}

	@ModifyExpressionValue(method = "controlBoat", at = @At(value = "CONSTANT", args = "floatValue=0.04", ordinal = 0))
	private float hallEffect$forward(float push) {
		return hallEffect$mine() ? push * AnalogMovement.forward() : push;
	}

	@ModifyExpressionValue(method = "controlBoat", at = @At(value = "CONSTANT", args = "floatValue=0.005", ordinal = 1))
	private float hallEffect$back(float push) {
		return hallEffect$mine() ? push * AnalogMovement.back() : push;
	}

	@Unique
	private boolean hallEffect$mine() {
		Minecraft mc = Minecraft.getInstance();
		return AnalogMovement.isActive() && mc.player != null && (Object) this == mc.player.getControlledVehicle();
	}
}

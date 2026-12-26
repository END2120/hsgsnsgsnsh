package end2120.halleffect.input;

import com.mojang.blaze3d.platform.InputConstants;
import end2120.halleffect.curve.ResponseCurve;
import end2120.halleffect.mixin.ClientInputAccessor;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec2;

import java.util.Arrays;

/** Turns key travel into player movement. Client thread only. */
public final class AnalogMovement {
	private static final AnalogHub HUB = AnalogHub.INSTANCE;
	private static final float HYSTERESIS = 0.06f;
	private static final long RECENT = 250_000_000L;

	private static boolean active;
	private static Vec2 vector = Vec2.ZERO;
	private static float forward;
	private static float back;
	private static float left;
	private static float right;
	private static boolean sprinting;
	private static boolean sneaking;

	private AnalogMovement() {
	}

	/** Runs right after vanilla has read the keys for this tick, and replaces its all-or-nothing vector. */
	public static void apply(ClientInput input) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || !canSteer(mc)) {
			reset(player);
			return;
		}
		Config config = HUB.config();
		Options keys = mc.options;
		boolean boat = player.getControlledVehicle() instanceof AbstractBoat;
		ResponseCurve curve = boat ? config.boat : config.movement;
		forward = value(keys.keyUp, curve);
		back = value(keys.keyDown, curve);
		left = value(keys.keyLeft, curve);
		right = value(keys.keyRight, curve);
		active = true;

		float ahead = forward - back;
		float side = left - right;
		// Length is the deepest key, direction comes from both, so a half pressed diagonal is half speed too.
		float amount = Math.min(1f, Math.max(Math.abs(ahead), Math.abs(side)));
		Vec2 v = new Vec2(side, ahead);
		vector = amount < 0.001f ? Vec2.ZERO : v.scale(amount / v.length());
		((ClientInputAccessor) input).hallEffect$setMoveVector(vector);

		Input old = input.keyPresses;
		boolean moving = vector != Vec2.ZERO;
		float depth = normalized(keys.keyUp, curve);
		boolean wasSprinting = sprinting;
		sprinting = config.depthSprint && !boat && ahead > 0f
				&& depth >= config.sprintAt - (sprinting ? HYSTERESIS : 0f);
		if (wasSprinting && !sprinting && !old.sprint()) player.setSprinting(false);

		float deepest = Math.max(Math.max(depth, normalized(keys.keyDown, curve)),
				Math.max(normalized(keys.keyLeft, curve), normalized(keys.keyRight, curve)));
		sneaking = config.lightSneak && moving && !player.isPassenger() && !player.getAbilities().flying && !player.isInWater()
				&& deepest < config.sneakBelow + (sneaking ? HYSTERESIS : 0f);

		input.keyPresses = new Input(forward > 0f, back > 0f, left > 0f, right > 0f,
				old.jump(), old.shift() || sneaking, old.sprint() || sprinting);
	}

	private static void reset(LocalPlayer player) {
		if (sprinting && player != null) player.setSprinting(false);
		active = false;
		sprinting = false;
		sneaking = false;
		vector = Vec2.ZERO;
	}

	private static boolean canSteer(Minecraft mc) {
		return HUB.config().enabled && mc.gui.screen() == null && HUB.isLive() && allowedHere(mc);
	}

	/** False on servers unless the player switched it on there. */
	public static boolean allowedHere(Minecraft mc) {
		return HUB.config().multiplayer || mc.hasSingleplayerServer();
	}

	private static int keyOf(KeyMapping binding) {
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(binding);
		return key.getType() == InputConstants.Type.KEYBOARD ? key.getValue() : -1;
	}

	/** 0..1 for a binding. Falls back to on/off when the key has no sensor or something else is pressing it. */
	public static float value(KeyMapping binding, ResponseCurve curve) {
		int key = keyOf(binding);
		if (HUB.hasKey(key) && HUB.isLive()) {
			float v = curve.apply(HUB.depth(key));
			// Down although its sensor has been still: a second keyboard, or a launcher's touch button.
			if (v > 0f || !binding.isDown() || HUB.movedRecently(key, RECENT)) return v;
			return 1f;
		}
		return binding.isDown() ? 1f : 0f;
	}

	private static float normalized(KeyMapping binding, ResponseCurve curve) {
		int key = keyOf(binding);
		if (!HUB.hasKey(key)) return binding.isDown() ? 1f : 0f;
		float v = curve.normalize(HUB.depth(key));
		return v == 0f && binding.isDown() && !HUB.movedRecently(key, RECENT) ? 1f : v;
	}

	/** Climb or descend speed while flying, relative to vanilla. */
	public static float flightFactor() {
		if (!active) return 1f;
		Options keys = Minecraft.getInstance().options;
		return Math.max(0.05f, value(keys.keyJump.isDown() ? keys.keyJump : keys.keyShift, HUB.config().flight));
	}

	/** Creeping should not turn into a sprint by itself. */
	public static boolean blocksSprint() {
		return active && forward - back < 0.6f && !Minecraft.getInstance().options.keySprint.isDown();
	}

	public static boolean isActive() {
		return active;
	}

	public static boolean isSprinting() {
		return sprinting;
	}

	public static Vec2 lastVector() {
		return vector;
	}

	public static float forward() {
		return forward;
	}

	public static float back() {
		return back;
	}

	public static float left() {
		return left;
	}

	public static float right() {
		return right;
	}

	/** Keys the game needs, for keyboards that have to be read key by key. */
	static int[] usedKeys() {
		Options o = Minecraft.getInstance().options;
		if (o == null) return new int[0];
		return Arrays.stream(new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift})
				.mapToInt(AnalogMovement::keyOf).filter(k -> k > 0 && k < 256).toArray();
	}
}

package end2120.halleffect.input;

import com.mojang.blaze3d.platform.InputConstants;
import end2120.halleffect.curve.ResponseCurve;
import end2120.halleffect.mixin.ClientInputAccessor;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
	private static boolean rising;
	private static boolean sinking;
	private static boolean jumping;
	/** Whether the last travel() came from a plain key press. Those must not count as pressed deeply. */
	private static boolean onOff;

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
		boolean boat = player.getControlledVehicle() instanceof AbstractBoat;
		ResponseCurve curve = boat ? config.boat : config.movement;
		float ahead = travel(Role.FORWARD);
		boolean deepPossible = !onOff;
		float behind = travel(Role.BACK);
		float leftwards = travel(Role.LEFT);
		float rightwards = travel(Role.RIGHT);
		forward = curve.apply(ahead);
		back = curve.apply(behind);
		left = curve.apply(leftwards);
		right = curve.apply(rightwards);
		active = true;

		float y = forward - back;
		float x = left - right;
		// Length is the deepest key, direction comes from both, so a half pressed diagonal is half speed too.
		float amount = Math.min(1f, Math.max(Math.abs(y), Math.abs(x)));
		Vec2 v = new Vec2(x, y);
		vector = amount < 0.001f ? Vec2.ZERO : v.scale(amount / v.length());
		((ClientInputAccessor) input).hallEffect$setMoveVector(vector);

		Input old = input.keyPresses;
		boolean moving = vector != Vec2.ZERO;
		float depth = curve.normalize(ahead);
		boolean wasSprinting = sprinting;
		sprinting = config.depthSprint && deepPossible && !boat && y > 0f
				&& depth >= config.sprintAt - (sprinting ? HYSTERESIS : 0f);
		if (wasSprinting && !sprinting && !old.sprint()) player.setSprinting(false);

		float deepest = curve.normalize(Math.max(Math.max(ahead, behind), Math.max(leftwards, rightwards)));
		sneaking = config.lightSneak && moving && !player.isPassenger() && !player.getAbilities().flying && !player.isInWater()
				&& deepest < config.sneakBelow + (sneaking ? HYSTERESIS : 0f);

		rising = heldOwnKey(Role.UP, rising);
		sinking = heldOwnKey(Role.DOWN, sinking);
		jumping = old.jump() || rising;
		input.keyPresses = new Input(forward > 0f, back > 0f, left > 0f, right > 0f,
				jumping, old.shift() || sneaking || sinking, old.sprint() || sprinting);
	}

	private static void reset(LocalPlayer player) {
		if (sprinting && player != null) player.setSprinting(false);
		active = false;
		sprinting = false;
		sneaking = false;
		rising = false;
		sinking = false;
		jumping = false;
		vector = Vec2.ZERO;
	}

	static boolean canSteer(Minecraft mc) {
		return wantsToSteer(mc) && mc.gui.screen() == null && HUB.isLive();
	}

	/** Would analog movement be used here if values were coming in? */
	public static boolean wantsToSteer(Minecraft mc) {
		return mc.player != null && HUB.config().enabled && allowedHere(mc);
	}

	/** False on servers unless the player switched it on there. */
	public static boolean allowedHere(Minecraft mc) {
		return HUB.config().multiplayer || mc.hasSingleplayerServer();
	}

	private static int keyOf(KeyMapping binding) {
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(binding);
		return key.getType() == InputConstants.Type.KEYBOARD ? key.getValue() : -1;
	}

	/** Has this role been given a key of its own, apart from Minecraft's controls? */
	public static boolean hasOwnKey(Role role) {
		Role.Choice c = HUB.config().keys.get(role);
		return c.analog && c.key > 0;
	}

	/** The key whose depth counts for this role, or -1. */
	public static int keyOf(Role role) {
		Role.Choice c = HUB.config().keys.get(role);
		if (c.key > 0) return c.key;
		int key = keyOf(role.binding(Minecraft.getInstance().options));
		for (Role other : Role.values()) if (other != role && hasOwnKey(other) && HUB.config().keys.get(other).key == key) return -1;
		return key;
	}

	/** 0..1 of the stroke. Keys that only know on and off give 0 or 1. */
	private static float travel(Role role) {
		KeyMapping binding = role.binding(Minecraft.getInstance().options);
		Role.Choice c = HUB.config().keys.get(role);
		if (!c.analog) return plain(binding);
		if (c.key > 0) return binding.isDown() ? plain(binding) : depth(c.key);
		int key = keyOf(role);
		return key < 0 ? plain(binding) : travel(binding, key);
	}

	private static float plain(KeyMapping binding) {
		onOff = true;
		return binding.isDown() ? 1f : 0f;
	}

	private static float depth(int key) {
		onOff = false;
		return HUB.depth(key);
	}

	/** Falls back to on/off when the key has no sensor or something else is pressing it. */
	private static float travel(KeyMapping binding, int key) {
		if (!HUB.hasKey(key) || !HUB.isLive()) return plain(binding);
		// Down although its sensor has been still: a second keyboard, or a launcher's touch button.
		if (binding.isDown() && !HUB.movedRecently(key, RECENT) && HUB.travelUm(key) < 100) return plain(binding);
		return depth(key);
	}

	/** 0..1 for any binding. */
	public static float value(KeyMapping binding, ResponseCurve curve) {
		return curve.apply(travel(binding, keyOf(binding)));
	}

	/** Jump and sneak are on/off by nature; a key of their own presses them at an ordinary key's depth. */
	private static boolean heldOwnKey(Role role, boolean before) {
		return hasOwnKey(role) && HUB.travelUm(keyOf(role)) >= (before ? KeySynth.RELEASE_UM : KeySynth.PRESS_UM);
	}

	/** Climb or descend speed while flying, relative to vanilla. */
	public static float flightFactor() {
		return active ? Math.max(0.05f, HUB.config().flight.apply(travel(jumping ? Role.UP : Role.DOWN))) : 1f;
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

	/** Keys the game needs most, for keyboards that have to be read key by key. */
	static int[] usedKeys() {
		if (Minecraft.getInstance().options == null) return new int[0];
		return Arrays.stream(Role.values()).filter(r -> HUB.config().keys.get(r).analog)
				.mapToInt(AnalogMovement::keyOf).filter(k -> k > 0 && k < 256).toArray();
	}

	/** Keys that work as analog keys only while the player is being steered, so their usual function has to rest. */
	static int[] ownKeys() {
		return Arrays.stream(Role.values()).filter(AnalogMovement::hasOwnKey).mapToInt(AnalogMovement::keyOf).toArray();
	}
}

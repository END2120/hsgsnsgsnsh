package end2120.halleffect.api;

import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.AnalogMovement;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.phys.Vec2;

/**
 * Key travel for other mods. Safe to call from any thread unless noted.
 *
 * <p>Keys are HID usages, which since Minecraft 26.3 are the same numbers as {@code InputConstants.KEY_*}
 * (W = 26, A = 4 ...).
 *
 * <p>Mods that do not want to compile against Hall Effect can fetch plain JDK types from Fabric's object share:
 * {@code hall_effect:depth} (IntToDoubleFunction, 0..1), {@code hall_effect:travel_um} (IntUnaryOperator) and
 * {@code hall_effect:connected} (BooleanSupplier). {@code hall_effect:claim} (BiConsumer of String and int[]) works like
 * {@link #claim}; an empty array releases.
 */
public final class HallEffectApi {
	private HallEffectApi() {
	}

	/** Is a keyboard delivering analog values right now? */
	public static boolean isConnected() {
		return AnalogHub.INSTANCE.isLive();
	}

	/** Name of the keyboard, or an empty string. */
	public static String deviceName() {
		return AnalogHub.INSTANCE.deviceName();
	}

	/** Does this key have a known sensor? */
	public static boolean hasKey(int key) {
		return AnalogHub.INSTANCE.hasKey(key);
	}

	/** Travel in micrometres, straight from the keyboard. 0 when unknown. */
	public static int travelMicrometres(int key) {
		return AnalogHub.INSTANCE.travelUm(key);
	}

	/** Length of the switch in micrometres. */
	public static int strokeMicrometres(int key) {
		return AnalogHub.INSTANCE.strokeUm(key);
	}

	/** Travel from 0 (up) to 1 (bottomed out), without dead zones or curve. */
	public static float depth(int key) {
		return AnalogHub.INSTANCE.depth(key);
	}

	/** Travel after the player's movement dead zones and response curve, 0..1. */
	public static float value(int key) {
		return AnalogHub.INSTANCE.config().movement.apply(depth(key));
	}

	/** Same as {@link #value(int)}, for whatever key a binding is on. Bindings without a sensor give 0 or 1. */
	public static float value(KeyMapping binding) {
		return AnalogMovement.value(binding, AnalogHub.INSTANCE.config().movement);
	}

	/** Movement of this tick: x is left (+) / right (-), y is forward (+) / back (-). Client thread only. */
	public static Vec2 movement() {
		return AnalogMovement.lastVector();
	}

	/** Is Hall Effect steering the player at the moment? */
	public static boolean isMovementActive() {
		return AnalogMovement.isActive();
	}

	/**
	 * Reading pauses while a screen is open. A mod that needs values there - a menu, say - asks for them here and
	 * must call again with false when it is done.
	 */
	public static void keepReading(String modId, boolean keep) {
		AnalogHub.INSTANCE.keepReading(modId, keep);
	}

	/**
	 * Reserves keys for your mod's analog use. While the player is in the game, they stop acting as ordinary keys:
	 * no bindings, no key events. They go back to normal by themselves while a screen is open, when the keyboard is
	 * not delivering values, and once you release them. Replaces your earlier claim.
	 *
	 * <p>Only reading {@link #depth(int)} needs no claim; the key then keeps its ordinary function as well.
	 */
	public static void claim(String modId, int... keys) {
		AnalogHub.INSTANCE.claim(modId, keys);
	}

	public static void release(String modId) {
		AnalogHub.INSTANCE.claim(modId);
	}

	/** Is the key serving as an analog key at the moment, with its ordinary function suspended? */
	public static boolean isTaken(int key) {
		return AnalogHub.INSTANCE.isTaken(key);
	}

	/** Called on the reader thread for every new set of values. Must return quickly. */
	public static void addListener(Runnable onUpdate) {
		AnalogHub.INSTANCE.addListener(onUpdate);
	}

	public static void removeListener(Runnable onUpdate) {
		AnalogHub.INSTANCE.removeListener(onUpdate);
	}
}

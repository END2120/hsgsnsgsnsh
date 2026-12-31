package end2120.halleffect.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.sdl.SDLKeyboard;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * On Android without root the bridge has to take the keyboard away from the system to read it, and then the game
 * gets no key events. This presses every key for the game, from its travel. It stands down as soon as a real key
 * event shows up.
 */
public final class KeySynth {
	static final int PRESS_UM = 1200;
	static final int RELEASE_UM = 900;

	/** resumed: the key was already down when reading (re)started, so it is held but not newly pressed. */
	private record Change(int key, boolean down, boolean resumed) {
	}

	private static final ConcurrentLinkedQueue<Change> CHANGES = new ConcurrentLinkedQueue<>();
	/** As last seen by the reader thread. */
	private static final boolean[] SENSED = new boolean[256];
	/** As the game knows it. */
	private static final boolean[] DOWN = new boolean[256];
	private static boolean pressing;
	private static volatile boolean realEvents;
	private static boolean wasGrabbed;

	private KeySynth() {
	}

	/** Every key event passes here first. */
	public static void onKeyEvent(int key, int action) {
		if (pressing || action != InputConstants.PRESS) return;
		if (AnalogHub.INSTANCE.isGrabbed() && AnalogHub.INSTANCE.isLive()) realEvents = true;
		AnalogHub.INSTANCE.onKeyPressed(key);
	}

	/** Reader thread, every reading: even a tap that is over before the next game tick counts. */
	static void sample(AnalogHub hub, boolean resumed) {
		if (!hub.isGrabbed() || realEvents) return;
		boolean any = false;
		for (int key = 1; key < 256; key++) {
			if (resumed) SENSED[key] = false;
			boolean down = hub.hasKey(key) && hub.travelUm(key) >= (SENSED[key] ? RELEASE_UM : PRESS_UM);
			if (down == SENSED[key]) continue;
			SENSED[key] = down;
			CHANGES.add(new Change(key, down, resumed));
			any = true;
		}
		if (any) Minecraft.getInstance().execute(KeySynth::drain);
	}

	private static void drain() {
		Change c;
		while ((c = CHANGES.poll()) != null) {
			if (realEvents || DOWN[c.key] == c.down) continue;
			if (c.resumed) {
				DOWN[c.key] = true;
				if (!AnalogHub.INSTANCE.isTaken(c.key)) KeyMapping.set(InputConstants.Type.KEYBOARD.getOrCreate(c.key), true);
			} else {
				send(c.key, c.down);
			}
		}
	}

	public static void tick() {
		boolean grabbed = AnalogHub.INSTANCE.isGrabbed();
		if (grabbed != wasGrabbed) realEvents = false;
		wasGrabbed = grabbed;
		if (grabbed && !realEvents && AnalogHub.INSTANCE.isLive()) return;
		for (int key = 1; key < 256; key++) if (DOWN[key]) send(key, false);
	}

	private static void send(int key, boolean down) {
		DOWN[key] = down;
		Minecraft mc = Minecraft.getInstance();
		pressing = true;
		try {
			mc.keyboardHandler.keyPress(mc.getWindow().handle(), down ? InputConstants.PRESS : InputConstants.RELEASE,
					new KeyEvent(key, keycode(key), modifiers(), false));
		} finally {
			pressing = false;
		}
	}

	/** For code that asks for the state of a key instead of waiting for events. */
	public static boolean isDown(int key) {
		return key > 0 && key < 256 && DOWN[key];
	}

	private static int keycode(int key) {
		try {
			return SDLKeyboard.SDL_GetKeyFromScancode(key, (short) 0, false);
		} catch (Throwable e) {
			return 0;
		}
	}

	private static int modifiers() {
		return (DOWN[0xE1] ? 0x0001 : 0) | (DOWN[0xE5] ? 0x0002 : 0) | (DOWN[0xE0] ? 0x0040 : 0) | (DOWN[0xE4] ? 0x0080 : 0)
				| (DOWN[0xE2] ? 0x0100 : 0) | (DOWN[0xE6] ? 0x0200 : 0);
	}
}

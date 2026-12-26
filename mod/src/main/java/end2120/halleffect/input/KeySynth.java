package end2120.halleffect.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.sdl.SDLKeyboard;

/**
 * On Android without root the bridge has to take the keyboard away from the system to read it, and then the game
 * gets no key events. This presses the keys for the game, from their travel. It stands down as soon as a real key
 * event shows up.
 */
public final class KeySynth {
	private static final int PRESS_UM = 1200;
	private static final int RELEASE_UM = 900;
	private static final boolean[] DOWN = new boolean[256];
	private static boolean pressing;
	private static boolean realEvents;
	private static boolean wasGrabbed;

	private KeySynth() {
	}

	/** Every key event passes here first. */
	public static void onKeyEvent(int key, int action) {
		if (pressing || action != InputConstants.PRESS) return;
		if (AnalogHub.INSTANCE.isGrabbed() && AnalogHub.INSTANCE.isLive()) realEvents = true;
		AnalogHub.INSTANCE.onKeyPressed(key);
	}

	public static void tick(Minecraft mc) {
		AnalogHub hub = AnalogHub.INSTANCE;
		boolean grabbed = hub.isGrabbed();
		if (grabbed != wasGrabbed) realEvents = false;
		wasGrabbed = grabbed;
		boolean on = grabbed && !realEvents && hub.isLive() && mc.gui.screen() == null;
		for (int key = 1; key < 256; key++) {
			boolean down = on && hub.hasKey(key) && hub.travelUm(key) >= (DOWN[key] ? RELEASE_UM : PRESS_UM);
			if (down == DOWN[key]) continue;
			DOWN[key] = down;
			pressing = true;
			try {
				mc.keyboardHandler.keyPress(mc.getWindow().handle(), down ? InputConstants.PRESS : InputConstants.RELEASE,
						new KeyEvent(key, keycode(key), modifiers()));
			} finally {
				pressing = false;
			}
		}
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

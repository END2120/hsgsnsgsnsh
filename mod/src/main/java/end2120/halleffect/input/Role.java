package end2120.halleffect.input;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

import java.util.function.Function;

/** What an analog key can do in the game. */
public enum Role {
	FORWARD(o -> o.keyUp),
	BACK(o -> o.keyDown),
	LEFT(o -> o.keyLeft),
	RIGHT(o -> o.keyRight),
	UP(o -> o.keyJump),
	DOWN(o -> o.keyShift);

	private final Function<Options, KeyMapping> binding;

	Role(Function<Options, KeyMapping> binding) {
		this.binding = binding;
	}

	public KeyMapping binding(Options options) {
		return binding.apply(options);
	}

	/** The player's choice for one role. */
	public static final class Choice {
		/** Off: an ordinary on/off key. */
		public boolean analog = true;
		/** 0: whatever key Minecraft's own controls use. */
		public int key;
	}
}

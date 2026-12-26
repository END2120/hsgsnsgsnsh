package end2120.halleffect.client;

import com.mojang.blaze3d.platform.InputConstants;

final class KeyNames {
	private KeyNames() {
	}

	static String of(int key) {
		return key <= 0 ? "-" : InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
	}
}

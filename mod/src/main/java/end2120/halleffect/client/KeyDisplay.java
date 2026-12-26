package end2120.halleffect.client;

import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.AnalogMovement;
import end2120.halleffect.input.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The movement keys as little caps that fill up while they are pressed. */
final class KeyDisplay {
	static final int WIDTH = 50;
	static final int HEIGHT = 46;
	private static final int CAP = 16;

	private KeyDisplay() {
	}

	static void draw(GuiGraphicsExtractor g, int x, int y) {
		Minecraft mc = Minecraft.getInstance();
		cap(g, mc.font, Role.FORWARD, x + 17, y, CAP, CAP);
		cap(g, mc.font, Role.LEFT, x, y + 17, CAP, CAP);
		cap(g, mc.font, Role.BACK, x + 17, y + 17, CAP, CAP);
		cap(g, mc.font, Role.RIGHT, x + 34, y + 17, CAP, CAP);
		cap(g, mc.font, Role.DOWN, x, y + 34, 21, 12);
		cap(g, mc.font, Role.UP, x + 22, y + 34, 28, 12);
	}

	private static void cap(GuiGraphicsExtractor g, Font font, Role role, int x, int y, int w, int h) {
		int key = AnalogMovement.keyOf(role);
		boolean analog = AnalogHub.INSTANCE.config().keys.get(role).analog;
		float depth = analog ? AnalogHub.INSTANCE.depth(key) : role.binding(Minecraft.getInstance().options).isDown() ? 1f : 0f;
		g.fill(x, y, x + w, y + h, 0xA0101010);
		int filled = Math.round((h - 2) * depth);
		if (filled > 0) g.fill(x + 1, y + h - 1 - filled, x + w - 1, y + h - 1, Ui.heat(depth));
		boolean sprint = AnalogMovement.isSprinting() && role == Role.FORWARD;
		g.outline(x, y, w, h, sprint ? Ui.GOLD : 0xC0808080);
		String label = KeyNames.of(key);
		if (label.length() == 1 && font.width(label) <= w - 2) {
			g.text(font, label, x + (w - font.width(label) + 1) / 2, y + (h - 7) / 2, Ui.WHITE);
		}
	}
}

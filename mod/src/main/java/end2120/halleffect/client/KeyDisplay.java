package end2120.halleffect.client;

import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.AnalogMovement;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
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
		Options o = mc.options;
		cap(g, mc.font, o.keyUp, x + 17, y, CAP, CAP);
		cap(g, mc.font, o.keyLeft, x, y + 17, CAP, CAP);
		cap(g, mc.font, o.keyDown, x + 17, y + 17, CAP, CAP);
		cap(g, mc.font, o.keyRight, x + 34, y + 17, CAP, CAP);
		cap(g, mc.font, o.keyShift, x, y + 34, 21, 12);
		cap(g, mc.font, o.keyJump, x + 22, y + 34, 28, 12);
	}

	private static void cap(GuiGraphicsExtractor g, Font font, KeyMapping binding, int x, int y, int w, int h) {
		int key = KeyMappingHelper.getBoundKeyOf(binding).getValue();
		float depth = AnalogHub.INSTANCE.depth(key);
		g.fill(x, y, x + w, y + h, 0xA0101010);
		int filled = Math.round((h - 2) * depth);
		if (filled > 0) g.fill(x + 1, y + h - 1 - filled, x + w - 1, y + h - 1, Ui.heat(depth));
		boolean sprint = AnalogMovement.isSprinting() && binding == Minecraft.getInstance().options.keyUp;
		g.outline(x, y, w, h, sprint ? Ui.GOLD : 0xC0808080);
		String label = binding.getTranslatedKeyMessage().getString();
		if (label.length() == 1 && font.width(label) <= w - 2) {
			g.text(font, label, x + (w - font.width(label) + 1) / 2, y + (h - 7) / 2, Ui.WHITE);
		}
	}
}

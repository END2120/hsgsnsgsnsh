package end2120.halleffect.client;

import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.AnalogMovement;
import end2120.halleffect.input.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/** The whole keyboard, live. Shows that every key is read, which ones are analog, and lets one be picked. */
final class KeyboardPicture extends AbstractWidget {
	private static final float UNITS_WIDE = 18.25f;
	/** x and width in quarter units, then the key: rows of an 87 key board. */
	private static final int[][] ROWS = {
			{0, 4, 0x29, 8, 4, 0x3A, 12, 4, 0x3B, 16, 4, 0x3C, 20, 4, 0x3D, 26, 4, 0x3E, 30, 4, 0x3F, 34, 4, 0x40, 38, 4, 0x41,
					44, 4, 0x42, 48, 4, 0x43, 52, 4, 0x44, 56, 4, 0x45, 61, 4, 0x46, 65, 4, 0x47, 69, 4, 0x48},
			{0, 4, 0x35, 4, 4, 0x1E, 8, 4, 0x1F, 12, 4, 0x20, 16, 4, 0x21, 20, 4, 0x22, 24, 4, 0x23, 28, 4, 0x24, 32, 4, 0x25,
					36, 4, 0x26, 40, 4, 0x27, 44, 4, 0x2D, 48, 4, 0x2E, 52, 8, 0x2A, 61, 4, 0x49, 65, 4, 0x4A, 69, 4, 0x4B},
			{0, 6, 0x2B, 6, 4, 0x14, 10, 4, 0x1A, 14, 4, 0x08, 18, 4, 0x15, 22, 4, 0x17, 26, 4, 0x1C, 30, 4, 0x18, 34, 4, 0x0C,
					38, 4, 0x12, 42, 4, 0x13, 46, 4, 0x2F, 50, 4, 0x30, 54, 6, 0x31, 61, 4, 0x4C, 65, 4, 0x4D, 69, 4, 0x4E},
			{0, 7, 0x39, 7, 4, 0x04, 11, 4, 0x16, 15, 4, 0x07, 19, 4, 0x09, 23, 4, 0x0A, 27, 4, 0x0B, 31, 4, 0x0D, 35, 4, 0x0E,
					39, 4, 0x0F, 43, 4, 0x33, 47, 4, 0x34, 51, 9, 0x28},
			{0, 9, 0xE1, 9, 4, 0x1D, 13, 4, 0x1B, 17, 4, 0x06, 21, 4, 0x19, 25, 4, 0x05, 29, 4, 0x11, 33, 4, 0x10, 37, 4, 0x36,
					41, 4, 0x37, 45, 4, 0x38, 49, 11, 0xE5, 65, 4, 0x52},
			{0, 5, 0xE0, 5, 5, 0xE3, 10, 5, 0xE2, 15, 25, 0x2C, 40, 5, 0xE6, 45, 5, 0xE7, 50, 5, 0x65, 55, 5, 0xE4,
					61, 4, 0x50, 65, 4, 0x51, 69, 4, 0x4F}};

	private record Cap(int key, int x, int y, int w, int h) {
	}

	private final IntPredicate onPick;
	private final List<Cap> caps = new ArrayList<>();
	private final int textY;

	KeyboardPicture(int x, int y, int w, int h, IntPredicate onPick) {
		super(x, y, w, h, Component.translatable("hall_effect.tab.keys"));
		this.onPick = onPick;
		float unit = Math.min(18f, (w - 8) / UNITS_WIDE);
		int left = x + Math.round((w - unit * UNITS_WIDE) / 2f);
		int size = Math.round(unit);
		int top = y + 5;
		boolean[] placed = new boolean[256];
		for (int r = 0; r < ROWS.length; r++) {
			int cy = top + r * size + (r > 0 ? 3 : 0);
			for (int i = 0; i < ROWS[r].length; i += 3) {
				int from = left + Math.round(ROWS[r][i] * unit / 4f);
				int to = left + Math.round((ROWS[r][i] + ROWS[r][i + 1]) * unit / 4f);
				caps.add(new Cap(ROWS[r][i + 2], from, cy, to - from - 1, size - 1));
				placed[ROWS[r][i + 2]] = true;
			}
		}
		// Keys other layouts have on top of these, such as the Japanese ones.
		int cy = top + ROWS.length * size + 5;
		int cx = left;
		for (int key = 1; key < 256; key++) {
			if (placed[key] || !AnalogHub.INSTANCE.hasKey(key)) continue;
			caps.add(new Cap(key, cx, cy, size - 1, size - 1));
			cx += size;
		}
		textY = cy + (cx > left ? size + 4 : 1);
	}

	private static Role roleOf(int key) {
		for (Role role : Role.values()) {
			if (AnalogHub.INSTANCE.config().keys.get(role).analog && AnalogMovement.keyOf(role) == key) return role;
		}
		return null;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		AnalogHub hub = AnalogHub.INSTANCE;
		Font font = Minecraft.getInstance().font;
		Ui.frame(g, getX(), getY(), getWidth(), getHeight());
		int shown = 0;
		float deepest = 0.02f;
		for (Cap c : caps) {
			boolean known = hub.hasKey(c.key);
			boolean hovered = mouseX >= c.x && mouseX < c.x + c.w && mouseY >= c.y && mouseY < c.y + c.h;
			float depth = hub.depth(c.key);
			g.fill(c.x, c.y, c.x + c.w, c.y + c.h, hovered && known ? 0xFF6A6A70 : known ? 0xFF47474C : 0xFF2A2A2A);
			int filled = Math.round(c.h * depth);
			if (filled > 0) g.fill(c.x, c.y + c.h - filled, c.x + c.w, c.y + c.h, Ui.heat(depth));
			if (roleOf(c.key) != null) g.outline(c.x - 1, c.y - 1, c.w + 2, c.h + 2, Ui.GOLD);
			String label = KeyNames.of(c.key);
			if (label.length() == 1 && c.h >= 8) {
				g.text(font, label, c.x + (c.w - font.width(label) + 1) / 2, c.y + (c.h - 7) / 2, known ? Ui.WHITE : 0xFF606060, false);
			}
			if (depth > deepest || hovered && shown == 0) {
				deepest = Math.max(depth, deepest);
				shown = c.key;
			}
		}
		if (shown == 0) {
			g.textWithWordWrap(font, Component.translatable("hall_effect.keys.help"), getX() + 6, textY + 2, getWidth() - 12, Ui.DIM);
			return;
		}
		Role role = roleOf(shown);
		String owner = hub.claimant(shown);
		Component use = owner != null ? Component.translatable("hall_effect.keys.claimed", owner)
				: role != null ? Component.translatable("hall_effect.role." + role.name().toLowerCase())
				: Component.translatable("hall_effect.keys.plain");
		g.text(font, String.format("%s  %.2f mm", KeyNames.of(shown), hub.travelUm(shown) / 1000f), getX() + 6, textY + 2, Ui.WHITE);
		g.text(font, use, getX() + 6, textY + 13, role != null || owner != null ? Ui.GOLD : Ui.DIM);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubled) {
		for (Cap c : caps) {
			if (event.x() >= c.x && event.x() < c.x + c.w + 1 && event.y() >= c.y && event.y() < c.y + c.h + 1 && AnalogHub.INSTANCE.hasKey(c.key)) {
				onPick.test(c.key);
				return;
			}
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}

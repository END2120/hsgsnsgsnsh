package end2120.halleffect.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Shared colours: the two poles of the magnet in the icon. */
final class Ui {
	static final int BLUE = 0xFF2F7DFF;
	static final int RED = 0xFFFF4A33;
	static final int GOLD = 0xFFFFC82C;
	static final int PANEL = 0xD0202020;
	static final int EDGE = 0xFF555555;
	static final int GRID = 0xFF343434;
	static final int DIM = 0xFFA0A0A0;
	static final int WHITE = 0xFFFFFFFF;

	private Ui() {
	}

	/** Blue at rest, red at the bottom. */
	static int heat(float t) {
		float u = Math.clamp(t, 0f, 1f);
		int c = 0xFF;
		for (int shift = 16; shift >= 0; shift -= 8) {
			int a = BLUE >> shift & 0xFF;
			int b = RED >> shift & 0xFF;
			c = c << 8 | Math.round(a + (b - a) * u);
		}
		return c;
	}

	static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, PANEL);
		g.outline(x, y, w, h, EDGE);
	}
}

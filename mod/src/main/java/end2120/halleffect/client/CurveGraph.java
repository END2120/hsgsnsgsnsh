package end2120.halleffect.client;

import end2120.halleffect.curve.ResponseCurve;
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

/** Key travel to the right, output upwards, with the keys moving along the curve live. */
final class CurveGraph extends AbstractWidget {
	private static final int GRAB = 14;
	private final ResponseCurve curve;
	private final Role[] keys;
	private int dragging = -1;

	CurveGraph(int x, int y, int w, int h, ResponseCurve curve, Role... keys) {
		super(x, y, w, h, Component.translatable("hall_effect.graph"));
		this.curve = curve;
		this.keys = keys;
	}

	private int px(float travel) {
		return getX() + 1 + Math.round(travel * (getWidth() - 3));
	}

	private int py(float output) {
		return getBottom() - 2 - Math.round(output * (getHeight() - 4));
	}

	private float pointTravel(int i) {
		return curve.inner + (curve.outer - curve.inner) * 0.25f * (i + 1);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Font font = Minecraft.getInstance().font;
		Ui.frame(g, getX(), getY(), getWidth(), getHeight());
		for (int i = 1; i < 4; i++) {
			g.verticalLine(px(i / 4f), getY(), getBottom() - 1, Ui.GRID);
			g.horizontalLine(getX() + 1, getRight() - 2, py(i / 4f), Ui.GRID);
		}
		g.fill(getX() + 1, getY() + 1, px(curve.inner), getBottom() - 1, 0x302F7DFF);
		g.fill(px(curve.outer), getY() + 1, getRight() - 1, getBottom() - 1, 0x30FF4A33);

		int last = py(0f);
		for (int x = px(0f); x <= getRight() - 2; x++) {
			float travel = (x - px(0f)) / (float) (getWidth() - 3);
			float v = curve.apply(travel);
			int y = py(v);
			g.fill(x, Math.min(y, last), x + 1, Math.max(y, last) + 1, Ui.heat(v));
			last = y;
		}
		if (curve.shape == ResponseCurve.Shape.CUSTOM) {
			for (int i = 0; i < 3; i++) {
				int x = px(pointTravel(i));
				int y = py(curve.apply(pointTravel(i)));
				g.fill(x - 3, y - 3, x + 4, y + 4, 0xFF000000);
				g.fill(x - 2, y - 2, x + 3, y + 3, dragging == i ? Ui.GOLD : Ui.WHITE);
			}
		}
		float deepest = 0f;
		for (Role role : keys) {
			int key = AnalogMovement.keyOf(role);
			if (!AnalogHub.INSTANCE.config().keys.get(role).analog) continue;
			float depth = AnalogHub.INSTANCE.depth(key);
			if (depth <= 0.01f) continue;
			int x = px(depth);
			int y = py(curve.apply(depth));
			g.verticalLine(x, y, getBottom() - 1, 0x60FFFFFF);
			g.fill(x - 2, y - 2, x + 3, y + 3, Ui.GOLD);
			if (depth > deepest) {
				deepest = depth;
				String text = String.format("%.2f mm → %d%%", AnalogHub.INSTANCE.travelUm(key) / 1000f, Math.round(curve.apply(depth) * 100));
				g.text(font, text, getX() + 4, getY() + 4, Ui.WHITE);
			}
		}
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubled) {
		dragging = -1;
		if (curve.shape != ResponseCurve.Shape.CUSTOM) return;
		double best = GRAB;
		for (int i = 0; i < 3; i++) {
			double d = Math.abs(event.x() - px(pointTravel(i)));
			if (d < best) {
				best = d;
				dragging = i;
			}
		}
		move(event.y());
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		move(event.y());
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		dragging = -1;
	}

	private void move(double mouseY) {
		if (dragging < 0) return;
		float out = (float) (getBottom() - 2 - mouseY) / (getHeight() - 4);
		curve.setPoint(dragging, (out - curve.minimum) / (1f - curve.minimum));
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}

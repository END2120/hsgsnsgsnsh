package end2120.halleffect.bridge.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import java.util.Locale;

/** W A S D, Shift and Space, filling up as they are pressed. */
public final class KeysView extends View {
	interface Source {
		float depth(int usage);

		int travel(int usage);
	}

	private static final Object[][] KEYS = {
			{"W", 0x1A, 1.1f, 0f, 1f}, {"A", 0x04, 0f, 1.1f, 1f}, {"S", 0x16, 1.1f, 1.1f, 1f}, {"D", 0x07, 2.2f, 1.1f, 1f},
			{"Shift", 0xE1, 3.6f, 0f, 2.4f}, {"Space", 0x2C, 3.6f, 1.1f, 2.4f}};
	private static final float UNITS_WIDE = 6f;
	private static final float UNITS_HIGH = 2.1f;

	private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final RectF box = new RectF();
	private Source source;

	public KeysView(Context context, AttributeSet attrs) {
		super(context, attrs);
		text.setTextAlign(Paint.Align.CENTER);
		text.setColor(0xFFFFFFFF);
	}

	void setSource(Source source) {
		this.source = source;
		invalidate();
	}

	@Override
	protected void onMeasure(int w, int h) {
		int width = MeasureSpec.getSize(w);
		setMeasuredDimension(width, (int) (Math.min(width, dp(420)) / UNITS_WIDE * UNITS_HIGH) + 1);
	}

	private float dp(float v) {
		return v * getResources().getDisplayMetrics().density;
	}

	@Override
	protected void onDraw(Canvas canvas) {
		float unit = Math.min(getWidth(), dp(420)) / UNITS_WIDE;
		float left = (getWidth() - unit * UNITS_WIDE) / 2f;
		float round = unit * 0.16f;
		for (Object[] k : KEYS) {
			int usage = (Integer) k[1];
			float depth = source == null ? 0f : source.depth(usage);
			box.set(left + (Float) k[2] * unit, (Float) k[3] * unit, left + ((Float) k[2] + (Float) k[4]) * unit, ((Float) k[3] + 1f) * unit);
			fill.setColor(0xFF2A2A2D);
			canvas.drawRoundRect(box, round, round, fill);
			if (depth > 0.005f) {
				canvas.save();
				canvas.clipRect(box.left, box.bottom - box.height() * depth, box.right, box.bottom);
				fill.setColor(mix(depth));
				canvas.drawRoundRect(box, round, round, fill);
				canvas.restore();
			}
			text.setTextSize(unit * 0.32f);
			canvas.drawText((String) k[0], box.centerX(), box.centerY() + unit * 0.02f, text);
			text.setTextSize(unit * 0.2f);
			int um = source == null ? 0 : source.travel(usage);
			canvas.drawText(String.format(Locale.ROOT, "%.2f", um / 1000f), box.centerX(), box.centerY() + unit * 0.32f, text);
		}
	}

	private static int mix(float t) {
		int r = Math.round(0x2F + (0xFF - 0x2F) * t);
		int g = Math.round(0x7D + (0x4A - 0x7D) * t);
		int b = Math.round(0xFF + (0x33 - 0xFF) * t);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}
}

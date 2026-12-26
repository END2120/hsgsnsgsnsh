package end2120.halleffect.curve;

/** Turns key travel (0..1 of the switch stroke) into an output (0..1). Plain fields so it saves as JSON. */
public class ResponseCurve {
	public enum Shape { LINEAR, SLOW_START, FAST_START, S_CURVE, CUSTOM }

	/** Travel below this gives nothing. */
	public float inner = 0.08f;
	/** Travel from here on gives everything. */
	public float outer = 0.92f;
	public Shape shape = Shape.LINEAR;
	/** 0..1: how far SLOW_START, FAST_START and S_CURVE bend. */
	public float strength = 0.5f;
	/** Output right after the inner dead zone. */
	public float minimum = 0f;
	/** Outputs at 25, 50 and 75 percent for CUSTOM. */
	public float[] points = {0.25f, 0.5f, 0.75f};

	public ResponseCurve() {
	}

	/** Travel with the dead zones removed, before the curve bends it. */
	public float normalize(float travel) {
		if (!(travel > inner)) return 0f;
		if (travel >= outer) return 1f;
		return (travel - inner) / Math.max(outer - inner, 0.01f);
	}

	public float apply(float travel) {
		float t = normalize(travel);
		if (t <= 0f) return 0f;
		if (t >= 1f) return 1f;
		return Math.min(1f, minimum + (1f - minimum) * bend(t));
	}

	/** The bare curve, 0..1 to 0..1. */
	public float bend(float t) {
		float power = 1f + strength * 2.5f;
		return switch (shape) {
			case LINEAR -> t;
			case SLOW_START -> (float) Math.pow(t, power);
			case FAST_START -> 1f - (float) Math.pow(1f - t, power);
			case S_CURVE -> t < 0.5f
					? 0.5f * (float) Math.pow(2f * t, power)
					: 1f - 0.5f * (float) Math.pow(2f - 2f * t, power);
			case CUSTOM -> custom(t);
		};
	}

	/** Monotone cubic through (0,0), the three points and (1,1): smooth, and never dips between points. */
	private float custom(float t) {
		float[] y = {0f, points[0], points[1], points[2], 1f};
		float x = Math.min(t, 0.99999f) * 4f;
		int i = (int) x;
		float u = x - i;
		float a = y[i];
		float b = y[i + 1];
		float ma = tangent(y, i);
		float mb = tangent(y, i + 1);
		float u2 = u * u;
		float u3 = u2 * u;
		float v = (2 * u3 - 3 * u2 + 1) * a + (u3 - 2 * u2 + u) * ma + (-2 * u3 + 3 * u2) * b + (u3 - u2) * mb;
		return Math.clamp(v, 0f, 1f);
	}

	private static float tangent(float[] y, int i) {
		if (i == 0) return Math.max(0f, y[1] - y[0]);
		if (i == y.length - 1) return Math.max(0f, y[i] - y[i - 1]);
		float before = y[i] - y[i - 1];
		float after = y[i + 1] - y[i];
		return before <= 0f || after <= 0f ? 0f : 2f * before * after / (before + after);
	}

	/** Moves one custom point and pushes its neighbours so the curve keeps rising. */
	public void setPoint(int index, float value) {
		points[index] = Math.clamp(value, 0f, 1f);
		for (int i = index + 1; i < points.length; i++) points[i] = Math.max(points[i], points[i - 1]);
		for (int i = index - 1; i >= 0; i--) points[i] = Math.min(points[i], points[i + 1]);
	}

	/** Repairs values from a hand-edited file. */
	public ResponseCurve sanitize() {
		inner = clean(inner, 0f, 0.6f, 0.08f);
		outer = clean(outer, 0.3f, 1f, 0.92f);
		if (outer < inner + 0.05f) outer = inner + 0.05f;
		strength = clean(strength, 0f, 1f, 0.5f);
		minimum = clean(minimum, 0f, 0.5f, 0f);
		if (shape == null) shape = Shape.LINEAR;
		if (points == null || points.length != 3) points = new float[] {0.25f, 0.5f, 0.75f};
		for (int i = 0; i < 3; i++) setPoint(i, clean(points[i], 0f, 1f, 0.25f * (i + 1)));
		return this;
	}

	private static float clean(float v, float min, float max, float fallback) {
		return Float.isFinite(v) ? Math.clamp(v, min, max) : fallback;
	}
}

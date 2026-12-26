package end2120.halleffect.proto;

import end2120.halleffect.curve.ResponseCurve;

import java.util.Arrays;

/** Plain main so it runs with nothing but a JDK: java -cp ... end2120.halleffect.proto.CommonTest */
public final class CommonTest {
	private static int checks;

	public static void main(String[] args) throws Exception {
		framing();
		keyboards();
		wire();
		curves();
		System.out.println("common: " + checks + " checks passed");
	}

	/** Requests must equal, byte for byte, what the vendor's own software was seen sending. */
	private static void framing() {
		byte[] hall0 = SayoProtocol.request(0x22, 0x15, 1, (byte) 0);
		startsWith(hall0, "22123c130500150100");
		startsWith(SayoProtocol.request(0x22, 0x15, 1, (byte) 1), "22123d130500150101");
		startsWith(SayoProtocol.request(0x22, 0x00, 0), "221226120400000000");
		check(hall0.length == 1024, "size");
		byte[] reply = new byte[1024];
		byte[] head = FakeKeyboard.hex("2212e4220a001501a00f00000300");
		System.arraycopy(head, 0, reply, 0, head.length);
		check(SayoProtocol.isReplyTo(reply, 1024, 0x22, 0x15, 1), "reply matches");
		check(SayoProtocol.dataLength(reply, 1024) == 6, "observed reply is intact");
		check(SayoProtocol.u16(reply, 8) == 4000 && SayoProtocol.u16(reply, 12) == 3, "observed travel");
		reply[9]++;
		check(SayoProtocol.dataLength(reply, 1024) == -1, "damage is noticed");
	}

	private static void keyboards() throws Exception {
		check(SayoKeyboard.findReportId(FakeKeyboard.DESCRIPTOR) == 0x22, "finds the fast report");
		check(SayoKeyboard.findReportId(FakeKeyboard.hex("05010906a1018501c0")) == 0, "plain keyboard has none");
		check(SayoKeyboard.isSupported(0x3710, 0x2504) && !SayoKeyboard.isSupported(0x3710, 0x2402), "supported ids");
		for (int report : new int[] {0x22, 0x21}) {
			for (boolean all : new boolean[] {true, false}) {
				for (boolean bits : new boolean[] {true, false}) {
					FakeKeyboard fake = new FakeKeyboard(report);
					fake.allKeysCommand = all;
					fake.modifierBits = bits;
					fake.noise = true;
					SayoKeyboard kb = SayoKeyboard.open(fake, report);
					check(kb.channels() == 87, "87 keys, got " + kb.channels());
					check(Arrays.equals(kb.keymap(), FakeKeyboard.TKL), "layout " + Arrays.toString(kb.keymap()));
					check(kb.strokes()[5] == 4000, "stroke");
					fake.press(0x1A, 1840);
					fake.press(0x07, 77);
					int w = FakeKeyboard.channelOf(0x1A);
					int d = FakeKeyboard.channelOf(0x07);
					kb.watch(new int[] {w, d});
					int[] out = new int[87];
					check(kb.poll(out), "polls");
					fake.press(0x3F, 1500);
					for (int i = 0; i < 11; i++) kb.poll(out);
					check(out[FakeKeyboard.channelOf(0x3F)] == 1500, "every other key is read too");
					check(out[w] == 1840 && out[d] == 77 && out[0] == 0, "travel arrives");
				}
			}
		}
		// Nonsense must not be mistaken for a layout.
		byte[][] junk = new byte[10][32];
		for (int i = 0; i < 10; i++) junk[i][17] = (byte) (100 + i);
		check(Keymap.count(Keymap.decode(junk)) == 0, "no WASD, no layout");
	}

	private static void wire() {
		int[] sent = new int[4];
		int[] got = new int[4];
		check(Wire.frame(new int[] {5, 0, 0, 0}, sent) == null, "noise is dropped");
		String f = Wire.frame(new int[] {5, 1200, 0, 4000}, sent);
		check("F 1=1200;3=4000".equals(f), f);
		Wire.apply(f, got);
		check(Arrays.equals(got, new int[] {0, 1200, 0, 4000}), "frame applies");
		Wire.apply(Wire.frame(new int[] {0, 0, 0, 3990}, sent), got);
		check(got[1] == 0, "release always arrives");
		Wire.apply("F 99=5;x=7;=;2=999999999999", got);
		check(got[2] == 100000, "bad input is harmless");
		check(Arrays.equals(Wire.split(Wire.join(new int[] {1, 2, 3})), new int[] {1, 2, 3}), "lists");
		check(Wire.code("0123456789abcdef0123456789abcdef").matches("\\d{4}"), "code");
	}

	private static void curves() {
		for (ResponseCurve.Shape shape : ResponseCurve.Shape.values()) {
			for (float s = 0; s <= 1; s += 0.25f) {
				ResponseCurve c = new ResponseCurve();
				c.shape = shape;
				c.strength = s;
				c.setPoint(0, 0.1f);
				c.setPoint(1, 0.2f);
				c.setPoint(2, 0.9f);
				check(c.apply(0) == 0 && c.apply(c.inner) == 0, "dead zone " + shape);
				check(c.apply(c.outer) == 1 && c.apply(1) == 1, "full " + shape);
				float last = 0;
				for (float t = 0; t <= 1; t += 0.005f) {
					float v = c.apply(t);
					check(v >= last - 1e-4f && v <= 1, shape + " rises at " + t);
					last = v;
				}
			}
		}
		ResponseCurve slow = new ResponseCurve();
		slow.shape = ResponseCurve.Shape.SLOW_START;
		check(slow.bend(0.5f) < 0.3f, "slow start");
		slow.shape = ResponseCurve.Shape.FAST_START;
		check(slow.bend(0.5f) > 0.7f, "fast start");
		slow.minimum = 0.2f;
		check(slow.apply(slow.inner + 0.001f) >= 0.2f, "minimum output");
		ResponseCurve bad = new ResponseCurve();
		bad.inner = Float.NaN;
		bad.outer = -4;
		bad.points = null;
		bad.shape = null;
		bad.sanitize();
		check(bad.outer > bad.inner && bad.apply(1) == 1, "repairs bad files");
		bad.setPoint(1, 0.9f);
		check(bad.points[2] >= 0.9f, "points stay in order");
	}

	private static void startsWith(byte[] p, String hex) {
		byte[] want = FakeKeyboard.hex(hex);
		check(Arrays.equals(Arrays.copyOf(p, want.length), want), "request " + hex);
	}

	private static void check(boolean ok, String what) {
		checks++;
		if (!ok) throw new AssertionError(what);
	}
}

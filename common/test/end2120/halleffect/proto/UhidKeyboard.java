package end2120.halleffect.proto;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Plugs a {@link FakeKeyboard} into a Linux or Android kernel through /dev/uhid, so real drivers see a PCMK 3 HE.
 * Needs root. Takes key travel from a text file: "usage=um" per line.
 */
public final class UhidKeyboard {
	private static final int DESTROY = 1;
	private static final int OUTPUT = 6;
	private static final int GET_REPORT = 9;
	private static final int GET_REPORT_REPLY = 10;
	private static final int CREATE2 = 11;
	private static final int INPUT2 = 12;
	private static final int SET_REPORT = 13;
	private static final int SET_REPORT_REPLY = 14;
	private static final int EVENT_SIZE = 4 + 128 + 64 + 64 + 2 + 2 + 4 * 4 + 4096;

	public static void main(String[] args) throws Exception {
		Path control = Paths.get(args[0]);
		FakeKeyboard fake = new FakeKeyboard(0x22);
		// Both directions must go through one open file.
		RandomAccessFile dev = new RandomAccessFile("/dev/uhid", "rw");
		ByteBuffer create = event(CREATE2);
		text(create, 4, 128, "Pulsar PCMK 3 HE TKL");
		text(create, 132, 64, "usb-test/input1");
		create.putShort(260, (short) FakeKeyboard.DESCRIPTOR.length);
		create.putShort(262, (short) 3);
		create.putInt(264, 0x3710);
		create.putInt(268, 0x2504);
		for (int i = 0; i < FakeKeyboard.DESCRIPTOR.length; i++) create.put(280 + i, FakeKeyboard.DESCRIPTOR[i]);
		dev.write(create.array());
		System.out.println("virtual keyboard created");
		byte[] raw = new byte[EVENT_SIZE];
		byte[] reply = new byte[2048];
		while (true) {
			int n = dev.read(raw);
			if (n < 4) break;
			ByteBuffer e = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
			int type = e.getInt(0);
			if (type == OUTPUT) {
				int size = e.getShort(4 + 4096) & 0xFFFF;
				byte[] report = new byte[size];
				System.arraycopy(raw, 4, report, 0, size);
				if ((report[0] & 0xFF) != 0x22) continue;
				travel(control, fake);
				try {
					fake.write(report);
				} catch (IllegalStateException refused) {
					System.out.println("REFUSED " + refused.getMessage());
					continue;
				}
				int r;
				while ((r = fake.read(reply, 0)) > 0) {
					ByteBuffer i = event(INPUT2);
					i.putShort(4, (short) r);
					for (int k = 0; k < r; k++) i.put(6 + k, reply[k]);
					dev.write(i.array());
				}
			} else if (type == GET_REPORT || type == SET_REPORT) {
				ByteBuffer a = event(type == GET_REPORT ? GET_REPORT_REPLY : SET_REPORT_REPLY);
				a.putInt(4, e.getInt(4));
				a.putShort(8, (short) 5);
				dev.write(a.array());
			} else if (type == DESTROY) {
				break;
			}
		}
	}

	private static long readAt;

	private static void travel(Path control, FakeKeyboard fake) {
		long now = System.nanoTime();
		if (now - readAt < 20_000_000L) return;
		readAt = now;
		try {
			for (String line : new String(Files.readAllBytes(control), StandardCharsets.UTF_8).split("\n")) {
				String[] p = line.trim().split("=");
				if (p.length == 2) fake.press(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
			}
		} catch (IOException | RuntimeException e) {
			// Being rewritten; next time.
		}
	}

	private static ByteBuffer event(int type) {
		ByteBuffer b = ByteBuffer.allocate(EVENT_SIZE).order(ByteOrder.LITTLE_ENDIAN);
		b.putInt(0, type);
		return b;
	}

	private static void text(ByteBuffer b, int at, int max, String s) {
		byte[] raw = s.getBytes(StandardCharsets.UTF_8);
		for (int i = 0; i < Math.min(raw.length, max - 1); i++) b.put(at + i, raw[i]);
	}
}

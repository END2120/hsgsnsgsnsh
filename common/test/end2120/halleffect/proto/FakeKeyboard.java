package end2120.halleffect.proto;

import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicIntegerArray;

/** A software PCMK 3 HE TKL: answers the read requests the way captured SayoDevice keyboards do. */
public class FakeKeyboard implements HidIo {
	/** HID usages of an 87 key board in reading order. */
	public static final int[] TKL = {
			0x29, 0x3A, 0x3B, 0x3C, 0x3D, 0x3E, 0x3F, 0x40, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48,
			0x35, 0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x2D, 0x2E, 0x2A, 0x49, 0x4A, 0x4B,
			0x2B, 0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13, 0x2F, 0x30, 0x31, 0x4C, 0x4D, 0x4E,
			0x39, 0x04, 0x16, 0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F, 0x33, 0x34, 0x28,
			0xE1, 0x1D, 0x1B, 0x06, 0x19, 0x05, 0x11, 0x10, 0x36, 0x37, 0x38, 0xE5, 0x52,
			0xE0, 0xE3, 0xE2, 0x2C, 0xE6, 0xE7, 0x65, 0xE4, 0x50, 0x51, 0x4F};

	/** Shape of the configuration interface: NKRO keyboard, then vendor reports 0x21 (64 bytes) and 0x22 (1024). */
	public static final byte[] DESCRIPTOR = hex("05010906a1018501050719e029e7150025019508750181021900297795788102c0"
			+ "0612ff0902a1018522150026ff00750896ff030902810209029102c0"
			+ "0611ff0902a1018521150026ff007508953f0902810209029102c0");

	public final int reportId;
	public final AtomicIntegerArray travel = new AtomicIntegerArray(TKL.length);
	private final ArrayDeque<byte[]> replies = new ArrayDeque<>();
	public boolean allKeysCommand = true;
	public boolean modifierBits = true;
	public boolean noise;
	public int writes;
	/** A key whose record says nothing, so that it has to be learnt. */
	public int secret = -1;

	public FakeKeyboard(int reportId) {
		this.reportId = reportId;
	}

	public static int channelOf(int usage) {
		for (int i = 0; i < TKL.length; i++) if (TKL[i] == usage) return i;
		throw new IllegalArgumentException("no key " + usage);
	}

	public void press(int usage, int um) {
		travel.set(channelOf(usage), um);
	}

	@Override
	public synchronized void write(byte[] p) {
		if ((p[0] & 0xFF) != reportId) throw new IllegalStateException("wrong report");
		if (p.length != SayoProtocol.reportSize(reportId)) throw new IllegalStateException("wrong size");
		int cmd = p[6] & 0xFF;
		int index = p[7] & 0xFF;
		int len = SayoProtocol.dataLength(p, p.length);
		if (len < 0) throw new IllegalStateException("bad checksum");
		if (cmd != SayoProtocol.CMD_HALL && len != 0) throw new IllegalStateException("a write request: " + cmd);
		writes++;
		if (noise) replies.add(broadcast());
		switch (cmd) {
			case SayoProtocol.CMD_HALL -> {
				if (!allKeysCommand) {
					reply(cmd, index, 0x3F, new byte[0]);
					return;
				}
				byte[] d = new byte[TKL.length * 2];
				for (int i = 0; i < TKL.length; i++) put(d, i * 2, travel.get(i));
				reply(cmd, index, 0, d);
			}
			case SayoProtocol.CMD_ANALOG_KEY -> {
				if (index >= TKL.length) {
					reply(cmd, index, SayoProtocol.STATUS_NO_INDEX, new byte[0]);
					return;
				}
				byte[] d = new byte[24];
				put(d, 0, 30000);
				put(d, 2, travel.get(index));
				d[8] = 80;
				reply(cmd, index, 0, d);
			}
			case SayoProtocol.CMD_KEY_INFO -> {
				if (index >= TKL.length) {
					reply(cmd, index, SayoProtocol.STATUS_NO_INDEX, new byte[0]);
					return;
				}
				byte[] d = new byte[48];
				d[0] = 1;
				d[1] = 2;
				put(d, 4, index % 17 * 190);
				put(d, 6, index / 17 * 190);
				put(d, 8, 180);
				put(d, 10, 180);
				d[16] = 1;
				int usage = TKL[index];
				if (usage == secret) d[16] = 9;
				else if (modifierBits && usage >= 0xE0) d[20] = (byte) (1 << usage - 0xE0);
				else d[21] = (byte) usage;
				reply(cmd, index, 0, d);
			}
			default -> throw new IllegalStateException("unexpected command " + cmd);
		}
	}

	private void reply(int cmd, int index, int status, byte[] data) {
		int room = (reportId == SayoProtocol.REPORT_FAST ? 1016 : 56);
		int at = 0;
		do {
			int n = Math.min(room, data.length - at);
			boolean more = at + n < data.length;
			byte[] p = new byte[SayoProtocol.reportSize(reportId)];
			p[0] = (byte) reportId;
			p[1] = SayoProtocol.ECHO;
			put(p, 4, n + 4 | (more ? SayoProtocol.STATUS_MORE : status) << 10);
			p[6] = (byte) cmd;
			p[7] = (byte) index;
			System.arraycopy(data, at, p, 8, n);
			put(p, 2, SayoProtocol.checksum(p, p.length));
			replies.add(p);
			at += n;
		} while (at < data.length);
	}

	private byte[] broadcast() {
		byte[] p = new byte[64];
		p[0] = 0x21;
		p[6] = (byte) 0xFF;
		return p;
	}

	private static void put(byte[] d, int at, int v) {
		d[at] = (byte) v;
		d[at + 1] = (byte) (v >> 8);
	}

	@Override
	public synchronized int read(byte[] buffer, int timeoutMs) {
		byte[] p = replies.poll();
		if (p == null) {
			try {
				Thread.sleep(1);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return 0;
		}
		System.arraycopy(p, 0, buffer, 0, p.length);
		return p.length;
	}

	@Override
	public void close() {
	}

	static byte[] hex(String s) {
		byte[] b = new byte[s.length() / 2];
		for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
		return b;
	}
}

package end2120.halleffect.proto;

/**
 * Framing of the SayoDevice "HID v2" protocol, which the Pulsar PCMK 3 HE series speaks.
 *
 * <pre>
 * [0] report id  [1] echo  [2..3] checksum  [4..5] length | status &lt;&lt; 10  [6] command  [7] index  [8..] data
 * </pre>
 *
 * length counts from byte 4 (data + 4). The checksum is the 16-bit sum of the little-endian words of the
 * packet with the checksum itself taken as zero.
 *
 * <p>Only read requests are ever built by this project. Nothing here can change a keyboard's settings.
 */
public final class SayoProtocol {
	public static final int ECHO = 0x12;
	public static final int HEADER = 8;

	/** High speed reports, 1024 bytes. */
	public static final int REPORT_FAST = 0x22;
	/** Fallback reports, 64 bytes. */
	public static final int REPORT_SLOW = 0x21;

	public static final int CMD_DEVICE_INFO = 0x00;
	public static final int CMD_KEY_INFO = 0x10;
	/** Live travel. Index 1 answers with one little-endian u16 per key, in micrometres. */
	public static final int CMD_HALL = 0x15;
	public static final int HALL_TRAVEL_UM = 0x01;
	/** Per-key analog record; carries the live travel at byte 2 and the switch stroke at byte 8. */
	public static final int CMD_ANALOG_KEY = 0x1C;

	public static final int STATUS_OK = 0x00;
	public static final int STATUS_MORE = 0x01;
	public static final int STATUS_NO_INDEX = 0x10;

	private SayoProtocol() {
	}

	public static int reportSize(int reportId) {
		return reportId == REPORT_FAST ? 1024 : 64;
	}

	/** Builds a full, zero padded read request. */
	public static byte[] request(int reportId, int cmd, int index, byte... data) {
		byte[] p = new byte[reportSize(reportId)];
		int len = data.length + 4;
		p[0] = (byte) reportId;
		p[1] = (byte) ECHO;
		p[4] = (byte) len;
		p[5] = (byte) (len >> 8);
		p[6] = (byte) cmd;
		p[7] = (byte) index;
		System.arraycopy(data, 0, p, HEADER, data.length);
		int sum = checksum(p, HEADER + data.length);
		p[2] = (byte) sum;
		p[3] = (byte) (sum >> 8);
		return p;
	}

	public static int checksum(byte[] p, int length) {
		int sum = 0;
		for (int i = 0; i < length; i++) {
			if (i == 2 || i == 3) continue;
			sum += (i & 1) == 0 ? p[i] & 0xFF : (p[i] & 0xFF) << 8;
		}
		return sum & 0xFFFF;
	}

	public static boolean isReplyTo(byte[] p, int n, int reportId, int cmd, int index) {
		return n >= HEADER && (p[0] & 0xFF) == reportId && (p[1] & 0xFF) == ECHO
				&& (p[6] & 0xFF) == cmd && (p[7] & 0xFF) == index;
	}

	/** Length of the data part, or -1 when the packet is damaged. */
	public static int dataLength(byte[] p, int n) {
		int len = (p[4] & 0xFF | (p[5] & 0x03) << 8) - 4;
		if (len < 0 || HEADER + len > n) return -1;
		int stored = p[2] & 0xFF | (p[3] & 0xFF) << 8;
		return stored == checksum(p, n) || stored == checksum(p, HEADER + len) ? len : -1;
	}

	public static int status(byte[] p) {
		return (p[5] & 0xFF) >> 2;
	}

	public static int u16(byte[] p, int at) {
		return p[at] & 0xFF | (p[at + 1] & 0xFF) << 8;
	}
}

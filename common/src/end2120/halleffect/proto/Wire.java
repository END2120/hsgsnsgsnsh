package end2120.halleffect.proto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The text protocol between the mod and the Android bridge app, one message per line over 127.0.0.1.
 *
 * <pre>
 * mod -> bridge  HELLO 1 &lt;client id&gt; &lt;name&gt;    ACTIVE 0|1    WATCH ch,ch,...
 * bridge -> mod  WAIT | OK | DENY                 approval by the user, once per client id
 *                DEV &lt;channels&gt; &lt;grabbed 0|1&gt; &lt;name&gt;    NODEV &lt;reason&gt;
 *                STROKE um,um,...                 MAP usage,usage,...
 *                F ch=um;ch=um                    changes only
 *                P                                still alive
 * </pre>
 */
public final class Wire {
	public static final int PORT = 47320;
	public static final int VERSION = 1;
	/** Sensor noise below this is not sent. */
	public static final int NOISE_UM = 12;

	private Wire() {
	}

	/** The four digits both sides show, so the user can tell whose request it is. */
	public static String code(String clientId) {
		try {
			byte[] h = MessageDigest.getInstance("SHA-256").digest(clientId.getBytes(StandardCharsets.UTF_8));
			return String.format("%04d", ((h[0] & 0xFF) << 16 | (h[1] & 0xFF) << 8 | h[2] & 0xFF) % 10000);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public static boolean isClientId(String s) {
		return s.matches("[0-9a-f]{32}");
	}

	public static String join(int[] values) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < values.length; i++) b.append(i == 0 ? "" : ",").append(values[i]);
		return b.toString();
	}

	public static int[] split(String s) {
		if (s.trim().isEmpty()) return new int[0];
		String[] parts = s.trim().split(",");
		int[] out = new int[Math.min(parts.length, 256)];
		for (int i = 0; i < out.length; i++) out[i] = Integer.parseInt(parts[i]);
		return out;
	}

	/** Writes what changed since the last frame into sent. Null when nothing did. */
	public static String frame(int[] now, int[] sent) {
		StringBuilder b = null;
		for (int i = 0; i < now.length; i++) {
			int d = Math.abs(now[i] - sent[i]);
			if (d < NOISE_UM && !(now[i] == 0 && sent[i] != 0)) continue;
			b = b == null ? new StringBuilder("F ") : b.append(';');
			b.append(i).append('=').append(now[i]);
			sent[i] = now[i];
		}
		return b == null ? null : b.toString();
	}

	/** Applies a frame line to values. */
	public static void apply(String line, int[] values) {
		int channel = 0;
		int number = 0;
		for (int i = 2; i <= line.length(); i++) {
			char c = i < line.length() ? line.charAt(i) : ';';
			if (c == '=') {
				channel = number;
				number = 0;
			} else if (c == ';') {
				if (channel < values.length) values[channel] = number;
				number = 0;
			} else if (c >= '0' && c <= '9') {
				number = Math.min(number * 10 + c - '0', 100000);
			}
		}
	}
}

package end2120.halleffect.proto;

import java.io.Closeable;
import java.io.IOException;
import java.util.Arrays;

/** Reads live key travel from a keyboard with SayoDevice firmware. Sends read requests only. */
public final class SayoKeyboard implements Closeable {
	public static final int PULSAR_VENDOR = 0x3710;
	public static final int SAYO_VENDOR = 0x8089;
	public static final int DEFAULT_STROKE_UM = 4000;
	private static final int[] PULSAR_PRODUCTS = {0x2404, 0x2502, 0x2504, 0x2506, 0x2507, 0xF003};
	private static final int MAX_KEYS = 160;
	private static final int REPLY_TIMEOUT_MS = 60;
	private static final int OTHERS_PER_POLL = 8;

	private final HidIo io;
	private final int reportId;
	private final byte[] buffer = new byte[2048];
	private final byte[] hallRequest;
	private int channels;
	private boolean perKey;
	private int[] strokes = {};
	private int[] keymap = {};
	private int[] watched = {};
	private int lastStatus;
	private int next;

	private SayoKeyboard(HidIo io, int reportId) {
		this.io = io;
		this.reportId = reportId;
		this.hallRequest = SayoProtocol.request(reportId, SayoProtocol.CMD_HALL, SayoProtocol.HALL_TRAVEL_UM, (byte) 0);
	}

	/** Is this one of the devices that speak the protocol? Pulsar also sells keyboards that do not. */
	public static boolean isSupported(int vendor, int product) {
		if (vendor == SAYO_VENDOR) return true;
		return vendor == PULSAR_VENDOR && Arrays.stream(PULSAR_PRODUCTS).anyMatch(p -> p == product);
	}

	public static String modelName(int vendor, int product, String reported) {
		if (vendor == PULSAR_VENDOR) {
			if (product == 0x2502 || product == 0x2504) return "Pulsar PCMK 3 HE TKL";
			if (product == 0x2404) return "Pulsar PCMK 3 HE 60";
		}
		return reported == null || reported.trim().isEmpty() ? String.format("HE Keyboard %04X:%04X", vendor, product) : reported.trim();
	}

	/** Looks for an output report id in a HID report descriptor: the fast one if present, else the slow one, else 0. */
	public static int findReportId(byte[] descriptor) {
		boolean fast = false;
		boolean slow = false;
		int id = 0;
		for (int i = 0; i < descriptor.length; ) {
			int item = descriptor[i] & 0xFF;
			if (item == 0xFE) {
				i += 3 + (i + 1 < descriptor.length ? descriptor[i + 1] & 0xFF : 0);
				continue;
			}
			int size = (item & 3) == 3 ? 4 : item & 3;
			if ((item & 0xFC) == 0x84 && i + 1 < descriptor.length) id = descriptor[i + 1] & 0xFF;
			if ((item & 0xFC) == 0x90) {
				fast |= id == SayoProtocol.REPORT_FAST;
				slow |= id == SayoProtocol.REPORT_SLOW;
			}
			i += 1 + size;
		}
		return fast ? SayoProtocol.REPORT_FAST : slow ? SayoProtocol.REPORT_SLOW : 0;
	}

	/** Talks to the keyboard and learns its size, switch strokes and key layout. The caller keeps io on failure. */
	public static SayoKeyboard open(HidIo io, int reportId) throws IOException {
		SayoKeyboard kb = new SayoKeyboard(io, reportId);
		byte[] travel = kb.retry(SayoProtocol.CMD_HALL, SayoProtocol.HALL_TRAVEL_UM, (byte) 0);
		if (travel != null && travel.length >= 2) {
			kb.channels = Math.min(travel.length / 2, MAX_KEYS);
		} else {
			kb.perKey = true;
			while (kb.channels < MAX_KEYS && kb.retry(SayoProtocol.CMD_ANALOG_KEY, kb.channels) != null) kb.channels++;
		}
		if (kb.channels == 0) throw new IOException("the keyboard did not answer");
		kb.readRecords();
		return kb;
	}

	/** The same keyboard through a new channel, without asking for its layout again. */
	public SayoKeyboard moveTo(HidIo other) {
		SayoKeyboard kb = new SayoKeyboard(other, reportId);
		kb.channels = channels;
		kb.perKey = perKey;
		kb.strokes = strokes;
		kb.keymap = keymap;
		kb.watched = watched;
		return kb;
	}

	private void readRecords() throws IOException {
		strokes = new int[channels];
		byte[][] records = new byte[channels][];
		boolean strokeKnown = true;
		boolean keysKnown = true;
		for (int i = 0; i < channels; i++) {
			strokes[i] = DEFAULT_STROKE_UM;
			if (strokeKnown) {
				byte[] analog = retry(SayoProtocol.CMD_ANALOG_KEY, i);
				if (analog != null && analog.length > 8) {
					int um = (analog[8] & 0xFF) * 50;
					if (um >= 1000 && um <= 6000) strokes[i] = um;
				} else if (i == 0) {
					strokeKnown = false;
				}
			}
			if (keysKnown) {
				records[i] = retry(SayoProtocol.CMD_KEY_INFO, i);
				if (records[i] == null && i == 0) keysKnown = false;
			}
		}
		keymap = Keymap.decode(records);
	}

	/** Without the all-keys command each key costs one request: these are read every time, the others in turn. */
	public void watch(int[] channelsToRead) {
		watched = channelsToRead.clone();
	}

	/** Fills out with the travel of every key in micrometres. Returns false when the keyboard stayed silent. */
	public boolean poll(int[] out) throws IOException {
		if (perKey) {
			boolean any = false;
			for (int channel : watched) any |= pollOne(channel, out);
			for (int i = 0; i < OTHERS_PER_POLL; i++) {
				any |= pollOne(next, out);
				next = (next + 1) % channels;
			}
			return any;
		}
		byte[] d = ask(hallRequest, SayoProtocol.CMD_HALL, SayoProtocol.HALL_TRAVEL_UM);
		if (d == null) return false;
		int n = Math.min(out.length, d.length / 2);
		for (int i = 0; i < n; i++) out[i] = SayoProtocol.u16(d, i * 2);
		return true;
	}

	private boolean pollOne(int channel, int[] out) throws IOException {
		if (channel < 0 || channel >= channels) return false;
		byte[] d = ask(SayoProtocol.request(reportId, SayoProtocol.CMD_ANALOG_KEY, channel), SayoProtocol.CMD_ANALOG_KEY, channel);
		if (d == null || d.length < 4) return false;
		out[channel] = SayoProtocol.u16(d, 2);
		return true;
	}

	private byte[] retry(int cmd, int index, byte... data) throws IOException {
		byte[] request = SayoProtocol.request(reportId, cmd, index, data);
		for (int i = 0; i < 4; i++) {
			byte[] d = ask(request, cmd, index);
			if (d != null) return d;
			if (lastStatus > SayoProtocol.STATUS_MORE) return null;
		}
		return null;
	}

	/** Null on timeout, damage, or an error status (left in lastStatus). Other programs' reports are skipped. */
	private byte[] ask(byte[] request, int cmd, int index) throws IOException {
		io.write(request);
		lastStatus = 0;
		byte[] all = null;
		long deadline = System.nanoTime() + REPLY_TIMEOUT_MS * 1_000_000L;
		while (true) {
			int left = (int) ((deadline - System.nanoTime()) / 1_000_000L);
			if (left <= 0) return null;
			int n = io.read(buffer, left);
			if (!SayoProtocol.isReplyTo(buffer, n, reportId, cmd, index)) continue;
			int len = SayoProtocol.dataLength(buffer, n);
			if (len < 0) return null;
			int status = SayoProtocol.status(buffer);
			if (status > SayoProtocol.STATUS_MORE) {
				lastStatus = status;
				return null;
			}
			int before = all == null ? 0 : all.length;
			all = all == null ? new byte[len] : Arrays.copyOf(all, before + len);
			System.arraycopy(buffer, SayoProtocol.HEADER, all, before, len);
			if (status == SayoProtocol.STATUS_OK) return all;
		}
	}

	public int channels() {
		return channels;
	}

	public int[] strokes() {
		return strokes.clone();
	}

	/** HID usage of each channel, 0 where unknown. */
	public int[] keymap() {
		return keymap.clone();
	}

	@Override
	public void close() throws IOException {
		io.close();
	}
}

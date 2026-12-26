package end2120.halleffect.input;

import end2120.halleffect.HallEffect;
import end2120.halleffect.source.AnalogSource;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Holds the latest values and knows which sensor belongs to which key. */
public final class AnalogHub {
	public static final AnalogHub INSTANCE = new AnalogHub();

	public enum Status { SEARCHING, NO_KEYBOARD, NO_BRIDGE, WAITING_FOR_APPROVAL, DENIED, NO_ACCESS, CONNECTED }

	private static final int KEYS = 256;
	private static final long STALE_NANOS = 400_000_000L;
	private static final int PRESSED_UM = 100;
	private static final long FRESH_NANOS = 200_000_000L;

	/** Everything about one connected keyboard; replaced as a whole so readers never see a mix. */
	private record Device(String name, int[] strokes, int[] reported, int[] channelOf, boolean grabbed) {
	}

	private Config config;
	private volatile Status status = Status.SEARCHING;
	private volatile String detail = "";
	private volatile Device device;
	private volatile int[] travel = {};
	private volatile long updatedAt;
	private volatile boolean wanted;
	private final long[] lastActive = new long[KEYS];
	/** When each sensor was last pushed down. */
	private final long[] pushedAt = new long[KEYS];
	/** Keys whose sensor was seen to be the right one. */
	private final boolean[] confirmed = new boolean[KEYS];
	private int guessKey;
	private int guessChannel = -1;
	private final Set<String> keepers = ConcurrentHashMap.newKeySet();
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
	private AnalogSource source;

	private AnalogHub() {
	}

	public void start(Config config, AnalogSource source) {
		this.config = config;
		this.source = source;
		source.start(this);
	}

	public void stop() {
		if (source != null) source.stop();
	}

	public Config config() {
		return config;
	}

	// ---- called by the source's thread

	public void setStatus(Status status, String detail) {
		if (this.status != status) HallEffect.LOG.info("Analog input: {} {}", status, detail);
		this.status = status;
		this.detail = detail;
		if (status != Status.CONNECTED) device = null;
	}

	/** keymap: HID usage per channel, 0 where unknown. grabbed: normal key events do not reach the game. */
	public void connected(String name, int[] strokes, int[] keymap, boolean grabbed) {
		int[] channelOf = new int[KEYS];
		Arrays.fill(channelOf, -1);
		for (int i = 0; i < keymap.length; i++) if (keymap[i] > 0 && keymap[i] < KEYS) channelOf[keymap[i]] = i;
		Map<Integer, Integer> learned = config.learned.get(learnKey(name, strokes.length));
		if (learned != null) {
			learned.forEach((key, channel) -> {
				if (key > 0 && key < KEYS && channel >= 0 && channel < strokes.length) assign(channelOf, key, channel);
			});
		}
		Arrays.fill(confirmed, false);
		travel = new int[strokes.length];
		updatedAt = 0;
		device = new Device(name, strokes.clone(), keymap.clone(), channelOf, grabbed);
		setStatus(Status.CONNECTED, name);
		source.watch(watchList());
	}

	public void update(int[] values) {
		long now = System.nanoTime();
		int[] before = travel;
		for (int i = 0; i < values.length && i < KEYS; i++) {
			if (values[i] >= PRESSED_UM && (i >= before.length || before[i] < PRESSED_UM)) pushedAt[i] = now;
		}
		travel = values.clone();
		updatedAt = now;
		for (Runnable r : listeners) {
			try {
				r.run();
			} catch (RuntimeException e) {
				HallEffect.LOG.error("A listener failed and was removed", e);
				listeners.remove(r);
			}
		}
	}

	/** Should the source be reading at all? It pauses while menus are open. */
	public boolean isWanted() {
		return wanted || !keepers.isEmpty();
	}

	// ---- state

	public Status status() {
		return status;
	}

	public String detail() {
		return detail;
	}

	public String deviceName() {
		Device d = device;
		return d == null ? "" : d.name;
	}

	public boolean isGrabbed() {
		Device d = device;
		return d != null && d.grabbed;
	}

	/** Connected, and values keep coming. */
	public boolean isLive() {
		return device != null && System.nanoTime() - updatedAt < STALE_NANOS;
	}

	public int mappedKeys() {
		Device d = device;
		return d == null ? 0 : (int) Arrays.stream(d.channelOf).filter(c -> c >= 0).count();
	}

	private int channel(int key) {
		Device d = device;
		return d == null || key < 0 || key >= KEYS ? -1 : d.channelOf[key];
	}

	public boolean hasKey(int key) {
		return channel(key) >= 0;
	}

	public int travelUm(int key) {
		int c = channel(key);
		int[] t = travel;
		return c < 0 || c >= t.length || !isLive() ? 0 : t[c];
	}

	public int strokeUm(int key) {
		if (config.strokeUm != 0) return config.strokeUm;
		Device d = device;
		int c = channel(key);
		return d == null || c < 0 || c >= d.strokes.length ? 4000 : d.strokes[c];
	}

	public float depth(int key) {
		return Math.min(1f, travelUm(key) / (float) strokeUm(key));
	}

	/** Has the sensor of this key moved within the last moments? */
	public boolean movedRecently(int key, long nanos) {
		return key >= 0 && key < KEYS && System.nanoTime() - lastActive[key] < nanos;
	}

	// ---- client thread

	/** Once per client tick. */
	public void tick(boolean wanted) {
		if (this.wanted != wanted) {
			this.wanted = wanted;
			source.wake();
		}
		long now = System.nanoTime();
		for (int key = 0; key < KEYS; key++) if (travelUm(key) > 100) lastActive[key] = now;
	}

	public void keepReading(String owner, boolean keep) {
		if (keep ? keepers.add(owner) : keepers.remove(owner)) if (source != null) source.wake();
	}

	public void addListener(Runnable r) {
		listeners.add(r);
	}

	public void removeListener(Runnable r) {
		listeners.remove(r);
	}

	/**
	 * A key was really pressed. If its sensor is not down but exactly one other was just pushed, twice in a row, the
	 * layout is wrong (or unknown) for this key: remember the right one. Keys that proved right are never touched,
	 * so touch buttons and other keyboards cannot confuse it.
	 */
	public void onKeyPressed(int key) {
		Device d = device;
		if (d == null || key <= 0 || key >= KEYS || !isLive()) return;
		int[] t = travel;
		int mine = d.channelOf[key];
		if (mine >= 0 && mine < t.length && t[mine] >= PRESSED_UM) {
			confirmed[key] = true;
			return;
		}
		if (confirmed[key]) return;
		int down = -1;
		for (int i = 0; i < t.length && i < KEYS; i++) {
			if (t[i] < PRESSED_UM || System.nanoTime() - pushedAt[i] > FRESH_NANOS) continue;
			if (down >= 0) return;
			down = i;
		}
		if (down < 0) return;
		for (int k = 0; k < KEYS; k++) if (confirmed[k] && d.channelOf[k] == down) return;
		if (guessKey != key || guessChannel != down) {
			guessKey = key;
			guessChannel = down;
			return;
		}
		int[] next = d.channelOf.clone();
		assign(next, key, down);
		device = new Device(d.name, d.strokes, d.reported, next, d.grabbed);
		config.learned.computeIfAbsent(learnKey(d.name, d.strokes.length), k -> new LinkedHashMap<>()).put(key, down);
		config.save();
		source.watch(watchList());
		HallEffect.LOG.info("Learnt that key {} is sensor {}", key, down);
	}

	public void forgetLearned() {
		Device d = device;
		config.learned.clear();
		config.save();
		if (d != null) connected(d.name, d.strokes, d.reported, d.grabbed);
	}

	private static void assign(int[] channelOf, int key, int channel) {
		for (int i = 0; i < channelOf.length; i++) if (channelOf[i] == channel) channelOf[i] = -1;
		channelOf[key] = channel;
	}

	private static String learnKey(String name, int channels) {
		return name + "/" + channels;
	}

	private int[] watchList() {
		Device d = device;
		return d == null ? new int[0] : Arrays.stream(AnalogMovement.usedKeys()).map(k -> d.channelOf[k]).filter(c -> c >= 0).distinct().toArray();
	}
}

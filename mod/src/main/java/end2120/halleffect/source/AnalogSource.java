package end2120.halleffect.source;

import end2120.halleffect.input.AnalogHub;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Something that delivers key travel to the hub from its own thread. */
public abstract class AnalogSource {
	protected AnalogHub hub;
	protected volatile boolean running = true;
	private final Object lock = new Object();
	private Thread thread;

	/** USB directly on a computer, the bridge app on Android. */
	public static AnalogSource forThisDevice() {
		String forced = System.getProperty("hall_effect.source", "");
		boolean bridge = forced.isEmpty() ? isAndroid() : forced.equals("bridge");
		return bridge ? new BridgeSource() : new SdlSource();
	}

	public static boolean isAndroid() {
		return System.getProperty("os.version", "").startsWith("Android") || System.getenv("POJAV_NATIVEDIR") != null
				|| Files.exists(Path.of("/system/build.prop"));
	}

	public final void start(AnalogHub hub) {
		this.hub = hub;
		thread = new Thread(this::loop, "Hall Effect");
		thread.setDaemon(true);
		thread.start();
	}

	public void stop() {
		running = false;
		wake();
	}

	/** The hub's isWanted() changed. */
	public void wake() {
		synchronized (lock) {
			lock.notifyAll();
		}
	}

	protected final void pause(long ms) {
		synchronized (lock) {
			try {
				if (running) lock.wait(ms);
			} catch (InterruptedException e) {
				running = false;
			}
		}
	}

	/** Sensors in use, for keyboards that answer one key at a time. */
	public abstract void watch(int[] channels);

	protected abstract void loop();

	protected static boolean isDevelopment() {
		return FabricLoader.getInstance().isDevelopmentEnvironment();
	}
}

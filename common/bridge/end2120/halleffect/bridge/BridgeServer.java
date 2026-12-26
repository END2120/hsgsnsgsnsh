package end2120.halleffect.bridge;

import end2120.halleffect.proto.SayoKeyboard;
import end2120.halleffect.proto.Wire;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Reads the keyboard and hands the values to approved clients on this device. Listens on 127.0.0.1 only.
 * How deep keys are pressed gives away what is typed, so nobody gets anything before the user agrees.
 */
public final class BridgeServer {
	public enum State { WAITING, NO_KEYBOARD, NO_ACCESS, READY, PLAYING }

	public enum Verdict { ALLOW, ASK, DENY }

	public interface Host {
		Verdict check(String clientId);

		/** Ask the user, then call {@link #answer}. */
		void ask(String clientId, String code);

		void onState(State state, String keyboard, int clients);
	}

	private static final int POLL_MS = 4;
	private static final int MAX_CLIENTS = 8;

	private final KeyboardProvider provider;
	private final Host host;
	private final ServerSocket socket = new ServerSocket();
	private final List<Client> clients = new CopyOnWriteArrayList<>();
	private final Object signal = new Object();
	private volatile boolean running = true;
	private volatile boolean preview;
	private volatile int[] latest = {};
	private volatile int[] keymap = {};
	private volatile int[] strokes = {};
	private volatile int[] watched = {};

	private SayoKeyboard keyboard;
	private boolean linked;
	private String name = "";
	private boolean grabbed;
	private State state;
	private int stateClients = -1;

	public BridgeServer(int port, KeyboardProvider provider, Host host) throws IOException {
		this.provider = provider;
		this.host = host;
		socket.setReuseAddress(true);
		socket.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 4);
	}

	public int port() {
		return socket.getLocalPort();
	}

	public void start() {
		Thread accept = new Thread(this::accept, "bridge-accept");
		accept.setDaemon(true);
		accept.start();
		Thread read = new Thread(this::readLoop, "bridge-keyboard");
		read.setDaemon(true);
		read.setPriority(Thread.MAX_PRIORITY);
		read.start();
	}

	public void stop() {
		running = false;
		try {
			socket.close();
		} catch (IOException ignored) {
			// Going away anyway.
		}
		for (Client c : clients) c.close();
		wake();
	}

	/** Keep reading for the app's own display, without any client. */
	public void setPreview(boolean on) {
		preview = on;
		wake();
	}

	/** Travel of a key in micrometres and the length of its switch, for the display. */
	public int[] travelOf(int usage) {
		int[] map = keymap;
		int[] now = latest;
		for (int i = 0; i < map.length && i < now.length; i++) if (map[i] == usage) return new int[] {now[i], strokes[i]};
		return new int[] {0, SayoKeyboard.DEFAULT_STROKE_UM};
	}

	public void answer(String clientId, boolean allow) {
		for (Client c : clients) if (clientId.equals(c.id) && !c.approved) c.decide(allow);
	}

	/** Drops a client whose permission was withdrawn. */
	public void revoke(String clientId) {
		for (Client c : clients) if (clientId.equals(c.id)) c.close();
	}

	private void wake() {
		synchronized (signal) {
			signal.notifyAll();
		}
	}

	private void rest(long ms) throws InterruptedException {
		if (ms <= 0) return;
		synchronized (signal) {
			if (running) signal.wait(ms);
		}
	}

	private void accept() {
		while (running) {
			try {
				Socket s = socket.accept();
				if (clients.size() >= MAX_CLIENTS) {
					s.close();
					continue;
				}
				Client c = new Client(s);
				clients.add(c);
				Thread t = new Thread(c, "bridge-client");
				t.setDaemon(true);
				t.start();
			} catch (IOException e) {
				if (running) try {
					Thread.sleep(200);
				} catch (InterruptedException i) {
					return;
				}
			}
		}
	}

	// ---- keyboard thread

	private void readLoop() {
		int[] values = {};
		int silent = 0;
		try {
			while (running) {
				boolean anyone = preview;
				boolean active = preview;
				int count = 0;
				for (Client c : clients) {
					if (!c.approved) continue;
					count++;
					anyone = true;
					active |= c.active;
				}
				if (!anyone) {
					forget();
					report(State.WAITING, count);
					rest(5000);
					continue;
				}
				try {
					if (!linked && (active || keyboard == null)) {
						if (!link()) {
							report(State.NO_KEYBOARD, count);
							tell("NODEV none");
							rest(1500);
							continue;
						}
						values = new int[keyboard.channels()];
						silent = 0;
					}
					for (Client c : clients) if (c.approved && !c.announced) c.announce();
					if (!active) {
						// Give the keyboard back to the system while nobody is playing.
						if (grabbed) unlink();
						report(State.READY, count);
						tell("P");
						rest(1000);
						continue;
					}
					report(State.PLAYING, count);
					long start = System.nanoTime();
					keyboard.watch(watched);
					if (keyboard.poll(values)) {
						silent = 0;
						latest = values.clone();
						for (Client c : clients) if (c.approved && c.active) c.frame(values);
					} else if (++silent > 20) {
						throw new IOException("silent");
					}
					rest(POLL_MS - (System.nanoTime() - start) / 1_000_000L);
				} catch (KeyboardProvider.AccessException e) {
					forget();
					report(State.NO_ACCESS, count);
					tell("NODEV access");
					rest(3000);
				} catch (IOException e) {
					forget();
					report(State.NO_KEYBOARD, count);
					tell("NODEV none");
					rest(1500);
				}
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} finally {
			forget();
		}
	}

	private boolean link() throws IOException {
		KeyboardProvider.Link l = provider.open();
		if (l == null) {
			forget();
			return false;
		}
		try {
			if (keyboard != null && l.name.equals(name)) {
				keyboard = keyboard.moveTo(l.io);
			} else {
				keyboard = SayoKeyboard.open(l.io, l.reportId);
				name = l.name;
				grabbed = l.grabbed;
				strokes = keyboard.strokes();
				keymap = keyboard.keymap();
				for (Client c : clients) c.announced = false;
			}
		} catch (IOException e) {
			l.io.close();
			throw e;
		}
		linked = true;
		return true;
	}

	private void unlink() {
		if (!linked) return;
		linked = false;
		latest = new int[0];
		try {
			keyboard.close();
		} catch (IOException ignored) {
			// It is closed either way.
		}
	}

	private void forget() {
		unlink();
		keyboard = null;
		name = "";
		keymap = new int[0];
	}

	private void tell(String line) {
		for (Client c : clients) if (c.approved) c.send(line);
	}

	private void report(State now, int count) {
		if (now == state && count == stateClients) return;
		state = now;
		stateClients = count;
		host.onState(now, name, count);
	}

	// ---- clients

	private final class Client implements Runnable {
		private final Socket socket;
		private final OutputStream out;
		private volatile String id;
		private volatile boolean approved;
		private volatile boolean active;
		private volatile boolean announced;
		/** Survives read timeouts in the middle of a line. */
		private final StringBuilder partial = new StringBuilder();
		private int[] sent = {};
		private long sentAt;

		Client(Socket socket) throws IOException {
			this.socket = socket;
			socket.setTcpNoDelay(true);
			this.out = socket.getOutputStream();
		}

		@Override
		public void run() {
			try {
				socket.setSoTimeout(5000);
				BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8), 2048);
				String[] hello = line(in).split(" ", 4);
				if (hello.length < 3 || !hello[0].equals("HELLO") || !Wire.isClientId(hello[2])) return;
				id = hello[2];
				switch (host.check(id)) {
					case ALLOW:
						decide(true);
						break;
					case DENY:
						decide(false);
						return;
					default:
						send("WAIT");
						host.ask(id, Wire.code(id));
				}
				socket.setSoTimeout(1000);
				while (running && !socket.isClosed()) {
					String line;
					try {
						line = line(in);
					} catch (java.net.SocketTimeoutException e) {
						if (!approved) send("WAIT");
						continue;
					}
					if (line.startsWith("ACTIVE ")) {
						active = line.endsWith("1");
						wake();
					} else if (line.startsWith("WATCH ")) {
						watched = Wire.split(line.substring(6));
					}
				}
			} catch (IOException | RuntimeException e) {
				// Gone, or talking nonsense. Either way it is out.
			} finally {
				close();
			}
		}

		private String line(BufferedReader in) throws IOException {
			while (true) {
				int c = in.read();
				if (c < 0) throw new IOException("closed");
				if (c == '\n') {
					String line = partial.toString();
					partial.setLength(0);
					return line;
				}
				if (partial.length() > 2048) throw new IOException("too long");
				partial.append((char) c);
			}
		}

		void decide(boolean allow) {
			send(allow ? "OK" : "DENY");
			if (!allow) {
				try {
					// Closing at once could throw the answer away.
					socket.shutdownOutput();
					Thread.sleep(200);
				} catch (IOException e) {
					// Gone already.
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				close();
				return;
			}
			approved = true;
			wake();
		}

		void announce() {
			sent = new int[keyboard.channels()];
			send("DEV " + sent.length + " " + (grabbed ? 1 : 0) + " " + name);
			send("STROKE " + Wire.join(strokes));
			send("MAP " + Wire.join(keymap));
			announced = true;
		}

		void frame(int[] values) {
			String f = Wire.frame(values, sent);
			long now = System.nanoTime();
			if (f == null && now - sentAt < 100_000_000L) return;
			sentAt = now;
			send(f == null ? "P" : f);
		}

		synchronized void send(String line) {
			try {
				out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
			} catch (IOException e) {
				close();
			}
		}

		void close() {
			clients.remove(this);
			try {
				socket.close();
			} catch (IOException ignored) {
				// Nothing left to do.
			}
			wake();
		}
	}
}

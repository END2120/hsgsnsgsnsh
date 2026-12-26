package end2120.halleffect.proto;

import end2120.halleffect.bridge.BridgeServer;
import end2120.halleffect.bridge.KeyboardProvider;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;

/** Runs the bridge against a fake keyboard over a real socket. */
public final class BridgeTest {
	private static final String ID = "0123456789abcdef0123456789abcdef";

	public static void main(String[] args) throws Exception {
		FakeKeyboard fake = new FakeKeyboard(0x22);
		boolean[] plugged = {true};
		AtomicInteger opened = new AtomicInteger();
		AtomicInteger closed = new AtomicInteger();
		KeyboardProvider provider = () -> {
			if (!plugged[0]) return null;
			opened.incrementAndGet();
			HidIo io = new HidIo() {
				public void write(byte[] r) throws IOException {
					if (!plugged[0]) throw new IOException("gone");
					fake.write(r);
				}

				public int read(byte[] b, int t) {
					return fake.read(b, t);
				}

				public void close() {
					closed.incrementAndGet();
				}
			};
			return new KeyboardProvider.Link(io, 0x22, "Fake", true);
		};
		String[] asked = new String[1];
		BridgeServer[] server = new BridgeServer[1];
		server[0] = new BridgeServer(0, provider, new BridgeServer.Host() {
			public BridgeServer.Verdict check(String id) {
				return id.startsWith("f") ? BridgeServer.Verdict.DENY : BridgeServer.Verdict.ASK;
			}

			public void ask(String id, String code) {
				asked[0] = code;
			}

			public void onState(BridgeServer.State s, String k, int c) {
			}
		});
		server[0].start();
		int port = server[0].port();
		expect(server[0].port() > 0, "listens");

		try (Socket s = connect(port); BufferedReader in = reader(s)) {
			say(s, "HELLO 1 " + ID.replace('0', 'f') + " Evil");
			expect(until(in, "DENY") != null, "denied client is told");
			expect(in.readLine() == null, "and dropped");
		}
		try (Socket s = connect(port); BufferedReader in = reader(s)) {
			say(s, "GET / HTTP/1.1");
			expect(in.readLine() == null, "nonsense is dropped");
		}
		try (Socket s = connect(port); BufferedReader in = reader(s)) {
			say(s, "HELLO 1 " + ID + " Test");
			say(s, "ACTIVE 1");
			fake.press(0x1A, 2000);
			expect("WAIT".equals(in.readLine()), "has to wait");
			long end = System.nanoTime() + 1_500_000_000L;
			while (System.nanoTime() < end) expect("WAIT".equals(in.readLine()), "nothing leaks before approval");
			expect(opened.get() == 0, "the keyboard is untouched before approval");
			expect(Wire.code(ID).equals(asked[0]), "the user sees the same code");
			server[0].answer(ID, true);
			expect("DEV 87 1 Fake".equals(until(in, "DEV")), "keyboard is announced");
			expect(Wire.split(until(in, "STROKE").substring(7)).length == 87, "strokes");
			expect(java.util.Arrays.equals(Wire.split(until(in, "MAP").substring(4)), FakeKeyboard.TKL), "map");
			int w = FakeKeyboard.channelOf(0x1A);
			int[] v = new int[87];
			Wire.apply(until(in, "F "), v);
			expect(v[w] == 2000, "travel arrives: " + v[w]);
			long t0 = System.nanoTime();
			fake.press(0x1A, 3000);
			while (v[w] != 3000) Wire.apply(until(in, "F "), v);
			long ms = (System.nanoTime() - t0) / 1_000_000;
			expect(ms < 60, "latency " + ms + " ms");
			expect(until(in, "P") != null, "stays alive while held still");

			say(s, "ACTIVE 0");
			waitFor(() -> closed.get() == 1, "keyboard is released in menus");
			int before = fake.writes;
			say(s, "ACTIVE 1");
			fake.press(0x1A, 500);
			while (v[w] != 500) Wire.apply(until(in, "F "), v);
			expect(fake.writes - before < 40, "resuming does not read the layout again");

			plugged[0] = false;
			expect("NODEV none".equals(until(in, "NODEV")), "unplugging is noticed");
			plugged[0] = true;
			expect(until(in, "DEV") != null, "and plugging in again");
			while (v[w] != 0 && v[w] != 500) Wire.apply(until(in, "F "), v);
		}
		server[0].stop();
		waitFor(() -> opened.get() == closed.get(), "nothing stays open");
		System.out.println("bridge: passed");
	}

	private static Socket connect(int port) throws IOException {
		Socket s = new Socket(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port);
		s.setSoTimeout(8000);
		return s;
	}

	private static BufferedReader reader(Socket s) throws IOException {
		return new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
	}

	private static void say(Socket s, String line) throws IOException {
		s.getOutputStream().write((line + "\n").getBytes("UTF-8"));
	}

	private static String until(BufferedReader in, String start) throws IOException {
		String line;
		while ((line = in.readLine()) != null) if (line.startsWith(start)) return line;
		throw new AssertionError("closed while waiting for " + start);
	}

	private static void waitFor(java.util.function.BooleanSupplier ok, String what) throws InterruptedException {
		for (int i = 0; i < 300 && !ok.getAsBoolean(); i++) Thread.sleep(10);
		expect(ok.getAsBoolean(), what);
	}

	private static void expect(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}

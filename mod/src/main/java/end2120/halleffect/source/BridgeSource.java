package end2120.halleffect.source;

import end2120.halleffect.input.AnalogHub.Status;
import end2120.halleffect.proto.Wire;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Receives key travel from the Hall Effect Bridge app on the same Android device. */
final class BridgeSource extends AnalogSource {
	private static final int RETRY_MS = 2000;
	private volatile OutputStream out;
	private volatile int[] watched = {};

	@Override
	public void watch(int[] channels) {
		watched = channels;
		send("WATCH " + Wire.join(channels));
	}

	@Override
	public void wake() {
		super.wake();
		send("ACTIVE " + (hub != null && hub.isWanted() ? 1 : 0));
	}

	/** Loopback writes of a few bytes do not block, so this is fine on the client thread. */
	private synchronized void send(String line) {
		OutputStream o = out;
		if (o == null) return;
		try {
			o.write((line + "\n").getBytes(StandardCharsets.UTF_8));
			o.flush();
		} catch (IOException e) {
			out = null;
		}
	}

	@Override
	protected void loop() {
		int port = Integer.getInteger("hall_effect.port", Wire.PORT);
		while (running) {
			Status after = Status.NO_BRIDGE;
			try (Socket socket = new Socket()) {
				socket.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 1000);
				socket.setTcpNoDelay(true);
				socket.setSoTimeout(4000);
				out = socket.getOutputStream();
				send("HELLO " + Wire.VERSION + " " + hub.config().clientId + " Minecraft");
				after = receive(new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8), 16384));
			} catch (IOException | RuntimeException e) {
				if (isDevelopment()) end2120.halleffect.HallEffect.LOG.info("Bridge: {}", e.toString());
			} finally {
				out = null;
			}
			hub.setStatus(after, "");
			pause(after == Status.DENIED ? RETRY_MS * 5 : RETRY_MS);
		}
	}

	private Status receive(BufferedReader in) throws IOException {
		int[] values = {};
		int[] strokes = {};
		String name = "";
		boolean grabbed = false;
		String line;
		while (running && (line = in.readLine()) != null) {
			if (line.startsWith("F ")) {
				Wire.apply(line, values);
				hub.update(values);
				continue;
			}
			if (line.equals("P")) {
				// No change is news too: the values are still current.
				if (values.length > 0 && hub.isWanted()) hub.update(values);
				continue;
			}
			String[] p = line.split(" ", 2);
			String rest = p.length > 1 ? p[1] : "";
			switch (p[0]) {
				case "WAIT" -> hub.setStatus(Status.WAITING_FOR_APPROVAL, Wire.code(hub.config().clientId));
				case "DENY" -> {
					return Status.DENIED;
				}
				case "OK" -> {
					hub.setStatus(Status.SEARCHING, "");
					wake();
				}
				case "NODEV" -> {
					values = new int[0];
					hub.setStatus(rest.equals("access") ? Status.NO_ACCESS : Status.NO_KEYBOARD, "");
				}
				case "DEV" -> {
					String[] d = rest.split(" ", 3);
					values = new int[Math.clamp(Integer.parseInt(d[0]), 0, 256)];
					grabbed = d[1].equals("1");
					name = d[2];
				}
				case "STROKE" -> strokes = Wire.split(rest);
				case "MAP" -> {
					if (strokes.length != values.length) throw new IOException("bad device description");
					hub.connected(name, strokes, Wire.split(rest), grabbed);
				}
				default -> {
				}
			}
		}
		return Status.NO_BRIDGE;
	}
}

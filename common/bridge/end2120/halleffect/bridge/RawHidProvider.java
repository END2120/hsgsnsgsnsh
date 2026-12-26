package end2120.halleffect.bridge;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Starts {@link RawHid} with whatever command makes it root here, and talks to it. */
public final class RawHidProvider implements KeyboardProvider {
	private final String[] command;
	/** Said by the helper when the kernel has no hidraw, or when root was refused. */
	public volatile boolean unavailable;

	public RawHidProvider(String... command) {
		this.command = command;
	}

	@Override
	public Link open() throws IOException {
		Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
		// Root managers can sit on a request; do not wait for ever.
		Thread guard = new Thread(() -> {
			try {
				Thread.sleep(15000);
				process.destroy();
			} catch (InterruptedException ignored) {
				// Answered in time.
			}
		}, "helper-guard");
		guard.setDaemon(true);
		guard.start();
		try {
			DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(process.getInputStream(), 8192));
			String state = in.readUTF();
			int report = in.readUnsignedShort();
			String name = in.readUTF();
			guard.interrupt();
			unavailable = state.equals("NOHIDRAW");
			if (state.equals("OK")) {
				DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(process.getOutputStream(), 2048));
				return new Link(new PipeIo(in, out, () -> stop(process)), report, name, false);
			}
			stop(process);
			if (state.equals("NONE")) return null;
			throw new AccessException(state);
		} catch (AccessException e) {
			throw e;
		} catch (IOException e) {
			guard.interrupt();
			stop(process);
			unavailable = true;
			throw new AccessException("root");
		}
	}

	private static void stop(Process process) {
		try {
			process.getOutputStream().close();
			if (!process.waitFor(300, TimeUnit.MILLISECONDS)) process.destroy();
		} catch (IOException e) {
			process.destroy();
		} catch (InterruptedException e) {
			process.destroy();
			Thread.currentThread().interrupt();
		}
	}
}

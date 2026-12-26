package end2120.halleffect.bridge;

import end2120.halleffect.proto.HidIo;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** HID reports through a pair of streams, each prefixed with its length. The other end is {@link RawHid}. */
public final class PipeIo implements HidIo {
	private static final byte[] END = {};
	private final DataInputStream in;
	private final DataOutputStream out;
	private final Runnable onClose;
	private final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(256);
	private volatile boolean closed;

	public PipeIo(DataInputStream in, DataOutputStream out, Runnable onClose) {
		this.in = in;
		this.out = out;
		this.onClose = onClose;
		Thread t = new Thread(this::pump, "hid-pipe");
		t.setDaemon(true);
		t.start();
	}

	private void pump() {
		try {
			while (!closed) {
				byte[] report = new byte[in.readUnsignedShort()];
				in.readFully(report);
				while (!queue.offer(report)) queue.poll();
			}
		} catch (IOException e) {
			while (!queue.offer(END)) queue.poll();
		}
	}

	@Override
	public void write(byte[] report) throws IOException {
		out.writeShort(report.length);
		out.write(report);
		out.flush();
	}

	@Override
	public int read(byte[] buffer, int timeoutMs) throws IOException {
		byte[] report;
		try {
			report = queue.poll(timeoutMs, TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted");
		}
		if (report == null) return 0;
		if (report == END) throw new IOException("keyboard unplugged");
		System.arraycopy(report, 0, buffer, 0, Math.min(report.length, buffer.length));
		return report.length;
	}

	@Override
	public void close() {
		closed = true;
		onClose.run();
	}
}

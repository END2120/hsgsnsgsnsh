package end2120.halleffect.proto;

import java.io.Closeable;
import java.io.IOException;

/** One opened HID interface. Reports always carry their report id in byte 0. */
public interface HidIo extends Closeable {
	void write(byte[] report) throws IOException;

	/** Reads one input report. Returns its length, or 0 when nothing arrived within the timeout. */
	int read(byte[] buffer, int timeoutMs) throws IOException;
}

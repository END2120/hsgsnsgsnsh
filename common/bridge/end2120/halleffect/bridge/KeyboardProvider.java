package end2120.halleffect.bridge;

import end2120.halleffect.proto.HidIo;

import java.io.IOException;

/** Finds the keyboard and opens a channel to it. */
public interface KeyboardProvider {
	final class Link {
		public final HidIo io;
		public final int reportId;
		public final String name;
		/** The system no longer receives this keyboard's keys while the link is open. */
		public final boolean grabbed;

		public Link(HidIo io, int reportId, String name, boolean grabbed) {
			this.io = io;
			this.reportId = reportId;
			this.name = name;
			this.grabbed = grabbed;
		}
	}

	/** The keyboard is there but may not be read. */
	final class AccessException extends IOException {
		private static final long serialVersionUID = 1L;

		public AccessException(String message) {
			super(message);
		}
	}

	/** Null when no keyboard is connected. */
	Link open() throws IOException;
}

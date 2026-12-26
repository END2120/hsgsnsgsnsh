package end2120.halleffect.bridge;

import end2120.halleffect.proto.SayoKeyboard;
import end2120.halleffect.proto.SayoProtocol;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.PrintStream;

/**
 * The part that runs as root: passes HID reports between /dev/hidraw* and stdin/stdout. The keyboard keeps working
 * normally, because hidraw only listens in.
 *
 * <p>Being root, it is kept narrow. It opens nothing but supported keyboards, forwards nothing but vendor reports
 * (never ordinary key strokes), and refuses every command that is not a known read.
 */
public final class RawHid {
	private RawHid() {
	}

	public static void main(String[] args) throws Exception {
		DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(java.io.FileDescriptor.out), 4096));
		// Stray prints must not get between the reports.
		System.setOut(new PrintStream(System.err));
		DataInputStream in = new DataInputStream(System.in);
		File[] nodes = new File("/sys/class/hidraw").listFiles();
		if (nodes == null) {
			hello(out, "NOHIDRAW", 0, "");
			return;
		}
		String problem = "NONE";
		for (File node : nodes) {
			String[] id = identify(node);
			if (id == null) continue;
			int vendor = Integer.parseInt(id[0], 16);
			int product = Integer.parseInt(id[1], 16);
			if (!SayoKeyboard.isSupported(vendor, product)) continue;
			int report = SayoKeyboard.findReportId(readAll(new File(node, "device/report_descriptor")));
			if (report == 0) continue;
			File dev = new File("/dev/" + node.getName());
			try (FileInputStream from = new FileInputStream(dev); FileOutputStream to = new FileOutputStream(dev)) {
				hello(out, "OK", report, SayoKeyboard.modelName(vendor, product, id[2]));
				pass(from, to, in, out);
				return;
			} catch (IOException e) {
				System.err.println(dev + ": " + e);
				problem = "ACCESS";
			}
		}
		hello(out, problem, 0, "");
	}

	private static void hello(DataOutputStream out, String state, int report, String name) throws IOException {
		out.writeUTF(state);
		out.writeShort(report);
		out.writeUTF(name);
		out.flush();
	}

	private static void pass(FileInputStream from, FileOutputStream to, DataInputStream in, DataOutputStream out) {
		Thread up = new Thread(() -> {
			byte[] buffer = new byte[4096];
			try {
				while (true) {
					int n = from.read(buffer);
					if (n < 0) break;
					int id = buffer[0] & 0xFF;
					if (n == 0 || id != SayoProtocol.REPORT_FAST && id != SayoProtocol.REPORT_SLOW) continue;
					if (n > 1 && buffer[1] == 0) continue; // broadcasts
					out.writeShort(n);
					out.write(buffer, 0, n);
					out.flush();
				}
			} catch (IOException e) {
				System.err.println("keyboard gone: " + e);
			}
			Runtime.getRuntime().halt(0);
		}, "hidraw");
		up.setDaemon(true);
		up.start();
		try {
			while (true) {
				byte[] report = new byte[in.readUnsignedShort()];
				in.readFully(report);
				if (isRead(report)) to.write(report);
			}
		} catch (EOFException e) {
			// The app closed the pipe.
		} catch (IOException e) {
			System.err.println("write failed: " + e);
		}
	}

	static boolean isRead(byte[] p) {
		if (p.length < SayoProtocol.HEADER) return false;
		int id = p[0] & 0xFF;
		if (id != SayoProtocol.REPORT_FAST && id != SayoProtocol.REPORT_SLOW || p.length != SayoProtocol.reportSize(id)) return false;
		int length = p[4] & 0xFF | (p[5] & 0xFF) << 8;
		switch (p[6] & 0xFF) {
			case SayoProtocol.CMD_HALL:
				return (p[7] & 0xFF) == SayoProtocol.HALL_TRAVEL_UM && length == 5;
			case SayoProtocol.CMD_KEY_INFO:
			case SayoProtocol.CMD_ANALOG_KEY:
				return length == 4;
			default:
				return false;
		}
	}

	/** Vendor, product and name from the uevent file, or null. */
	private static String[] identify(File node) {
		String[] out = new String[3];
		try (BufferedReader r = new BufferedReader(new FileReader(new File(node, "device/uevent")))) {
			String line;
			while ((line = r.readLine()) != null) {
				if (line.startsWith("HID_ID=")) {
					String[] p = line.substring(7).split(":");
					out[0] = p[1];
					out[1] = p[2];
				} else if (line.startsWith("HID_NAME=")) {
					out[2] = line.substring(9);
				}
			}
		} catch (IOException | RuntimeException e) {
			return null;
		}
		return out[0] == null ? null : out;
	}

	private static byte[] readAll(File f) {
		byte[] buffer = new byte[8192];
		int n = 0;
		try (FileInputStream in = new FileInputStream(f)) {
			int r;
			while (n < buffer.length && (r = in.read(buffer, n, buffer.length - n)) > 0) n += r;
		} catch (IOException e) {
			return new byte[0];
		}
		return java.util.Arrays.copyOf(buffer, n);
	}
}

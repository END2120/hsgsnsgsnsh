package end2120.halleffect.bridge.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;

import end2120.halleffect.bridge.KeyboardProvider;
import end2120.halleffect.proto.HidIo;
import end2120.halleffect.proto.SayoKeyboard;

import java.io.IOException;
import java.util.Arrays;

/**
 * Without root: takes the keyboard's configuration interface away from Android while a game is reading it. On
 * keyboards that also type through that interface, the game has to press the keys itself; see "grabbed".
 */
final class UsbProvider implements KeyboardProvider {
	private final Context context;
	private final UsbManager usb;
	private String askedFor;

	UsbProvider(Context context) {
		this.context = context;
		this.usb = (UsbManager) context.getSystemService(Context.USB_SERVICE);
	}

	/** Asks for permission again, for instance after the user pressed Start. */
	void askAgain() {
		askedFor = null;
	}

	@Override
	public Link open() throws IOException {
		for (UsbDevice device : usb.getDeviceList().values()) {
			if (!SayoKeyboard.isSupported(device.getVendorId(), device.getProductId())) continue;
			if (!usb.hasPermission(device)) {
				ask(device);
				throw new AccessException("usb");
			}
			UsbDeviceConnection connection = usb.openDevice(device);
			if (connection == null) throw new AccessException("usb");
			Link link = open(device, connection);
			if (link != null) return link;
			connection.close();
		}
		return null;
	}

	private void ask(UsbDevice device) {
		if (device.getDeviceName().equals(askedFor)) return;
		askedFor = device.getDeviceName();
		Intent intent = new Intent(context.getPackageName() + ".USB").setPackage(context.getPackageName());
		usb.requestPermission(device, PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | mutable()));
	}

	private static int mutable() {
		return android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
	}

	private static Link open(UsbDevice device, UsbDeviceConnection connection) {
		for (int i = 0; i < device.getInterfaceCount(); i++) {
			UsbInterface face = device.getInterface(i);
			if (face.getInterfaceClass() != UsbConstants.USB_CLASS_HID || face.getAlternateSetting() != 0) continue;
			// Boot keyboards only type.
			if (face.getInterfaceSubclass() == 1) continue;
			UsbEndpoint in = null;
			UsbEndpoint out = null;
			for (int e = 0; e < face.getEndpointCount(); e++) {
				UsbEndpoint end = face.getEndpoint(e);
				if (end.getType() != UsbConstants.USB_ENDPOINT_XFER_INT) continue;
				if (end.getDirection() == UsbConstants.USB_DIR_IN) in = in == null ? end : in;
				else out = out == null ? end : out;
			}
			if (in == null || !connection.claimInterface(face, true)) continue;
			byte[] descriptor = new byte[4096];
			int n = connection.controlTransfer(0x81, 0x06, 0x2200, face.getId(), descriptor, descriptor.length, 1000);
			byte[] d = Arrays.copyOf(descriptor, Math.max(n, 0));
			int report = SayoKeyboard.findReportId(d);
			if (report == 0) {
				connection.releaseInterface(face);
				continue;
			}
			String name = SayoKeyboard.modelName(device.getVendorId(), device.getProductId(), device.getProductName());
			return new Link(new Io(connection, face, in, out), report, name, types(d));
		}
		return null;
	}

	/** Does the descriptor contain a keyboard collection (Generic Desktop, Keyboard)? */
	private static boolean types(byte[] d) {
		for (int i = 0; i + 3 < d.length; i++) if (d[i] == 0x05 && d[i + 1] == 0x01 && d[i + 2] == 0x09 && d[i + 3] == 0x06) return true;
		return false;
	}

	private static final class Io implements HidIo {
		private final UsbDeviceConnection connection;
		private final UsbInterface face;
		private final UsbEndpoint in;
		private final UsbEndpoint out;

		Io(UsbDeviceConnection connection, UsbInterface face, UsbEndpoint in, UsbEndpoint out) {
			this.connection = connection;
			this.face = face;
			this.in = in;
			this.out = out;
		}

		@Override
		public void write(byte[] report) throws IOException {
			int n = out != null
					? connection.bulkTransfer(out, report, report.length, 200)
					: connection.controlTransfer(0x21, 0x09, 0x0200 | report[0] & 0xFF, face.getId(), report, report.length, 200);
			if (n < 0) throw new IOException("write failed");
		}

		@Override
		public int read(byte[] buffer, int timeoutMs) {
			// A negative result is a timeout or an unplugged cable; the caller notices the silence, or the next write fails.
			return Math.max(0, connection.bulkTransfer(in, buffer, in.getMaxPacketSize(), Math.max(1, timeoutMs)));
		}

		@Override
		public void close() {
			// Android reconnects its own keyboard driver here.
			connection.releaseInterface(face);
			connection.close();
		}
	}
}

package end2120.halleffect.source;

import end2120.halleffect.HallEffect;
import end2120.halleffect.input.AnalogHub.Status;
import end2120.halleffect.proto.HidIo;
import end2120.halleffect.proto.SayoKeyboard;
import end2120.halleffect.proto.SayoProtocol;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLHIDAPI;
import org.lwjgl.sdl.SDLHints;
import org.lwjgl.sdl.SDL_hid_device_info;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Reads the keyboard over USB with the SDL library the game already ships. Windows, Linux and macOS. */
final class SdlSource extends AnalogSource {
	private static final int POLL_MS = 4;
	private static final int RETRY_MS = 3000;
	private volatile int[] watched = {};

	private record Candidate(String path, int vendor, int product, int usagePage, String name) {
	}

	@Override
	public void watch(int[] channels) {
		watched = channels;
	}

	@Override
	protected void loop() {
		try {
			if (SDLHIDAPI.SDL_hid_init() != 0) throw new IOException(SDLError.SDL_GetError());
		} catch (Throwable e) {
			HallEffect.LOG.error("USB HID is not available", e);
			hub.setStatus(Status.NO_ACCESS, String.valueOf(e.getMessage()));
			return;
		}
		while (running) {
			try (SayoKeyboard kb = find()) {
				if (kb != null) read(kb);
			} catch (IOException e) {
				hub.setStatus(Status.SEARCHING, String.valueOf(e.getMessage()));
			} catch (Throwable e) {
				HallEffect.LOG.error("Reading the keyboard failed", e);
				hub.setStatus(Status.SEARCHING, String.valueOf(e.getMessage()));
			}
			pause(RETRY_MS);
		}
	}

	private SayoKeyboard find() {
		List<Candidate> found = enumerate();
		boolean refused = false;
		for (Candidate c : found) {
			long handle = SDLHIDAPI.SDL_hid_open_path(c.path);
			if (handle == 0) {
				refused = true;
				continue;
			}
			Io io = new Io(handle);
			for (int report : reportsOf(io, c)) {
				try {
					SayoKeyboard kb = SayoKeyboard.open(io, report);
					String name = SayoKeyboard.modelName(c.vendor, c.product, c.name);
					HallEffect.LOG.info("{}: {} keys on {}", name, kb.channels(), c.path);
					hub.connected(name, kb.strokes(), kb.keymap(), false);
					return kb;
				} catch (IOException e) {
					HallEffect.LOG.debug("{} report {}: {}", c.path, report, e.toString());
				}
			}
			io.close();
		}
		if (found.isEmpty()) hub.setStatus(Status.NO_KEYBOARD, "");
		else hub.setStatus(refused ? Status.NO_ACCESS : Status.NO_KEYBOARD, found.getFirst().name);
		return null;
	}

	/** Which report id this interface takes. Windows opens one collection at a time, others the whole interface. */
	private static int[] reportsOf(Io io, Candidate c) {
		int id = SayoKeyboard.findReportId(io.descriptor());
		if (id != 0) return new int[] {id};
		return switch (c.usagePage) {
			case 0xFF12 -> new int[] {SayoProtocol.REPORT_FAST};
			case 0xFF11 -> new int[] {SayoProtocol.REPORT_SLOW};
			default -> new int[] {};
		};
	}

	private static List<Candidate> enumerate() {
		List<Candidate> list = new ArrayList<>();
		// SDL lists game controllers only unless told otherwise.
		String hint = SDLHints.SDL_HINT_HIDAPI_ENUMERATE_ONLY_CONTROLLERS;
		String before = SDLHints.SDL_GetHint(hint);
		SDLHints.SDL_SetHint(hint, "0");
		try {
			for (int vendor : new int[] {SayoKeyboard.PULSAR_VENDOR, SayoKeyboard.SAYO_VENDOR}) {
				SDL_hid_device_info first = SDLHIDAPI.SDL_hid_enumerate((short) vendor, (short) 0);
				if (first == null) continue;
				for (long at = first.address(); at != 0; at = nextOf(at)) {
					SDL_hid_device_info d = SDL_hid_device_info.create(at);
					int product = d.product_id() & 0xFFFF;
					int page = d.usage_page() & 0xFFFF;
					// 0xFF00 and 0xFF1C lead to the firmware loader; they are never opened.
					if (!SayoKeyboard.isSupported(vendor, product) || page != 0xFF12 && page != 0xFF11) continue;
					String path = MemoryUtil.memUTF8(d.path());
					Candidate c = new Candidate(path, vendor, product, page, wide(MemoryUtil.memGetAddress(at + SDL_hid_device_info.PRODUCT_STRING)));
					if (page == 0xFF12) list.addFirst(c);
					else list.add(c);
				}
				SDLHIDAPI.SDL_hid_free_enumeration(first);
			}
		} finally {
			if (before == null) SDLHints.SDL_ResetHint(hint);
			else SDLHints.SDL_SetHint(hint, before);
		}
		return list;
	}

	private static long nextOf(long at) {
		return MemoryUtil.memGetAddress(at + SDL_hid_device_info.NEXT);
	}

	/** wchar_t is two bytes on Windows and four elsewhere. */
	private static String wide(long address) {
		if (address == 0) return "";
		int size = System.getProperty("os.name").startsWith("Windows") ? 2 : 4;
		int n = 0;
		while (n < 128 && (size == 2 ? MemoryUtil.memGetShort(address + n * 2L) : MemoryUtil.memGetInt(address + n * 4L)) != 0) n++;
		byte[] raw = new byte[n * size];
		MemoryUtil.memByteBuffer(address, raw.length).get(raw);
		return new String(raw, size == 2 ? StandardCharsets.UTF_16LE : Charset.forName("UTF-32LE"));
	}

	private void read(SayoKeyboard kb) throws IOException {
		int[] values = new int[kb.channels()];
		int silent = 0;
		while (running) {
			if (!hub.isWanted()) {
				pause(500);
				continue;
			}
			long start = System.nanoTime();
			kb.watch(watched);
			if (kb.poll(values)) {
				silent = 0;
				hub.update(values);
			} else if (++silent > 20) {
				throw new IOException("the keyboard stopped answering");
			}
			long rest = POLL_MS - (System.nanoTime() - start) / 1_000_000L;
			if (rest > 0) pause(rest);
		}
	}

	private static final class Io implements HidIo {
		private long handle;
		private final ByteBuffer out = MemoryUtil.memAlloc(1024);
		private final ByteBuffer in = MemoryUtil.memAlloc(2048);

		Io(long handle) {
			this.handle = handle;
		}

		byte[] descriptor() {
			in.clear();
			ByteBuffer d = MemoryUtil.memAlloc(4096);
			try {
				int n = SDLHIDAPI.SDL_hid_get_report_descriptor(handle, d);
				byte[] b = new byte[Math.max(n, 0)];
				d.get(0, b);
				return b;
			} finally {
				MemoryUtil.memFree(d);
			}
		}

		@Override
		public void write(byte[] report) throws IOException {
			out.clear().put(report).flip();
			if (SDLHIDAPI.SDL_hid_write(handle, out) < 0) throw new IOException("write failed: " + SDLError.SDL_GetError());
		}

		@Override
		public int read(byte[] buffer, int timeoutMs) throws IOException {
			in.clear();
			int n = SDLHIDAPI.SDL_hid_read_timeout(handle, in, timeoutMs);
			if (n < 0) throw new IOException("keyboard unplugged");
			in.get(0, buffer, 0, n);
			return n;
		}

		@Override
		public void close() {
			if (handle == 0) return;
			SDLHIDAPI.SDL_hid_close(handle);
			handle = 0;
			MemoryUtil.memFree(out);
			MemoryUtil.memFree(in);
		}
	}
}

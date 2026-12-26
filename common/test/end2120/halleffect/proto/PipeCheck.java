package end2120.halleffect.proto;

import end2120.halleffect.bridge.KeyboardProvider;
import end2120.halleffect.bridge.RawHidProvider;

/** Reads a keyboard through the root helper, the way the app does. Arguments: the command that starts the helper. */
public final class PipeCheck {
	public static void main(String[] args) throws Exception {
		KeyboardProvider.Link link = new RawHidProvider(args).open();
		if (link == null) throw new AssertionError("no keyboard");
		try (SayoKeyboard kb = SayoKeyboard.open(link.io, link.reportId)) {
			int w = java.util.Arrays.stream(kb.keymap()).boxed().toList().indexOf(0x1A);
			int[] travel = new int[kb.channels()];
			long start = System.nanoTime();
			for (int i = 0; i < 200; i++) if (!kb.poll(travel)) throw new AssertionError("silent");
			System.out.printf("PIPE OK: %s, %d keys, W is sensor %d at %d um, %.2f ms per reading%n",
					link.name, kb.channels(), w, travel[w], (System.nanoTime() - start) / 200e6);
		}
		System.exit(0);
	}
}

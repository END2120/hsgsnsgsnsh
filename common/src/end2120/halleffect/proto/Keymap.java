package end2120.halleffect.proto;

import java.util.Arrays;

/**
 * Finds out which key each sensor belongs to, from the keyboard's own key records (command 0x10).
 *
 * <p>A record holds the key's position and size, then its actions, 8 bytes each. Which of the 8 bytes holds
 * the HID usage is not documented, so it is not assumed: the byte that turns the whole keyboard into the most
 * distinct, valid usages - W, A, S and D among them - is taken. The mod checks the result against real key
 * presses and corrects it when it is wrong.
 */
public final class Keymap {
	private static final int ACTIONS = 16;
	private static final int ACTION_SIZE = 8;
	private static final int[] WASD = {0x1A, 0x04, 0x16, 0x07};

	private Keymap() {
	}

	public static boolean isKey(int usage) {
		return usage >= 0x04 && usage <= 0xA4 || usage >= 0xE0 && usage <= 0xE7;
	}

	/** One HID usage per record, 0 where unknown. */
	public static int[] decode(byte[][] records) {
		int[] best = new int[records.length];
		int bestScore = 0;
		for (int at = 0; at < ACTION_SIZE; at++) {
			int[] usages = new int[records.length];
			boolean[] seen = new boolean[256];
			int score = 0;
			for (int i = 0; i < records.length; i++) {
				int v = value(records[i], at);
				if (!isKey(v) || seen[v]) continue;
				seen[v] = true;
				usages[i] = v;
				score++;
			}
			for (int key : WASD) if (!seen[key]) score = 0;
			if (score > bestScore) {
				bestScore = score;
				best = usages;
				addModifiers(records, best, seen, at);
			}
		}
		return best;
	}

	/** Shift, Ctrl and so on may be stored as a modifier bit instead of a usage. */
	private static void addModifiers(byte[][] records, int[] usages, boolean[] seen, int keyAt) {
		int bestCount = 1;
		int[] best = null;
		for (int at = 0; at < ACTION_SIZE; at++) {
			if (at == keyAt) continue;
			int[] found = new int[records.length];
			boolean[] used = new boolean[256];
			int count = 0;
			for (int i = 0; i < records.length; i++) {
				if (usages[i] != 0 || value(records[i], keyAt) != 0) continue;
				int v = value(records[i], at);
				if (v <= 0 || Integer.bitCount(v) != 1) continue;
				int usage = 0xE0 + Integer.numberOfTrailingZeros(v);
				if (seen[usage] || used[usage]) continue;
				used[usage] = true;
				found[i] = usage;
				count++;
			}
			if (count > bestCount) {
				bestCount = count;
				best = found;
			}
		}
		if (best != null) for (int i = 0; i < usages.length; i++) if (best[i] != 0) usages[i] = best[i];
	}

	private static int value(byte[] record, int at) {
		return record != null && record.length >= ACTIONS + ACTION_SIZE ? record[ACTIONS + at] & 0xFF : -1;
	}

	public static int count(int[] usages) {
		return (int) Arrays.stream(usages).filter(u -> u != 0).count();
	}
}

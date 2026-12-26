package end2120.halleffect.input;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import end2120.halleffect.HallEffect;
import end2120.halleffect.curve.ResponseCurve;
import end2120.halleffect.proto.Wire;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** config/hall_effect.json */
public final class Config {
	public enum Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public boolean enabled = true;
	/** Servers may judge in-between speeds as cheating, so they get plain keyboard movement unless asked. */
	public boolean multiplayer = false;

	public ResponseCurve movement = new ResponseCurve();
	public ResponseCurve boat = new ResponseCurve();
	public ResponseCurve flight = new ResponseCurve();

	/** Which keys are analog, by role. */
	public Map<Role, Role.Choice> keys = new LinkedHashMap<>();

	public boolean depthSprint = true;
	public float sprintAt = 0.9f;
	public boolean lightSneak = false;
	public float sneakBelow = 0.2f;

	public boolean hud = true;
	public Corner hudCorner = Corner.TOP_LEFT;

	/** 0 = as reported by the keyboard. */
	public int strokeUm = 0;
	/** Names this installation to the bridge app. */
	public String clientId = "";
	/** Corrections learnt from real key presses: "device name/keys" to key to sensor. */
	public Map<String, Map<Integer, Integer>> learned = new LinkedHashMap<>();

	public Config() {
		for (Role role : Role.values()) keys.put(role, new Role.Choice());
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("hall_effect.json");
	}

	public static Config load() {
		Config c = null;
		Path file = file();
		if (Files.exists(file)) {
			try {
				c = GSON.fromJson(Files.readString(file), Config.class);
			} catch (IOException | JsonParseException e) {
				HallEffect.LOG.warn("Cannot read {}, using defaults", file, e);
			}
		}
		if (c == null) c = new Config();
		c.sanitize();
		return c;
	}

	private void sanitize() {
		movement = (movement == null ? new ResponseCurve() : movement).sanitize();
		boat = (boat == null ? new ResponseCurve() : boat).sanitize();
		flight = (flight == null ? new ResponseCurve() : flight).sanitize();
		if (keys == null) keys = new LinkedHashMap<>();
		keys.keySet().removeIf(r -> r == null);
		for (Role role : Role.values()) {
			Role.Choice c = keys.get(role);
			if (c == null) keys.put(role, c = new Role.Choice());
			if (c.key < 0 || c.key > 255) c.key = 0;
		}
		sprintAt = Float.isFinite(sprintAt) ? Math.clamp(sprintAt, 0.3f, 1f) : 0.9f;
		sneakBelow = Float.isFinite(sneakBelow) ? Math.clamp(sneakBelow, 0.05f, 0.6f) : 0.2f;
		if (hudCorner == null) hudCorner = Corner.TOP_LEFT;
		if (strokeUm != 0) strokeUm = Math.clamp(strokeUm, 2000, 5000);
		if (learned == null) learned = new LinkedHashMap<>();
		if (clientId == null || !Wire.isClientId(clientId)) {
			byte[] id = new byte[16];
			new SecureRandom().nextBytes(id);
			clientId = HexFormat.of().formatHex(id);
			save();
		}
	}

	/** Gives a role its own key; 0 goes back to Minecraft's. A key can only have one role. */
	public void assign(Role role, int key) {
		for (Role.Choice c : keys.values()) if (key > 0 && c.key == key) c.key = 0;
		keys.get(role).key = key;
	}

	public synchronized void save() {
		Path file = file();
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling("hall_effect.json.tmp");
			Files.writeString(temp, GSON.toJson(this));
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			HallEffect.LOG.warn("Cannot save {}", file, e);
		}
	}
}

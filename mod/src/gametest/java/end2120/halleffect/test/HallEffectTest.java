package end2120.halleffect.test;

import com.mojang.blaze3d.platform.InputConstants;
import end2120.halleffect.api.HallEffectApi;
import end2120.halleffect.bridge.BridgeServer;
import end2120.halleffect.bridge.KeyboardProvider;
import end2120.halleffect.client.SettingsScreen;
import end2120.halleffect.curve.ResponseCurve;
import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.Config;
import end2120.halleffect.input.Role;
import end2120.halleffect.proto.FakeKeyboard;
import end2120.halleffect.proto.HidIo;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntToDoubleFunction;

/** Plays the real game with a virtual PCMK 3 HE and measures how fast the player moves. */
public final class HallEffectTest implements FabricClientGameTest {
	private static final int W = 0x1A;
	private static final int A = 0x04;
	private static final int S = 0x16;
	private static final int D = 0x07;
	private static final int SPACE = 0x2C;
	private static final int G = 0x0A;
	private static final double WALK = 0.2158;
	private static final double SPRINT = 0.2806;

	private final boolean usb = "sdl".equals(System.getProperty("hall_effect.source"));
	private final Map<Integer, Integer> held = new TreeMap<>();
	private final FakeKeyboard fake = new FakeKeyboard(0x22);
	private ClientGameTestContext ctx;
	private String asked;
	private boolean grabbed;
	private volatile int closes;

	@Override
	public void runTest(ClientGameTestContext context) {
		ctx = context;
		BridgeServer server = usb ? null : startBridge();
		if (server != null) {
			ctx.waitFor(mc -> AnalogHub.INSTANCE.status() == AnalogHub.Status.WAITING_FOR_APPROVAL);
			ctx.setScreen(() -> new SettingsScreen(null));
			ctx.runOnClient(mc -> ((SettingsScreen) mc.gui.screen()).show(SettingsScreen.Tab.OTHER));
			ctx.waitTicks(5);
			ctx.takeScreenshot("0-waiting");
			server.answer(asked, true);
		}
		ctx.waitFor(mc -> AnalogHub.INSTANCE.status() == AnalogHub.Status.CONNECTED, 600);
		say("connected to " + HallEffectApi.deviceName() + ", " + AnalogHub.INSTANCE.mappedKeys() + " keys");
		check(HallEffectApi.deviceName().contains("PCMK 3 HE TKL"), "name");
		check(AnalogHub.INSTANCE.mappedKeys() == (usb ? 87 : 86), "key layout read from the keyboard");
		ctx.setScreen(() -> null);

		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runCommand("effect give @a minecraft:saturation infinite 1 true");
			world.getServer().runCommand("effect give @a minecraft:resistance infinite 4 true");
			ctx.waitTicks(20);
			ctx.getInput().lookAt(0f, 0f);
			walking();
			if (!usb) {
				options();
				choosingKeys();
				flying(world);
				boat(world);
				learning();
				screens();
				world.getServer().runCommand("execute as @p at @s run tp @s ~100 ~ ~"); // off the ice
				ctx.waitTicks(20);
				server = withoutSystemKeys(server);
			}
		}
		if (server != null) server.stop();
		say("ALL PASSED");
	}

	private BridgeServer startBridge() {
		fake.secret = G;
		HidIo io = new HidIo() {
			@Override
			public void write(byte[] report) {
				fake.write(report);
			}

			@Override
			public int read(byte[] buffer, int timeoutMs) {
				return fake.read(buffer, timeoutMs);
			}

			@Override
			public void close() {
				closes++;
			}
		};
		boolean grab = grabbed;
		KeyboardProvider provider = () -> new KeyboardProvider.Link(io, 0x22, "Pulsar PCMK 3 HE TKL", grab);
		try {
			BridgeServer server = new BridgeServer(Integer.getInteger("hall_effect.port"), provider, new BridgeServer.Host() {
				@Override
				public BridgeServer.Verdict check(String clientId) {
					return clientId.equals(asked) ? BridgeServer.Verdict.ALLOW : BridgeServer.Verdict.ASK;
				}

				@Override
				public void ask(String clientId, String code) {
					asked = clientId;
				}

				@Override
				public void onState(BridgeServer.State state, String keyboard, int clients) {
				}
			});
			server.start();
			return server;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private void walking() {
		// Default dead zones are 8% and 92% of 4 mm: 2.00 mm is exactly half way.
		close("resting fingers do nothing", speed(W, 300), 0, 0.001);
		close("quarter", speed(W, 1160), WALK * 0.25, 0.006);
		close("half", speed(W, 2000), WALK * 0.5, 0.006);
		ctx.takeScreenshot("1-hud-half");
		close("three quarters", speed(W, 2840), WALK * 0.75, 0.006);
		close("bottomed out sprints", speed(W, 4000), SPRINT, 0.01);
		ctx.takeScreenshot("2-hud-sprint");
		close("easing off walks again", speed(W, 2840), WALK * 0.75, 0.006);
		close("back", speed(S, 4000), WALK, 0.006);
		close("sideways", speed(A, 2000), WALK * 0.5, 0.006);
		close("half diagonal", speed(W, 2000, D, 2000), WALK * 0.51, 0.008);
		close("full diagonal", speed(W, 3200, D, 4000), WALK * 1.02, 0.01);
		close("opposite keys cancel", speed(W, 2000, S, 2000), 0, 0.001);
		speed();
	}

	private void options() {
		Config c = AnalogHub.INSTANCE.config();
		c.depthSprint = false;
		close("no depth sprint", speed(W, 4000), WALK, 0.006);
		c.movement.shape = ResponseCurve.Shape.SLOW_START;
		close("slow start curve", speed(W, 2000), WALK * c.movement.bend(0.5f), 0.006);
		c.movement.shape = ResponseCurve.Shape.LINEAR;
		c.lightSneak = true;
		speed(W, 700);
		check(ctx.computeOnClient(mc -> mc.player.isShiftKeyDown()), "light press sneaks");
		speed(W, 2000);
		check(!ctx.computeOnClient(mc -> mc.player.isShiftKeyDown()), "deeper press does not");
		c.lightSneak = false;
		speed();
		// A launcher's touch button or a second keyboard: key down, sensor still.
		ctx.waitTicks(10);
		ctx.getInput().holdKey(o -> o.keyUp);
		close("other keyboards still work", speed(), WALK, 0.006);
		ctx.getInput().releaseKey(o -> o.keyUp);
		c.enabled = false;
		close("switched off", speed(W, 2000), 0, 0.001);
		c.enabled = true;
		c.depthSprint = true;
		speed();
		IntToDoubleFunction shared = (IntToDoubleFunction) FabricLoader.getInstance().getObjectShare().get("hall_effect:depth");
		press(W, 1000);
		ctx.waitTicks(3);
		close("object share", shared.applyAsDouble(W), 0.25, 0.01);
		close("api", HallEffectApi.travelMicrometres(W), 1000, 20);
		speed();
	}

	private static final int E = 0x08;

	private boolean inventoryOpens() {
		ctx.getInput().pressKey(E);
		ctx.waitTicks(3);
		boolean open = ctx.computeOnClient(mc -> mc.gui.screen() != null);
		ctx.setScreen(() -> null);
		ctx.waitTicks(3);
		ctx.waitFor(mc -> AnalogHub.INSTANCE.isLive());
		ctx.waitTicks(2);
		return open;
	}

	private void choosingKeys() {
		Config c = AnalogHub.INSTANCE.config();
		// Every key is read, not just the ones that move the player.
		for (int key : FakeKeyboard.TKL) {
			if (key == G) continue;
			fake.press(key, 1234);
			long end = System.nanoTime() + 2_000_000_000L;
			while (HallEffectApi.travelMicrometres(key) != 1234 && System.nanoTime() < end) Thread.onSpinWait();
			check(HallEffectApi.travelMicrometres(key) == 1234, "key " + key + " is read");
			fake.press(key, 0);
		}
		say("all keys are read");
		check(inventoryOpens(), "E is an ordinary key");

		// E walks: analog in the game, and nothing else while it does.
		c.assign(Role.FORWARD, E);
		ctx.waitTicks(3);
		close("walking with E", speed(E, 2000), WALK * 0.5, 0.006);
		speed(E, 0);
		check(!inventoryOpens(), "E does not open the inventory while it walks");
		close("W's sensor no longer walks", speed(W, 2000), 0, 0.001);
		speed();
		ctx.waitTicks(10);
		ctx.getInput().holdKey(o -> o.keyUp);
		close("but W is an ordinary key", speed(), WALK, 0.006);
		ctx.getInput().releaseKey(o -> o.keyUp);
		c.enabled = false;
		ctx.waitTicks(3);
		check(inventoryOpens(), "E is ordinary again when analog movement is off");
		c.enabled = true;
		c.assign(Role.FORWARD, 0);

		c.assign(Role.UP, E);
		ctx.waitTicks(20);
		double floor = position().y;
		press(E, 2500);
		waitForTravel();
		ctx.waitTicks(4);
		check(position().y > floor + 0.4, "E jumps");
		press(E, 0);
		c.assign(Role.UP, 0);
		ctx.waitTicks(20);

		c.keys.get(Role.LEFT).analog = false;
		close("A switched to ordinary", speed(A, 2000), 0, 0.001);
		ctx.getInput().holdKey(o -> o.keyLeft);
		close("and pressed", speed(A, 2000), WALK, 0.006);
		ctx.getInput().releaseKey(o -> o.keyLeft);
		c.keys.get(Role.LEFT).analog = true;
		speed();

		HallEffectApi.claim("other_mod", E);
		ctx.waitTicks(3);
		check(HallEffectApi.isTaken(E) && !inventoryOpens(), "a key another mod uses is not ordinary");
		ctx.setScreen(() -> new SettingsScreen(null));
		ctx.waitTicks(2);
		check(!HallEffectApi.isTaken(E), "except while a screen is open");
		ctx.setScreen(() -> null);
		ctx.waitFor(mc -> HallEffectApi.isTaken(E));
		HallEffectApi.release("other_mod");
		ctx.waitTicks(3);
		check(inventoryOpens(), "and after the mod lets go");

		// The settings screen: press the button, then a key.
		ctx.setScreen(() -> new SettingsScreen(null));
		ctx.runOnClient(mc -> ((SettingsScreen) mc.gui.screen()).show(SettingsScreen.Tab.KEYS));
		ctx.waitTicks(2);
		ctx.runOnClient(mc -> ((SettingsScreen) mc.gui.screen()).beginAssign(Role.BACK));
		ctx.waitTicks(2);
		ctx.takeScreenshot("2-assigning");
		ctx.getInput().pressKey(0x09);
		ctx.waitTicks(2);
		check(c.keys.get(Role.BACK).key == 0x09, "F was assigned from the screen");
		ctx.runOnClient(mc -> ((SettingsScreen) mc.gui.screen()).beginAssign(Role.BACK));
		ctx.getInput().pressKey(S);
		ctx.waitTicks(2);
		check(c.keys.get(Role.BACK).key == 0, "the usual key means follow Minecraft");
		ctx.setScreen(() -> null);
		ctx.waitTicks(3);
		ctx.waitFor(mc -> AnalogHub.INSTANCE.isLive());
		say("choosing keys works");
	}

	private void flying(TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode creative @a");
		ctx.waitTicks(5);
		ctx.runOnClient(mc -> {
			mc.player.getAbilities().flying = true;
			mc.player.onUpdateAbilities();
		});
		press(SPACE, 4000);
		ctx.getInput().holdKey(o -> o.keyJump);
		ctx.waitTicks(10);
		double full = climb();
		press(SPACE, 2000);
		ctx.waitTicks(10);
		double half = climb();
		ctx.getInput().releaseKey(o -> o.keyJump);
		press(SPACE, 0);
		speed();
		close("half climb", half / full, 0.5, 0.05);
		world.getServer().runCommand("gamemode survival @a");
		ctx.waitFor(mc -> mc.player.onGround(), 400);
	}

	private double climb() {
		double from = position().y;
		ctx.waitTicks(10);
		return position().y - from;
	}

	private void boat(TestSingleplayerContext world) {
		world.getServer().runCommand("execute at @p run fill ~-6 ~-1 ~-2 ~6 ~-1 ~200 minecraft:ice");
		world.getServer().runCommand("execute at @p run summon minecraft:oak_boat ~ ~ ~");
		world.getServer().runCommand("ride @p mount @e[type=minecraft:oak_boat,limit=1]");
		ctx.waitFor(mc -> mc.player.getControlledVehicle() != null);
		ctx.waitTicks(10);
		press(W, 2000);
		ctx.waitTicks(20);
		double half = measure(5);
		press(W, 4000);
		ctx.waitTicks(1);
		ctx.waitTicks(40);
		double full = measure(5);
		say(String.format("boat: half %.3f, full %.3f", half, full));
		check(half > 0.01 && half < full * 0.75, "boat follows the key");
		press(W, 0);
		float before = ctx.computeOnClient(mc -> mc.player.getVehicle().getYRot());
		press(D, 1160);
		ctx.waitTicks(20);
		float gentle = ctx.computeOnClient(mc -> mc.player.getVehicle().getYRot()) - before;
		press(D, 4000);
		ctx.waitTicks(20);
		float hard = ctx.computeOnClient(mc -> mc.player.getVehicle().getYRot()) - before - gentle;
		say(String.format("boat turn: gentle %.1f, hard %.1f", gentle, hard));
		check(gentle > 1 && gentle < hard * 0.6, "boat steers by depth");
		press(D, 0);
		world.getServer().runCommand("ride @p dismount");
		world.getServer().runCommand("kill @e[type=minecraft:oak_boat]");
		ctx.waitTicks(10);
	}

	private void learning() {
		check(!HallEffectApi.hasKey(G), "G is unknown at first");
		for (int i = 0; i < 2; i++) {
			press(G, 1500);
			waitForTravel();
			ctx.getInput().pressKey(G);
			press(G, 0);
			ctx.waitTicks(8);
		}
		check(HallEffectApi.hasKey(G), "G was learnt from two presses");
		ctx.getInput().pressKey(0x0D);
		ctx.waitTicks(2);
		check(HallEffectApi.hasKey(G) && HallEffectApi.hasKey(W), "stray keys change nothing");
	}

	private static void waitBriefly(int ms) {
		long end = System.nanoTime() + ms * 1_000_000L;
		while (System.nanoTime() < end) Thread.onSpinWait();
	}

	private void waitForTravel() {
		// Real events arrive a moment after the sensor moves.
		long end = System.nanoTime() + 60_000_000L;
		while (System.nanoTime() < end) Thread.onSpinWait();
	}

	/** USB mode on Android: the game gets no key events, so the mod has to press the keys. */
	private BridgeServer withoutSystemKeys(BridgeServer old) {
		AnalogHub.INSTANCE.config().movement = new ResponseCurve();
		speed();
		old.stop();
		ctx.waitFor(mc -> AnalogHub.INSTANCE.status() != AnalogHub.Status.CONNECTED);
		grabbed = true;
		BridgeServer server = startBridge();
		ctx.waitFor(mc -> AnalogHub.INSTANCE.isGrabbed() && AnalogHub.INSTANCE.isLive(), 400);
		close("walking on USB", speed(W, 2000), WALK * 0.5, 0.006);
		speed();
		double floor = position().y;
		press(SPACE, 2500);
		ctx.waitTicks(5);
		check(position().y > floor + 0.5, "space jumps");
		press(SPACE, 0);
		ctx.waitTicks(20);
		press(0x08, 2500);
		ctx.waitForScreen(InventoryScreen.class);
		press(0x08, 0);
		ctx.waitTicks(10);
		check(closes > 0, "the keyboard is given back in menus");
		ctx.setScreen(() -> null);
		ctx.waitFor(mc -> AnalogHub.INSTANCE.isLive());
		close("and taken again", speed(W, 2000), WALK * 0.5, 0.006);
		ctx.waitTicks(5);
		speed();

		press(E, 2500);
		waitBriefly(30);
		press(E, 0);
		ctx.waitForScreen(InventoryScreen.class);
		say("a 30 ms tap counts");
		press(E, 2500);
		ctx.waitTicks(12);
		ctx.setScreen(() -> null);
		ctx.waitFor(mc -> AnalogHub.INSTANCE.isLive());
		ctx.waitTicks(10);
		check(ctx.computeOnClient(mc -> mc.gui.screen() == null), "a key still held when a screen closes is not a new press");
		check(ctx.computeOnClient(mc -> InputConstants.isKeyDown(E)), "but it is down for code that asks");
		press(E, 0);
		ctx.waitTicks(5);
		check(!ctx.computeOnClient(mc -> InputConstants.isKeyDown(E)), "and up again");

		ctx.setScreen(() -> new SettingsScreen(null));
		ctx.waitTicks(15);
		press(0x29, 2500);
		waitBriefly(40);
		press(0x29, 0);
		ctx.waitFor(mc -> mc.gui.screen() == null);
		say("Escape closes the settings");

		// Nothing analog in use: the keyboard goes back to the system completely.
		AnalogHub.INSTANCE.config().enabled = false;
		ctx.waitTicks(15);
		check(!HallEffectApi.isConnected(), "not read while unused");
		HallEffectApi.claim("other_mod", E);
		ctx.waitFor(mc -> HallEffectApi.isTaken(E));
		press(E, 2500);
		ctx.waitTicks(5);
		check(ctx.computeOnClient(mc -> mc.gui.screen() == null), "a claimed key stays quiet on USB too");
		press(E, 0);
		HallEffectApi.release("other_mod");
		AnalogHub.INSTANCE.config().enabled = true;
		ctx.waitTicks(5);
		return server;
	}

	private void screens() {
		press(W, 2600);
		press(A, 1300);
		Config c = AnalogHub.INSTANCE.config();
		c.movement.shape = ResponseCurve.Shape.CUSTOM;
		c.movement.setPoint(0, 0.1f);
		c.movement.setPoint(1, 0.35f);
		c.boat.shape = ResponseCurve.Shape.S_CURVE;
		c.boat.minimum = 0.1f;
		ctx.setScreen(() -> new SettingsScreen(null));
		for (String language : new String[] {"ja_jp", "en_us"}) {
			ctx.runOnClient(mc -> {
				mc.options.languageCode = language;
				mc.getLanguageManager().setSelected(language);
			});
			ctx.runOnClient(mc -> mc.reloadResourcePacks());
			ctx.waitTicks(2);
			ctx.waitFor(mc -> mc.gui.overlay() == null, 1200);
			for (SettingsScreen.Tab tab : SettingsScreen.Tab.values()) {
				ctx.runOnClient(mc -> ((SettingsScreen) mc.gui.screen()).show(tab));
				ctx.waitTicks(4);
				ctx.takeScreenshot("3-" + language + "-" + tab.name().toLowerCase());
			}
		}
		ctx.setScreen(() -> null);
		ctx.waitTicks(4);
	}

	// ---- helpers

	private void press(int key, int um) {
		held.put(key, um);
		if (!usb) {
			fake.press(key, um);
			return;
		}
		StringBuilder b = new StringBuilder();
		held.forEach((k, v) -> b.append(k).append('=').append(v).append('\n'));
		try {
			Files.writeString(Path.of(System.getProperty("hall_effect.control")), b);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Blocks per tick once the player has settled. No arguments: let go of everything. */
	private double speed(int... keysAndTravel) {
		for (int key : new int[] {W, A, S, D, E}) press(key, 0);
		for (int i = 0; i < keysAndTravel.length; i += 2) press(keysAndTravel[i], keysAndTravel[i + 1]);
		// The game may be catching up on ticks; the keyboard lives in real time.
		waitForTravel();
		ctx.waitTicks(25);
		return measure(20);
	}

	private double measure(int ticks) {
		Vec3 from = position();
		ctx.waitTicks(ticks);
		Vec3 to = position();
		return Math.hypot(to.x - from.x, to.z - from.z) / ticks;
	}

	private Vec3 position() {
		return ctx.computeOnClient(mc -> mc.player.position());
	}

	private static void close(String what, double got, double want, double tolerance) {
		say(String.format("%-28s %.4f  (expected %.4f)", what, got, want));
		check(Math.abs(got - want) <= tolerance, what + ": " + got + " instead of " + want);
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static void say(String s) {
		System.out.println("[hall-effect-test] " + s);
	}
}

package end2120.halleffect;

import com.mojang.blaze3d.platform.InputConstants;
import end2120.halleffect.api.HallEffectApi;
import end2120.halleffect.client.HudOverlay;
import end2120.halleffect.client.SettingsScreen;
import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.AnalogMovement;
import end2120.halleffect.input.Config;
import end2120.halleffect.input.KeySynth;
import end2120.halleffect.source.AnalogSource;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ObjectShare;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.IntToDoubleFunction;
import java.util.function.IntUnaryOperator;

public final class HallEffect implements ClientModInitializer {
	public static final String ID = "hall_effect";
	public static final Logger LOG = LoggerFactory.getLogger("Hall Effect");

	private KeyMapping openSettings;
	private KeyMapping toggleHud;
	private Object level;
	private boolean told;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(ID, path);
	}

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(id("main"));
		openSettings = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hall_effect.settings", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, category));
		toggleHud = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.hall_effect.hud", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
		HudElementRegistry.addLast(id("depth"), new HudOverlay());

		AnalogHub hub = AnalogHub.INSTANCE;
		Config config = Config.load();
		ClientLifecycleEvents.CLIENT_STARTED.register(mc -> hub.start(config, AnalogSource.forThisDevice()));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> hub.stop());
		ClientTickEvents.START_CLIENT_TICK.register(this::tick);

		ObjectShare share = FabricLoader.getInstance().getObjectShare();
		share.put("hall_effect:depth", (IntToDoubleFunction) HallEffectApi::depth);
		share.put("hall_effect:travel_um", (IntUnaryOperator) HallEffectApi::travelMicrometres);
		share.put("hall_effect:claim", (BiConsumer<String, int[]>) HallEffectApi::claim);
		share.put("hall_effect:connected", (BooleanSupplier) HallEffectApi::isConnected);
	}

	private void tick(Minecraft mc) {
		AnalogHub hub = AnalogHub.INSTANCE;
		if (hub.config() == null) return;
		// Where nothing uses the values, a keyboard that had to be taken from the system is given back.
		boolean used = AnalogMovement.wantsToSteer(mc) || hub.hasClaims();
		hub.tick(mc.player != null && mc.gui.screen() == null && (used || !hub.isGrabbed()));
		KeySynth.tick();
		while (openSettings.consumeClick()) mc.gui.setScreen(new SettingsScreen(mc.gui.screen()));
		while (toggleHud.consumeClick()) {
			hub.config().hud = !hub.config().hud;
			hub.config().save();
		}
		if (mc.level != level) {
			level = mc.level;
			told = false;
		}
		if (!told && mc.player != null && mc.gui.screen() == null && hub.status() == AnalogHub.Status.CONNECTED) {
			told = true;
			if (hub.config().enabled && !AnalogMovement.allowedHere(mc)) {
				mc.player.sendOverlayMessage(Component.translatable("hall_effect.message.server"));
			}
		}
	}
}

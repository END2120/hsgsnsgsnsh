package end2120.halleffect.client;

import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.Config;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class HudOverlay implements HudElement {
	private static final int MARGIN = 6;

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		AnalogHub hub = AnalogHub.INSTANCE;
		Config config = hub.config();
		if (config == null || !config.enabled || !config.hud || !hub.isLive()) return;
		boolean right = config.hudCorner == Config.Corner.TOP_RIGHT || config.hudCorner == Config.Corner.BOTTOM_RIGHT;
		boolean bottom = config.hudCorner == Config.Corner.BOTTOM_LEFT || config.hudCorner == Config.Corner.BOTTOM_RIGHT;
		KeyDisplay.draw(g, right ? g.guiWidth() - KeyDisplay.WIDTH - MARGIN : MARGIN,
				bottom ? g.guiHeight() - KeyDisplay.HEIGHT - MARGIN : MARGIN);
	}
}

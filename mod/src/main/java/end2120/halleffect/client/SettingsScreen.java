package end2120.halleffect.client;

import com.mojang.blaze3d.platform.InputConstants;
import end2120.halleffect.HallEffect;
import end2120.halleffect.curve.ResponseCurve;
import end2120.halleffect.input.AnalogHub;
import end2120.halleffect.input.AnalogMovement;
import end2120.halleffect.input.Config;
import end2120.halleffect.input.Role;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.time.Duration;
import java.util.function.Consumer;
import java.util.function.Function;

public final class SettingsScreen extends Screen {
	public enum Tab { MOVE, KEYS, SPRINT, BOAT, FLIGHT, OTHER }

	private static final Identifier ICON = HallEffect.id("icon");
	private static final int ROW = 22;
	private static final int TOP = 52;
	private static final Duration TOOLTIP_DELAY = Duration.ofMillis(900);

	private final Screen parent;
	private final Config config = AnalogHub.INSTANCE.config();
	private Tab tab = Tab.MOVE;
	private int rowX;
	private int rowY;
	private int rowWidth;
	private int panelX;
	private int panelWidth;
	private int left;
	private int panelBottom;
	/** The role that takes the next key. */
	private Role assigning;

	public SettingsScreen(Screen parent) {
		super(Component.translatable("hall_effect.title"));
		this.parent = parent;
	}

	public void show(Tab tab) {
		this.tab = tab;
		assigning = null;
		rebuildWidgets();
	}

	@Override
	protected void init() {
		AnalogHub.INSTANCE.keepReading(HallEffect.ID, true);
		int total = Math.min(width - 12, 460);
		left = (width - total) / 2;
		rowX = left;
		rowY = TOP;
		rowWidth = (total - 8) * 11 / 20;
		panelX = left + rowWidth + 8;
		panelWidth = total - rowWidth - 8;
		panelBottom = height - 30;

		int tabs = Tab.values().length;
		int tabWidth = (total - 2 * (tabs - 1)) / tabs;
		for (Tab t : Tab.values()) {
			Button b = Button.builder(tr("tab." + t.name().toLowerCase()), x -> show(t))
					.bounds(left + t.ordinal() * (tabWidth + 2), 28, tabWidth, 18).build();
			b.active = t != tab;
			addRenderableWidget(b);
		}
		switch (tab) {
			case MOVE -> curve(config.movement, Role.FORWARD, Role.LEFT, Role.BACK, Role.RIGHT);
			case KEYS -> keys();
			case BOAT -> curve(config.boat, Role.FORWARD, Role.LEFT, Role.BACK, Role.RIGHT);
			case FLIGHT -> curve(config.flight, Role.UP, Role.DOWN);
			case SPRINT -> {
				toggle("depth_sprint", config.depthSprint, v -> config.depthSprint = v);
				slider("sprint_at", config.sprintAt, 0.3f, 1f, v -> config.sprintAt = v, SettingsScreen::percent);
				toggle("light_sneak", config.lightSneak, v -> config.lightSneak = v);
				slider("sneak_below", config.sneakBelow, 0.05f, 0.6f, v -> config.sneakBelow = v, SettingsScreen::percent);
			}
			case OTHER -> {
				toggle("enabled", config.enabled, v -> config.enabled = v);
				toggle("multiplayer", config.multiplayer, v -> config.multiplayer = v);
				toggle("hud", config.hud, v -> config.hud = v);
				choice("hud_corner", config.hudCorner, Config.Corner.values(), v -> config.hudCorner = v);
				slider("stroke", config.strokeUm == 0 ? 0f : (config.strokeUm - 1900) / 3100f, 0f, 1f, v -> config.strokeUm = stroke(v),
						v -> stroke(v) == 0 ? tr("stroke.auto") : Component.literal(String.format("%.1f mm", stroke(v) / 1000f)));
				addRow(Button.builder(tr("option.forget"), b -> AnalogHub.INSTANCE.forgetLearned())
						.bounds(rowX, rowY, rowWidth, 20).tooltip(tip("forget")).build());
			}
		}
		int half = Math.min(150, (total - 4) / 2);
		addRenderableWidget(Button.builder(tr("reset"), b -> reset()).bounds(width / 2 - half - 2, height - 24, half, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 + 2, height - 24, half, 20).build());
	}

	/** 0 is automatic, then 2.0 to 5.0 mm in tenths. */
	private static int stroke(float v) {
		int um = Math.round((1900 + v * 3100) / 100f) * 100;
		return um < 2000 ? 0 : um;
	}

	private void curve(ResponseCurve c, Role... keys) {
		slider("inner", c.inner, 0f, 0.6f, v -> {
			c.inner = v;
			c.outer = Math.max(c.outer, v + 0.05f);
		}, this::travel);
		slider("outer", c.outer, 0.3f, 1f, v -> c.outer = Math.max(v, c.inner + 0.05f), this::travel);
		choice("shape", c.shape, ResponseCurve.Shape.values(), v -> {
			c.shape = v;
			rebuildWidgets();
		});
		boolean bends = c.shape != ResponseCurve.Shape.LINEAR && c.shape != ResponseCurve.Shape.CUSTOM;
		slider("strength", c.strength, 0f, 1f, v -> c.strength = v, SettingsScreen::percent).active = bends;
		slider("minimum", c.minimum, 0f, 0.5f, v -> c.minimum = v, SettingsScreen::percent);
		int h = Math.min(panelBottom - TOP - KeyDisplay.HEIGHT - 6, panelWidth);
		addRenderableWidget(new CurveGraph(panelX, TOP, panelWidth, h, c, keys));
	}

	private void keys() {
		int switchWidth = 62;
		for (Role role : Role.values()) {
			Role.Choice choice = config.keys.get(role);
			Component name = tr("role." + role.name().toLowerCase());
			Component key = assigning == role ? tr("keys.press").copy().withStyle(ChatFormatting.YELLOW)
					: Component.literal(KeyNames.of(AnalogMovement.keyOf(role)));
			Button assign = Button.builder(CommonComponents.optionNameValue(name, key), b -> {
				beginAssign(assigning == role ? null : role);
			}).bounds(rowX, rowY, rowWidth - switchWidth - 2, 20).tooltip(tip("assign")).build();
			assign.setTooltipDelay(TOOLTIP_DELAY);
			assign.active = choice.analog;
			addRenderableWidget(assign);
			CycleButton<Boolean> mode = CycleButton.<Boolean>builder(v -> tr(v ? "keys.analog" : "keys.plain"), choice.analog)
					.withValues(true, false).displayOnlyValue().withTooltip(v -> tip("analog"))
					.create(rowX + rowWidth - switchWidth, rowY, switchWidth, 20, name, (b, v) -> {
						choice.analog = v;
						assigning = null;
						rebuildWidgets();
					});
			addRow(mode);
		}
		addRenderableWidget(new KeyboardPicture(panelX, TOP, panelWidth, panelBottom - TOP, this::assign));
	}

	/** The next key goes to this role; null cancels. */
	public void beginAssign(Role role) {
		assigning = role;
		rebuildWidgets();
	}

	/** From a key press or a click on the picture. */
	private boolean assign(int key) {
		if (assigning == null || key <= 0 || key > 255) return false;
		int usual = InputConstants.UNKNOWN.getValue();
		var bound = KeyMappingHelper.getBoundKeyOf(assigning.binding(minecraft.options));
		if (bound.getType() == InputConstants.Type.KEYBOARD) usual = bound.getValue();
		config.assign(assigning, key == usual ? 0 : key);
		assigning = null;
		rebuildWidgets();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (assigning == null) return super.keyPressed(event);
		if (event.key() == InputConstants.KEY_ESCAPE) {
			assigning = null;
			rebuildWidgets();
			return true;
		}
		return assign(event.key()) || super.keyPressed(event);
	}

	private void reset() {
		assigning = null;
		Config fresh = new Config();
		switch (tab) {
			case MOVE -> config.movement = fresh.movement;
			case KEYS -> config.keys = fresh.keys;
			case BOAT -> config.boat = fresh.boat;
			case FLIGHT -> config.flight = fresh.flight;
			case SPRINT -> {
				config.depthSprint = fresh.depthSprint;
				config.sprintAt = fresh.sprintAt;
				config.lightSneak = fresh.lightSneak;
				config.sneakBelow = fresh.sneakBelow;
			}
			case OTHER -> {
				config.enabled = fresh.enabled;
				config.multiplayer = fresh.multiplayer;
				config.hud = fresh.hud;
				config.hudCorner = fresh.hudCorner;
				config.strokeUm = fresh.strokeUm;
			}
		}
		rebuildWidgets();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.blitSprite(RenderPipelines.GUI_TEXTURED, ICON, left, 2, 24, 24);
		g.text(font, title, left + 29, 10, Ui.WHITE);
		AnalogHub hub = AnalogHub.INSTANCE;
		boolean ok = hub.status() == AnalogHub.Status.CONNECTED;
		String state = ok ? hub.deviceName() : tr("status." + hub.status().name().toLowerCase()).getString();
		int x = left + 29 + font.width(title) + 12;
		state = font.plainSubstrByWidth(state, left + panelWidth + rowWidth + 8 - x - 8);
		int stateX = panelX + panelWidth - font.width(state);
		g.text(font, state, stateX, 10, ok ? 0xFF7CE38B : Ui.GOLD);
		g.fill(stateX - 8, 11, stateX - 3, 16, ok ? 0xFF7CE38B : Ui.GOLD);

		if (tab == Tab.KEYS) return;
		if (tab == Tab.MOVE || tab == Tab.BOAT || tab == Tab.FLIGHT) {
			KeyDisplay.draw(g, panelX + (panelWidth - KeyDisplay.WIDTH) / 2, panelBottom - KeyDisplay.HEIGHT);
			return;
		}
		Ui.frame(g, panelX, TOP, panelWidth, panelBottom - TOP);
		int y = TOP + 6;
		int w = panelWidth - 12;
		if (tab == Tab.SPRINT) {
			y += g.textWithWordWrap(font, tr("help.sprint"), panelX + 6, y, w, Ui.DIM) + 6;
			KeyDisplay.draw(g, panelX + (panelWidth - KeyDisplay.WIDTH) / 2, panelBottom - KeyDisplay.HEIGHT - 6);
			return;
		}
		Component help = ok
				? Component.translatable("hall_effect.help.connected", hub.mappedKeys())
				: Component.translatable("hall_effect.help." + hub.status().name().toLowerCase(), hub.detail());
		g.textWithWordWrap(font, help, panelX + 6, y, w, ok ? Ui.WHITE : Ui.GOLD);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		AnalogHub.INSTANCE.keepReading(HallEffect.ID, false);
		config.save();
	}

	// ---- rows

	private <T extends net.minecraft.client.gui.components.AbstractWidget> T addRow(T widget) {
		rowY += ROW;
		widget.setTooltipDelay(TOOLTIP_DELAY);
		return addRenderableWidget(widget);
	}

	private void toggle(String key, boolean value, Consumer<Boolean> set) {
		addRow(CycleButton.onOffBuilder(value).withTooltip(v -> tip(key))
				.create(rowX, rowY, rowWidth, 20, tr("option." + key), (b, v) -> set.accept(v)));
	}

	private <T extends Enum<T>> void choice(String key, T value, T[] values, Consumer<T> set) {
		addRow(CycleButton.<T>builder(v -> tr(key + "." + v.name().toLowerCase()), value).withValues(values).withTooltip(v -> tip(key))
				.create(rowX, rowY, rowWidth, 20, tr("option." + key), (b, v) -> set.accept(v)));
	}

	private Slider slider(String key, float value, float min, float max, Consumer<Float> set, Function<Float, Component> format) {
		Slider s = new Slider(rowX, rowY, rowWidth, tr("option." + key), value, min, max, set, format);
		s.setTooltip(tip(key));
		return addRow(s);
	}

	private static Component tr(String key) {
		return Component.translatable("hall_effect." + key);
	}

	private static Tooltip tip(String key) {
		return Tooltip.create(tr("option." + key + ".tip"));
	}

	private static Component percent(float v) {
		return Component.literal(Math.round(v * 100) + "%");
	}

	private Component travel(float v) {
		int stroke = AnalogHub.INSTANCE.strokeUm(26);
		return Component.literal(String.format("%.2f mm", v * stroke / 1000f));
	}

	private static final class Slider extends AbstractSliderButton {
		private final Component label;
		private final float min;
		private final float max;
		private final Consumer<Float> set;
		private final Function<Float, Component> format;

		Slider(int x, int y, int w, Component label, float value, float min, float max, Consumer<Float> set, Function<Float, Component> format) {
			super(x, y, w, 20, label, Math.clamp((value - min) / (max - min), 0f, 1f));
			this.label = label;
			this.min = min;
			this.max = max;
			this.set = set;
			this.format = format;
			updateMessage();
		}

		private float current() {
			return (float) (min + value * (max - min));
		}

		@Override
		protected void updateMessage() {
			setMessage(CommonComponents.optionNameValue(label, format.apply(current())));
		}

		@Override
		protected void applyValue() {
			set.accept(current());
			// It would cover the graph just when the graph is needed.
			setTooltip(null);
		}
	}
}

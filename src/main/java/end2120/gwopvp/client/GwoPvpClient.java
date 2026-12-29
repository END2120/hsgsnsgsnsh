package end2120.gwopvp.client;

import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.client.screen.LoadoutScreen;
import end2120.gwopvp.client.screen.SettingsScreen;
import end2120.gwopvp.client.screen.TeamChoiceScreen;
import end2120.gwopvp.client.screen.TeamSetScreen;
import end2120.gwopvp.net.Net;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;

@Mod(value = GwoPvp.MODID, dist = Dist.CLIENT)
public final class GwoPvpClient {
    public GwoPvpClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        // Settings > Mods > GWO PvP > Config (works with Sodium, unlike the video settings slider)
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                new net.neoforged.neoforge.client.gui.IConfigScreenFactory() {
                    @Override
                    public net.minecraft.client.gui.screens.Screen createScreen(ModContainer mod, net.minecraft.client.gui.screens.Screen parent) {
                        return new end2120.gwopvp.client.screen.HudConfigScreen(parent);
                    }
                });
        Net.clientHandler = GwoPvpClient::handle;
        modBus.addListener(KeyBinds::register);
        modBus.addListener(GwoPvpClient::layers);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e) ->
                e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) m -> ResultFx.reset()));
        NeoForge.EVENT_BUS.addListener(GwoPvpClient::tick);
        NeoForge.EVENT_BUS.addListener(GwoPvpClient::layerPre);
        NeoForge.EVENT_BUS.addListener(GwoPvpClient::nameTag);
        NeoForge.EVENT_BUS.addListener(GwoPvpClient::movement);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, GwoPvpClient::fov);
        NeoForge.EVENT_BUS.addListener(GwoPvpClient::screenInit);
        NeoForge.EVENT_BUS.addListener(GwoPvpClient::loggedOut);
        NeoForge.EVENT_BUS.addListener(GwoPvpClient::loggedIn);
        NeoForge.EVENT_BUS.addListener(WorldRender::render);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, path);
    }

    private static void layers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(id("match_hud"), Hud::render);
        e.registerAboveAll(id("banner"), Overlay::renderBanner);
        e.registerAboveAll(id("scoreboard"), Hud::renderScoreboard); // TAB wins over the result banner
        e.registerAboveAll(id("fade"), Overlay::renderFade);
    }

    // ------------------------------------------------------------------ network
    private static void handle(String kind, CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        switch (kind) {
            case "state" -> ClientState.update(t);
            case "pvp" -> {
                ClientState.serverHasMod = true;
                ClientState.serverEnabled = t.getBoolean("enabled");
                if (!ClientState.serverEnabled) {
                    ClientState.reset();
                    Overlay.reset();
                }
            }
            case "markers" -> ClientState.markers(t);
            case "settings" -> mc.setScreen(new SettingsScreen(t));
            case "teamset" -> mc.setScreen(new TeamSetScreen(t));
            case "loadout" -> mc.setScreen(new LoadoutScreen(t));
            case "team_choice" -> TeamChoiceScreen.update(t);
            case "banner" -> Overlay.banner(t);
            case "popup" -> Overlay.popup(t);
            case "fade" -> Overlay.fade(t);
            default -> {
            }
        }
    }

    /** Servers (or Essential hosts) without this mod: everything stays off. */
    private static void loggedIn(ClientPlayerNetworkEvent.LoggingIn e) {
        boolean has = e.getPlayer().connection.hasChannel(Net.ToClient.TYPE);
        ClientState.serverHasMod = has;
        if (!has) {
            ClientState.serverEnabled = false;
            ClientState.reset();
            Overlay.reset();
        }
    }

    private static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        ClientState.serverHasMod = false;
        ClientState.serverEnabled = false;
        ClientState.reset();
        Overlay.reset();
        ClientState.spawns.clear();
        ClientState.objectives.clear();
    }

    // ------------------------------------------------------------------ input
    private static boolean interactWasDown, jumpWasDown;
    /** The enemy player under the crosshair (name tags of enemies are only drawn for this one). */
    private static Entity lookedAt;

    /**
     * Players are held in place (countdown, planting) by a movement speed of 0, and Minecraft halves the field of view
     * at that speed. Undo exactly that part, so the view does not zoom in; aiming and other effects still apply.
     */
    private static void fov(net.neoforged.neoforge.client.event.ComputeFovModifierEvent e) {
        if (!ClientState.pvpOn() || !ClientState.active) return;
        if (e.getPlayer().getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > 1.0e-4) return;
        double scale = Minecraft.getInstance().options.fovEffectScale().get();
        e.setNewFovModifier((float) net.minecraft.util.Mth.lerp(scale, 1.0, e.getFovModifier() * 2f));
    }

    private static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            lookedAt = null;
            return;
        }
        while (KeyBinds.LOADOUT.consumeClick()) {
            boolean locked = ClientState.active && ClientState.myTeam >= 0
                    && (ClientState.mode == end2120.gwopvp.Mode.SEARCH_AND_DESTROY || ClientState.mode == end2120.gwopvp.Mode.GUN_FIGHT);
            if (!locked && mc.screen == null && ClientState.pvpOn()) Net.toServer("loadout_request", new CompoundTag());
        }
        boolean interact = mc.screen == null && KeyBinds.interactDown();
        if (interact && !interactWasDown && ClientState.pvpOn() && ClientState.active && ClientState.mode == end2120.gwopvp.Mode.SEARCH_AND_DESTROY
                && ClientState.myTeam >= 0 && ClientState.action == 0) {
            Net.toServer("interact", new CompoundTag());
        }
        interactWasDown = interact;
        boolean jump = mc.options.keyJump.isDown();
        if (jump && !jumpWasDown && ClientState.active && ClientState.action > 0) {
            Net.toServer("cancel_action", new CompoundTag());
            ClientState.action = 0;
        }
        jumpWasDown = jump;
        lookedAt = ClientState.active ? findLookedAt(mc) : null;
    }

    private static Entity findLookedAt(Minecraft mc) {
        Entity cam = mc.getCameraEntity();
        if (cam == null || mc.level == null) return null;
        Vec3 eye = cam.getEyePosition(1f);
        Vec3 end = eye.add(cam.getViewVector(1f).scale(256));
        BlockHitResult block = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cam));
        double max = block.getType() == HitResult.Type.MISS ? 256 : block.getLocation().distanceTo(eye);
        Entity best = null;
        double bestD = max;
        for (Player p : mc.level.players()) {
            if (p == cam || p.isSpectator() || p.isInvisible()) continue;
            Optional<Vec3> hit = p.getBoundingBox().inflate(0.2).clip(eye, end);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceTo(eye);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** Freeze: no walking or jumping during the countdown, banners and plant / defuse (crouching still works). */
    private static void movement(MovementInputUpdateEvent e) {
        if (!ClientState.frozen()) return;
        var in = e.getInput();
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.up = false;
        in.down = false;
        in.left = false;
        in.right = false;
        in.jumping = false;
    }

    // ------------------------------------------------------------------ vanilla layers
    private static void layerPre(RenderGuiLayerEvent.Pre e) {
        // the result screen stands alone: hotbar, crosshair, chat ... are hidden under it
        if (Overlay.bannerCovers() && !e.getName().getNamespace().equals(GwoPvp.MODID)) {
            e.setCanceled(true);
            return;
        }
        if (ClientState.pvpOn() && ClientState.active && e.getName().equals(VanillaGuiLayers.TAB_LIST)) e.setCanceled(true);
    }

    // ------------------------------------------------------------------ name tags
    private static void nameTag(RenderNameTagEvent e) {
        if (!ClientState.pvpOn() || !ClientState.active || !(e.getEntity() instanceof Player p)) return;
        Minecraft mc = Minecraft.getInstance();
        if (p == mc.player) return;
        int team = ClientState.teamOf(p.getUUID());
        if (team < 0) return;
        boolean enemy = ClientState.myTeam < 0 ? false : ClientState.isEnemy(p.getUUID());
        if (enemy && lookedAt != p) {
            e.setCanRender(TriState.FALSE);
            return;
        }
        int color = enemy ? 0xFF4545 : 0x4FA3FF;
        if (ClientState.myTeam < 0 && ClientState.mode.teams) color = team == 0 ? 0x4FA3FF : 0xFF4545;
        final int rgb = color;
        e.setContent(Component.literal(p.getGameProfile().getName()).withStyle(s -> s.withColor(TextColor.fromRgb(rgb))));
        e.setCanRender(TriState.TRUE);
    }

    // ------------------------------------------------------------------ video settings slider
    private static void screenInit(ScreenEvent.Init.Post e) {
        if (!"VideoSettingsScreen".equals(e.getScreen().getClass().getSimpleName())) return;
        int w = Math.max(80, Math.min(150, (e.getScreen().width - 200) / 2 - 12));
        int x = 6, y = e.getScreen().height - 27;
        e.addListener(new OffsetSlider(x, y, w));
    }

    private static final class OffsetSlider extends AbstractSliderButton {
        OffsetSlider(int x, int y, int w) {
            super(x, y, w, 20, Component.empty(), ClientConfig.hudOffsetY() / (double) ClientConfig.MAX_OFFSET);
            updateMessage();
        }

        private int px() {
            return (int) Math.round(value * ClientConfig.MAX_OFFSET);
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("gwopvp.options.hud_y", px()));
        }

        @Override
        protected void applyValue() {
            ClientConfig.setHudOffsetY(px());
        }
    }
}

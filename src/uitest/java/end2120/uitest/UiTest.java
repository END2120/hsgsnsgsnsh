package end2120.uitest;

import com.mojang.blaze3d.platform.NativeImage;
import end2120.gwopvp.ArenaData;
import end2120.gwopvp.Mode;
import end2120.gwopvp.bot.Bots;
import end2120.gwopvp.client.Overlay;
import end2120.gwopvp.game.Game;
import end2120.gwopvp.net.ServerNet;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Plays through the screens of the mod in a real client and saves screenshots to run-uitest/shots. */
@Mod(value = "gwopvp_uitest", dist = Dist.CLIENT)
public final class UiTest {
    private static final Logger LOG = LoggerFactory.getLogger("UITEST");

    /** Runs {@code action} once {@code when} holds (or after {@code max} ticks), at least {@code min} ticks after the previous step. */
    private record Step(String name, int min, int max, BooleanSupplier when, Runnable action) {}

    private final List<Step> steps = new ArrayList<>();
    private int index, waited, total;
    private boolean started;
    private String pendingShot;
    /** While > 0: save every frame of a banner's first moments as prefix_ageMs. */
    private String burst;
    private long burstStart, burstEnd;

    public UiTest() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post e) -> frame());
        script();
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private void step(String name, int min, Runnable r) { steps.add(new Step(name, min, min, () -> true, r)); }

    private void when(String name, int max, BooleanSupplier c, Runnable r) { steps.add(new Step(name, 1, max, c, r)); }

    private void shot(String name, int delay) {
        step("shot " + name, delay, () -> pendingShot = name);
        step("saved " + name, 2, () -> {});
    }

    private static void server(java.util.function.Consumer<MinecraftServer> c) {
        MinecraftServer s = mc().getSingleplayerServer();
        if (s != null) s.execute(() -> {
            try {
                c.accept(s);
            } catch (Throwable t) {
                LOG.error("UITEST server step failed", t);
            }
        });
    }

    private static ServerPlayer me(MinecraftServer s) { return s.getPlayerList().getPlayer(mc().player.getUUID()); }

    private static void cmd(MinecraftServer s, String c) { s.getCommands().performPrefixedCommand(me(s).createCommandSourceStack().withPermission(4), c); }

    private void script() {
        when("world ready", 6000, () -> mc().level != null && mc().player != null && mc().screen == null, () -> {
            mc().options.guiScale().set(4);
            mc().resizeDisplay();
            server(s -> {
                for (String c : new String[]{"gamerule doMobSpawning false", "gamerule doDaylightCycle false", "gamerule sendCommandFeedback false",
                        "time set 5000", "weather clear", "fill -14 -60 12 -8 -52 14 bricks", "fill 8 -60 24 14 -50 26 stone_bricks",
                        "fill -3 -60 28 3 -55 28 white_concrete", "fill -20 -60 45 20 -48 45 terracotta", "fill 12 -60 8 13 -57 9 red_wool"}) cmd(s, c);
                ArenaData d = ArenaData.get(s);
                d.spawns.put('A', new ArenaData.Marker(Level.OVERWORLD, new BlockPos(0, -60, 0), 0f));
                d.spawns.put('B', new ArenaData.Marker(Level.OVERWORLD, new BlockPos(0, -60, 38), 180f));
                d.objectives.put('A', new ArenaData.Marker(Level.OVERWORLD, new BlockPos(-10, -60, 20), 0f));
                d.objectives.put('B', new ArenaData.Marker(Level.OVERWORLD, new BlockPos(10, -60, 20), 0f));
                d.settings.enabled = true;
                d.settings.mode = Mode.SEARCH_AND_DESTROY;
                d.settings.rounds = 4;
                d.settings.botsA = 1;
                d.settings.botsB = 2;
                d.settings.clamp();
                d.setDirty();
                ServerNet.applyEnabled(s, true);
                Bots.sync(s);
                cmd(s, "tp @s 0 -60 0 0 0");
            });
        });
        shot("01_world", 60);
        step("bots", 1, () -> server(s -> LOG.info("UITEST bots: {} players: {}", Bots.names(), s.getPlayerList().getPlayers().size())));
        step("open settings", 5, () -> server(s -> cmd(s, "gwopvp setting")));
        shot("02_settings_top", 20);
        step("scroll", 1, () -> {
            LOG.info("UITEST screen after /gwopvp setting: {}", mc().screen);
            if (mc().screen != null) for (int i = 0; i < 40; i++) mc().screen.mouseScrolled(240, 135, 0, -1);
        });
        shot("03_settings_bottom", 5);
        step("close", 1, () -> mc().setScreen(null));
        extra();
        step("start", 5, () -> server(s -> cmd(s, "gwopvp start")));
        shot("05_team_select", 40);
        step("skip the wait", 1, () -> server(s -> { if (Game.current != null && Game.current.phase == Game.Phase.TEAM_SELECT) Game.current.phaseLeft = 5; }));
        when("countdown", 900, () -> Game.current != null && Game.current.phase == Game.Phase.COUNTDOWN, () -> mc().setScreen(null));
        shot("06_intro", 25);
        step("look at the bomb", 1, () -> {
            for (net.minecraft.world.entity.Entity en : mc().level.entitiesForRendering())
                LOG.info("UITEST client entity {} at {} item {}", en.getType().toShortString(), en.position(),
                        en instanceof net.minecraft.world.entity.item.ItemEntity ie ? ie.getItem() : "-");
            LOG.info("UITEST client player {} yaw {}", mc().player.position(), mc().player.getYRot());
            mc().player.setYRot(31f);
            mc().player.setXRot(15f);
        });
        shot("06b_bomb", 30);
        shot("07_countdown", 70);
        when("playing", 900, () -> Game.current != null && Game.current.phase == Game.Phase.PLAYING, () -> server(UiTest::bombReport));
        shot("08_playing", 60);
        step("tab", 1, () -> mc().options.keyPlayerList.setDown(true));
        shot("09_scoreboard", 5);
        step("tab up", 1, () -> mc().options.keyPlayerList.setDown(false));
        step("bot positions", 40, () -> server(s -> {
            for (ServerPlayer p : s.getPlayerList().getPlayers()) LOG.info("UITEST {} at {} health {}", p.getGameProfile().getName(), p.position(), p.getHealth());
        }));
        for (int r = 1; r <= 2; r++) {
            final int round = r;
            when("round " + r + " live", 1500, () -> Game.current != null && Game.current.round == round && Game.current.phase == Game.Phase.PLAYING, () -> {});
            step("eliminate " + r, 10, () -> {
                burst("1" + round + "_round");
                server(UiTest::killEnemies);
            });
            shot("1" + r + "_round_hold", 60);
        }
        when("switching", 400, () -> Overlay.bannerVisible() && Overlay.bannerKind().equals("switching_sides"), () -> burst("13_switch"));
        shot("13_switch_hold", 40);
        when("round 3", 900, () -> Game.current != null && Game.current.round == 3 && Game.current.phase == Game.Phase.COUNTDOWN, () -> {});
        shot("14_round3_countdown", 30);
        step("stop", 5, () -> server(s -> cmd(s, "gwopvp stop")));
        step("after stop", 60, () -> mc().setScreen(null));
        // without the marker and with a wall right in front of the spawn the bomb has to go to a free side
        when("match over", 600, () -> Game.current == null, () -> {});
        step("no marker", 20, () -> server(s -> {
            ArenaData.get(s).points.remove(ArenaData.BOMB_START);
            end2120.gwopvp.item.MarkerItem.syncMarkers(s);
            cmd(s, "fill -2 -60 3 2 -58 3 stone");
            cmd(s, "gwopvp start");
        }));
        step("skip the wait 2", 40, () -> server(s -> { if (Game.current != null && Game.current.phase == Game.Phase.TEAM_SELECT) Game.current.phaseLeft = 5; }));
        when("countdown 2", 900, () -> Game.current != null && Game.current.phase == Game.Phase.COUNTDOWN, () -> server(UiTest::bombReport));
        shot("15_default_bomb", 20);
        step("stop 2", 5, () -> server(s -> cmd(s, "gwopvp stop")));
        step("quit", 10, () -> {
            LOG.info("UITEST done");
            mc().stop();
        });
    }

    /** Loadout screen, markers in the world, and the result screen at exact moments. */
    private void extra() {
        step("open loadout", 5, () -> server(s -> ServerNet.openLoadout(me(s))));
        shot("04_loadout", 20);
        step("close loadout", 1, () -> mc().setScreen(null));
        step("bomb marker", 5, () -> server(s -> {
            ArenaData d = ArenaData.get(s);
            d.points.put(ArenaData.BOMB_START, new ArenaData.Marker(Level.OVERWORLD, new BlockPos(-3, -60, 5), 0f));
            d.setDirty();
            end2120.gwopvp.item.MarkerItem.syncMarkers(s);
            cmd(s, "tp @s 1 -60 -3 20 15");
            me(s).getInventory().setItem(0, new net.minecraft.world.item.ItemStack(end2120.gwopvp.GwoPvp.BOMB_START_MARKER.get()));
            me(s).inventoryMenu.broadcastChanges();
        }));
        step("select marker", 5, () -> mc().player.getInventory().selected = 0);
        shot("04b_bomb_marker", 20);
        step("clear hand", 1, () -> server(s -> { me(s).getInventory().clearContent(); cmd(s, "tp @s 0 -60 0 0 0"); }));
        step("settle", 20, () -> {});
        frames("round_win", 0, Mode.SEARCH_AND_DESTROY, 100, new int[]{70, 140, 170, 210, 380, 520, 900, 2500, 3300, 4200});
        frames("switching_sides", 0, Mode.SEARCH_AND_DESTROY, 60, new int[]{160, 1200, 2500});
        frames("round_loss", 0, Mode.GUN_FIGHT, 100, new int[]{2500});
        frames("victory", 0, Mode.DEATHMATCH, 160, new int[]{2500});
        frames("defeat", 0, Mode.DEATHMATCH, 160, new int[]{2500});
        frames("draw", 0, Mode.GUN_FIGHT, 160, new int[]{2500});
        frames("place", 2, Mode.FREE_FOR_ALL, 160, new int[]{2500});
        step("clock back", 1, () -> { Overlay.clock = System::currentTimeMillis; Overlay.reset(); });
    }

    /** Freezes the overlay clock at the given ages of one banner and takes a picture of each. */
    private void frames(String kind, int place, Mode mode, int duration, int[] ages) {
        final long t0 = 1_000_000L;
        for (int age : ages) {
            step("frame " + kind + " " + age, 2, () -> {
                CompoundTag t = banner(kind, place, mode);
                t.putInt("duration", duration);
                Overlay.clock = () -> t0;
                Overlay.banner(t);
                Overlay.clock = () -> t0 + age;
            });
            shot("30_" + kind + "_" + String.format("%04d", age), 2);
        }
    }

    private void burst(String prefix) {
        burst = prefix;
        burstStart = System.currentTimeMillis();
        burstEnd = burstStart + 2500;
    }

    private static CompoundTag banner(String kind, int place, Mode mode) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", kind);
        t.putInt("place", place);
        t.putString("reason", kind.startsWith("round") ? (kind.equals("round_win") ? "gwopvp.reason.defused" : "gwopvp.reason.eliminated")
                : mode == Mode.DEATHMATCH ? "gwopvp.reason.score_limit" : "gwopvp.reason.time");
        ListTag a = new ListTag();
        a.add(StringTag.valueOf("ALPHA"));
        t.put("args", a);
        t.putInt("duration", 100);
        t.putInt("mode", mode.ordinal());
        t.putInt("round", 3);
        boolean win = kind.equals("round_win") || kind.equals("victory") || kind.equals("switching_sides"), even = kind.equals("draw");
        t.putInt("left", mode == Mode.DEATHMATCH ? (win ? 50 : 48) : win ? 2 : even ? 3 : 1);
        t.putInt("right", mode == Mode.DEATHMATCH ? (win ? 43 : 50) : win ? 0 : 3);
        t.putInt("target", mode == Mode.DEATHMATCH ? 50 : mode == Mode.FREE_FOR_ALL ? 0 : 6);
        t.putString("leftName", "ALPHA");
        t.putString("rightName", "BRAVO");
        return t;
    }

    private static void bombReport(MinecraftServer s) {
        Game g = Game.current;
        LOG.info("UITEST bomb state {} dropped at {} attacker team {}", g.bomb, g.droppedBombPos(), g.attackerTeam);
    }

    private static void killEnemies(MinecraftServer s) {
        Game g = Game.current;
        int my = g.players.get(me(s).getUUID()).team;
        for (ServerPlayer p : new ArrayList<>(s.getPlayerList().getPlayers())) {
            var gp = g.players.get(p.getUUID());
            if (gp != null && gp.team != my) p.kill();
        }
    }

    private void tick() {
        try {
            if (!started) {
                if (mc().screen instanceof TitleScreen && ++waited > 20) {
                    started = true;
                    waited = 0;
                    LOG.info("UITEST creating world");
                    mc().createWorldOpenFlows().createFreshLevel("uitest",
                            new LevelSettings("uitest", GameType.CREATIVE, false, Difficulty.EASY, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                            new WorldOptions(1L, false, false),
                            reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                            mc().screen);
                }
                return;
            }
            if (++total > 20 * 60 * 7) {
                LOG.error("UITEST timeout at step {}", index < steps.size() ? steps.get(index).name() : "end");
                pendingShot = "99_timeout";
                if (total > 20 * 60 * 7 + 40) mc().stop();
                return;
            }
            if (index >= steps.size() || pendingShot != null) return; // nothing changes until the picture is saved
            Step st = steps.get(index);
            waited++;
            if (waited < st.min()) return;
            boolean ok = st.when().getAsBoolean();
            if (!ok && waited < st.max()) return;
            if (!ok) LOG.error("UITEST gave up waiting for: {}", st.name());
            LOG.info("UITEST step {} ({} ticks)", st.name(), waited);
            waited = 0;
            index++;
            st.action().run();
        } catch (Throwable t) {
            LOG.error("UITEST step failed", t);
        }
    }

    private void frame() {
        if (pendingShot != null) {
            save(pendingShot);
            pendingShot = null;
        }
        if (burst != null) {
            long now = System.currentTimeMillis();
            if (now > burstEnd) burst = null;
            else if (Overlay.bannerVisible()) save(burst + "_" + String.format("%05d", now - burstStart));
        }
    }

    private static void save(String name) {
        try (NativeImage img = Screenshot.takeScreenshot(mc().getMainRenderTarget())) {
            File f = new File(mc().gameDirectory, "shots/" + name + ".png");
            f.getParentFile().mkdirs();
            img.writeToFile(f);
            LOG.info("UITEST saved {}", f.getName());
        } catch (Throwable t) {
            LOG.error("UITEST screenshot failed", t);
        }
    }
}

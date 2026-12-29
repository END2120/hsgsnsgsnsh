package end2120.gwopvp.bot;

import com.mojang.authlib.GameProfile;
import end2120.gwopvp.ArenaData;
import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.PvpSettings;
import end2120.gwopvp.compat.GwoCompat;
import end2120.gwopvp.game.Game;
import end2120.gwopvp.game.GamePlayer;
import end2120.gwopvp.game.PlayerStore;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Server-side bots. Each bot is a real player entity (listed in the tab list, hit by GWO weapons, scored like
 * anyone) with a connection that goes nowhere; its movement is simulated on the server every tick.
 * The number of bots per team and their difficulty come from the match settings.
 */
public final class Bots {
    private Bots() {}

    public static final int MAX_PER_TEAM = 6;
    private static final String[][] NAMES = {
            {"Bot_Ace", "Bot_Blaze", "Bot_Cobra", "Bot_Dash", "Bot_Echo", "Bot_Flint"},
            {"Bot_Ghost", "Bot_Hawk", "Bot_Iron", "Bot_Jinx", "Bot_Knox", "Bot_Lynx"}};
    /** Guns bots like: automatic rifles, SMGs, LMGs, shotguns (no launchers, crossbows, snipers, akimbo). */
    private static final Set<String> GOOD_CATEGORIES = Set.of("assault_rifle", "submachine_gun", "light_machine_gun", "battle_rifle", "shotgun");
    private static final ClientInformation INFO = new ClientInformation("en_us", 2, ChatVisiblity.HIDDEN, true, 0x7F,
            HumanoidArm.RIGHT, false, true);

    private static final Map<UUID, BotBrain> BRAINS = new LinkedHashMap<>();
    private static final Set<UUID> PENDING_REMOVE = new HashSet<>();
    /** Last gunshot of every player: position and server tick (bots hear shots). */
    private static final Map<UUID, Object[]> SHOTS = new HashMap<>();
    private static final Map<Integer, Character> ATTACK_PLAN = new HashMap<>();
    private static final Random RANDOM = new Random();

    public static boolean isBot(UUID id) { return BRAINS.containsKey(id); }

    public static boolean isBot(ServerPlayer sp) { return BRAINS.containsKey(sp.getUUID()); }

    /** The team a bot was added for (0 / 1), or -1 for players. */
    public static int preferredTeam(UUID id) {
        BotBrain b = BRAINS.get(id);
        return b == null ? -1 : b.team;
    }

    public static int count(int team) {
        int n = 0;
        for (BotBrain b : BRAINS.values()) if (b.team == team) n++;
        return n;
    }

    public static List<String> names() {
        List<String> out = new ArrayList<>();
        for (BotBrain b : BRAINS.values()) out.add(b.name + " (" + (b.team == 0 ? "A" : "B") + ", " + b.difficulty.name() + ")");
        return out;
    }

    private static UUID uuidFor(String name) {
        return UUID.nameUUIDFromBytes(("gwopvp-bot:" + name).getBytes(StandardCharsets.UTF_8));
    }

    // =====================================================================
    // keeping the bot count in line with the settings
    // =====================================================================

    /** Adds or removes bots so that each team has the number set in the match settings (none when PvP is off). */
    public static void sync(MinecraftServer server) {
        PvpSettings s = ArenaData.get(server).settings;
        int[] want = s.enabled ? new int[]{s.botsA, s.botsB} : new int[]{0, 0};
        BotDifficulty[] diff = {BotDifficulty.byOrdinal(s.botDifficultyA), BotDifficulty.byOrdinal(s.botDifficultyB)};
        for (int t = 0; t < 2; t++) {
            for (int i = 0; i < MAX_PER_TEAM; i++) {
                String name = NAMES[t][i];
                UUID id = uuidFor(name);
                boolean should = i < want[t];
                BotBrain b = BRAINS.get(id);
                if (should && b == null) spawn(server, name, id, t, diff[t]);
                else if (!should && b != null) remove(server, id);
                else if (b != null) b.difficulty = diff[t];
            }
        }
    }

    public static void removeAll(MinecraftServer server) {
        for (UUID id : new ArrayList<>(BRAINS.keySet())) remove(server, id);
        SHOTS.clear();
        ATTACK_PLAN.clear();
    }

    static void requestRemove(UUID id) {
        PENDING_REMOVE.add(id);
    }

    // =====================================================================
    // spawning and removal
    // =====================================================================

    private static void spawn(MinecraftServer server, String name, UUID id, int team, BotDifficulty difficulty) {
        PlayerList list = server.getPlayerList();
        if (list.getPlayer(id) != null) return;
        try {
            ServerLevel level = spawnLevel(server);
            Vec3 pos = spawnPosition(server, level);
            GameProfile profile = new GameProfile(id, name);
            ServerPlayer bot = new ServerPlayer(server, level, profile, INFO);
            BotConnection connection = new BotConnection();
            new BotListener(server, connection, bot, CommonListenerCookie.createInitial(profile, false));
            bot.moveTo(pos.x, pos.y, pos.z, RANDOM.nextFloat() * 360f, 0f);
            BRAINS.put(id, new BotBrain(id, name, team, difficulty));

            // same order as a real login: tab list entry first, then the entity
            list.broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(bot)));
            players(list).add(bot);
            byUuid(list).put(id, bot);
            level.addNewPlayer(bot);
            bot.initInventoryMenu();
            bot.setGameMode(GameType.ADVENTURE);
            giveLoadout(bot);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(bot));
            GwoBridge.verify(bot);
        } catch (Throwable t) {
            BRAINS.remove(id);
            GwoPvp.LOGGER.error("GWO PvP: could not add bot {}", name, t);
        }
    }

    private static void remove(MinecraftServer server, UUID id) {
        BRAINS.remove(id);
        PENDING_REMOVE.remove(id);
        SHOTS.remove(id);
        PlayerList list = server.getPlayerList();
        ServerPlayer bot = list.getPlayer(id);
        GwoBridge.unverify(id);
        if (bot == null) return;
        try {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(bot));
            bot.getAdvancements().stopListening();
            bot.serverLevel().removePlayerImmediately(bot, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            players(list).remove(bot);
            byUuid(list).remove(id);
            list.broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(id)));
        } catch (Throwable t) {
            GwoPvp.LOGGER.error("GWO PvP: could not remove bot {}", bot.getGameProfile().getName(), t);
        }
    }

    private static ServerLevel spawnLevel(MinecraftServer server) {
        ArenaData.Marker lobby = ArenaData.get(server).points.get(ArenaData.LOBBY_SPAWN);
        ServerLevel l = lobby == null ? null : server.getLevel(lobby.dim());
        if (l != null) return l;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (!isBot(p)) return p.serverLevel();
        return server.overworld();
    }

    /** Lobby spawn if there is one, else next to a real player, else the world spawn. */
    private static Vec3 spawnPosition(MinecraftServer server, ServerLevel level) {
        ArenaData data = ArenaData.get(server);
        ArenaData.Marker lobby = data.points.get(ArenaData.LOBBY_SPAWN);
        if (lobby != null && lobby.dim().equals(level.dimension())) return Vec3.atBottomCenterOf(lobby.pos());
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!isBot(p) && p.level() == level) return p.position().add(RANDOM.nextDouble() * 4 - 2, 0, RANDOM.nextDouble() * 4 - 2);
        }
        BlockPos s = level.getSharedSpawnPos();
        return Vec3.atBottomCenterOf(s);
    }

    /** A random gun bots handle well (plus a pistol), honouring weapon bans. */
    private static void giveLoadout(ServerPlayer bot) {
        PvpSettings s = ArenaData.get(bot.server).settings;
        List<String> good = new ArrayList<>(), any = new ArrayList<>();
        String pistol = null;
        for (ResourceLocation id : GwoCompat.weaponIds()) {
            String k = id.toString();
            if (s.bannedWeapons.contains(k) || GwoCompat.isMelee(id) || id.getPath().endsWith("_dual")) continue;
            String cat = GwoCompat.category(id);
            if (GOOD_CATEGORIES.contains(cat)) good.add(k);
            if (!cat.equals("launcher")) any.add(k);
            if (cat.equals("pistol") && pistol == null) pistol = k;
        }
        List<String> pool = good.isEmpty() ? any : good;
        List<String> weapons = new ArrayList<>();
        if (!pool.isEmpty()) weapons.add(pool.get(RANDOM.nextInt(pool.size())));
        if (pistol != null && !weapons.contains(pistol)) weapons.add(pistol);
        PlayerStore.setLoadout(bot, weapons, List.of());
    }

    // =====================================================================
    // ticking
    // =====================================================================

    public static void tick(MinecraftServer server) {
        if (!PENDING_REMOVE.isEmpty()) for (UUID id : new ArrayList<>(PENDING_REMOVE)) remove(server, id);
        if (BRAINS.isEmpty()) return;
        long now = server.getTickCount();
        PlayerList list = server.getPlayerList();
        for (BotBrain brain : new ArrayList<>(BRAINS.values())) {
            ServerPlayer bot = list.getPlayer(brain.id);
            if (bot == null) continue;
            try {
                if (!bot.isAlive()) {
                    // what the client does at once with immediate respawn
                    if (bot.deathTime >= 2) {
                        ServerPlayer fresh = list.respawn(bot, false, Entity.RemovalReason.KILLED);
                        if (fresh.connection instanceof ServerGamePacketListenerImpl l) l.player = fresh;
                        GwoBridge.verify(fresh);
                        brain.onRespawn();
                        bot = fresh;
                    }
                }
                brain.tick(bot, now);
                bot.doTick();
                if (now % 10 == 0) bot.serverLevel().getChunkSource().move(bot);
            } catch (Throwable t) {
                GwoPvp.LOGGER.debug("bot tick failed", t);
            }
        }
    }

    // =====================================================================
    // shared knowledge
    // =====================================================================

    /** A gunshot: bots within earshot learn where the shooter is. */
    public static void onShot(ServerPlayer shooter) {
        if (BRAINS.isEmpty() || shooter == null) return;
        SHOTS.put(shooter.getUUID(), new Object[]{shooter.position(), (long) shooter.server.getTickCount()});
    }

    static boolean heard(ServerPlayer shooter, ServerPlayer listener, long now, double range) {
        Object[] s = SHOTS.get(shooter.getUUID());
        if (s == null || now - (long) s[1] > 40) return false;
        return ((Vec3) s[0]).distanceTo(listener.position()) <= range;
    }

    /** Objective the attacking bots go for this round (decided once per round). */
    static char attackSite(Game game, ArenaData data) {
        if (data.objectives.isEmpty()) return 0;
        int key = System.identityHashCode(game) * 31 + game.round;
        return ATTACK_PLAN.computeIfAbsent(key, k -> {
            List<Character> sites = new ArrayList<>(data.objectives.keySet());
            return sites.get(RANDOM.nextInt(sites.size()));
        });
    }

    /** The living attacking bot closest to the dropped bomb (that one fetches it). */
    static ServerPlayer closestAttackerBot(Game game, Vec3 pos) {
        ServerPlayer best = null;
        double bestD = Double.MAX_VALUE;
        for (BotBrain b : BRAINS.values()) {
            ServerPlayer p = game.server.getPlayerList().getPlayer(b.id);
            GamePlayer gp = p == null ? null : game.players.get(p.getUUID());
            if (gp == null || !gp.alive || !gp.participant || gp.team != game.attackerTeam || p.isSpectator()) continue;
            double d = p.position().distanceToSqr(pos);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    // =====================================================================
    // player list internals (NeoForge only exposes a read-only view)
    // =====================================================================

    private static Field playersField, byUuidField;

    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> players(PlayerList list) throws ReflectiveOperationException {
        if (playersField == null) {
            playersField = PlayerList.class.getDeclaredField("players");
            playersField.setAccessible(true);
        }
        return (List<ServerPlayer>) playersField.get(list);
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, ServerPlayer> byUuid(PlayerList list) throws ReflectiveOperationException {
        if (byUuidField == null) {
            byUuidField = PlayerList.class.getDeclaredField("playersByUUID");
            byUuidField.setAccessible(true);
        }
        return (Map<UUID, ServerPlayer>) byUuidField.get(list);
    }
}

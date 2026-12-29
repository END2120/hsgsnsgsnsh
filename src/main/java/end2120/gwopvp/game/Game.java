package end2120.gwopvp.game;

import end2120.gwopvp.ArenaData;
import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.Mode;
import end2120.gwopvp.PvpSettings;
import end2120.gwopvp.TeamMode;
import end2120.gwopvp.compat.GwoCompat;
import end2120.gwopvp.compat.Perks;
import end2120.gwopvp.net.Net;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** One running match. {@link #current} is null when no match is running. */
public final class Game {
    public enum Phase { TEAM_SELECT, PREPARE, COUNTDOWN, PLAYING, ROUND_END, GAME_END }

    public enum BombState { NONE, DROPPED, CARRIED, PLANTED, DEFUSED, DETONATED }

    public static final int TEAM_SELECT_TICKS = 20 * 20;
    public static final int FIRST_COUNTDOWN = 10 * 20;
    public static final int ROUND_COUNTDOWN = 5 * 20;
    public static final int ROUND_BANNER = 5 * 20;
    public static final int SWITCH_BANNER = 3 * 20;
    public static final int GAME_BANNER = 8 * 20;
    public static final int PLANT_TICKS = 10 * 20;
    public static final int BOMB_TIMER = 50 * 20;
    /** Plant zone: square of +-3 m around the objective (any height). */
    public static final double PLANT_HALF = 3.0;
    public static final double DEFUSE_RANGE = 3.0;
    public static final int FADE_OUT = 8, FADE_HOLD = 6, FADE_IN = 12;

    public static Game current;

    public final MinecraftServer server;
    public final PvpSettings s;
    public final Mode mode;
    public final Map<UUID, GamePlayer> players = new LinkedHashMap<>();
    public Phase phase;
    public long tick;
    /** Ticks left in the current phase (team select, countdown, banners). */
    public int phaseLeft;
    /** Ticks left on the match / round clock. */
    public int clock;
    public final int[] teamScore = new int[2];
    public int round;
    public int attackerTeam;
    private final Random random = new Random();
    private final List<Task> tasks = new ArrayList<>();
    private boolean dirty = true;
    private boolean pendingSwitch;
    private final boolean[] teamPresent = new boolean[2];

    // gun fight weapons shared by everyone
    private final List<ItemStack> gunfightKit = new ArrayList<>();

    // search and destroy bomb
    public BombState bomb = BombState.NONE;
    public UUID bombCarrier;
    private ItemEntity bombEntity;
    private ItemEntity plantedEntity;
    public Vec3 plantedPos;
    public ServerLevel plantedLevel;
    public char plantedSite;

    private record Task(long at, Runnable run) {}

    private Game(MinecraftServer server, PvpSettings settings) {
        this.server = server;
        this.s = settings;
        this.mode = settings.mode;
    }

    public static boolean active() { return current != null; }

    public static GamePlayer player(ServerPlayer sp) {
        return current == null ? null : current.players.get(sp.getUUID());
    }

    /** True while the player takes part in a match (alive or waiting to respawn). */
    public static boolean participant(ServerPlayer sp) {
        GamePlayer gp = player(sp);
        return gp != null && gp.participant;
    }

    // =====================================================================
    // start / stop
    // =====================================================================

    public static Component start(MinecraftServer server) {
        if (current != null) return Component.translatable("gwopvp.msg.already_running");
        if (!ArenaData.enabled(server)) return Component.translatable("gwopvp.msg.disabled");
        ArenaData data = ArenaData.get(server);
        PvpSettings settings = data.settings.copy();
        settings.clamp();
        Game g = new Game(server, settings);
        List<ServerPlayer> online = new ArrayList<>(server.getPlayerList().getPlayers());
        if (online.isEmpty()) return Component.translatable("gwopvp.msg.no_players");
        for (ServerPlayer sp : online) {
            g.players.put(sp.getUUID(), new GamePlayer(sp.getUUID(), sp.getGameProfile().getName()));
        }
        current = g;
        data.savedRules = g.captureRules();
        data.setDirty();
        if (g.mode.teams && settings.teamMode == TeamMode.FREE) {
            g.phase = Phase.TEAM_SELECT;
            g.phaseLeft = TEAM_SELECT_TICKS;
            for (ServerPlayer sp : online) PlayerStore.snapshot(sp);
            g.sendTeamChoice(true);
        } else {
            g.assignTeams(data);
            g.beginMatch();
        }
        List<Character> missing = g.missingMarkers(data);
        if (!missing.isEmpty()) {
            g.broadcast(Component.translatable("gwopvp.msg.missing_markers", missing.toString()).withStyle(ChatFormatting.YELLOW));
        }
        return Component.translatable("gwopvp.msg.started", Component.translatable(g.mode.key()));
    }

    private List<Character> missingMarkers(ArenaData data) {
        List<Character> out = new ArrayList<>();
        String need = switch (mode) {
            case DEATHMATCH -> "ABCD";
            case FREE_FOR_ALL -> "ABCDEF";
            default -> "AB";
        };
        for (char c : need.toCharArray()) if (!data.spawns.containsKey(c)) out.add(c);
        return out;
    }

    /** {@code /gwopvp stop}: ends the match as a draw. */
    public static Component stop() {
        Game g = current;
        if (g == null) return Component.translatable("gwopvp.msg.not_running");
        if (g.phase == Phase.TEAM_SELECT || g.phase == Phase.GAME_END) {
            g.finish();
        } else {
            g.endGame(-1, "gwopvp.reason.stopped");
        }
        return Component.translatable("gwopvp.msg.stopped");
    }

    private CompoundTag captureRules() {
        GameRules r = server.getGameRules();
        CompoundTag t = new CompoundTag();
        t.putBoolean("regen", r.getRule(GameRules.RULE_NATURAL_REGENERATION).get());
        t.putBoolean("respawn", r.getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).get());
        return t;
    }

    public static void restoreRules(MinecraftServer server, CompoundTag t) {
        if (t == null || t.isEmpty()) return;
        GameRules r = server.getGameRules();
        r.getRule(GameRules.RULE_NATURAL_REGENERATION).set(t.getBoolean("regen"), server);
        r.getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(t.getBoolean("respawn"), server);
    }

    // =====================================================================
    // teams
    // =====================================================================

    private int perTeamCap() {
        return s.players > 0 ? s.players : Integer.MAX_VALUE;
    }

    private void assignTeams(ArenaData data) {
        List<GamePlayer> list = new ArrayList<>(players.values());
        Collections.shuffle(list, random);
        if (!mode.teams) {
            int cap = s.players > 0 ? s.players : Integer.MAX_VALUE;
            int n = 0;
            for (GamePlayer gp : list) {
                gp.team = 0;
                gp.participant = n++ < cap;
            }
            return;
        }
        int cap = perTeamCap();
        int[] count = new int[2];
        List<GamePlayer> rest = new ArrayList<>();
        for (GamePlayer gp : list) {
            int want = -1;
            if (s.teamMode == TeamMode.ADMIN) {
                Integer a = data.adminTeams.get(gp.id);
                if (a != null) want = a;
            } else if (s.teamMode == TeamMode.FREE && gp.teamPicked) {
                want = gp.team;
            }
            if (want == -1) want = end2120.gwopvp.bot.Bots.preferredTeam(gp.id); // bots play for the team they were added to
            if (want == 2) {
                gp.participant = false;
            } else if ((want == 0 || want == 1) && count[want] < cap) {
                gp.team = want;
                gp.participant = true;
                count[want]++;
            } else {
                rest.add(gp);
            }
        }
        for (GamePlayer gp : rest) {
            int t = count[0] <= count[1] ? 0 : 1;
            if (count[t] >= cap) t = 1 - t;
            if (count[t] >= cap) {
                gp.participant = false;
                continue;
            }
            gp.team = t;
            gp.participant = true;
            count[t]++;
        }
    }

    /** Team choice window state (free team mode). */
    private void sendTeamChoice(boolean open) {
        int total = (int) players.values().stream().count();
        int cap = Math.min(perTeamCap(), (total + 1) / 2);
        int[] count = new int[2];
        for (GamePlayer gp : players.values()) if (gp.teamPicked) count[gp.team]++;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            if (gp == null) continue;
            CompoundTag t = new CompoundTag();
            t.putBoolean("open", open);
            t.putString("a", s.teamA);
            t.putString("b", s.teamB);
            t.putInt("countA", count[0]);
            t.putInt("countB", count[1]);
            t.putInt("cap", cap);
            t.putInt("left", phaseLeft);
            t.putInt("mine", gp.teamPicked ? gp.team : -1);
            Net.send(sp, "team_choice", t);
        }
    }

    public void pickTeam(ServerPlayer sp, int team) {
        if (phase != Phase.TEAM_SELECT || (team != 0 && team != 1)) return;
        GamePlayer gp = players.get(sp.getUUID());
        if (gp == null) return;
        int total = players.size();
        int cap = Math.min(perTeamCap(), (total + 1) / 2);
        int count = 0;
        for (GamePlayer o : players.values()) if (o != gp && o.teamPicked && o.team == team) count++;
        if (count >= cap) {
            sp.displayClientMessage(Component.translatable("gwopvp.msg.team_full"), true);
            sendTeamChoice(true);
            return;
        }
        gp.team = team;
        gp.teamPicked = true;
        sendTeamChoice(true);
        if (players.values().stream().allMatch(p -> p.teamPicked || end2120.gwopvp.bot.Bots.isBot(p.id))) phaseLeft = Math.min(phaseLeft, 10);
    }

    // =====================================================================
    // match flow
    // =====================================================================

    private void beginMatch() {
        GameRules r = server.getGameRules();
        r.getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(true, server);
        r.getRule(GameRules.RULE_NATURAL_REGENERATION).set(autoHealOn(), server);
        for (GamePlayer gp : players.values()) {
            if (gp.participant) teamPresent[mode.teams ? gp.team : 0] = true;
        }
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            if (gp == null) continue;
            PlayerStore.snapshot(sp);
            if (gp.participant) {
                Effects.applyHealth(sp);
            } else {
                sp.setGameMode(GameType.SPECTATOR);
                sp.sendSystemMessage(Component.translatable("gwopvp.msg.spectating"));
            }
        }
        startRound(true);
    }

    public boolean autoHealOn() {
        return s.autoHeal && mode != Mode.GUN_FIGHT;
    }

    private void startRound(boolean first) {
        round++;
        cancelAllActions();
        if (mode == Mode.SEARCH_AND_DESTROY) {
            attackerTeam = ((round - 1) / 2) % 2 == 0 ? 0 : 1;
            clearBomb();
        }
        if (mode == Mode.GUN_FIGHT && (round - 1) % 2 == 0) rollGunfightKit();
        clock = s.timeLimit * 20;
        phase = Phase.PREPARE;
        phaseLeft = FADE_OUT + 2;
        for (GamePlayer gp : players.values()) {
            gp.contributors.clear();
            gp.respawnAt = -1;
            gp.plantProgress.clear();
            gp.defuseProgress = 0;
        }
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            if (gp != null && gp.participant) sendFade(sp);
        }
        final boolean firstRound = first;
        schedule(FADE_OUT, () -> {
            if (phase != Phase.PREPARE) return; // stopped meanwhile
            placeEveryone();
            if (mode == Mode.SEARCH_AND_DESTROY) spawnBomb();
            phase = Phase.COUNTDOWN;
            phaseLeft = firstRound ? FIRST_COUNTDOWN : ROUND_COUNTDOWN;
            dirty = true;
        });
        dirty = true;
    }

    /** Teleports every participant to the round start positions and hands out kits. */
    private void placeEveryone() {
        ArenaData data = ArenaData.get(server);
        Map<Character, Integer> used = new LinkedHashMap<>();
        List<Character> ffaLetters = new ArrayList<>();
        for (char c : ArenaData.SPAWN_LETTERS.toCharArray()) if (data.spawns.containsKey(c)) ffaLetters.add(c);
        Collections.shuffle(ffaLetters, random);
        int ffaIndex = 0;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            if (gp == null || !gp.participant) continue;
            char letter;
            if (mode == Mode.FREE_FOR_ALL) {
                letter = ffaLetters.isEmpty() ? 'A' : ffaLetters.get(ffaIndex++ % ffaLetters.size());
            } else if (mode == Mode.SEARCH_AND_DESTROY) {
                letter = gp.team == attackerTeam ? 'A' : 'B';
            } else {
                letter = gp.team == 0 ? 'A' : 'B';
            }
            int idx = used.merge(letter, 1, Integer::sum) - 1;
            spawnAt(sp, gp, data.spawns.get(letter), idx);
            Effects.setFrozen(sp, true);
        }
    }

    public void tick() {
        tick++;
        runTasks();
        switch (phase) {
            case TEAM_SELECT -> {
                if (phaseLeft == 100) playToAll(end2120.gwopvp.Sounds.START_COUNT.get(), 1.0f);
                if (--phaseLeft <= 0) {
                    sendTeamChoice(false);
                    assignTeams(ArenaData.get(server));
                    beginMatch();
                } else if (phaseLeft % 20 == 0) {
                    sendTeamChoice(true);
                }
            }
            case PREPARE -> {
            }
            case COUNTDOWN -> {
                if (phaseLeft == 100) playToAll(end2120.gwopvp.Sounds.START_COUNT.get(), 1.0f); // 5-4-3-2-1
                if (--phaseLeft <= 0) {
                    phase = Phase.PLAYING;
                    dirty = true;
                }
            }
            case PLAYING -> tickPlaying();
            case ROUND_END -> {
                if (--phaseLeft <= 0) afterRoundBanner();
            }
            case GAME_END -> {
                if (--phaseLeft <= 0) {
                    finish();
                    return;
                }
                if (phaseLeft == FADE_OUT) {
                    for (ServerPlayer sp : server.getPlayerList().getPlayers()) if (players.containsKey(sp.getUUID())) sendFade(sp);
                }
            }
        }
        tickPlayers();
        if (dirty || tick % 10 == 0) sendState();
    }

    private void tickPlaying() {
        clock--;
        if (clock == 200) startTimer();
        if (mode.respawn) {
            for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
                GamePlayer gp = players.get(sp.getUUID());
                if (gp != null && gp.participant && gp.respawnAt >= 0 && tick >= gp.respawnAt) {
                    gp.respawnAt = -1;
                    respawnWithFade(sp, gp);
                }
            }
        }
        switch (mode) {
            case DEATHMATCH -> {
                if (teamScore[0] >= s.killTarget || teamScore[1] >= s.killTarget) {
                    endGame(teamScore[0] >= s.killTarget ? 0 : 1, "gwopvp.reason.score_limit");
                } else if (clock <= 0) {
                    endGame(teamScore[0] == teamScore[1] ? -1 : (teamScore[0] > teamScore[1] ? 0 : 1), "gwopvp.reason.time");
                }
            }
            case FREE_FOR_ALL -> {
                if (clock <= 0) endFreeForAll();
            }
            case GUN_FIGHT -> tickGunfight();
            case SEARCH_AND_DESTROY -> tickSearchAndDestroy();
        }
    }

    private void tickPlayers() {
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            if (gp == null || !gp.participant) continue;
            boolean frozen = phase != Phase.PLAYING || gp.action != null;
            if (gp.alive && !sp.isSpectator()) {
                Effects.setFrozen(sp, frozen);
                if (gp.action != null) tickAction(sp, gp);
                if (phase == Phase.PLAYING && autoHealOn() && sp.getHealth() <= 6f && tick - gp.lastDamage >= 100
                        && sp.getHealth() > 0f) {
                    sp.setHealth(sp.getMaxHealth());
                }
                if (tick % 20 == 0) {
                    sp.getFoodData().setFoodLevel(20);
                    sp.getFoodData().setSaturation(0f);
                    if (phase == Phase.PLAYING || phase == Phase.COUNTDOWN) Perks.set(sp, perksFor(sp));
                }
            }
            if (gp.boostUntil >= 0 && tick >= gp.boostUntil) {
                gp.boostUntil = -1;
                dirty = true;
            }
        }
    }

    // ---------------------------------------------------------------- gun fight
    private void rollGunfightKit() {
        gunfightKit.clear();
        List<ResourceLocation> pool = new ArrayList<>();
        for (ResourceLocation id : GwoCompat.weaponIds()) {
            if (!s.bannedWeapons.contains(id.toString()) && !GwoCompat.isMelee(id)) pool.add(id);
        }
        Collections.shuffle(pool, random);
        net.minecraft.util.RandomSource rnd = net.minecraft.util.RandomSource.create(random.nextLong());
        for (int i = 0; i < Math.min(s.weaponCount, pool.size()); i++) {
            ItemStack w = GwoCompat.createLoaded(pool.get(i), null);
            if (w.isEmpty()) continue;
            GwoCompat.randomizeAttachments(w, rnd);
            GwoCompat.fill(w);
            gunfightKit.add(w);
        }
    }

    private void tickGunfight() {
        int[] alive = aliveCounts();
        boolean aOut = teamPresent[0] && alive[0] == 0, bOut = teamPresent[1] && alive[1] == 0;
        if (aOut && bOut) {
            endRound(-1, "gwopvp.reason.eliminated_both");
        } else if (aOut || bOut) {
            int w = aOut ? 1 : 0;
            endRound(w, "gwopvp.reason.eliminated", s.teamName(1 - w));
        } else if (clock <= 0) {
            float[] hp = new float[2];
            for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
                GamePlayer gp = players.get(sp.getUUID());
                if (gp != null && gp.participant && gp.alive && !sp.isSpectator()) hp[gp.team] += sp.getHealth();
            }
            if (Math.abs(hp[0] - hp[1]) < 0.01f) endRound(-1, "gwopvp.reason.time_draw");
            else endRound(hp[0] > hp[1] ? 0 : 1, "gwopvp.reason.health");
        }
    }

    // ---------------------------------------------------------------- search and destroy
    private void tickSearchAndDestroy() {
        int defender = 1 - attackerTeam;
        if (bomb == BombState.PLANTED) {
            if (clock <= 0) {
                detonate();
                endRound(attackerTeam, "gwopvp.reason.detonated");
                return;
            }
        } else {
            updateBombCarrier();
        }
        int[] alive = aliveCounts();
        boolean attOut = teamPresent[attackerTeam] && alive[attackerTeam] == 0;
        boolean defOut = teamPresent[defender] && alive[defender] == 0;
        if (defOut) {
            endRound(attackerTeam, "gwopvp.reason.eliminated", s.teamName(defender));
        } else if (attOut && bomb != BombState.PLANTED) {
            endRound(defender, "gwopvp.reason.eliminated", s.teamName(attackerTeam));
        } else if (clock <= 0 && bomb != BombState.PLANTED) {
            endRound(defender, "gwopvp.reason.time_defended");
        }
    }

    /**
     * The bomb at the start of a round (and when it got lost): exactly on the bomb start marker if there is one,
     * else a few blocks in front of the attackers' spawn.
     */
    private void spawnBomb() {
        ArenaData data = ArenaData.get(server);
        ArenaData.Marker set = data.points.get(ArenaData.BOMB_START);
        ServerLevel level = set == null ? null : server.getLevel(set.dim());
        Vec3 at;
        if (level != null) {
            at = Vec3.atBottomCenterOf(set.pos());
        } else {
            ArenaData.Marker a = data.spawns.get('A');
            level = a == null ? server.overworld() : server.getLevel(a.dim());
            if (level == null) level = server.overworld();
            at = defaultBombSpot(level, a == null ? Vec3.atBottomCenterOf(level.getSharedSpawnPos()) : Vec3.atBottomCenterOf(a.pos()), a == null ? 0 : a.yaw());
        }
        ItemEntity e = new ItemEntity(level, at.x, at.y + 0.1, at.z, new ItemStack(GwoPvp.BOMB.get()));
        e.setDeltaMovement(Vec3.ZERO);
        e.setUnlimitedLifetime();
        e.setGlowingTag(true);
        level.addFreshEntity(e);
        bombEntity = e;
        bomb = BombState.DROPPED;
        bombCarrier = null;
        dirty = true;
    }

    /**
     * 3 to 4.5 blocks from the spawn, in front if possible, else turning to the sides: on the same floor (no ledges)
     * with nothing between it and the spawn, so it never ends up behind a wall or a storey below.
     */
    private static Vec3 defaultBombSpot(ServerLevel level, Vec3 base, float yaw) {
        for (int turn : new int[]{0, 45, -45, 90, -90, 135, -135, 180}) {
            float a = (yaw + turn) * Mth.DEG_TO_RAD;
            double dx = -Mth.sin(a), dz = Mth.cos(a);
            for (double dist : new double[]{4.5, 4.0, 3.5, 3.0}) {
                boolean ok = true;
                for (double d = 0.5; d <= dist + 0.01 && ok; d += 0.5) {
                    BlockPos p = BlockPos.containing(base.x + dx * d, base.y + 0.1, base.z + dz * d);
                    ok = level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                            && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                            && !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()
                            && level.getFluidState(p).isEmpty();
                }
                if (ok) return new Vec3(base.x + dx * dist, base.y, base.z + dz * dist);
            }
        }
        return base; // boxed in: right at the spawn
    }

    private void clearBomb() {
        if (bombEntity != null) bombEntity.discard();
        if (plantedEntity != null) plantedEntity.discard();
        bombEntity = null;
        plantedEntity = null;
        plantedPos = null;
        plantedLevel = null;
        bombCarrier = null;
        bomb = BombState.NONE;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) removeBombs(sp);
    }

    private static boolean isBomb(ItemStack s) { return !s.isEmpty() && s.is(GwoPvp.BOMB.get()); }

    private static int removeBombs(ServerPlayer sp) {
        int n = 0;
        var inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (isBomb(inv.getItem(i))) {
                n += inv.getItem(i).getCount();
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
        return n;
    }

    public static boolean hasBomb(ServerPlayer sp) {
        var inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (isBomb(inv.getItem(i))) return true;
        return false;
    }

    private void updateBombCarrier() {
        UUID carrier = null;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            boolean attacker = gp != null && gp.participant && gp.alive && gp.team == attackerTeam && !sp.isSpectator();
            if (!hasBomb(sp)) continue;
            if (attacker && carrier == null) carrier = sp.getUUID();
            else removeBombs(sp);
        }
        BombState before = bomb;
        UUID beforeCarrier = bombCarrier;
        if (carrier != null) {
            bomb = BombState.CARRIED;
            bombCarrier = carrier;
            if (bombEntity != null && bombEntity.isAlive()) bombEntity.discard();
            bombEntity = null;
        } else if (bombEntity != null && bombEntity.isAlive()) {
            bomb = BombState.DROPPED;
            bombCarrier = null;
        } else if (bomb == BombState.CARRIED || bomb == BombState.DROPPED || bomb == BombState.NONE) {
            // the bomb vanished (void, lava, ...): put it back at the attackers' spawn
            spawnBomb();
        }
        if (before != bomb || !java.util.Objects.equals(beforeCarrier, bombCarrier)) dirty = true;
    }

    /** A dropped bomb item entity appeared (death drop or toss). */
    public void trackBombEntity(ItemEntity e) {
        e.setUnlimitedLifetime();
        e.setGlowingTag(true);
        bombEntity = e;
        bomb = BombState.DROPPED;
        bombCarrier = null;
        dirty = true;
    }

    /** Where the bomb lies when nobody carries it, else null. */
    public Vec3 droppedBombPos() {
        return bomb == BombState.DROPPED && bombEntity != null && bombEntity.isAlive() ? bombEntity.position() : null;
    }

    public boolean canPickUpBomb(ServerPlayer sp) {
        if (mode != Mode.SEARCH_AND_DESTROY) return false;
        GamePlayer gp = players.get(sp.getUUID());
        return gp != null && gp.participant && gp.alive && gp.team == attackerTeam && phase == Phase.PLAYING
                && bomb != BombState.PLANTED;
    }

    private void detonate() {
        if (plantedLevel == null || plantedPos == null) return;
        plantedLevel.sendParticles(ParticleTypes.EXPLOSION_EMITTER, plantedPos.x, plantedPos.y + 0.5, plantedPos.z, 2, 1.0, 0.5, 1.0, 0);
        plantedLevel.sendParticles(ParticleTypes.LARGE_SMOKE, plantedPos.x, plantedPos.y + 1, plantedPos.z, 60, 2.0, 1.5, 2.0, 0.05);
        plantedLevel.playSound(null, plantedPos.x, plantedPos.y, plantedPos.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.BLOCKS, 4f, 0.7f);
        bomb = BombState.DETONATED;
        if (plantedEntity != null) plantedEntity.discard();
        plantedEntity = null;
    }

    /** Plant / defuse key from a client. */
    public void interact(ServerPlayer sp) {
        GamePlayer gp = players.get(sp.getUUID());
        if (gp == null || !gp.participant || !gp.alive || sp.isSpectator() || mode != Mode.SEARCH_AND_DESTROY
                || phase != Phase.PLAYING || gp.action != null) return;
        if (gp.team == attackerTeam) {
            if (bomb == BombState.PLANTED || !hasBomb(sp)) return;
            if (!GwoCompat.isWeapon(sp.getMainHandItem())) {
                sp.displayClientMessage(Component.translatable("gwopvp.msg.need_weapon"), true);
                return;
            }
            char site = siteAt(sp);
            if (site == 0) {
                sp.displayClientMessage(Component.translatable("gwopvp.msg.not_near_site"), true);
                return;
            }
            float p = gp.plantProgress.getOrDefault(site, 0f);
            gp.action = new GamePlayer.Action(GamePlayer.ActionType.PLANT, site, p, sp.position(), sp.getYRot(), sp.getXRot());
        } else {
            if (bomb != BombState.PLANTED || plantedPos == null || sp.level() != plantedLevel
                    || sp.position().distanceTo(plantedPos) > DEFUSE_RANGE) return;
            gp.action = new GamePlayer.Action(GamePlayer.ActionType.DEFUSE, plantedSite, gp.defuseProgress, sp.position(),
                    sp.getYRot(), sp.getXRot());
        }
        Effects.setFrozen(sp, true);
        dirty = true;
    }

    /** Jump pressed during an action: cancel, keep the progress minus 20%. */
    public void cancelAction(ServerPlayer sp) {
        GamePlayer gp = players.get(sp.getUUID());
        if (gp == null || gp.action == null) return;
        stopAction(gp, true);
        dirty = true;
    }

    private void stopAction(GamePlayer gp, boolean penalty) {
        GamePlayer.Action a = gp.action;
        if (a == null) return;
        float kept = penalty ? Math.max(0f, a.progress - 0.2f) : 0f;
        if (a.type == GamePlayer.ActionType.PLANT) gp.plantProgress.put(a.site, kept);
        else gp.defuseProgress = kept;
        gp.action = null;
    }

    private void cancelAllActions() {
        for (GamePlayer gp : players.values()) gp.action = null;
    }

    /** The objective whose plant zone (square, height ignored) the player stands in, or 0. */
    private char siteAt(ServerPlayer sp) {
        char best = 0;
        double bestD = Double.MAX_VALUE;
        for (Map.Entry<Character, ArenaData.Marker> e : ArenaData.get(server).objectives.entrySet()) {
            ArenaData.Marker m = e.getValue();
            if (!m.dim().equals(sp.level().dimension())) continue;
            double dx = Math.abs(sp.getX() - (m.pos().getX() + 0.5)), dz = Math.abs(sp.getZ() - (m.pos().getZ() + 0.5));
            if (dx > PLANT_HALF || dz > PLANT_HALF) continue;
            double d = dx * dx + dz * dz;
            if (d < bestD) {
                bestD = d;
                best = e.getKey();
            }
        }
        return best;
    }

    private void tickAction(ServerPlayer sp, GamePlayer gp) {
        GamePlayer.Action a = gp.action;
        if (phase != Phase.PLAYING) {
            stopAction(gp, false);
            return;
        }
        if (a.type == GamePlayer.ActionType.PLANT && (!hasBomb(sp) || bomb == BombState.PLANTED)) {
            gp.action = null;
            return;
        }
        if (a.type == GamePlayer.ActionType.DEFUSE && bomb != BombState.PLANTED) {
            gp.action = null;
            return;
        }
        if (sp.position().distanceToSqr(a.anchor) > 0.04) {
            sp.connection.teleport(a.anchor.x, a.anchor.y, a.anchor.z, sp.getYRot(), sp.getXRot());
        }
        a.progress += 1f / PLANT_TICKS;
        if (tick % 10 == 0) dirty = true;
        if (a.progress < 1f) return;
        gp.action = null;
        if (a.type == GamePlayer.ActionType.PLANT) {
            completePlant(sp, gp, a);
        } else {
            completeDefuse(sp, gp);
        }
    }

    private void completePlant(ServerPlayer sp, GamePlayer gp, GamePlayer.Action a) {
        removeBombs(sp);
        gp.plantProgress.clear();
        bomb = BombState.PLANTED;
        bombCarrier = null;
        plantedPos = a.anchor;
        plantedLevel = sp.serverLevel();
        plantedSite = a.site;
        clock = BOMB_TIMER; // the round clock becomes the bomb timer
        stopTimer();         // a running round timer no longer applies
        ItemEntity e = new ItemEntity(plantedLevel, plantedPos.x, plantedPos.y + 0.05, plantedPos.z, new ItemStack(GwoPvp.BOMB.get()));
        e.setDeltaMovement(Vec3.ZERO);
        e.setNoGravity(true);
        e.setNeverPickUp();
        e.setUnlimitedLifetime();
        e.setGlowingTag(true);
        plantedLevel.addFreshEntity(e);
        plantedEntity = e;
        award(sp, gp, 150, "plant");
        broadcast(Component.translatable("gwopvp.msg.planted", String.valueOf(a.site)).withStyle(ChatFormatting.GOLD));
        for (GamePlayer o : players.values()) o.defuseProgress = 0;
        dirty = true;
    }

    private void completeDefuse(ServerPlayer sp, GamePlayer gp) {
        bomb = BombState.DEFUSED;
        if (plantedEntity != null) plantedEntity.discard();
        plantedEntity = null;
        award(sp, gp, 150, "defuse");
        endRound(1 - attackerTeam, "gwopvp.reason.defused");
    }

    // =====================================================================
    // round / game end
    // =====================================================================

    private void endRound(int winner, String reasonKey, String... args) {
        if (phase != Phase.PLAYING) return;
        if (clock > 0) stopTimer(); // ended early: cut the timer; on time-out let it finish
        if (winner >= 0) teamScore[winner]++;
        phase = Phase.ROUND_END;
        phaseLeft = ROUND_BANNER;
        cancelAllActions();
        boolean gameOver = winner >= 0 && teamScore[winner] >= s.rounds;
        pendingSwitch = !gameOver && mode == Mode.SEARCH_AND_DESTROY && round % 2 == 0;
        if (gameOver) {
            // go straight to the final banner
            phase = Phase.PLAYING;
            endGame(winner, reasonKey, args);
            return;
        }
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            int my = gp != null && gp.participant ? gp.team : 0;
            String kind = winner < 0 ? "round_draw" : (winner == my ? "round_win" : "round_loss");
            sendBanner(sp, kind, 0, reasonKey, args, my, ROUND_BANNER);
        }
        dirty = true;
    }

    private void afterRoundBanner() {
        if (pendingSwitch) {
            pendingSwitch = false;
            phaseLeft = SWITCH_BANNER;
            for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
                GamePlayer gp = players.get(sp.getUUID());
                int my = gp != null && gp.participant ? gp.team : 0;
                sendBanner(sp, "switching_sides", 0, "gwopvp.reason.switching", new String[0], my, SWITCH_BANNER);
            }
            return;
        }
        // everyone (including the dead) comes back for the next round
        for (GamePlayer gp : players.values()) gp.alive = gp.participant;
        startRound(false);
    }

    /** End of match. winner = team (0/1) or -1 for a draw. */
    private void endGame(int winner, String reasonKey, String... args) {
        if (phase == Phase.GAME_END) return;
        if (clock > 0) stopTimer(); // ended early: cut the timer; on time-out let it finish
        if (mode == Mode.FREE_FOR_ALL && !"gwopvp.reason.stopped".equals(reasonKey)) {
            endFreeForAll();
            return;
        }
        phase = Phase.GAME_END;
        phaseLeft = GAME_BANNER;
        cancelAllActions();
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            int my = gp != null && gp.participant ? gp.team : 0;
            String kind;
            if (winner < 0) kind = "draw";
            else if (gp == null || !gp.participant) kind = winner == 0 ? "victory" : "defeat";
            else kind = winner == my ? "victory" : "defeat";
            sendBanner(sp, kind, 0, reasonKey, args, my, GAME_BANNER);
        }
        dirty = true;
    }

    private void endFreeForAll() {
        if (clock > 0) stopTimer(); // ended early: cut the timer; on time-out let it finish
        phase = Phase.GAME_END;
        phaseLeft = GAME_BANNER;
        cancelAllActions();
        List<GamePlayer> ranking = ffaRanking();
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            int place = gp == null || !gp.participant ? 0 : placeOf(ranking, gp);
            String kind = place == 1 ? "victory" : (place == 0 ? "draw" : "place");
            sendBanner(sp, kind, place, "gwopvp.reason.time", new String[0], 0, GAME_BANNER);
        }
        dirty = true;
    }

    private List<GamePlayer> ffaRanking() {
        List<GamePlayer> l = new ArrayList<>();
        for (GamePlayer gp : players.values()) if (gp.participant) l.add(gp);
        l.sort(Comparator.comparingInt((GamePlayer g) -> -g.points).thenComparingInt(g -> -g.score).thenComparingInt(g -> g.deaths));
        return l;
    }

    /** Place with ties sharing the better place. */
    private static int placeOf(List<GamePlayer> ranking, GamePlayer gp) {
        int place = 1;
        for (int i = 0; i < ranking.size(); i++) {
            GamePlayer o = ranking.get(i);
            if (i > 0 && o.points != ranking.get(i - 1).points) place = i + 1;
            if (o == gp) return place;
        }
        return ranking.size();
    }

    /** Everything back to normal. */
    public void finish() {
        if (current != this) return;
        stopTimer();
        clearBomb();
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (players.containsKey(sp.getUUID()) || PlayerStore.hasSnapshot(sp)) PlayerStore.restore(sp);
            Effects.clearModifiers(sp);
            if (s.enabled && ArenaData.get(server).settings.lobby) { // back to the lobby with the loadout weapons
                Lobby.teleportToLobby(sp);
                Lobby.equipLoadout(sp);
            }
        }
        ArenaData data = ArenaData.get(server);
        restoreRules(server, data.savedRules);
        data.savedRules = new CompoundTag();
        data.setDirty();
        current = null;
        CompoundTag off = new CompoundTag();
        off.putBoolean("active", false);
        Net.sendAll(server, "state", off);
    }

    // =====================================================================
    // spawning
    // =====================================================================

    private void sendFade(ServerPlayer sp) {
        CompoundTag t = new CompoundTag();
        t.putInt("out", FADE_OUT);
        t.putInt("hold", FADE_HOLD);
        t.putInt("in", FADE_IN);
        Net.send(sp, "fade", t);
    }

    private void respawnWithFade(ServerPlayer sp, GamePlayer gp) {
        sendFade(sp);
        UUID id = sp.getUUID();
        schedule(FADE_OUT, () -> {
            ServerPlayer now = server.getPlayerList().getPlayer(id);
            if (now == null || current != this || phase == Phase.GAME_END) return;
            ArenaData data = ArenaData.get(server);
            String letters = mode == Mode.FREE_FOR_ALL ? "ABCDEF" : "ABCD";
            spawnAt(now, gp, chooseSpawn(now, gp, data, letters), 0);
        });
    }

    /** The spawn with the fewest enemies around it (ties: farthest from the nearest enemy). */
    private ArenaData.Marker chooseSpawn(ServerPlayer sp, GamePlayer gp, ArenaData data, String letters) {
        ArenaData.Marker best = null;
        int bestCount = Integer.MAX_VALUE;
        double bestDist = -1;
        List<Character> order = new ArrayList<>();
        for (char c : letters.toCharArray()) order.add(c);
        Collections.shuffle(order, random);
        for (char c : order) {
            ArenaData.Marker m = data.spawns.get(c);
            if (m == null) continue;
            Vec3 p = Vec3.atBottomCenterOf(m.pos());
            int count = 0;
            double nearest = 1e9;
            for (ServerPlayer o : server.getPlayerList().getPlayers()) {
                GamePlayer og = players.get(o.getUUID());
                if (og == null || og == gp || !og.participant || !og.alive || o.isSpectator()) continue;
                if (!enemies(gp, og) || !o.level().dimension().equals(m.dim())) continue;
                double d = o.position().distanceTo(p);
                nearest = Math.min(nearest, d);
                if (d < 24) count++;
            }
            if (count < bestCount || (count == bestCount && nearest > bestDist)) {
                best = m;
                bestCount = count;
                bestDist = nearest;
            }
        }
        return best;
    }

    public boolean enemies(GamePlayer a, GamePlayer b) {
        if (a == null || b == null || a == b) return false;
        return !mode.teams || a.team != b.team;
    }

    /** Puts a participant at a marker (spread out by index) with a fresh kit. */
    private void spawnAt(ServerPlayer sp, GamePlayer gp, ArenaData.Marker m, int index) {
        ServerLevel level;
        Vec3 pos;
        float yaw;
        if (m != null && server.getLevel(m.dim()) != null) {
            level = server.getLevel(m.dim());
            pos = Vec3.atBottomCenterOf(m.pos());
            yaw = m.yaw();
        } else {
            level = server.overworld();
            BlockPos sp0 = level.getSharedSpawnPos();
            pos = Vec3.atBottomCenterOf(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, sp0));
            yaw = 0;
        }
        if (index > 0) {
            double ang = index * 2.39996; // golden angle spiral
            double r = 1.2 + 0.35 * index;
            Vec3 cand = pos.add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            BlockPos feet = BlockPos.containing(cand);
            if (level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                    && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                    && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) {
                pos = cand;
            }
        }
        sp.setGameMode(GameType.ADVENTURE);
        sp.teleportTo(level, pos.x, pos.y, pos.z, yaw, 0f);
        sp.setDeltaMovement(Vec3.ZERO);
        sp.fallDistance = 0;
        sp.clearFire();
        sp.removeAllEffects();
        Effects.applyHealth(sp);
        sp.setHealth(sp.getMaxHealth());
        sp.getFoodData().setFoodLevel(20);
        sp.getFoodData().setSaturation(0f);
        giveKit(sp, gp);
        gp.alive = true;
        gp.contributors.clear();
        gp.lastDamage = -100000;
        gp.action = null;
        dirty = true;
    }

    private void giveKit(ServerPlayer sp, GamePlayer gp) {
        var inv = sp.getInventory();
        inv.clearContent();
        List<ItemStack> weapons = new ArrayList<>();
        if (mode == Mode.GUN_FIGHT) {
            for (ItemStack w : gunfightKit) {
                ItemStack c = w.copy();
                GwoCompat.fill(c);
                weapons.add(c);
            }
        } else {
            for (String id : effectiveLoadout(sp)) {
                ResourceLocation rl = ResourceLocation.tryParse(id);
                if (rl == null) continue;
                ItemStack w = GwoCompat.createLoaded(rl, PlayerStore.savedModules(sp, id));
                if (!w.isEmpty()) weapons.add(w);
            }
        }
        int slot = 0;
        for (ItemStack w : weapons) inv.setItem(slot++, w);
        for (ItemStack w : weapons) for (ItemStack ammo : GwoCompat.ammoFor(w, 8)) addToMainInventory(sp, ammo);
        ItemStack plates = GwoCompat.plates(s.platesGiven);
        if (!plates.isEmpty()) inv.add(plates);
        selectSlot(sp, 0);
        GwoCompat.setPlatePoints(sp, s.initialPlates * 10f);
        Perks.set(sp, perksFor(sp));
        sp.inventoryMenu.broadcastChanges();
    }

    /** Puts a stack into the main inventory (slots 10-36), not the hotbar; hotbar only if the inventory is full. */
    static void addToMainInventory(ServerPlayer sp, ItemStack stack) {
        var inv = sp.getInventory();
        for (int i = 9; i < 36 && !stack.isEmpty(); i++) {
            ItemStack cur = inv.getItem(i);
            if (!cur.isEmpty() && ItemStack.isSameItemSameComponents(cur, stack) && cur.getCount() < cur.getMaxStackSize()) {
                int move = Math.min(stack.getCount(), cur.getMaxStackSize() - cur.getCount());
                cur.grow(move);
                stack.shrink(move);
            }
        }
        for (int i = 9; i < 36 && !stack.isEmpty(); i++) {
            if (inv.getItem(i).isEmpty()) {
                inv.setItem(i, stack.copy());
                stack.setCount(0);
            }
        }
        if (!stack.isEmpty() && !inv.add(stack)) sp.drop(stack, false);
    }

    /** Select a hotbar slot on the server and the client. */
    static void selectSlot(ServerPlayer sp, int slot) {
        sp.getInventory().selected = slot;
        sp.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(slot));
    }

    /** Loadout weapons filtered by bans and the weapon count, or a default. */
    public List<String> effectiveLoadout(ServerPlayer sp) {
        List<String> out = new ArrayList<>();
        Set<String> known = new HashSet<>();
        for (ResourceLocation id : GwoCompat.weaponIds()) known.add(id.toString());
        for (String id : PlayerStore.loadoutWeapons(sp)) {
            if (out.size() >= s.weaponCount) break;
            if (known.contains(id) && !s.bannedWeapons.contains(id) && !out.contains(id)) out.add(id);
        }
        if (out.isEmpty()) {
            String preferred = "gwo:staccato_2011_p";
            if (known.contains(preferred) && !s.bannedWeapons.contains(preferred)) out.add(preferred);
            else for (ResourceLocation id : GwoCompat.weaponIds()) {
                if (!s.bannedWeapons.contains(id.toString()) && !GwoCompat.isMelee(id)) {
                    out.add(id.toString());
                    break;
                }
            }
        }
        return out;
    }

    public List<String> perksFor(ServerPlayer sp) {
        List<String> out = new ArrayList<>();
        for (String id : PlayerStore.loadoutPerks(sp)) {
            if (out.size() >= s.perkSlots()) break;
            if (!s.bannedPerks.contains(id) && !out.contains(id)) out.add(id);
        }
        return out;
    }

    // =====================================================================
    // combat events (called from ServerEvents)
    // =====================================================================

    /** Damage between two players is blocked for teammates and outside live play. */
    public boolean blocksDamage(ServerPlayer victim, Entity attacker) {
        GamePlayer v = players.get(victim.getUUID());
        if (v == null || !v.participant) return false;
        if (phase != Phase.PLAYING) return true;
        if (attacker instanceof ServerPlayer a && a != victim) {
            GamePlayer ag = players.get(a.getUUID());
            if (ag == null || !ag.participant) return true;
            return mode.teams && ag.team == v.team;
        }
        return false;
    }

    public void onDamaged(ServerPlayer victim, Entity attacker) {
        GamePlayer v = players.get(victim.getUUID());
        if (v == null || !v.participant) return;
        v.lastDamage = tick;
        if (attacker instanceof ServerPlayer a && a != victim) {
            GamePlayer ag = players.get(a.getUUID());
            if (ag != null && ag.participant && enemies(ag, v)) v.contributors.add(a.getUUID());
        }
    }

    public void onHeadshotHit(ServerPlayer victim, Entity attacker, boolean headshot) {
        GamePlayer v = players.get(victim.getUUID());
        if (v == null) return;
        if (attacker instanceof ServerPlayer && attacker != victim) {
            v.lastHitBy = attacker.getUUID();
            v.lastHitTick = tick;
        }
        if (headshot && attacker != null) {
            v.headshotBy = attacker.getUUID();
            v.headshotTick = tick;
        } else if (attacker != null && attacker.getUUID().equals(v.headshotBy)) {
            v.headshotBy = null;
        }
    }

    public void onDeath(ServerPlayer victim, DamageSource src) {
        GamePlayer v = players.get(victim.getUUID());
        if (v == null || !v.participant) return;
        boolean live = phase == Phase.PLAYING;
        v.alive = false;
        v.deathPos = victim.position();
        v.deathDim = victim.level().dimension();
        if (v.action != null) v.action = null;
        dirty = true;
        if (!live) return;
        v.deaths++;
        v.streak = 0;
        v.boostUntil = -1;
        Entity e = src.getEntity();
        ServerPlayer killer = e instanceof ServerPlayer k && k != victim ? k : null;
        if (killer == null && e == null && v.lastHitBy != null && tick - v.lastHitTick <= 2) {
            // GWO weapon damage that reached us without an attributed entity
            killer = server.getPlayerList().getPlayer(v.lastHitBy);
        }
        GamePlayer kg = killer == null ? null : players.get(killer.getUUID());
        eliminationSounds(v, kg != null && kg.participant && enemies(kg, v) ? killer : null);
        if (kg != null && kg.participant && enemies(kg, v)) {
            boolean headshot = killer.getUUID().equals(v.headshotBy) && tick - v.headshotTick <= 3;
            kg.kills++;
            kg.streak++;
            award(killer, kg, headshot ? 200 : 100, headshot ? "headshot" : "kill");
            if (mode == Mode.DEATHMATCH) {
                boolean boost = kg.boostUntil >= 0 && tick < kg.boostUntil;
                teamScore[kg.team] += boost ? 2 : 1;
                if (s.pointBoost && kg.streak > 0 && kg.streak % 20 == 0) {
                    kg.boostUntil = tick + 60 * 20;
                    popup(killer, 0, "boost");
                    broadcast(Component.translatable("gwopvp.msg.boost", kg.name).withStyle(ChatFormatting.AQUA));
                }
            } else if (mode == Mode.FREE_FOR_ALL) {
                kg.points++;
            }
        }
        for (UUID id : v.contributors) {
            if (killer != null && id.equals(killer.getUUID())) continue;
            GamePlayer ag = players.get(id);
            ServerPlayer ap = server.getPlayerList().getPlayer(id);
            if (ag == null || ap == null || !ag.participant || !enemies(ag, v)) continue;
            ag.assists++;
            award(ap, ag, 50, "assist");
        }
        v.contributors.clear();
        v.headshotBy = null;
    }

    /** Immediate respawn: wait as a spectator at the death spot, then fade to a spawn (or sit out the round). */
    public void onRespawn(ServerPlayer sp) {
        GamePlayer gp = players.get(sp.getUUID());
        if (gp == null) return;
        sp.setGameMode(GameType.SPECTATOR);
        if (gp.deathPos != null) {
            ServerLevel level = gp.deathDim == null ? null : server.getLevel(gp.deathDim);
            if (level != null) sp.teleportTo(level, gp.deathPos.x, gp.deathPos.y + 1.5, gp.deathPos.z, sp.getYRot(), sp.getXRot());
        }
        if (gp.participant) Effects.applyHealth(sp);
        if (gp.participant && mode.respawn && (phase == Phase.PLAYING || phase == Phase.COUNTDOWN)) {
            gp.respawnAt = tick + 40;
        }
        dirty = true;
    }

    public void onLogin(ServerPlayer sp) {
        GamePlayer gp = players.get(sp.getUUID());
        if (gp == null) {
            gp = new GamePlayer(sp.getUUID(), sp.getGameProfile().getName());
            gp.participant = false;
            players.put(sp.getUUID(), gp);
        }
        PlayerStore.snapshot(sp);
        if (phase == Phase.TEAM_SELECT) {
            sendTeamChoice(true);
            return;
        }
        if (end2120.gwopvp.bot.Bots.isBot(sp) && !gp.participant) {
            // a bot added during a match joins in (players who join late watch)
            int want = end2120.gwopvp.bot.Bots.preferredTeam(sp.getUUID());
            gp.team = mode.teams ? (want == 0 || want == 1 ? want : 0) : 0;
            gp.participant = true;
            if (mode.teams) teamPresent[gp.team] = true;
        }
        gp.alive = false;
        sp.setGameMode(GameType.SPECTATOR);
        if (gp.participant) {
            Effects.applyHealth(sp);
            if (mode.respawn) gp.respawnAt = tick + 40;
        }
        dirty = true;
    }

    public void onLogout(ServerPlayer sp) {
        GamePlayer gp = players.get(sp.getUUID());
        if (gp == null) return;
        gp.alive = false;
        gp.action = null;
        if (hasBomb(sp)) {
            removeBombs(sp);
            if (mode == Mode.SEARCH_AND_DESTROY && bomb != BombState.PLANTED) {
                ItemEntity e = new ItemEntity(sp.serverLevel(), sp.getX(), sp.getY() + 0.3, sp.getZ(), new ItemStack(GwoPvp.BOMB.get()));
                sp.serverLevel().addFreshEntity(e);
                trackBombEntity(e);
            }
        }
        dirty = true;
    }

    public void onAttachmentsChanged(ServerPlayer sp, ItemStack weapon) {
        if (mode == Mode.GUN_FIGHT) return;
        ResourceLocation id = GwoCompat.weaponId(weapon);
        if (id == null) return;
        PlayerStore.saveModules(sp, id.toString(), GwoCompat.captureModules(weapon));
    }

    /**
     * Who may see a GWO Infinite Ammo ping during a match: teammates of the pinger (in Free For All only the pinger).
     * Pings from spectators are only shown to spectators; spectators see every ping.
     */
    public static boolean pingVisible(UUID owner, ServerPlayer receiver) {
        Game g = current;
        if (g == null || owner == null) return true;
        if (owner.equals(receiver.getUUID())) return true;
        GamePlayer o = g.players.get(owner);
        GamePlayer r = g.players.get(receiver.getUUID());
        boolean ownerPlays = o != null && o.participant;
        boolean receiverPlays = r != null && r.participant;
        if (!receiverPlays) return true;
        if (!ownerPlays) return false;
        return g.mode.teams && o.team == r.team;
    }

    /** True while the player may not move or shoot. */
    public boolean frozen(ServerPlayer sp) {
        GamePlayer gp = players.get(sp.getUUID());
        if (gp == null || !gp.participant) return false;
        return phase != Phase.PLAYING || gp.action != null;
    }

    public boolean loadoutLocked() {
        return mode == Mode.SEARCH_AND_DESTROY || mode == Mode.GUN_FIGHT;
    }

    // =====================================================================
    // scoring feedback
    // =====================================================================

    private void award(ServerPlayer sp, GamePlayer gp, int amount, String label) {
        gp.score += amount;
        popup(sp, amount, label);
        dirty = true;
    }

    private void popup(ServerPlayer sp, int amount, String label) {
        CompoundTag t = new CompoundTag();
        t.putInt("amount", amount);
        t.putString("label", label);
        Net.send(sp, "popup", t);
    }

    private void sendBanner(ServerPlayer sp, String kind, int place, String reasonKey, String[] args, int myTeam, int duration) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", kind);
        t.putInt("place", place);
        t.putString("reason", reasonKey);
        ListTag a = new ListTag();
        for (String s0 : args) a.add(net.minecraft.nbt.StringTag.valueOf(s0));
        t.put("args", a);
        t.putInt("duration", duration);
        t.putInt("mode", mode.ordinal());
        t.putInt("round", round);
        if (mode == Mode.FREE_FOR_ALL) {
            List<GamePlayer> ranking = ffaRanking();
            GamePlayer me = players.get(sp.getUUID());
            int mine = me == null ? 0 : me.points;
            int other = 0;
            for (GamePlayer o : ranking) {
                if (o != me) {
                    other = o.points;
                    break;
                }
            }
            t.putInt("left", mine);
            t.putInt("right", other);
            t.putString("leftName", sp.getGameProfile().getName());
            t.putString("rightName", ranking.isEmpty() ? "" : (ranking.get(0) == me && ranking.size() > 1 ? ranking.get(1).name : ranking.get(0).name));
            t.putInt("target", 0);
        } else {
            t.putInt("left", teamScore[myTeam]);
            t.putInt("right", teamScore[1 - myTeam]);
            t.putString("leftName", s.teamName(myTeam));
            t.putString("rightName", s.teamName(1 - myTeam));
            t.putInt("target", mode == Mode.DEATHMATCH ? s.killTarget : s.rounds);
        }
        Net.send(sp, "banner", t);
    }

    // =====================================================================
    // state sync
    // =====================================================================

    public int[] aliveCounts() {
        int[] c = new int[2];
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            if (gp != null && gp.participant && gp.alive && !sp.isSpectator()) c[mode.teams ? gp.team : 0]++;
        }
        return c;
    }

    public void markDirty() { dirty = true; }

    private void sendState() {
        dirty = false;
        CompoundTag base = new CompoundTag();
        base.putBoolean("active", true);
        base.putInt("mode", mode.ordinal());
        base.putInt("phase", phase.ordinal());
        base.putInt("phaseLeft", phaseLeft);
        base.putInt("clock", Math.max(0, clock));
        base.putInt("round", round);
        base.putInt("rounds", s.rounds);
        base.putInt("killTarget", s.killTarget);
        base.putString("teamA", s.teamA);
        base.putString("teamB", s.teamB);
        base.putIntArray("score", teamScore);
        base.putInt("attacker", attackerTeam);
        base.putIntArray("alive", aliveCounts());
        int[] total = new int[2];
        for (GamePlayer gp : players.values()) if (gp.participant) total[mode.teams ? gp.team : 0]++;
        base.putIntArray("total", total);
        base.putInt("bomb", bomb.ordinal());
        base.putInt("site", plantedSite);
        if (plantedPos != null) {
            base.putDouble("bx", plantedPos.x);
            base.putDouble("by", plantedPos.y);
            base.putDouble("bz", plantedPos.z);
        }
        ListTag roster = new ListTag();
        Set<UUID> online = new HashSet<>();
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) online.add(sp.getUUID());
        for (GamePlayer gp : players.values()) {
            CompoundTag r = new CompoundTag();
            r.putUUID("id", gp.id);
            r.putString("name", gp.name);
            r.putInt("team", gp.participant ? (mode.teams ? gp.team : 0) : -1);
            r.putInt("score", gp.score);
            r.putInt("kills", gp.kills);
            r.putInt("deaths", gp.deaths);
            r.putInt("assists", gp.assists);
            r.putInt("points", gp.points);
            r.putBoolean("alive", gp.alive && online.contains(gp.id));
            r.putBoolean("online", online.contains(gp.id));
            r.putBoolean("bomb", gp.id.equals(bombCarrier));
            roster.add(r);
        }
        base.put("roster", roster);
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            CompoundTag t = base.copy();
            t.putInt("myTeam", gp == null || !gp.participant ? -1 : (mode.teams ? gp.team : 0));
            t.putBoolean("frozen", gp != null && gp.participant && gp.alive && (phase != Phase.PLAYING || gp.action != null));
            if (gp != null && gp.action != null) {
                t.putInt("action", gp.action.type.ordinal() + 1);
                t.putFloat("progress", gp.action.progress);
            }
            if (gp != null && gp.boostUntil >= 0) t.putInt("boost", (int) (gp.boostUntil - tick));
            if (gp != null && gp.respawnAt >= 0) t.putInt("respawn", (int) (gp.respawnAt - tick));
            Net.send(sp, "state", t);
        }
    }

    // =====================================================================
    // helpers
    // =====================================================================

    private void schedule(int delay, Runnable r) {
        tasks.add(new Task(tick + delay, r));
    }

    private void runTasks() {
        if (tasks.isEmpty()) return;
        List<Task> due = new ArrayList<>();
        for (Iterator<Task> it = tasks.iterator(); it.hasNext(); ) {
            Task t = it.next();
            if (t.at <= tick) {
                due.add(t);
                it.remove();
            }
        }
        for (Task t : due) {
            if (current == this) t.run.run();
        }
    }

    private void broadcast(Component c) {
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) sp.sendSystemMessage(c);
    }

    /** Plays the user's timer track once, when 10 s are left on the clock (match, round or bomb). */
    private void startTimer() {
        playToAll(end2120.gwopvp.Sounds.TIMER.get(), 1.0f);
    }

    private void stopTimer() {
        var packet = new net.minecraft.network.protocol.game.ClientboundStopSoundPacket(end2120.gwopvp.Sounds.TIMER.getId(), null);
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) sp.connection.send(packet);
    }

    private static void playTo(ServerPlayer sp, net.minecraft.sounds.SoundEvent sound) {
        sp.playNotifySound(sound, SoundSource.MASTER, 1.0f, 1.0f);
    }

    /**
     * No-respawn modes: teammates of the victim hear "teammate down"; the victim's enemies hear "enemy down",
     * and the killer hears his own "enemy down" about 0.3 s later (after GWO's kill sound).
     */
    private void eliminationSounds(GamePlayer victim, ServerPlayer killer) {
        if (mode.respawn) return;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            GamePlayer gp = players.get(sp.getUUID());
            if (gp == null || !gp.participant) continue;
            if (gp == victim || (mode.teams && gp.team == victim.team)) {
                playTo(sp, end2120.gwopvp.Sounds.ALLY_DOWN.get());
            } else if (killer != null && killer.getUUID().equals(sp.getUUID())) {
                UUID id = sp.getUUID();
                schedule(6, () -> {
                    ServerPlayer k = server.getPlayerList().getPlayer(id);
                    if (k != null) playTo(k, end2120.gwopvp.Sounds.ENEMY_DOWN_SELF.get());
                });
            } else {
                playTo(sp, end2120.gwopvp.Sounds.ENEMY_DOWN_ALLY.get());
            }
        }
    }

    private void playToAll(net.minecraft.sounds.SoundEvent sound, float pitch) {
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            sp.playNotifySound(sound, SoundSource.MASTER, 1.0f, pitch);
        }
    }
}

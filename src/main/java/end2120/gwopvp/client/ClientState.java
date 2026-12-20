package end2120.gwopvp.client;

import end2120.gwopvp.ArenaData;
import end2120.gwopvp.Mode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** Last match state received from the server. */
public final class ClientState {
    private ClientState() {}

    public static boolean active;
    /** World setting sent by the server; false until a server with this mod says otherwise. */
    public static boolean serverEnabled;
    /** The connected server has this mod (its network channel exists). */
    public static boolean serverHasMod;
    public static Mode mode = Mode.DEATHMATCH;
    /** Server phase ordinal: 0 team select, 1 prepare, 2 countdown, 3 playing, 4 round end, 5 game end. */
    public static int phase;
    public static int phaseLeft;
    public static int clock;
    public static long receivedAt;
    public static int round, rounds, killTarget;
    public static String teamA = "ALPHA", teamB = "BRAVO";
    public static int[] score = new int[2];
    public static int attacker;
    public static int[] alive = new int[2];
    public static int[] total = new int[2];
    public static int bomb;
    public static char site;
    public static Vec3 bombPos;
    public static int myTeam = -1;
    public static boolean frozenFlag;
    public static int action;
    public static float progress;
    public static int boost;
    public static int respawn;
    public static final List<Entry> roster = new ArrayList<>();
    public static final Map<UUID, Entry> byId = new HashMap<>();

    public static final Map<Character, ArenaData.Marker> spawns = new LinkedHashMap<>();
    public static final Map<Character, ArenaData.Marker> objectives = new LinkedHashMap<>();
    public static final Map<Character, ArenaData.Marker> points = new LinkedHashMap<>();
    public static final Map<Character, ArenaData.Marker> arena = new LinkedHashMap<>();

    public static final int PHASE_TEAM_SELECT = 0, PHASE_PREPARE = 1, PHASE_COUNTDOWN = 2, PHASE_PLAYING = 3,
            PHASE_ROUND_END = 4, PHASE_GAME_END = 5;
    public static final int BOMB_NONE = 0, BOMB_DROPPED = 1, BOMB_CARRIED = 2, BOMB_PLANTED = 3;

    public record Entry(UUID id, String name, int team, int score, int kills, int deaths, int assists, int points,
                        boolean alive, boolean online, boolean bomb) {}

    public static void update(CompoundTag t) {
        boolean was = active;
        active = t.getBoolean("active");
        if (!active) {
            reset();
            return;
        }
        mode = Mode.byOrdinal(t.getInt("mode"));
        int oldPhase = was ? phase : -1;
        phase = t.getInt("phase");
        phaseLeft = t.getInt("phaseLeft");
        clock = t.getInt("clock");
        receivedAt = System.currentTimeMillis();
        round = t.getInt("round");
        rounds = t.getInt("rounds");
        killTarget = t.getInt("killTarget");
        teamA = t.getString("teamA");
        teamB = t.getString("teamB");
        score = ints(t, "score");
        attacker = t.getInt("attacker");
        int[] newAlive = ints(t, "alive");
        if (was && (newAlive[0] != alive[0] || newAlive[1] != alive[1]) && phase == PHASE_PLAYING && !mode.respawn) {
            Overlay.aliveChanged();
        }
        alive = newAlive;
        total = ints(t, "total");
        bomb = t.getInt("bomb");
        site = (char) t.getInt("site");
        bombPos = t.contains("bx") ? new Vec3(t.getDouble("bx"), t.getDouble("by"), t.getDouble("bz")) : null;
        myTeam = t.getInt("myTeam");
        frozenFlag = t.getBoolean("frozen");
        action = t.getInt("action");
        progress = t.getFloat("progress");
        boost = t.getInt("boost");
        respawn = t.getInt("respawn");
        if (phase == PHASE_COUNTDOWN && oldPhase != PHASE_COUNTDOWN) showIntro();
        roster.clear();
        byId.clear();
        ListTag l = t.getList("roster", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag r = l.getCompound(i);
            Entry e = new Entry(r.getUUID("id"), r.getString("name"), r.getInt("team"), r.getInt("score"), r.getInt("kills"),
                    r.getInt("deaths"), r.getInt("assists"), r.getInt("points"), r.getBoolean("alive"), r.getBoolean("online"),
                    r.getBoolean("bomb"));
            roster.add(e);
            byId.put(e.id(), e);
        }
    }

    /** Round start banner with the objective for my side. */
    private static void showIntro() {
        switch (mode) {
            case DEATHMATCH -> Overlay.intro(mode, "gwopvp.intro.deathmatch", killTarget);
            case FREE_FOR_ALL -> Overlay.intro(mode, "gwopvp.intro.free_for_all");
            case GUN_FIGHT -> Overlay.intro(mode, "gwopvp.intro.gun_fight");
            case SEARCH_AND_DESTROY -> Overlay.intro(mode, myTeam < 0 ? "gwopvp.intro.snd" : myTeam == attacker ? "gwopvp.intro.attack" : "gwopvp.intro.defend");
        }
    }

    public static void reset() {
        active = false;
        frozenFlag = false;
        action = 0;
        myTeam = -1;
        roster.clear();
        byId.clear();
    }

    private static int[] ints(CompoundTag t, String k) {
        int[] a = t.getIntArray(k);
        return a.length >= 2 ? a : new int[2];
    }

    public static void markers(CompoundTag t) {
        spawns.clear();
        objectives.clear();
        CompoundTag sp = t.getCompound("spawns");
        for (String k : sp.getAllKeys()) if (k.length() == 1) spawns.put(k.charAt(0), ArenaData.Marker.load(sp.getCompound(k)));
        CompoundTag ob = t.getCompound("objectives");
        for (String k : ob.getAllKeys()) if (k.length() == 1) objectives.put(k.charAt(0), ArenaData.Marker.load(ob.getCompound(k)));
        ArenaData.readMap(t.getCompound("points"), points);
        ArenaData.readMap(t.getCompound("arena"), arena);
    }

    // ---------------------------------------------------------------- queries
    /** PvP features usable right now. Automatically off on servers / Essential worlds without this mod. */
    public static boolean pvpOn() { return serverHasMod && serverEnabled; }

    public static boolean inMatch() { return pvpOn() && active && myTeam >= 0; }

    public static boolean frozen() { return pvpOn() && active && frozenFlag; }

    /** Remaining clock ticks, interpolated between updates. */
    public static float clockTicks() {
        float t = clock;
        if (phase == PHASE_PLAYING) t -= (System.currentTimeMillis() - receivedAt) / 50f;
        return Math.max(0, t);
    }

    public static float phaseTicks() {
        return Math.max(0, phaseLeft - (System.currentTimeMillis() - receivedAt) / 50f);
    }

    public static Entry me() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? null : byId.get(mc.player.getUUID());
    }

    /** Team of another player: -1 spectator / unknown. */
    public static int teamOf(UUID id) {
        Entry e = byId.get(id);
        return e == null ? -1 : e.team();
    }

    public static boolean isEnemy(UUID id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getUUID().equals(id)) return false;
        int t = teamOf(id);
        if (t < 0) return false;
        if (!mode.teams) return true;
        return myTeam >= 0 ? t != myTeam : false;
    }

    public static String teamName(int team) { return team == 0 ? teamA : teamB; }

    /** My team for display (spectators see team A's perspective). */
    public static int viewTeam() { return myTeam >= 0 ? myTeam : 0; }

    public static boolean amAttacker() { return mode == Mode.SEARCH_AND_DESTROY && myTeam == attacker; }

    public static boolean iCarryBomb() {
        Entry e = me();
        return e != null && e.bomb();
    }

    public static String carrierName() {
        for (Entry e : roster) if (e.bomb()) return e.name();
        return null;
    }
}

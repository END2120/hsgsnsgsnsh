package end2120.gwopvp;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;

/** Admin-editable match settings. Stored with the world and sent to clients as NBT. */
public final class PvpSettings {
    /** Master switch. Off: no matches, normal GWO rules (attachments need to be owned). */
    public boolean enabled = true;
    /** Lobby between matches (needs PvP on). */
    public boolean lobby = false;
    public Mode mode = Mode.DEATHMATCH;
    public int timeLimit = 600;          // seconds
    public int players = 0;              // per team (FFA: total); 0 = automatic
    public TeamMode teamMode = TeamMode.AUTO;
    public int killTarget = 75;
    public int rounds = 6;
    public final Set<String> bannedWeapons = new LinkedHashSet<>();
    public final Set<String> bannedPerks = new LinkedHashSet<>(Set.of("cheat"));
    public PerkLimit perkLimit = PerkLimit.OFF;
    public int initialPlates = 3;
    public int platesGiven = 3;
    public int weaponCount = 2;
    public boolean pointBoost = true;
    public String teamA = "ALPHA";
    public String teamB = "BRAVO";
    public boolean autoHeal = true;
    /** Bots per team (FFA: both counts together) and their difficulty (BotDifficulty ordinal). */
    public int botsA = 0, botsB = 0;
    public int botDifficultyA = 1, botDifficultyB = 1;

    /** Pull every value into the range allowed for the current mode. */
    public void clamp() {
        timeLimit = snap(timeLimit, mode.minTime, mode.maxTime, 20);
        players = players <= 0 ? 0 : Mth.clamp(players, mode.minPlayers, mode.maxPlayers);
        if (!mode.teams && teamMode != TeamMode.AUTO) teamMode = TeamMode.AUTO;
        killTarget = snap(killTarget, 5, 100, 5);
        if (mode.rounds()) rounds = Mth.clamp(rounds, mode.minRounds, mode.maxRounds);
        else rounds = Mth.clamp(rounds, 1, 12);
        initialPlates = Mth.clamp(initialPlates, 0, 3);
        platesGiven = Mth.clamp(platesGiven, 0, 10);
        weaponCount = Mth.clamp(weaponCount, 1, 3);
        botsA = Mth.clamp(botsA, 0, 6);
        botsB = Mth.clamp(botsB, 0, 6);
        botDifficultyA = Mth.clamp(botDifficultyA, 0, 3);
        botDifficultyB = Mth.clamp(botDifficultyB, 0, 3);
        teamA = cleanName(teamA, "ALPHA");
        teamB = cleanName(teamB, "BRAVO");
    }

    private static int snap(int v, int min, int max, int step) {
        v = Mth.clamp(v, min, max);
        return Mth.clamp(min + Math.round((v - min) / (float) step) * step, min, max);
    }

    private static String cleanName(String s, String fallback) {
        if (s == null) return fallback;
        s = s.strip();
        if (s.length() > 24) s = s.substring(0, 24);
        return s.isEmpty() ? fallback : s;
    }

    public String teamName(int team) { return team == 0 ? teamA : teamB; }

    public int perkSlots() { return perkLimit.slots; }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putBoolean("enabled", enabled);
        t.putBoolean("lobby", lobby);
        t.putString("mode", mode.name());
        t.putInt("time", timeLimit);
        t.putInt("players", players);
        t.putString("teamMode", teamMode.name());
        t.putInt("killTarget", killTarget);
        t.putInt("rounds", rounds);
        t.put("bannedWeapons", list(bannedWeapons));
        t.put("bannedPerks", list(bannedPerks));
        t.putString("perkLimit", perkLimit.name());
        t.putInt("initialPlates", initialPlates);
        t.putInt("platesGiven", platesGiven);
        t.putInt("weaponCount", weaponCount);
        t.putBoolean("pointBoost", pointBoost);
        t.putString("teamA", teamA);
        t.putString("teamB", teamB);
        t.putBoolean("autoHeal", autoHeal);
        t.putInt("botsA", botsA);
        t.putInt("botsB", botsB);
        t.putInt("botDifficultyA", botDifficultyA);
        t.putInt("botDifficultyB", botDifficultyB);
        return t;
    }

    public static PvpSettings load(CompoundTag t) {
        PvpSettings s = new PvpSettings();
        if (t == null || t.isEmpty()) return s;
        if (t.contains("enabled")) s.enabled = t.getBoolean("enabled");
        if (t.contains("lobby")) s.lobby = t.getBoolean("lobby");
        s.mode = parse(Mode.class, t.getString("mode"), Mode.DEATHMATCH);
        s.timeLimit = t.contains("time") ? t.getInt("time") : s.timeLimit;
        s.players = t.getInt("players");
        s.teamMode = parse(TeamMode.class, t.getString("teamMode"), TeamMode.AUTO);
        if (t.contains("killTarget")) s.killTarget = t.getInt("killTarget");
        if (t.contains("rounds")) s.rounds = t.getInt("rounds");
        if (t.contains("bannedWeapons")) {
            s.bannedWeapons.clear();
            read(t.getList("bannedWeapons", Tag.TAG_STRING), s.bannedWeapons);
        }
        if (t.contains("bannedPerks")) {
            s.bannedPerks.clear();
            read(t.getList("bannedPerks", Tag.TAG_STRING), s.bannedPerks);
        }
        s.perkLimit = parse(PerkLimit.class, t.getString("perkLimit"), PerkLimit.OFF);
        if (t.contains("initialPlates")) s.initialPlates = t.getInt("initialPlates");
        if (t.contains("platesGiven")) s.platesGiven = t.getInt("platesGiven");
        if (t.contains("weaponCount")) s.weaponCount = t.getInt("weaponCount");
        if (t.contains("pointBoost")) s.pointBoost = t.getBoolean("pointBoost");
        if (t.contains("teamA")) s.teamA = t.getString("teamA");
        if (t.contains("teamB")) s.teamB = t.getString("teamB");
        if (t.contains("autoHeal")) s.autoHeal = t.getBoolean("autoHeal");
        if (t.contains("botsA")) s.botsA = t.getInt("botsA");
        if (t.contains("botsB")) s.botsB = t.getInt("botsB");
        if (t.contains("botDifficultyA")) s.botDifficultyA = t.getInt("botDifficultyA");
        if (t.contains("botDifficultyB")) s.botDifficultyB = t.getInt("botDifficultyB");
        s.clamp();
        return s;
    }

    public PvpSettings copy() { return load(save()); }

    private static ListTag list(Set<String> set) {
        ListTag l = new ListTag();
        for (String s : set) l.add(StringTag.valueOf(s));
        return l;
    }

    private static void read(ListTag l, Set<String> out) {
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (Exception e) {
            return fallback;
        }
    }
}

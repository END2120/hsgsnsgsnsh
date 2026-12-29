package end2120.gwopvp;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/** World data: spawn / objective markers, settings and admin team assignments. */
public final class ArenaData extends SavedData {
    public static final String SPAWN_LETTERS = "ABCDEF";
    public static final String OBJECTIVE_LETTERS = "AB";
    public static final char LOBBY_SPAWN = 'L', ARENA_RESPAWN = 'R', BOMB_START = 'B';

    /** A marker position. {@code yaw} is the direction players face when spawning there. */
    public record Marker(ResourceKey<Level> dim, BlockPos pos, float yaw) {
        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("dim", dim.location().toString());
            t.putLong("pos", pos.asLong());
            t.putFloat("yaw", yaw);
            return t;
        }

        public static Marker load(CompoundTag t) {
            ResourceLocation id = ResourceLocation.tryParse(t.getString("dim"));
            if (id == null) id = Level.OVERWORLD.location();
            return new Marker(ResourceKey.create(Registries.DIMENSION, id), BlockPos.of(t.getLong("pos")), t.getFloat("yaw"));
        }
    }

    public final Map<Character, Marker> spawns = new LinkedHashMap<>();
    public final Map<Character, Marker> objectives = new LinkedHashMap<>();
    /** Single points: lobby spawn ('L'), arena respawn ('R') and where the bomb lies at the start of a round ('B'). */
    public final Map<Character, Marker> points = new LinkedHashMap<>();
    /** Arena area corners '1' and '2' (XZ rectangle, any height). */
    public final Map<Character, Marker> arena = new LinkedHashMap<>();
    /** Admin team assignment: 0 = team A, 1 = team B, 2 = spectator. */
    public final Map<UUID, Integer> adminTeams = new HashMap<>();
    public PvpSettings settings = new PvpSettings();
    /** Game rules to put back after a match (kept here so a crash mid-match can be recovered). */
    public CompoundTag savedRules = new CompoundTag();

    private static final SavedData.Factory<ArenaData> FACTORY = new SavedData.Factory<>(ArenaData::new, ArenaData::load, null);

    /** PvP features switched on for this world. */
    public static boolean enabled(MinecraftServer server) {
        return server != null && get(server).settings.enabled;
    }

    public static ArenaData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "gwopvp_arena");
    }

    public static ArenaData load(CompoundTag t, HolderLookup.Provider provider) {
        ArenaData d = new ArenaData();
        CompoundTag sp = t.getCompound("spawns");
        for (String k : sp.getAllKeys()) if (k.length() == 1) d.spawns.put(k.charAt(0), Marker.load(sp.getCompound(k)));
        CompoundTag ob = t.getCompound("objectives");
        for (String k : ob.getAllKeys()) if (k.length() == 1) d.objectives.put(k.charAt(0), Marker.load(ob.getCompound(k)));
        readMap(t.getCompound("points"), d.points);
        readMap(t.getCompound("arena"), d.arena);
        CompoundTag at = t.getCompound("adminTeams");
        for (String k : at.getAllKeys()) {
            try {
                d.adminTeams.put(UUID.fromString(k), at.getInt(k));
            } catch (IllegalArgumentException ignored) {
            }
        }
        d.settings = PvpSettings.load(t.getCompound("settings"));
        d.savedRules = t.getCompound("savedRules");
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider provider) {
        CompoundTag sp = new CompoundTag();
        spawns.forEach((k, v) -> sp.put(String.valueOf(k), v.save()));
        t.put("spawns", sp);
        CompoundTag ob = new CompoundTag();
        objectives.forEach((k, v) -> ob.put(String.valueOf(k), v.save()));
        t.put("objectives", ob);
        t.put("points", writeMap(points));
        t.put("arena", writeMap(arena));
        CompoundTag at = new CompoundTag();
        adminTeams.forEach((k, v) -> at.putInt(k.toString(), v));
        t.put("adminTeams", at);
        t.put("settings", settings.save());
        t.put("savedRules", savedRules);
        return t;
    }

    /** Markers as one NBT tag, for syncing to clients. */
    public CompoundTag markersTag() {
        CompoundTag t = new CompoundTag();
        CompoundTag sp = new CompoundTag();
        spawns.forEach((k, v) -> sp.put(String.valueOf(k), v.save()));
        CompoundTag ob = new CompoundTag();
        objectives.forEach((k, v) -> ob.put(String.valueOf(k), v.save()));
        t.put("spawns", sp);
        t.put("objectives", ob);
        t.put("points", writeMap(points));
        t.put("arena", writeMap(arena));
        return t;
    }

    public static CompoundTag writeMap(Map<Character, Marker> map) {
        CompoundTag t = new CompoundTag();
        map.forEach((k, v) -> t.put(String.valueOf(k), v.save()));
        return t;
    }

    public static void readMap(CompoundTag t, Map<Character, Marker> out) {
        out.clear();
        for (String k : t.getAllKeys()) if (k.length() == 1) out.put(k.charAt(0), Marker.load(t.getCompound(k)));
    }
}

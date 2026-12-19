package end2120.gwopvp.game;

import end2120.gwopvp.compat.GwoCompat;
import end2120.gwopvp.compat.Perks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** Per-player data kept in the player's persistent NBT: loadout and the pre-match snapshot. */
public final class PlayerStore {
    public static final String ROOT = "gwopvp";

    private PlayerStore() {}

    public static CompoundTag root(ServerPlayer sp) {
        CompoundTag pd = sp.getPersistentData();
        if (!pd.contains(ROOT, Tag.TAG_COMPOUND)) pd.put(ROOT, new CompoundTag());
        return pd.getCompound(ROOT);
    }

    // ---------- loadout ----------
    public static List<String> loadoutWeapons(ServerPlayer sp) { return strings(root(sp).getCompound("loadout"), "weapons"); }

    public static List<String> loadoutPerks(ServerPlayer sp) { return strings(root(sp).getCompound("loadout"), "perks"); }

    public static CompoundTag savedModules(ServerPlayer sp, String weaponId) {
        return root(sp).getCompound("loadout").getCompound("mods").getCompound(weaponId);
    }

    public static void setLoadout(ServerPlayer sp, List<String> weapons, List<String> perks) {
        CompoundTag l = root(sp).getCompound("loadout");
        l.put("weapons", list(weapons));
        l.put("perks", list(perks));
        root(sp).put("loadout", l);
    }

    public static void saveModules(ServerPlayer sp, String weaponId, CompoundTag modules) {
        CompoundTag l = root(sp).getCompound("loadout");
        CompoundTag mods = l.getCompound("mods");
        mods.put(weaponId, modules);
        l.put("mods", mods);
        root(sp).put("loadout", l);
    }

    // ---------- snapshot of everything we change during a match ----------
    public static boolean hasSnapshot(ServerPlayer sp) { return root(sp).contains("snapshot", Tag.TAG_COMPOUND); }

    public static void snapshot(ServerPlayer sp) {
        if (hasSnapshot(sp)) return; // never overwrite an older, unrestored snapshot
        CompoundTag s = new CompoundTag();
        s.put("inv", sp.getInventory().save(new ListTag()));
        s.putInt("mode", sp.gameMode.getGameModeForPlayer().getId());
        s.putString("dim", sp.level().dimension().location().toString());
        s.putDouble("x", sp.getX());
        s.putDouble("y", sp.getY());
        s.putDouble("z", sp.getZ());
        s.putFloat("yaw", sp.getYRot());
        s.putFloat("pitch", sp.getXRot());
        s.putFloat("health", sp.getHealth());
        s.putInt("food", sp.getFoodData().getFoodLevel());
        s.putFloat("plates", GwoCompat.platePoints(sp));
        s.put("perks", list(Perks.equipped(sp)));
        root(sp).put("snapshot", s);
    }

    /** Puts the player back the way they were before the match. */
    public static void restore(ServerPlayer sp) {
        Effects.clearModifiers(sp);
        CompoundTag root = root(sp);
        if (!root.contains("snapshot", Tag.TAG_COMPOUND)) {
            if (sp.getHealth() > sp.getMaxHealth()) sp.setHealth(sp.getMaxHealth());
            return;
        }
        CompoundTag s = root.getCompound("snapshot");
        root.remove("snapshot");
        sp.getInventory().clearContent();
        sp.getInventory().load(s.getList("inv", Tag.TAG_COMPOUND));
        Perks.set(sp, strings(s, "perks"));
        GwoCompat.setPlatePoints(sp, s.getFloat("plates"));
        ResourceLocation dimId = ResourceLocation.tryParse(s.getString("dim"));
        ServerLevel level = dimId == null ? null : sp.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId));
        if (level == null) level = sp.server.overworld();
        if (sp.isSpectator() || sp.isDeadOrDying()) sp.setGameMode(GameType.ADVENTURE);
        sp.teleportTo(level, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), s.getFloat("yaw"), s.getFloat("pitch"));
        sp.setGameMode(GameType.byId(s.getInt("mode")));
        sp.setHealth(Math.max(1f, Math.min(sp.getMaxHealth(), s.getFloat("health"))));
        sp.getFoodData().setFoodLevel(Math.max(1, s.getInt("food")));
        sp.fallDistance = 0;
        sp.clearFire();
        sp.removeAllEffects();
        sp.inventoryMenu.broadcastChanges();
    }

    private static ListTag list(List<String> l) {
        ListTag t = new ListTag();
        for (String s : l) t.add(StringTag.valueOf(s));
        return t;
    }

    private static List<String> strings(CompoundTag t, String key) {
        List<String> out = new ArrayList<>();
        ListTag l = t.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out;
    }

    static ResourceKey<Level> dim(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, rl);
    }
}

package end2120.gwopvp.game;

import end2120.gwopvp.ArenaData;
import end2120.gwopvp.compat.GwoCompat;
import end2120.gwopvp.compat.Perks;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

/**
 * Lobby: waiting area between matches. Active while PvP and the lobby setting are on and no match runs.
 * No PvP except inside the arena area (attacker and victim both inside), infinite ammo, free choice of weapons and perks,
 * no item loss on death. Deaths in the arena respawn at the arena respawn marker.
 */
public final class Lobby {
    private Lobby() {}

    public static final String LOBBY_TAG = "gwopvp_lobby";

    private static final Set<UUID> inArena = new HashSet<>();
    private static final Map<UUID, Saved> savedOnDeath = new HashMap<>();
    private static final Set<UUID> diedInArena = new HashSet<>();

    private record Saved(ListTag inv, int level, float progress, int total) {}

    public static boolean active(MinecraftServer server) {
        if (server == null || Game.active()) return false;
        var s = ArenaData.get(server).settings;
        return s.enabled && s.lobby;
    }

    public static boolean isHost(ServerPlayer sp) {
        return sp.server.isSingleplayerOwner(sp.getGameProfile());
    }

    // ------------------------------------------------------------------ places
    public static boolean teleportToLobby(ServerPlayer sp) {
        return teleport(sp, ArenaData.get(sp.server).points.get(ArenaData.LOBBY_SPAWN));
    }

    private static boolean teleport(ServerPlayer sp, ArenaData.Marker m) {
        if (m == null) return false;
        ServerLevel level = sp.server.getLevel(m.dim());
        if (level == null) return false;
        Vec3 p = Vec3.atBottomCenterOf(m.pos());
        sp.teleportTo(level, p.x, p.y, p.z, m.yaw(), 0f);
        sp.setDeltaMovement(Vec3.ZERO);
        sp.fallDistance = 0;
        return true;
    }

    /** XZ rectangle between the two arena corners (height ignored). */
    public static boolean inArena(Entity e) {
        if (e == null || e.getServer() == null) return false;
        ArenaData d = ArenaData.get(e.getServer());
        ArenaData.Marker a = d.arena.get('1'), b = d.arena.get('2');
        if (a == null || b == null || !a.dim().equals(b.dim()) || !a.dim().equals(e.level().dimension())) return false;
        double minX = Math.min(a.pos().getX(), b.pos().getX()), maxX = Math.max(a.pos().getX(), b.pos().getX()) + 1;
        double minZ = Math.min(a.pos().getZ(), b.pos().getZ()), maxZ = Math.max(a.pos().getZ(), b.pos().getZ()) + 1;
        return e.getX() >= minX && e.getX() <= maxX && e.getZ() >= minZ && e.getZ() <= maxZ;
    }

    /** Turned on: everyone except the host (and whoever switched it on) goes to the lobby spawn once. */
    public static void onEnabled(MinecraftServer server, ServerPlayer actor) {
        boolean set = ArenaData.get(server).points.containsKey(ArenaData.LOBBY_SPAWN);
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            equipLoadout(sp);
            if (isHost(sp) || sp == actor) continue;
            if (teleportToLobby(sp)) sp.sendSystemMessage(Component.translatable("gwopvp.msg.lobby_moved"));
        }
        if (!set && actor != null) actor.sendSystemMessage(Component.translatable("gwopvp.msg.lobby_no_spawn"));
    }

    // ------------------------------------------------------------------ rules
    /** Player-vs-player damage in the lobby only counts when both are inside the arena. */
    public static boolean blocksDamage(ServerPlayer victim, Entity attacker) {
        if (!(attacker instanceof ServerPlayer a) || a == victim) return false;
        return !(inArena(victim) && inArena(a));
    }

    /** Infinite ammo: top the magazine back up after every shot. */
    public static void refill(ItemStack weapon) {
        if (weapon != null && !weapon.isEmpty()) GwoCompat.fill(weapon);
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0) return;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            boolean in = !sp.isSpectator() && inArena(sp);
            boolean was = inArena.contains(sp.getUUID());
            if (in == was) continue;
            if (in) inArena.add(sp.getUUID());
            else inArena.remove(sp.getUUID());
            sp.displayClientMessage(Component.translatable(in ? "gwopvp.msg.arena_enter" : "gwopvp.msg.arena_leave"), true);
        }
    }

    // ------------------------------------------------------------------ death: keep everything
    public static void onDeath(ServerPlayer sp) {
        savedOnDeath.put(sp.getUUID(), new Saved(sp.getInventory().save(new ListTag()), sp.experienceLevel, sp.experienceProgress,
                sp.totalExperience));
        if (inArena(sp)) diedInArena.add(sp.getUUID());
        else diedInArena.remove(sp.getUUID());
    }

    public static boolean keepsItems(ServerPlayer sp) {
        return savedOnDeath.containsKey(sp.getUUID());
    }

    /** Clone (after death): give the items and levels back. */
    public static void onClone(ServerPlayer newPlayer) {
        Saved s = savedOnDeath.remove(newPlayer.getUUID());
        if (s == null) return;
        newPlayer.getInventory().load(s.inv());
        newPlayer.experienceLevel = s.level();
        newPlayer.experienceProgress = s.progress();
        newPlayer.totalExperience = s.total();
    }

    public static void onRespawn(ServerPlayer sp) {
        ArenaData d = ArenaData.get(sp.server);
        boolean arena = diedInArena.remove(sp.getUUID());
        if (arena && teleport(sp, d.points.get(ArenaData.ARENA_RESPAWN))) return;
        teleportToLobby(sp);
    }

    // ------------------------------------------------------------------ lobby armory
    /** Lobby on: give the player their loadout weapons and perks (or a default pistol). */
    public static void equipLoadout(ServerPlayer sp) {
        java.util.List<String> weapons = new java.util.ArrayList<>(PlayerStore.loadoutWeapons(sp));
        if (weapons.size() > 3) weapons = weapons.subList(0, 3);
        if (weapons.isEmpty()) {
            for (ResourceLocation id : GwoCompat.weaponIds()) {
                if (id.getPath().equals("staccato_2011_p")) { weapons.add(id.toString()); break; }
            }
            if (weapons.isEmpty()) for (ResourceLocation id : GwoCompat.weaponIds()) {
                if (!GwoCompat.isMelee(id)) { weapons.add(id.toString()); break; }
            }
        }
        giveLoadout(sp, weapons, PlayerStore.loadoutPerks(sp));
    }

    /** Gives the chosen weapons (loaded, with saved attachments) and perks right away, replacing earlier lobby weapons. */
    public static void giveLoadout(ServerPlayer sp, List<String> weapons, List<String> perks) {
        var inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            CustomData cd = inv.getItem(i).get(DataComponents.CUSTOM_DATA);
            if (cd != null && cd.copyTag().getBoolean(LOBBY_TAG)) inv.setItem(i, ItemStack.EMPTY);
        }
        int first = -1;
        for (String id : weapons) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null) continue;
            ItemStack w = GwoCompat.createLoaded(rl, PlayerStore.savedModules(sp, id));
            if (w.isEmpty()) continue;
            CustomData.update(DataComponents.CUSTOM_DATA, w, t -> t.putBoolean(LOBBY_TAG, true));
            int slot = inv.getFreeSlot();
            if (slot >= 0 && slot < 9) {
                inv.setItem(slot, w);
                if (first < 0) first = slot;
            } else if (!inv.add(w)) sp.drop(w, false);
        }
        if (first >= 0) Game.selectSlot(sp, first);
        Perks.set(sp, perks);
        sp.inventoryMenu.broadcastChanges();
    }

    public static void clear() {
        inArena.clear();
        savedOnDeath.clear();
        diedInArena.clear();
    }

}

package end2120.gwopvp.net;

import end2120.gwopvp.ArenaData;
import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.PvpSettings;
import end2120.gwopvp.compat.GwoCompat;
import end2120.gwopvp.compat.Perks;
import end2120.gwopvp.game.Game;
import end2120.gwopvp.game.GamePlayer;
import end2120.gwopvp.game.PlayerStore;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Handles client requests and builds the screen payloads. */
public final class ServerNet {
    private ServerNet() {}

    static void handle(ServerPlayer sp, String kind, CompoundTag d) {
        Game g = Game.current;
        switch (kind) {
            case "settings_save" -> {
                if (!GwoPvp.isAdmin(sp)) return;
                ArenaData data = ArenaData.get(sp.server);
                PvpSettings s = PvpSettings.load(d);
                s.clamp();
                boolean was = data.settings.enabled;
                boolean wasLobby = data.settings.lobby;
                data.settings = s;
                data.setDirty();
                if (was != s.enabled) applyEnabled(sp.server, s.enabled);
                if (!wasLobby && s.lobby && s.enabled) end2120.gwopvp.game.Lobby.onEnabled(sp.server, sp);
                end2120.gwopvp.bot.Bots.sync(sp.server);
                sp.displayClientMessage(Component.translatable("gwopvp.msg.settings_saved"), true);
            }
            case "teamset_save" -> {
                if (!GwoPvp.isAdmin(sp)) return;
                ArenaData data = ArenaData.get(sp.server);
                data.adminTeams.clear();
                ListTag l = d.getList("teams", Tag.TAG_COMPOUND);
                for (int i = 0; i < l.size(); i++) {
                    CompoundTag e = l.getCompound(i);
                    int t = e.getInt("team");
                    if (t >= 0 && t <= 2) data.adminTeams.put(e.getUUID("id"), t);
                }
                data.setDirty();
                sp.displayClientMessage(Component.translatable("gwopvp.msg.teams_saved"), true);
            }
            case "team_pick" -> {
                if (g != null) g.pickTeam(sp, d.getInt("team"));
            }
            case "loadout_request" -> openLoadout(sp);
            case "loadout_save" -> saveLoadout(sp, d);
            case "interact" -> {
                if (g != null) g.interact(sp);
            }
            case "cancel_action" -> {
                if (g != null) g.cancelAction(sp);
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------ settings
    public static void openSettings(ServerPlayer sp) {
        CompoundTag t = new CompoundTag();
        t.put("settings", ArenaData.get(sp.server).settings.save());
        t.put("weapons", weaponList(null));
        t.put("perks", perkList(null));
        Net.send(sp, "settings", t);
    }

    private static ListTag weaponList(Set<String> banned) {
        ListTag l = new ListTag();
        for (ResourceLocation id : GwoCompat.weaponIds()) {
            if (banned != null && banned.contains(id.toString())) continue;
            CompoundTag e = new CompoundTag();
            e.putString("id", id.toString());
            e.putString("name", GwoCompat.englishName(id));
            e.putBoolean("melee", GwoCompat.isMelee(id));
            e.putString("category", GwoCompat.category(id));
            e.putInt("sort", GwoCompat.sortKey(id));
            float[] st = GwoCompat.stats(id);
            e.putFloat("damage", st[0]);
            e.putFloat("rpm", st[1]);
            e.putFloat("range", st[2]);
            e.putFloat("mag", st[3]);
            l.add(e);
        }
        return l;
    }

    private static ListTag perkList(Set<String> banned) {
        ListTag l = new ListTag();
        for (String[] p : Perks.all()) {
            if (banned != null && banned.contains(p[0])) continue;
            CompoundTag e = new CompoundTag();
            e.putString("id", p[0]);
            e.putString("key", p[1]);
            if (p.length > 2) e.putString("item", p[2]);
            l.add(e);
        }
        return l;
    }

    // ------------------------------------------------------------ admin teams
    public static void openTeamSet(ServerPlayer sp) {
        ArenaData data = ArenaData.get(sp.server);
        CompoundTag t = new CompoundTag();
        ListTag l = new ListTag();
        for (ServerPlayer p : sp.server.getPlayerList().getPlayers()) {
            CompoundTag e = new CompoundTag();
            e.putUUID("id", p.getUUID());
            e.putString("name", p.getGameProfile().getName());
            e.putInt("team", data.adminTeams.getOrDefault(p.getUUID(), -1));
            l.add(e);
        }
        t.put("players", l);
        t.putString("a", data.settings.teamA);
        t.putString("b", data.settings.teamB);
        Net.send(sp, "teamset", t);
    }

    // ------------------------------------------------------------ loadout
    private static PvpSettings activeSettings(ServerPlayer sp) {
        return Game.current != null ? Game.current.s : ArenaData.get(sp.server).settings;
    }

    /** Turning PvP off ends a running match and tells every client. */
    public static void applyEnabled(net.minecraft.server.MinecraftServer server, boolean enabled) {
        if (!enabled && Game.current != null) Game.stop();
        Net.syncEnabled(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.sendSystemMessage(Component.translatable(enabled ? "gwopvp.msg.enabled" : "gwopvp.msg.now_disabled"));
        }
    }

    public static void openLoadout(ServerPlayer sp) {
        if (!ArenaData.enabled(sp.server)) return;
        if (end2120.gwopvp.game.Lobby.active(sp.server)) {
            // lobby armory: every weapon and perk, received immediately
            CompoundTag t = new CompoundTag();
            t.put("weapons", weaponList(null));
            t.put("perks", perkList(null));
            t.putInt("maxWeapons", LOBBY_WEAPONS);
            t.putInt("maxPerks", Perks.present() ? 2 : 0);
            t.put("current", strings(PlayerStore.loadoutWeapons(sp)));
            t.put("currentPerks", strings(PlayerStore.loadoutPerks(sp)));
            t.putBoolean("lobby", true);
            Net.send(sp, "loadout", t);
            return;
        }
        Game g = Game.current;
        if (g != null && g.loadoutLocked()) {
            GamePlayer gp = Game.player(sp);
            if (gp != null && gp.participant) return; // not during search & destroy / gun fight
        }
        PvpSettings s = activeSettings(sp);
        CompoundTag t = new CompoundTag();
        t.put("weapons", weaponList(s.bannedWeapons));
        t.put("perks", perkList(s.bannedPerks));
        t.putInt("maxWeapons", s.weaponCount);
        t.putInt("maxPerks", s.perkSlots());
        t.put("current", strings(PlayerStore.loadoutWeapons(sp)));
        t.put("currentPerks", strings(PlayerStore.loadoutPerks(sp)));
        Net.send(sp, "loadout", t);
    }

    private static final int LOBBY_WEAPONS = 3;

    private static void saveLoadout(ServerPlayer sp, CompoundTag d) {
        if (!ArenaData.enabled(sp.server)) return;
        if (end2120.gwopvp.game.Lobby.active(sp.server)) {
            Set<String> knownW = new LinkedHashSet<>();
            for (ResourceLocation id : GwoCompat.weaponIds()) knownW.add(id.toString());
            Set<String> knownP = new LinkedHashSet<>();
            for (String[] p : Perks.all()) knownP.add(p[0]);
            List<String> w = pick(d.getList("weapons", Tag.TAG_STRING), knownW, LOBBY_WEAPONS);
            List<String> p = pick(d.getList("perks", Tag.TAG_STRING), knownP, 2);
            PlayerStore.setLoadout(sp, w, p);
            end2120.gwopvp.game.Lobby.giveLoadout(sp, w, p);
            sp.displayClientMessage(Component.translatable("gwopvp.msg.lobby_given"), true);
            return;
        }
        Game g = Game.current;
        if (g != null && g.loadoutLocked() && Game.participant(sp)) return;
        PvpSettings s = activeSettings(sp);
        Set<String> known = new LinkedHashSet<>();
        for (ResourceLocation id : GwoCompat.weaponIds()) known.add(id.toString());
        Set<String> perkIds = new LinkedHashSet<>();
        for (String[] p : Perks.all()) perkIds.add(p[0]);
        List<String> weapons = new ArrayList<>();
        ListTag wl = d.getList("weapons", Tag.TAG_STRING);
        for (int i = 0; i < wl.size() && weapons.size() < s.weaponCount; i++) {
            String id = wl.getString(i);
            if (known.contains(id) && !s.bannedWeapons.contains(id) && !weapons.contains(id)) weapons.add(id);
        }
        List<String> perks = new ArrayList<>();
        ListTag pl = d.getList("perks", Tag.TAG_STRING);
        for (int i = 0; i < pl.size() && perks.size() < s.perkSlots(); i++) {
            String id = pl.getString(i);
            if (perkIds.contains(id) && !s.bannedPerks.contains(id) && !perks.contains(id)) perks.add(id);
        }
        PlayerStore.setLoadout(sp, weapons, perks);
        boolean inMatch = g != null && Game.participant(sp);
        sp.displayClientMessage(Component.translatable(inMatch ? "gwopvp.msg.loadout_next_spawn" : "gwopvp.msg.loadout_saved"), true);
    }

    private static List<String> pick(ListTag l, Set<String> known, int max) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size() && out.size() < max; i++) {
            String id = l.getString(i);
            if (known.contains(id) && !out.contains(id)) out.add(id);
        }
        return out;
    }

    private static ListTag strings(List<String> l) {
        ListTag t = new ListTag();
        for (String s : l) t.add(StringTag.valueOf(s));
        return t;
    }

    static UUID uuid(CompoundTag t, String key) { return t.hasUUID(key) ? t.getUUID(key) : null; }
}

package end2120.gwopvp.compat;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

/** Perks from GWO Infinite Ammo. Every call is a no-op when that mod is absent. */
public final class Perks {
    private Perks() {}

    public static boolean present() {
        return ModList.get() != null && ModList.get().isLoaded("gwo_infinite_ammo");
    }

    /** id + translation key of every perk. */
    public static List<String[]> all() {
        if (!present()) return new ArrayList<>();
        try {
            return PerkBridge.all();
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    public static List<String> equipped(ServerPlayer sp) {
        if (!present()) return new ArrayList<>();
        try {
            return PerkBridge.equipped(sp);
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    /** Puts exactly these perks (in order) into the perk slots; extra slots are emptied. */
    public static void set(ServerPlayer sp, List<String> ids) {
        if (!present()) return;
        try {
            PerkBridge.set(sp, ids);
        } catch (Throwable ignored) {
        }
    }
}

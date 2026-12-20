package end2120.gwopvp.compat;

import gwopatch.infiniteammo.perk.Perk;
import gwopatch.infiniteammo.perk.PerkContainer;
import gwopatch.infiniteammo.perk.PerkMenuAccess;
import gwopatch.infiniteammo.perk.PerkRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Only loaded when GWO Infinite Ammo is installed. */
final class PerkBridge {
    private PerkBridge() {}

    static List<String[]> all() {
        List<String[]> out = new ArrayList<>();
        for (Perk p : Perk.values()) {
            ItemStack s = PerkRegistry.createStack(p);
            String item = s.isEmpty() ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
            out.add(new String[]{p.id(), s.isEmpty() ? p.itemName() : s.getDescriptionId(), item});
        }
        return out;
    }

    private static PerkContainer container(ServerPlayer sp) {
        return ((PerkMenuAccess) sp.inventoryMenu).gwoinfammo$perks();
    }

    static List<String> equipped(ServerPlayer sp) {
        List<String> out = new ArrayList<>();
        PerkContainer c = container(sp);
        for (int i = 0; i < c.getContainerSize(); i++) {
            Perk p = c.perkAt(i);
            out.add(p == null ? "" : p.id());
        }
        return out;
    }

    static void set(ServerPlayer sp, List<String> ids) {
        PerkContainer c = container(sp);
        boolean changed = false;
        for (int i = 0; i < c.getContainerSize(); i++) {
            String want = i < ids.size() ? ids.get(i) : "";
            Perk have = c.perkAt(i);
            String haveId = have == null ? "" : have.id();
            if (Objects.equals(want, haveId) && c.getItem(i).getCount() <= 1) continue;
            Perk p = want.isEmpty() ? null : Perk.byId(want);
            c.setItem(i, p == null ? ItemStack.EMPTY : PerkRegistry.createStack(p));
            changed = true;
        }
        if (changed) sp.inventoryMenu.broadcastChanges();
    }
}

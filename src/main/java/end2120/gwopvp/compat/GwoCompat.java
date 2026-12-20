package end2120.gwopvp.compat;

import com.sgr792.gwo.GwoMod;
import com.sgr792.gwo.api.GwoApi;
import com.sgr792.gwo.armor.ArmorPlateSystem;
import com.sgr792.gwo.content.GunDefinition;
import com.sgr792.gwo.content.WeaponContentRegistry;
import com.sgr792.gwo.item.GunData;
import com.sgr792.gwo.modular.GunAmmoResolver;
import com.sgr792.gwo.modular.ModuleAttachmentRules;
import com.sgr792.gwo.modular.ModuleTree;
import com.sgr792.gwo.modular.ModuleTreeEditor;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

/** Everything that talks to Guns Workshop Origins. All calls are guarded so a GWO change degrades gracefully. */
public final class GwoCompat {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String PLATE_KEY = "gwo_armor_plate_points";

    private GwoCompat() {}

    /** All GWO weapon ids, sorted. */
    public static List<ResourceLocation> weaponIds() {
        try {
            List<ResourceLocation> l = new ArrayList<>(GwoApi.weapons());
            l.sort((a, b) -> a.toString().compareTo(b.toString()));
            return l;
        } catch (Throwable t) {
            LOG.warn("GWO weapon list unavailable", t);
            return Collections.emptyList();
        }
    }

    public static String weaponName(ResourceLocation id) {
        try {
            return GwoApi.weapon(id).map(GwoApi.WeaponInfo::name).filter(s -> !s.isBlank()).orElse(id.getPath());
        } catch (Throwable t) {
            return id.getPath();
        }
    }

    /**
     * English weapon name whatever the game language: some packs only ship a Chinese display name
     * (e.g. "沙漠之鹰 双持"), in which case the name is built from the id ("Desert Eagle Dual").
     */
    public static String englishName(ResourceLocation id) {
        String n = weaponName(id);
        if (!hasCjk(n)) return n;
        String path = id.getPath();
        boolean dual = path.endsWith("_dual");
        String basePath = dual ? path.substring(0, path.length() - 5) : path;
        String base = null;
        if (dual) {
            String bn = weaponName(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), basePath));
            if (!hasCjk(bn) && !bn.equals(basePath)) base = bn;
        }
        if (base == null) base = titleCase(basePath);
        return dual ? base + " Dual" : base;
    }

    private static boolean hasCjk(String s) {
        for (int i = 0; i < s.length(); i++) {
            Character.UnicodeScript sc = Character.UnicodeScript.of(s.codePointAt(i));
            if (sc == Character.UnicodeScript.HAN || sc == Character.UnicodeScript.HIRAGANA || sc == Character.UnicodeScript.KATAKANA
                    || sc == Character.UnicodeScript.HANGUL) return true;
        }
        return false;
    }

    private static String titleCase(String path) {
        StringBuilder b = new StringBuilder();
        for (String part : path.split("_")) {
            if (part.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(part.length() <= 1 ? part.toUpperCase(java.util.Locale.ROOT)
                    : Character.toUpperCase(part.charAt(0)) + part.substring(1));
        }
        return b.toString();
    }

    /** "assault_rifle" etc. from the weapon definition ("" if unknown). */
    public static String category(ResourceLocation id) {
        try {
            GunDefinition def = WeaponContentRegistry.get(id);
            String c = def == null ? null : def.creativeCategory();
            if (c != null && !c.isBlank()) return c;
        } catch (Throwable ignored) {
        }
        return isMelee(id) ? "melee" : "";
    }

    public static int sortKey(ResourceLocation id) {
        try {
            GunDefinition def = WeaponContentRegistry.get(id);
            return def == null ? 0 : def.creativeSort();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Damage, rounds per minute, range, magazine (0 when unknown). */
    public static float[] stats(ResourceLocation id) {
        try {
            GwoApi.WeaponInfo w = GwoApi.weapon(id).orElse(null);
            if (w == null) return new float[4];
            float dmg = w.baseDamage() * Math.max(1, w.projectilesPerShot());
            float rpm = w.shotCooldownMs() > 0 ? 60000f / w.shotCooldownMs() : 0;
            return new float[]{dmg, rpm, (float) w.range(), w.magazineSize()};
        } catch (Throwable t) {
            return new float[4];
        }
    }

    public static boolean isMelee(ResourceLocation id) {
        try {
            return GwoApi.weapon(id).map(w -> w.kind() == GwoApi.WeaponKind.MELEE).orElse(false);
        } catch (Throwable t) {
            return false;
        }
    }

    public static ResourceLocation weaponId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        try {
            return GwoApi.weaponId(stack).orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean isWeapon(ItemStack stack) { return weaponId(stack) != null; }

    /** Creates a weapon, applies saved attachments (modules + states), and loads it. */
    public static ItemStack createLoaded(ResourceLocation id, CompoundTag savedModules) {
        ItemStack stack;
        try {
            stack = GwoApi.createWeapon(id);
        } catch (Throwable t) {
            LOG.warn("Could not create GWO weapon {}", id, t);
            return ItemStack.EMPTY;
        }
        if (stack == null || stack.isEmpty()) return ItemStack.EMPTY;
        if (savedModules != null && savedModules.contains("modules")) applyModules(stack, id, savedModules);
        fill(stack);
        return stack;
    }

    private static void applyModules(ItemStack stack, ResourceLocation id, CompoundTag saved) {
        try {
            GunDefinition def = WeaponContentRegistry.get(id);
            if (def == null) return;
            ListTag modules = saved.getList("modules", 10).copy();
            if (!ModuleAttachmentRules.validate(id, def, modules).valid()) return;
            GunData.setModulesAndStatesTag(stack, modules, saved.getCompound("states").copy());
            GunData.recalculateProperties(stack, def);
            GunData.notifyModuleTreeChanged(stack);
        } catch (Throwable t) {
            LOG.warn("Could not apply saved attachments to {}", id, t);
        }
    }

    /** Fills the magazine and chambers a round. */
    public static void fill(ItemStack stack) {
        try {
            ResourceLocation id = GunData.contentId(stack);
            GunDefinition def = id == null ? null : WeaponContentRegistry.get(id);
            if (def == null || def.isMeleeWeapon()) return;
            ResourceLocation ammo = GunAmmoResolver.selectedAmmo(stack, def);
            if (ammo != null) GunData.setLoadedAmmoType(stack, ammo);
            int cap = Math.max(0, GunData.capacity(stack));
            GunData.setAmmo(stack, cap);
            GunData.setChamberState(stack, true, false);
            GunData.notifyDataChanged(stack);
        } catch (Throwable t) {
            LOG.warn("Could not load GWO weapon", t);
        }
    }

    /** Ammunition item stacks holding {@code magazines} full magazines for the weapon. */
    public static List<ItemStack> ammoFor(ItemStack weapon, int magazines) {
        List<ItemStack> out = new ArrayList<>();
        try {
            ResourceLocation id = GunData.contentId(weapon);
            GunDefinition def = id == null ? null : WeaponContentRegistry.get(id);
            if (def == null || def.isMeleeWeapon()) return out;
            ResourceLocation ammo = GunData.loadedAmmoType(weapon);
            if (ammo == null) ammo = GunAmmoResolver.selectedAmmo(weapon, def);
            if (ammo == null) return out;
            int cap = Math.max(1, GunData.capacity(weapon));
            GwoApi.AmmoInfo info = GwoApi.ammo(ammo).orElse(null);
            int perItem = info == null ? 1 : Math.max(1, info.roundsPerItem());
            int maxStack = info == null ? 64 : Math.max(1, info.maxStackSize());
            int items = (int) Math.ceil(cap * (double) magazines / perItem);
            while (items > 0) {
                int n = Math.min(maxStack, items);
                ItemStack s = GwoApi.createAmmo(ammo, n);
                if (s == null || s.isEmpty()) break;
                out.add(s);
                items -= n;
            }
        } catch (Throwable t) {
            LOG.warn("Could not create ammunition", t);
        }
        return out;
    }

    /** Snapshot of a weapon's attachments, to rebuild it later. */
    public static CompoundTag captureModules(ItemStack weapon) {
        CompoundTag t = new CompoundTag();
        try {
            t.put("modules", GunData.modulesTag(weapon).copy());
            t.put("states", GunData.statesTag(weapon).copy());
        } catch (Throwable ignored) {
        }
        return t;
    }

    /** Installs a random module (or leaves the default) in every attachment slot. */
    public static void randomizeAttachments(ItemStack stack, RandomSource rnd) {
        try {
            ResourceLocation id = GunData.contentId(stack);
            GunDefinition def = id == null ? null : WeaponContentRegistry.get(id);
            if (def == null || def.isMeleeWeapon() || def.moduleTree() == null) return;
            Map<String, List<GunDefinition.ModuleDefinition>> bySlot = new LinkedHashMap<>();
            for (GunDefinition.ModuleDefinition m : def.moduleTree().modules().values()) {
                if (m == null || m.embedded() || m.slot() == null || m.slot().isBlank()) continue;
                bySlot.computeIfAbsent(m.slot(), k -> new ArrayList<>()).add(m);
            }
            String root = GunData.rootNodeId(stack);
            List<ModuleTree.Unit> units = ModuleTree.read(GunData.modulesTag(stack));
            List<String> slots = new ArrayList<>(bySlot.keySet());
            Collections.shuffle(slots, new java.util.Random(rnd.nextLong()));
            for (String slot : slots) {
                List<GunDefinition.ModuleDefinition> options = bySlot.get(slot);
                if (options.isEmpty() || rnd.nextFloat() < 0.25f) continue; // sometimes keep the default
                GunDefinition.ModuleDefinition pick = options.get(rnd.nextInt(options.size()));
                try {
                    List<ModuleTree.Unit> next = ModuleTreeEditor.installReplacingSlot(units, def, pick, root);
                    if (next != null && ModuleAttachmentRules.validate(id, def, ModuleTree.write(next)).valid()) units = next;
                } catch (Throwable ignored) {
                }
            }
            GunData.setModulesAndStatesTag(stack, ModuleTree.write(units), GunData.statesTag(stack).copy());
            GunData.recalculateProperties(stack, def);
            GunData.notifyModuleTreeChanged(stack);
        } catch (Throwable t) {
            LOG.warn("Could not randomize attachments", t);
        }
    }

    public static ItemStack plates(int count) {
        try {
            Item item = GwoMod.ARMOR_PLATE.get();
            return new ItemStack(item, count);
        } catch (Throwable t) {
            return ItemStack.EMPTY;
        }
    }

    public static float platePoints(ServerPlayer sp) {
        return sp.getPersistentData().getFloat(PLATE_KEY);
    }

    /** Sets the number of equipped plates (10 points each). */
    public static void setPlatePoints(ServerPlayer sp, float points) {
        sp.getPersistentData().putFloat(PLATE_KEY, Math.max(0f, Math.min(30f, points)));
        try {
            ArmorPlateSystem.sync(sp);
        } catch (Throwable ignored) {
        }
    }
}

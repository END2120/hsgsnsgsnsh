package com.sgr792.gwo.api;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/** Compile-time stub of the GWO public API (with a few fake weapons for the UI test run). */
public final class GwoApi {
    private static final String[][] FAKE = {
            {"ak103", "AK-103", "assault_rifle"}, {"mp7", "MP7", "submachine_gun"}, {"m590a1", "M590A1", "shotgun"},
            {"cheytac_m200", "CheyTac M200", "sniper_rifle"}, {"staccato_2011_p", "Staccato 2011 P", "pistol"},
            {"desert_eagle", "\u6c99\u6f20\u4e4b\u9e70", "pistol"}, {"karambit", "Karambit", "melee"}};

    public static String[] fake(ResourceLocation id) {
        for (String[] f : FAKE) if (id != null && id.getNamespace().equals("gwo") && f[0].equals(id.getPath())) return f;
        return null;
    }

    public static List<ResourceLocation> weapons() {
        return java.util.Arrays.stream(FAKE).map(f -> ResourceLocation.fromNamespaceAndPath("gwo", f[0])).toList();
    }

    public static List<ResourceLocation> ammunition() { return List.of(); }
    public static Optional<WeaponInfo> weapon(ResourceLocation id) { return fake(id) == null ? Optional.empty() : Optional.of(new WeaponInfo(id)); }
    public static Optional<AmmoInfo> ammo(ResourceLocation id) { return Optional.of(new AmmoInfo()); }
    public static List<AttachmentInfo> attachments(ResourceLocation weapon) { return List.of(); }

    public static Optional<ResourceLocation> weaponId(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        String s = cd == null ? "" : cd.copyTag().getString("stub_weapon");
        return s.isEmpty() ? Optional.empty() : Optional.ofNullable(ResourceLocation.tryParse(s));
    }

    public static Optional<ResourceLocation> ammoId(ItemStack stack) { return Optional.empty(); }
    public static Optional<WeaponState> state(ItemStack stack) { return Optional.empty(); }
    public static List<ResourceLocation> compatibleAmmo(ItemStack stack) { return List.of(); }

    public static ItemStack createWeapon(ResourceLocation id) {
        if (fake(id) == null) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(fake(id)[2].equals("melee") ? Items.IRON_SWORD : Items.CROSSBOW);
        CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putString("stub_weapon", id.toString()));
        return s;
    }

    public static ItemStack createAmmo(ResourceLocation id, int count) { return new ItemStack(Items.ARROW, count); }
    public static void give(ServerPlayer player, ItemStack stack) { player.getInventory().add(stack); }

    public enum WeaponKind { FIREARM, MELEE }

    public static final class WeaponInfo {
        private final ResourceLocation id;
        WeaponInfo(ResourceLocation id) { this.id = id; }
        public ResourceLocation id() { return id; }
        public String name() { return fake(id)[1]; }
        public WeaponKind kind() { return fake(id)[2].equals("melee") ? WeaponKind.MELEE : WeaponKind.FIREARM; }
        public int magazineSize() { return 30; }
        public float baseDamage() { return 5f; }
        public double range() { return 90; }
        public int projectilesPerShot() { return 1; }
        public int shotCooldownMs() { return 100; }
    }

    public static final class AmmoInfo {
        public ResourceLocation id() { return ResourceLocation.fromNamespaceAndPath("gwo", "ammo"); }
        public String name() { return "Ammo"; }
        public int maxStackSize() { return 64; }
        public int roundsPerItem() { return 1; }
    }

    public static final class AttachmentInfo {
        public String id() { return ""; }
        public ResourceLocation sourceWeaponId() { return null; }
        public String moduleId() { return ""; }
        public String name() { return ""; }
        public String slot() { return ""; }
        public String type() { return ""; }
        public boolean defaultInstalled() { return false; }
    }

    public static final class WeaponState {
        public ResourceLocation id() { return null; }
        public int ammo() { return 0; }
        public int capacity() { return 0; }
        public ResourceLocation loadedAmmo() { return null; }
    }

    public static final class InstalledModule {
        public String nodeId() { return ""; }
        public String moduleId() { return ""; }
        public String slot() { return ""; }
    }
}

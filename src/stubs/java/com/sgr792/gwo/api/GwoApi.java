package com.sgr792.gwo.api;

import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Compile-time stub of the GWO public API. */
public final class GwoApi {
    public static List<ResourceLocation> weapons() { throw new AssertionError(); }
    public static List<ResourceLocation> ammunition() { throw new AssertionError(); }
    public static Optional<WeaponInfo> weapon(ResourceLocation id) { throw new AssertionError(); }
    public static Optional<AmmoInfo> ammo(ResourceLocation id) { throw new AssertionError(); }
    public static List<AttachmentInfo> attachments(ResourceLocation weapon) { throw new AssertionError(); }
    public static Optional<ResourceLocation> weaponId(ItemStack stack) { throw new AssertionError(); }
    public static Optional<ResourceLocation> ammoId(ItemStack stack) { throw new AssertionError(); }
    public static Optional<WeaponState> state(ItemStack stack) { throw new AssertionError(); }
    public static List<ResourceLocation> compatibleAmmo(ItemStack stack) { throw new AssertionError(); }
    public static ItemStack createWeapon(ResourceLocation id) { throw new AssertionError(); }
    public static ItemStack createAmmo(ResourceLocation id, int count) { throw new AssertionError(); }
    public static void give(ServerPlayer player, ItemStack stack) { throw new AssertionError(); }

    public enum WeaponKind { FIREARM, MELEE }

    public static final class WeaponInfo {
        public ResourceLocation id() { throw new AssertionError(); }
        public String name() { throw new AssertionError(); }
        public WeaponKind kind() { throw new AssertionError(); }
        public int magazineSize() { throw new AssertionError(); }
        public float baseDamage() { throw new AssertionError(); }
        public double range() { throw new AssertionError(); }
        public int projectilesPerShot() { throw new AssertionError(); }
        public int shotCooldownMs() { throw new AssertionError(); }
    }

    public static final class AmmoInfo {
        public ResourceLocation id() { throw new AssertionError(); }
        public String name() { throw new AssertionError(); }
        public int maxStackSize() { throw new AssertionError(); }
        public int roundsPerItem() { throw new AssertionError(); }
    }

    public static final class AttachmentInfo {
        public String id() { throw new AssertionError(); }
        public ResourceLocation sourceWeaponId() { throw new AssertionError(); }
        public String moduleId() { throw new AssertionError(); }
        public String name() { throw new AssertionError(); }
        public String slot() { throw new AssertionError(); }
        public String type() { throw new AssertionError(); }
        public boolean defaultInstalled() { throw new AssertionError(); }
    }

    public static final class WeaponState {
        public ResourceLocation id() { throw new AssertionError(); }
        public int ammo() { throw new AssertionError(); }
        public int capacity() { throw new AssertionError(); }
        public ResourceLocation loadedAmmo() { throw new AssertionError(); }
    }

    public static final class InstalledModule {
        public String nodeId() { throw new AssertionError(); }
        public String moduleId() { throw new AssertionError(); }
        public String slot() { throw new AssertionError(); }
    }
}

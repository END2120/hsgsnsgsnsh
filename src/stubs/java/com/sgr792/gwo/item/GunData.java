package com.sgr792.gwo.item;

import com.sgr792.gwo.content.GunDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class GunData {
    public static ResourceLocation contentId(ItemStack s) { throw new AssertionError(); }
    public static ResourceLocation loadedAmmoType(ItemStack s) { throw new AssertionError(); }
    public static void setLoadedAmmoType(ItemStack s, ResourceLocation id) { throw new AssertionError(); }
    public static int capacity(ItemStack s) { throw new AssertionError(); }
    public static int ammo(ItemStack s) { throw new AssertionError(); }
    public static String identityId(ItemStack s) { throw new AssertionError(); }
    public static void setAmmo(ItemStack s, int ammo) { throw new AssertionError(); }
    public static boolean dualWield(ItemStack s) { throw new AssertionError(); }
    public static void setDualAmmo(ItemStack s, int a, int b) { throw new AssertionError(); }
    public static void setChamberState(ItemStack s, boolean loaded, boolean cycle) { throw new AssertionError(); }
    public static String rootNodeId(ItemStack s) { throw new AssertionError(); }
    public static ListTag modulesTag(ItemStack s) { throw new AssertionError(); }
    public static CompoundTag statesTag(ItemStack s) { throw new AssertionError(); }
    public static void setModulesAndStatesTag(ItemStack s, ListTag modules, CompoundTag states) { throw new AssertionError(); }
    public static CompoundTag recalculateProperties(ItemStack s, GunDefinition def) { throw new AssertionError(); }
    public static void notifyModuleTreeChanged(ItemStack s) { throw new AssertionError(); }
    public static void notifyDataChanged(ItemStack s) { throw new AssertionError(); }
}

package com.sgr792.gwo.item;

import com.sgr792.gwo.api.GwoApi;
import com.sgr792.gwo.content.GunDefinition;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Compile-time stub (keeps an ammo count so the UI test run can play a match). */
public final class GunData {
    public static ResourceLocation contentId(ItemStack s) { return GwoApi.weaponId(s).orElse(null); }
    public static ResourceLocation loadedAmmoType(ItemStack s) { return ResourceLocation.fromNamespaceAndPath("gwo", "ammo"); }
    public static void setLoadedAmmoType(ItemStack s, ResourceLocation id) {}
    public static int capacity(ItemStack s) { return contentId(s) == null ? 0 : 30; }

    public static int ammo(ItemStack s) {
        CustomData cd = s.get(DataComponents.CUSTOM_DATA);
        return cd == null ? 0 : cd.copyTag().getInt("stub_ammo");
    }

    public static String identityId(ItemStack s) { return ""; }
    public static void setAmmo(ItemStack s, int ammo) { CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putInt("stub_ammo", ammo)); }
    public static boolean dualWield(ItemStack s) { return false; }
    public static void setDualAmmo(ItemStack s, int a, int b) {}
    public static void setChamberState(ItemStack s, boolean loaded, boolean cycle) {}
    public static String rootNodeId(ItemStack s) { return ""; }
    public static ListTag modulesTag(ItemStack s) { return new ListTag(); }
    public static CompoundTag statesTag(ItemStack s) { return new CompoundTag(); }
    public static void setModulesAndStatesTag(ItemStack s, ListTag modules, CompoundTag states) {}
    public static CompoundTag recalculateProperties(ItemStack s, GunDefinition def) { return new CompoundTag(); }
    public static void notifyModuleTreeChanged(ItemStack s) {}
    public static void notifyDataChanged(ItemStack s) {}
}

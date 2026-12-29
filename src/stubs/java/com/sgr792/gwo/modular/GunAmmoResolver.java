package com.sgr792.gwo.modular;

import com.sgr792.gwo.content.GunDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class GunAmmoResolver {
    public static ResourceLocation selectedAmmo(ItemStack s, GunDefinition def) { return ResourceLocation.fromNamespaceAndPath("gwo", "ammo"); }
}

package com.sgr792.gwo.content;

import com.sgr792.gwo.api.GwoApi;
import net.minecraft.resources.ResourceLocation;

public final class WeaponContentRegistry {
    public static GunDefinition get(ResourceLocation id) {
        String[] f = GwoApi.fake(id);
        return f == null ? null : new GunDefinition(f[2]);
    }
}

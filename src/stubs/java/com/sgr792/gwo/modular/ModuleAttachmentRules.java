package com.sgr792.gwo.modular;

import com.sgr792.gwo.content.GunDefinition;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;

public final class ModuleAttachmentRules {
    public static Result validate(ResourceLocation id, GunDefinition def, ListTag modules) { throw new AssertionError(); }

    public static final class Result {
        public boolean valid() { throw new AssertionError(); }
        public String message() { throw new AssertionError(); }
    }
}

package com.sgr792.gwo.api.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

public abstract class WeaponEvent extends Event {
    public ServerPlayer getPlayer() { throw new AssertionError(); }
    public ItemStack getWeapon() { throw new AssertionError(); }
    public ResourceLocation getWeaponId() { throw new AssertionError(); }
}

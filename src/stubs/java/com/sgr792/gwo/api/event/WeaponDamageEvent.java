package com.sgr792.gwo.api.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

public abstract class WeaponDamageEvent extends Event {
    public enum Kind { BULLET, MELEE, EXPLOSION }
    public Kind getKind() { throw new AssertionError(); }
    public Entity getAttacker() { throw new AssertionError(); }
    public Entity getTarget() { throw new AssertionError(); }
    public ResourceLocation getWeaponId() { throw new AssertionError(); }
    public boolean isHeadshot() { throw new AssertionError(); }
    public float getDamage() { throw new AssertionError(); }

    public static final class Pre extends WeaponDamageEvent implements ICancellableEvent {
        public void setDamage(float damage) { throw new AssertionError(); }
    }

    public static final class Post extends WeaponDamageEvent {
        public boolean isKilled() { throw new AssertionError(); }
    }
}

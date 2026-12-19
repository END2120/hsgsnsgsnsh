package com.sgr792.gwo.api.event;

import net.neoforged.bus.api.ICancellableEvent;

public abstract class MeleeAttackEvent extends WeaponEvent {
    public static final class Pre extends MeleeAttackEvent implements ICancellableEvent {}
    public static final class Post extends MeleeAttackEvent {}
}

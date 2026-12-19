package com.sgr792.gwo.api.event;

import net.neoforged.bus.api.ICancellableEvent;

public abstract class GunShootEvent extends WeaponEvent {
    public static final class Pre extends GunShootEvent implements ICancellableEvent {}
    public static final class Post extends GunShootEvent {}
}

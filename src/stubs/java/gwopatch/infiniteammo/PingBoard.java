package gwopatch.infiniteammo;

import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/** Compile-time stub of GWO Infinite Ammo's ping board. */
public final class PingBoard {
    public static final class Change {
        public Pin pin() { throw new AssertionError(); }
    }

    public static final class Pin {
        public UUID id() { throw new AssertionError(); }
        public UUID owner() { throw new AssertionError(); }
        public ResourceLocation dimension() { throw new AssertionError(); }
    }
}

package gwopatch.infiniteammo;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Compile-time stub of GWO Infinite Ammo's ping packet. */
public final class PingPacket implements CustomPacketPayload {
    public static final Type<PingPacket> TYPE = null;

    public static PingPacket from(PingBoard.Change change) { throw new AssertionError(); }

    @Override
    public Type<PingPacket> type() { throw new AssertionError(); }
}

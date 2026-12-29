package end2120.gwopvp.bot;

import io.netty.channel.embedded.EmbeddedChannel;
import javax.annotation.Nullable;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

/**
 * Connection of a bot: never sends or receives anything. An embedded netty channel (as vanilla's game test
 * mock players use) gives it a channel and address, so code that inspects the connection keeps working.
 */
final class BotConnection extends Connection {
    BotConnection() {
        super(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(this);
    }

    @Override
    public void send(Packet<?> packet, @Nullable PacketSendListener listener, boolean flush) {}

    @Override
    public boolean isConnected() { return true; }

    @Override
    public void setReadOnly() {}

    @Override
    public void handleDisconnection() {}

    @Override
    public void disconnect(Component message) {}

    @Override
    public void disconnect(DisconnectionDetails details) {}

    @Override
    public void tick() {}
}

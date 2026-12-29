package end2120.gwopvp.bot;

import javax.annotation.Nullable;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/**
 * Packet listener of a bot. Everything sent to the bot is dropped here, before NeoForge checks the payload
 * channels (a bot has none, so mod packets would otherwise throw). Being kicked removes the bot.
 */
final class BotListener extends ServerGamePacketListenerImpl {
    BotListener(MinecraftServer server, BotConnection connection, ServerPlayer player, CommonListenerCookie cookie) {
        super(server, connection, player, cookie);
    }

    @Override
    public void send(Packet<?> packet) {}

    @Override
    public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}

    @Override
    public void disconnect(Component message) {
        Bots.requestRemove(player.getUUID());
    }

    @Override
    public void disconnect(DisconnectionDetails details) {
        Bots.requestRemove(player.getUUID());
    }

    @Override
    public void tick() {}
}

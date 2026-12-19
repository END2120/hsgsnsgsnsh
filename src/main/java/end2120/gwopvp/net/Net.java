package end2120.gwopvp.net;

import end2120.gwopvp.GwoPvp;
import io.netty.buffer.ByteBuf;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * All traffic uses two payload types, each a "kind" string plus an NBT body.
 * The client side handler is installed by the client entry point so that a dedicated
 * server never loads client classes.
 */
public final class Net {
    private Net() {}

    public record ToClient(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<ToClient> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "to_client"));
        public static final StreamCodec<ByteBuf, ToClient> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ToClient::kind, ByteBufCodecs.COMPOUND_TAG, ToClient::data, ToClient::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ToServer(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<ToServer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "to_server"));
        public static final StreamCodec<ByteBuf, ToServer> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ToServer::kind, ByteBufCodecs.COMPOUND_TAG, ToServer::data, ToServer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Set by the client entry point. */
    public static volatile BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    public static void register(RegisterPayloadHandlersEvent e) {
        // optional: clients with this mod can still join servers without it (and the other way round)
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(ToClient.TYPE, ToClient.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientHandler.accept(p.kind(), p.data())));
        r.playToServer(ToServer.TYPE, ToServer.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) ServerNet.handle(sp, p.kind(), p.data());
        }));
    }

    public static void send(ServerPlayer player, String kind, CompoundTag data) {
        if (player.connection == null || !player.connection.hasChannel(ToClient.TYPE)) return;
        PacketDistributor.sendToPlayer(player, new ToClient(kind, data));
    }

    public static void sendAll(MinecraftServer server, String kind, CompoundTag data) {
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) send(sp, kind, data);
    }

    /** Tells clients whether PvP features are on in this world. */
    public static void syncEnabled(ServerPlayer sp) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("enabled", end2120.gwopvp.ArenaData.enabled(sp.server));
        send(sp, "pvp", t);
    }

    public static void syncEnabled(MinecraftServer server) {
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) syncEnabled(sp);
    }

    public static void toServer(String kind, CompoundTag data) {
        PacketDistributor.sendToServer(new ToServer(kind, data));
    }
}

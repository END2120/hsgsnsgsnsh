package end2120.gwopvp.mixin;

import end2120.gwopvp.game.Game;
import gwopatch.infiniteammo.PingBoard;
import gwopatch.infiniteammo.PingPacket;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** During a match, GWO Infinite Ammo pings are only sent to the pinger's own team. */
@Mixin(targets = "gwopatch.infiniteammo.PingServer", remap = false)
public abstract class PingServerMixin {
    /** New / moved / removed pings. */
    @Inject(method = "broadcast", at = @At("HEAD"), cancellable = true)
    private static void gwopvp$teamOnly(MinecraftServer server, PingBoard.Change change, CallbackInfo ci) {
        if (!Game.active()) return;
        ci.cancel();
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, change.pin().dimension()));
        if (level == null) return;
        PingPacket packet = PingPacket.from(change);
        for (ServerPlayer sp : level.players()) {
            if (sp.connection.hasChannel(PingPacket.TYPE) && Game.pingVisible(change.pin().owner(), sp)) {
                PacketDistributor.sendToPlayer(sp, packet);
            }
        }
    }

    /** Existing pings re-sent to a player who changed dimension. */
    @Inject(method = "lambda$tick$8", at = @At("HEAD"), cancellable = true)
    private static void gwopvp$teamOnlySnapshot(ServerPlayer sp, PingBoard.Change change, CallbackInfo ci) {
        if (Game.active() && !Game.pingVisible(change.pin().owner(), sp)) ci.cancel();
    }
}

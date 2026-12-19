package end2120.gwopvp.mixin;

import end2120.gwopvp.game.Game;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** While PvP is on (in or out of a match), attachments can be fitted without owning them (server side). */
@Mixin(targets = "com.sgr792.gwo.modular.RefitInventoryTransaction", remap = false)
public abstract class RefitInventoryTransactionMixin {
    @Redirect(method = "apply", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isCreative()Z"))
    private static boolean gwopvp$freeAttachments(ServerPlayer player) {
        return player.isCreative() || Game.participant(player) || end2120.gwopvp.ArenaData.enabled(player.server);
    }
}

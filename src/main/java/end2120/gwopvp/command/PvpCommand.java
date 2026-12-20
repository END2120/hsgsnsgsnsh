package end2120.gwopvp.command;

import com.mojang.brigadier.CommandDispatcher;
import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.game.Game;
import end2120.gwopvp.net.ServerNet;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** /gwopvp setting | start | stop | teamset (admins only). */
public final class PvpCommand {
    private PvpCommand() {}

    private static boolean admin(CommandSourceStack src) {
        if (src.hasPermission(2)) return true;
        return src.getEntity() instanceof ServerPlayer sp && GwoPvp.isAdmin(sp);
    }

    private static int toggle(CommandSourceStack src, boolean on) {
        end2120.gwopvp.ArenaData data = end2120.gwopvp.ArenaData.get(src.getServer());
        boolean was = data.settings.enabled;
        data.settings.enabled = on;
        data.setDirty();
        if (was != on) ServerNet.applyEnabled(src.getServer(), on);
        src.sendSuccess(() -> Component.translatable(on ? "gwopvp.msg.enabled" : "gwopvp.msg.now_disabled"), true);
        return 1;
    }

    private static int lobby(CommandSourceStack src, boolean on) {
        end2120.gwopvp.ArenaData data = end2120.gwopvp.ArenaData.get(src.getServer());
        boolean was = data.settings.lobby;
        data.settings.lobby = on;
        data.setDirty();
        if (on && !was && data.settings.enabled) {
            end2120.gwopvp.game.Lobby.onEnabled(src.getServer(), src.getEntity() instanceof ServerPlayer sp ? sp : null);
        }
        src.sendSuccess(() -> Component.translatable(on ? "gwopvp.msg.lobby_on" : "gwopvp.msg.lobby_off"), true);
        return 1;
    }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("gwopvp")
                .requires(PvpCommand::admin)
                .then(Commands.literal("setting").executes(c -> {
                    ServerNet.openSettings(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("start").executes(c -> {
                    Component msg = Game.start(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> msg, true);
                    return Game.active() ? 1 : 0;
                }))
                .then(Commands.literal("stop").executes(c -> {
                    Component msg = Game.stop();
                    c.getSource().sendSuccess(() -> msg, true);
                    return 1;
                }))
                .then(Commands.literal("on").executes(c -> toggle(c.getSource(), true)))
                .then(Commands.literal("off").executes(c -> toggle(c.getSource(), false)))
                .then(Commands.literal("lobby")
                        .then(Commands.literal("on").executes(c -> lobby(c.getSource(), true)))
                        .then(Commands.literal("off").executes(c -> lobby(c.getSource(), false))))
                .then(Commands.literal("teamset").executes(c -> {
                    ServerNet.openTeamSet(c.getSource().getPlayerOrException());
                    return 1;
                })));
    }
}

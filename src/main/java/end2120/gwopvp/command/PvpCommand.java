package end2120.gwopvp.command;

import com.mojang.brigadier.CommandDispatcher;
import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.game.Game;
import end2120.gwopvp.net.ServerNet;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** /gwopvp setting | start | stop | on | off | lobby | bot | teamset (admins only). */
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
        end2120.gwopvp.bot.Bots.sync(src.getServer());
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

    // ------------------------------------------------------------ bots
    /** Team letter (a / b) to index, -1 for both. */
    private static int team(String s) {
        return switch (s.toLowerCase(java.util.Locale.ROOT)) {
            case "a", "1" -> 0;
            case "b", "2" -> 1;
            default -> -1;
        };
    }

    private static int botAdd(CommandSourceStack src, String teamArg, int count, String diffArg) {
        end2120.gwopvp.ArenaData data = end2120.gwopvp.ArenaData.get(src.getServer());
        PvpSettingsAccess s = new PvpSettingsAccess(data.settings);
        int t = team(teamArg);
        if (t < 0) {
            // both teams: fill the smaller one first
            for (int i = 0; i < count; i++) {
                int pick = s.count(0) <= s.count(1) ? 0 : 1;
                if (s.count(pick) >= end2120.gwopvp.bot.Bots.MAX_PER_TEAM) pick = 1 - pick;
                s.set(pick, s.count(pick) + 1);
            }
        } else {
            s.set(t, s.count(t) + count);
        }
        if (diffArg != null) {
            end2120.gwopvp.bot.BotDifficulty d = end2120.gwopvp.bot.BotDifficulty.parse(diffArg);
            if (d == null) {
                src.sendFailure(Component.translatable("gwopvp.msg.bot_bad_difficulty"));
                return 0;
            }
            if (t != 1) data.settings.botDifficultyA = d.ordinal();
            if (t != 0) data.settings.botDifficultyB = d.ordinal();
        }
        return applyBots(src, data);
    }

    private static int botRemove(CommandSourceStack src, String teamArg, int count) {
        end2120.gwopvp.ArenaData data = end2120.gwopvp.ArenaData.get(src.getServer());
        PvpSettingsAccess s = new PvpSettingsAccess(data.settings);
        int t = team(teamArg);
        for (int team = 0; team < 2; team++) {
            if (t >= 0 && team != t) continue;
            s.set(team, count < 0 ? 0 : s.count(team) - count);
        }
        return applyBots(src, data);
    }

    private static int botDifficulty(CommandSourceStack src, String teamArg, String diffArg) {
        end2120.gwopvp.bot.BotDifficulty d = end2120.gwopvp.bot.BotDifficulty.parse(diffArg);
        if (d == null) {
            src.sendFailure(Component.translatable("gwopvp.msg.bot_bad_difficulty"));
            return 0;
        }
        end2120.gwopvp.ArenaData data = end2120.gwopvp.ArenaData.get(src.getServer());
        int t = team(teamArg);
        if (t != 1) data.settings.botDifficultyA = d.ordinal();
        if (t != 0) data.settings.botDifficultyB = d.ordinal();
        return applyBots(src, data);
    }

    private static int applyBots(CommandSourceStack src, end2120.gwopvp.ArenaData data) {
        data.settings.clamp();
        data.setDirty();
        end2120.gwopvp.bot.Bots.sync(src.getServer());
        var st = data.settings;
        Component da = Component.translatable(end2120.gwopvp.bot.BotDifficulty.byOrdinal(st.botDifficultyA).key());
        Component db = Component.translatable(end2120.gwopvp.bot.BotDifficulty.byOrdinal(st.botDifficultyB).key());
        src.sendSuccess(() -> Component.translatable("gwopvp.msg.bots", st.teamA, st.botsA, da, st.teamB, st.botsB, db), true);
        if (!st.enabled) src.sendSuccess(() -> Component.translatable("gwopvp.msg.bots_need_pvp"), false);
        return 1;
    }

    /** Small helper to read / write the per-team bot counts. */
    private record PvpSettingsAccess(end2120.gwopvp.PvpSettings s) {
        int count(int team) { return team == 0 ? s.botsA : s.botsB; }

        void set(int team, int v) {
            v = Math.max(0, Math.min(end2120.gwopvp.bot.Bots.MAX_PER_TEAM, v));
            if (team == 0) s.botsA = v;
            else s.botsB = v;
        }
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> botCommand() {
        var teamArg = com.mojang.brigadier.arguments.StringArgumentType.word();
        var countArg = com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 12);
        var diff = com.mojang.brigadier.arguments.StringArgumentType.word();
        com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> teams =
                (c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("a", "b", "both"), b);
        com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> diffs =
                (c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.Arrays.stream(end2120.gwopvp.bot.BotDifficulty.values())
                        .map(v -> v.name().toLowerCase(java.util.Locale.ROOT)).toList(), b);
        return Commands.literal("bot")
                .then(Commands.literal("add")
                        .then(Commands.argument("team", teamArg).suggests(teams)
                                .executes(c -> botAdd(c.getSource(), sa(c, "team"), 1, null))
                                .then(Commands.argument("count", countArg)
                                        .executes(c -> botAdd(c.getSource(), sa(c, "team"), ia(c, "count"), null))
                                        .then(Commands.argument("difficulty", diff).suggests(diffs)
                                                .executes(c -> botAdd(c.getSource(), sa(c, "team"), ia(c, "count"), sa(c, "difficulty")))))))
                .then(Commands.literal("remove")
                        .then(Commands.literal("all").executes(c -> botRemove(c.getSource(), "both", -1)))
                        .then(Commands.argument("team", teamArg).suggests(teams)
                                .executes(c -> botRemove(c.getSource(), sa(c, "team"), 1))
                                .then(Commands.argument("count", countArg)
                                        .executes(c -> botRemove(c.getSource(), sa(c, "team"), ia(c, "count"))))))
                .then(Commands.literal("difficulty")
                        .then(Commands.argument("team", teamArg).suggests(teams)
                                .then(Commands.argument("difficulty", diff).suggests(diffs)
                                        .executes(c -> botDifficulty(c.getSource(), sa(c, "team"), sa(c, "difficulty"))))))
                .then(Commands.literal("list").executes(c -> {
                    var names = end2120.gwopvp.bot.Bots.names();
                    c.getSource().sendSuccess(() -> Component.literal(names.isEmpty() ? "-" : String.join(", ", names)), false);
                    return names.size();
                }));
    }

    private static String sa(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, String n) {
        return com.mojang.brigadier.arguments.StringArgumentType.getString(c, n);
    }

    private static int ia(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, String n) {
        return com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, n);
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
                .then(botCommand())
                .then(Commands.literal("teamset").executes(c -> {
                    ServerNet.openTeamSet(c.getSource().getPlayerOrException());
                    return 1;
                })));
    }
}

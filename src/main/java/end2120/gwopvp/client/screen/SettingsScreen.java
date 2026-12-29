package end2120.gwopvp.client.screen;

import end2120.gwopvp.Mode;
import end2120.gwopvp.PerkLimit;
import end2120.gwopvp.PvpSettings;
import end2120.gwopvp.TeamMode;
import end2120.gwopvp.net.Net;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.CommonComponents;

/** /gwopvp setting: all match settings. Items that do not apply to the chosen mode are greyed out. */
public final class SettingsScreen extends Screen {
    private final PvpSettings s;
    final List<String[]> weapons = new ArrayList<>(); // id, name
    final List<String[]> perks = new ArrayList<>();   // id, translation key
    private RowList list;
    private final List<NumberControl> numbers = new ArrayList<>();
    private Button enabledButton, lobbyButton, modeButton, teamModeButton, perkLimitButton, boostButton, healButton, botDiffA, botDiffB;
    /** False while init() builds the rows: sliders write their value back as soon as they are created. */
    private boolean built;
    private EditBox teamA, teamB;

    public SettingsScreen(CompoundTag t) {
        super(Component.translatable("gwopvp.settings.title"));
        this.s = PvpSettings.load(t.getCompound("settings"));
        ListTag w = t.getList("weapons", Tag.TAG_COMPOUND);
        for (int i = 0; i < w.size(); i++) weapons.add(new String[]{w.getCompound(i).getString("id"), w.getCompound(i).getString("name")});
        ListTag p = t.getList("perks", Tag.TAG_COMPOUND);
        for (int i = 0; i < p.size(); i++) perks.add(new String[]{p.getCompound(i).getString("id"), p.getCompound(i).getString("key")});
    }

    private static final int[] ONE = {150};
    private static final int[] TWO = {104, 42};

    @Override
    protected void init() {
        built = false;
        numbers.clear();
        int rowW = Math.min(width - 20, 340);
        list = new RowList(minecraft, width, height - 64, 28, 24, rowW);

        enabledButton = Button.builder(Component.empty(), b -> {
            s.enabled = !s.enabled;
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.enabled"), null, ONE, enabledButton);

        lobbyButton = Button.builder(Component.empty(), b -> {
            s.lobby = !s.lobby;
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.lobby"), () -> s.enabled, ONE, lobbyButton);

        modeButton = Button.builder(Component.empty(), b -> {
            s.mode = Mode.byOrdinal(s.mode.ordinal() + 1);
            s.clamp();
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.mode"), null, ONE, modeButton);

        number("gwopvp.settings.time", null, () -> s.mode.minTime, () -> s.mode.maxTime, 20,
                () -> s.timeLimit, v -> s.timeLimit = v, SettingsScreen::time);
        number("gwopvp.settings.players", null, () -> 0, () -> s.mode.maxPlayers, 1,
                () -> s.players, v -> s.players = v, this::players);

        teamModeButton = Button.builder(Component.empty(), b -> {
            s.teamMode = TeamMode.byOrdinal(s.teamMode.ordinal() + 1);
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.team_mode"), () -> s.mode.teams, ONE, teamModeButton);

        number("gwopvp.settings.kill_target", () -> s.mode == Mode.DEATHMATCH, () -> 5, () -> 100, 5,
                () -> s.killTarget, v -> s.killTarget = v, String::valueOf);
        number("gwopvp.settings.rounds", () -> s.mode.rounds(), () -> s.mode.rounds() ? s.mode.minRounds : 1,
                () -> s.mode.rounds() ? s.mode.maxRounds : 12, 1, () -> s.rounds, v -> s.rounds = v, String::valueOf);

        Button banW = Button.builder(Component.translatable("gwopvp.settings.edit"), b ->
                minecraft.setScreen(new BanScreen(this, Component.translatable("gwopvp.settings.ban_weapons"), weapons, s.bannedWeapons, false))).build();
        list.add(Component.translatable("gwopvp.settings.ban_weapons"), null, ONE, banW);
        Button banP = Button.builder(Component.translatable("gwopvp.settings.edit"), b ->
                minecraft.setScreen(new BanScreen(this, Component.translatable("gwopvp.settings.ban_perks"), perks, s.bannedPerks, true))).build();
        banP.active = !perks.isEmpty();
        list.add(Component.translatable("gwopvp.settings.ban_perks"), () -> !perks.isEmpty(), ONE, banP);

        perkLimitButton = Button.builder(Component.empty(), b -> {
            s.perkLimit = PerkLimit.byOrdinal(s.perkLimit.ordinal() + 1);
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.perk_limit"), () -> !perks.isEmpty(), ONE, perkLimitButton);

        number("gwopvp.settings.initial_plates", null, () -> 0, () -> 3, 1, () -> s.initialPlates, v -> s.initialPlates = v, String::valueOf);
        number("gwopvp.settings.plates_given", null, () -> 0, () -> 10, 1, () -> s.platesGiven, v -> s.platesGiven = v, String::valueOf);
        number("gwopvp.settings.weapon_count", null, () -> 1, () -> 3, 1, () -> s.weaponCount, v -> s.weaponCount = v, String::valueOf);

        boostButton = Button.builder(Component.empty(), b -> {
            s.pointBoost = !s.pointBoost;
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.point_boost"), () -> s.mode == Mode.DEATHMATCH, ONE, boostButton);

        teamA = new EditBox(font, 0, 0, 150, 20, Component.translatable("gwopvp.settings.team_a"));
        teamA.setMaxLength(24);
        teamA.setValue(s.teamA);
        teamA.setResponder(v -> s.teamA = v);
        list.add(Component.translatable("gwopvp.settings.team_a"), () -> s.mode.teams, ONE, teamA);
        teamB = new EditBox(font, 0, 0, 150, 20, Component.translatable("gwopvp.settings.team_b"));
        teamB.setMaxLength(24);
        teamB.setValue(s.teamB);
        teamB.setResponder(v -> s.teamB = v);
        list.add(Component.translatable("gwopvp.settings.team_b"), () -> s.mode.teams, ONE, teamB);

        healButton = Button.builder(Component.empty(), b -> {
            s.autoHeal = !s.autoHeal;
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.auto_heal"), () -> s.mode != Mode.GUN_FIGHT, ONE, healButton);

        // bots: count and difficulty for each team (free for all: both groups play, everyone against everyone)
        number2(Component.translatable("gwopvp.settings.bots", s.teamA), () -> s.enabled, () -> 0, () -> 6, 1,
                () -> s.botsA, v -> s.botsA = v, String::valueOf);
        botDiffA = Button.builder(Component.empty(), b -> {
            s.botDifficultyA = (s.botDifficultyA + 1) % 4;
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.bot_difficulty", s.teamA), () -> s.enabled && s.botsA > 0, ONE, botDiffA);
        number2(Component.translatable("gwopvp.settings.bots", s.teamB), () -> s.enabled, () -> 0, () -> 6, 1,
                () -> s.botsB, v -> s.botsB = v, String::valueOf);
        botDiffB = Button.builder(Component.empty(), b -> {
            s.botDifficultyB = (s.botDifficultyB + 1) % 4;
            refresh();
        }).build();
        list.add(Component.translatable("gwopvp.settings.bot_difficulty", s.teamB), () -> s.enabled && s.botsB > 0, ONE, botDiffB);

        addRenderableWidget(list);
        int bw = 120;
        addRenderableWidget(Button.builder(Component.translatable("gwopvp.settings.save"), b -> save())
                .bounds(width / 2 - bw - 4, height - 30, bw, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(width / 2 + 4, height - 30, bw, 20).build());
        built = true;
        refresh();
    }

    private void number(String key, BooleanSupplier enabled, java.util.function.IntSupplier min, java.util.function.IntSupplier max,
                        int step, java.util.function.IntSupplier get, java.util.function.IntConsumer set,
                        java.util.function.IntFunction<String> fmt) {
        NumberControl n = new NumberControl(min, max, step, get, set, fmt);
        numbers.add(n);
        list.add(Component.translatable(key), enabled, TWO, n.slider, n.box);
    }

    private void number2(Component label, BooleanSupplier enabled, java.util.function.IntSupplier min, java.util.function.IntSupplier max,
                         int step, java.util.function.IntSupplier get, java.util.function.IntConsumer set,
                         java.util.function.IntFunction<String> fmt) {
        NumberControl n = new NumberControl(min, max, step, get, v -> {
            set.accept(v);
            if (built) refreshBots();
        }, fmt);
        numbers.add(n);
        list.add(label, enabled, TWO, n.slider, n.box);
    }

    private void refreshBots() {
        if (botDiffA == null || botDiffB == null) return;
        botDiffA.setMessage(Component.translatable(end2120.gwopvp.bot.BotDifficulty.byOrdinal(s.botDifficultyA).key()));
        botDiffB.setMessage(Component.translatable(end2120.gwopvp.bot.BotDifficulty.byOrdinal(s.botDifficultyB).key()));
        list.refresh();
    }

    private static String time(int sec) {
        return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
    }

    private String players(int v) {
        if (v <= 0) return Component.translatable("gwopvp.settings.auto").getString();
        if (s.mode == Mode.GUN_FIGHT) return v + "V" + v;
        if (s.mode == Mode.FREE_FOR_ALL) return Component.translatable("gwopvp.settings.players_total", v).getString();
        return Component.translatable("gwopvp.settings.players_team", v).getString();
    }

    private void refresh() {
        s.clamp();
        enabledButton.setMessage(onOff(s.enabled));
        lobbyButton.setMessage(onOff(s.lobby));
        modeButton.setMessage(Component.translatable(s.mode.key()));
        teamModeButton.setMessage(Component.translatable(s.mode.teams ? s.teamMode.key() : "gwopvp.settings.na"));
        perkLimitButton.setMessage(Component.translatable(s.perkLimit.key()));
        boostButton.setMessage(onOff(s.pointBoost));
        healButton.setMessage(onOff(s.autoHeal && s.mode != Mode.GUN_FIGHT));
        if (botDiffA != null) botDiffA.setMessage(Component.translatable(end2120.gwopvp.bot.BotDifficulty.byOrdinal(s.botDifficultyA).key()));
        if (botDiffB != null) botDiffB.setMessage(Component.translatable(end2120.gwopvp.bot.BotDifficulty.byOrdinal(s.botDifficultyB).key()));
        for (NumberControl n : numbers) n.sync();
        list.refresh();
    }

    private static Component onOff(boolean v) {
        return v ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
    }

    private void save() {
        s.clamp();
        Net.toServer("settings_save", s.save());
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("gwopvp.settings.hint"), width / 2, height - 44, 0xA0A0A0);
    }

    /** Toggle list used for weapon and perk bans. */
    public static final class BanScreen extends Screen {
        private final Screen parent;
        private final List<String[]> entries;
        private final java.util.Set<String> banned;
        private final boolean translate;

        BanScreen(Screen parent, Component title, List<String[]> entries, java.util.Set<String> banned, boolean translate) {
            super(title);
            this.parent = parent;
            this.entries = entries;
            this.banned = banned;
            this.translate = translate;
        }

        @Override
        protected void init() {
            RowList l = new RowList(minecraft, width, height - 64, 28, 24, Math.min(width - 20, 320));
            for (String[] e : entries) {
                String id = e[0];
                Button b = Button.builder(Component.empty(), btn -> {
                    if (!banned.remove(id)) banned.add(id);
                    btn.setMessage(label(id));
                }).build();
                b.setMessage(label(id));
                Component name = translate ? Component.translatable(e[1]) : Component.literal(e[1]);
                l.add(name, null, new int[]{90}, b);
            }
            addRenderableWidget(l);
            int bw = 100;
            addRenderableWidget(Button.builder(Component.translatable("gwopvp.ban.all_on"), b -> {
                for (String[] e : entries) banned.remove(e[0]);
                rebuildWidgets();
            }).bounds(width / 2 - bw * 3 / 2 - 6, height - 30, bw, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("gwopvp.ban.all_off"), b -> {
                for (String[] e : entries) banned.add(e[0]);
                rebuildWidgets();
            }).bounds(width / 2 - bw / 2, height - 30, bw, 20).build());
            addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                    .bounds(width / 2 + bw / 2 + 6, height - 30, bw, 20).build());
        }

        private Component label(String id) {
            return banned.contains(id)
                    ? Component.translatable("gwopvp.ban.banned").withStyle(net.minecraft.ChatFormatting.RED)
                    : Component.translatable("gwopvp.ban.allowed").withStyle(net.minecraft.ChatFormatting.GREEN);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            super.render(g, mouseX, mouseY, partialTick);
            g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        }

        @Override
        public void onClose() {
            minecraft.setScreen(parent);
        }
    }

    static List<AbstractWidget> none() { return new ArrayList<>(); }
}

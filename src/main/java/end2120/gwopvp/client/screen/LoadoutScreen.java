package end2120.gwopvp.client.screen;

import com.sgr792.gwo.api.GwoApi;
import end2120.gwopvp.net.Net;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Loadout: pick up to N weapons and up to N perks. Perks are equipped automatically when you spawn. */
public final class LoadoutScreen extends Screen {
    private final List<String[]> weapons = new ArrayList<>(); // id, name, melee
    private final List<String[]> perks = new ArrayList<>();   // id, key
    private final List<String> chosenWeapons = new ArrayList<>();
    private final List<String> chosenPerks = new ArrayList<>();
    private final int maxWeapons, maxPerks;
    private final boolean lobby;
    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    public LoadoutScreen(CompoundTag t) {
        super(Component.translatable(t.getBoolean("lobby") ? "gwopvp.loadout.lobby_title" : "gwopvp.loadout.title"));
        ListTag w = t.getList("weapons", Tag.TAG_COMPOUND);
        for (int i = 0; i < w.size(); i++) {
            CompoundTag e = w.getCompound(i);
            weapons.add(new String[]{e.getString("id"), e.getString("name"), String.valueOf(e.getBoolean("melee"))});
        }
        ListTag p = t.getList("perks", Tag.TAG_COMPOUND);
        for (int i = 0; i < p.size(); i++) perks.add(new String[]{p.getCompound(i).getString("id"), p.getCompound(i).getString("key")});
        lobby = t.getBoolean("lobby");
        maxWeapons = t.getInt("maxWeapons");
        maxPerks = t.getInt("maxPerks");
        ListTag cw = t.getList("current", Tag.TAG_STRING);
        for (int i = 0; i < cw.size(); i++) if (has(weapons, cw.getString(i)) && chosenWeapons.size() < maxWeapons) chosenWeapons.add(cw.getString(i));
        ListTag cp = t.getList("currentPerks", Tag.TAG_STRING);
        for (int i = 0; i < cp.size(); i++) if (has(perks, cp.getString(i)) && chosenPerks.size() < maxPerks) chosenPerks.add(cp.getString(i));
    }

    private static boolean has(List<String[]> l, String id) {
        for (String[] e : l) if (e[0].equals(id)) return true;
        return false;
    }

    private static ItemStack icon(String id) {
        return ICONS.computeIfAbsent(id, k -> {
            try {
                ResourceLocation rl = ResourceLocation.tryParse(k);
                ItemStack s = rl == null ? ItemStack.EMPTY : GwoApi.createWeapon(rl);
                return s == null ? ItemStack.EMPTY : s;
            } catch (Throwable t) {
                return ItemStack.EMPTY;
            }
        });
    }

    @Override
    protected void init() {
        boolean twoCols = maxPerks > 0 && !perks.isEmpty();
        int half = twoCols ? width / 2 : width;
        int listH = height - 70;
        RowList wl = new RowList(minecraft, half, listH, 34, 22, Math.min(half - 16, 300));
        wl.setX(0);
        for (String[] e : weapons) {
            String id = e[0];
            Button b = Button.builder(Component.empty(), btn -> {
                if (chosenWeapons.contains(id)) chosenWeapons.remove(id);
                else if (chosenWeapons.size() < maxWeapons) chosenWeapons.add(id);
                else {
                    chosenWeapons.remove(0);
                    chosenWeapons.add(id);
                }
            }).build();
            RowList.Row row = wl.add(Component.literal(e[1]), null, new int[]{54}, b);
            row.icon = icon(id);
            row.onRefresh = () -> b.setMessage(weaponLabel(id));
            b.setMessage(weaponLabel(id));
        }
        addRenderableWidget(wl);
        if (twoCols) {
            RowList pl = new RowList(minecraft, width - half, listH, 34, 22, Math.min(width - half - 16, 260));
            pl.setX(half);
            for (String[] e : perks) {
                String id = e[0];
                Button b = Button.builder(Component.empty(), btn -> {
                    if (chosenPerks.contains(id)) chosenPerks.remove(id);
                    else if (chosenPerks.size() < maxPerks) chosenPerks.add(id);
                    else {
                        chosenPerks.remove(0);
                        chosenPerks.add(id);
                    }
                }).build();
                RowList.Row row = pl.add(Component.translatable(e[1]), null, new int[]{54}, b);
                row.onRefresh = () -> b.setMessage(perkLabel(id));
                b.setMessage(perkLabel(id));
            }
            addRenderableWidget(pl);
        }
        int bw = 120;
        addRenderableWidget(Button.builder(Component.translatable(lobby ? "gwopvp.loadout.lobby_save" : "gwopvp.loadout.save"), b -> save())
                .bounds(width / 2 - bw - 4, height - 28, bw, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(width / 2 + 4, height - 28, bw, 20).build());
    }

    private Component weaponLabel(String id) {
        int i = chosenWeapons.indexOf(id);
        return i < 0 ? Component.literal("-") : Component.literal("#" + (i + 1)).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
    }

    private Component perkLabel(String id) {
        int i = chosenPerks.indexOf(id);
        return i < 0 ? Component.literal("-") : Component.literal("P" + (i + 1)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
    }

    @Override
    public void tick() {
        super.tick();
        for (var c : children()) if (c instanceof RowList l) l.refresh();
    }

    private void save() {
        CompoundTag t = new CompoundTag();
        ListTag w = new ListTag();
        for (String s : chosenWeapons) w.add(StringTag.valueOf(s));
        ListTag p = new ListTag();
        for (String s : chosenPerks) p.add(StringTag.valueOf(s));
        t.put("weapons", w);
        t.put("perks", p);
        Net.toServer("loadout_save", t);
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        boolean twoCols = maxPerks > 0 && !perks.isEmpty();
        int half = twoCols ? width / 2 : width;
        g.drawCenteredString(font, Component.translatable("gwopvp.loadout.weapons", chosenWeapons.size(), maxWeapons), half / 2, 22, 0x4FE3F0);
        if (twoCols) {
            g.drawCenteredString(font, Component.translatable("gwopvp.loadout.perks", chosenPerks.size(), maxPerks), half + (width - half) / 2, 22, 0xFFD84A);
        }
        if (lobby) {
            g.drawCenteredString(font, Component.translatable("gwopvp.loadout.lobby_hint"), width / 2, height - 40, 0xFFD84A);
        } else if (maxPerks <= 0) {
            g.drawCenteredString(font, Component.translatable("gwopvp.loadout.no_perks"), width / 2, height - 40, 0xA0A0A0);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

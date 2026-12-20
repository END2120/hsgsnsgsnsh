package end2120.gwopvp.client.screen;

import com.sgr792.gwo.api.GwoApi;
import end2120.gwopvp.client.Draw;
import end2120.gwopvp.net.Net;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Loadout screen in the style of modern CoD: tabs (weapons / perks), category chips, a grid of weapon cards,
 * and a panel with the chosen slots and the stats of the focused weapon. Weapon names are always English.
 */
public final class LoadoutScreen extends Screen {
    private static final int CYAN = 0xFF4FE3F0, WHITE = 0xFFFFFFFF, GREY = 0xFF9AA7B2, DARK = 0xFF0B1116;
    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    private record Weapon(String id, String name, String category, int sort, float damage, float rpm, float range, float mag) {}

    private record Perk(String id, String key, String item) {}

    private final List<Weapon> weapons = new ArrayList<>();
    private final List<Perk> perks = new ArrayList<>();
    private final List<String> chosenWeapons = new ArrayList<>();
    private final List<String> chosenPerks = new ArrayList<>();
    private final int maxWeapons, maxPerks;
    private final boolean lobby;
    private float maxDamage = 1, maxRpm = 1, maxRange = 1, maxMag = 1;

    private boolean perkTab;
    private String category = ""; // "" = all
    private float scroll;
    private Weapon focus;

    // layout (computed in init)
    private int gx0, gy0, gx1, gy1, cols, cardW, cardH, gap = 6;
    private boolean side;
    private int px0, px1;
    private final List<int[]> chipRects = new ArrayList<>();
    private final List<String> chipCats = new ArrayList<>();
    private int[] tabW, tabP, btnEquip, btnBack;
    private final List<int[]> slotRects = new ArrayList<>();
    private final List<String> slotIds = new ArrayList<>();

    // touch / drag scrolling
    private boolean pressInGrid, dragged;
    private double pressY, pressScroll;

    public LoadoutScreen(CompoundTag t) {
        super(Component.translatable(t.getBoolean("lobby") ? "gwopvp.loadout.lobby_title" : "gwopvp.loadout.title"));
        ListTag w = t.getList("weapons", Tag.TAG_COMPOUND);
        for (int i = 0; i < w.size(); i++) {
            CompoundTag e = w.getCompound(i);
            weapons.add(new Weapon(e.getString("id"), e.getString("name"), e.getString("category"), e.getInt("sort"),
                    e.getFloat("damage"), e.getFloat("rpm"), e.getFloat("range"), e.getFloat("mag")));
        }
        weapons.sort((a, b) -> {
            int c = catOrder(a.category()) - catOrder(b.category());
            if (c != 0) return c;
            c = Integer.compare(a.sort(), b.sort());
            return c != 0 ? c : a.name().compareToIgnoreCase(b.name());
        });
        for (Weapon x : weapons) {
            maxDamage = Math.max(maxDamage, x.damage());
            maxRpm = Math.max(maxRpm, x.rpm());
            maxRange = Math.max(maxRange, x.range());
            maxMag = Math.max(maxMag, x.mag());
        }
        ListTag p = t.getList("perks", Tag.TAG_COMPOUND);
        for (int i = 0; i < p.size(); i++) {
            CompoundTag e = p.getCompound(i);
            perks.add(new Perk(e.getString("id"), e.getString("key"), e.getString("item")));
        }
        lobby = t.getBoolean("lobby");
        maxWeapons = t.getInt("maxWeapons");
        maxPerks = t.getInt("maxPerks");
        ListTag cw = t.getList("current", Tag.TAG_STRING);
        for (int i = 0; i < cw.size(); i++) if (weapon(cw.getString(i)) != null && chosenWeapons.size() < maxWeapons) chosenWeapons.add(cw.getString(i));
        ListTag cp = t.getList("currentPerks", Tag.TAG_STRING);
        for (int i = 0; i < cp.size(); i++) if (perk(cp.getString(i)) != null && chosenPerks.size() < maxPerks) chosenPerks.add(cp.getString(i));
        if (!chosenWeapons.isEmpty()) focus = weapon(chosenWeapons.get(0));
        else if (!weapons.isEmpty()) focus = weapons.get(0);
    }

    private static final String[] CAT_ORDER = {"assault_rifle", "battle_rifle", "submachine_gun", "shotgun", "light_machine_gun",
            "marksman_rifle", "sniper_rifle", "pistol", "launcher", "melee"};

    private static int catOrder(String c) {
        for (int i = 0; i < CAT_ORDER.length; i++) if (CAT_ORDER[i].equals(c)) return i;
        return CAT_ORDER.length;
    }

    private static String catLabel(String c) {
        return c == null || c.isEmpty() ? "OTHER" : c.replace('_', ' ').toUpperCase(Locale.ROOT);
    }

    private Weapon weapon(String id) {
        for (Weapon w : weapons) if (w.id().equals(id)) return w;
        return null;
    }

    private Perk perk(String id) {
        for (Perk p : perks) if (p.id().equals(id)) return p;
        return null;
    }

    private static ItemStack icon(String key, boolean perkItem) {
        return ICONS.computeIfAbsent((perkItem ? "item:" : "gun:") + key, k -> {
            try {
                ResourceLocation rl = ResourceLocation.tryParse(key);
                if (rl == null) return ItemStack.EMPTY;
                ItemStack s = perkItem ? new ItemStack(BuiltInRegistries.ITEM.get(rl)) : GwoApi.createWeapon(rl);
                return s == null ? ItemStack.EMPTY : s;
            } catch (Throwable t) {
                return ItemStack.EMPTY;
            }
        });
    }

    // =====================================================================
    // layout
    // =====================================================================

    @Override
    protected void init() {
        int m = 12;
        side = width >= 400;
        px1 = width - m;
        px0 = side ? (int) (width * 0.66f) : px1;
        gx0 = m;
        gx1 = side ? px0 - 10 : width - m;
        gy0 = 74;
        gy1 = height - 34 - (side ? 0 : 16);
        int gw = gx1 - gx0;
        cols = Math.max(2, (gw + gap) / (112 + gap));
        cardW = (gw - gap * (cols - 1)) / cols;
        cardH = Math.max(46, (int) (cardW * 0.58f));
        int bw = 86;
        btnEquip = new int[]{width - m - bw, height - 26, width - m, height - 8};
        btnBack = new int[]{width - m - bw * 2 - 6, height - 26, width - m - bw - 6, height - 8};
        clampScroll();
    }

    private List<Weapon> visibleWeapons() {
        List<Weapon> out = new ArrayList<>();
        for (Weapon w : weapons) if (category.isEmpty() || category.equals(w.category())) out.add(w);
        return out;
    }

    private int itemCount() { return perkTab ? perks.size() : visibleWeapons().size(); }

    private float contentHeight() {
        int rows = (itemCount() + cols - 1) / cols;
        return rows * (cardH + gap) - gap;
    }

    private void clampScroll() {
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentHeight() - (gy1 - gy0)));
    }

    // =====================================================================
    // rendering
    // =====================================================================

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fillGradient(0, 0, width, height, 0xD00B141B, 0xE6060A0E);
        // a faint diagonal accent like the menus of the reference
        Draw.line(g, width * 0.55f, 0, width * 0.42f, height, 1f, 0x104FE3F0);
        Draw.line(g, width * 0.58f, 0, width * 0.45f, height, 1f, 0x0C4FE3F0);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        header(g, mouseX, mouseY);
        grid(g, mouseX, mouseY);
        if (side) panel(g, mouseX, mouseY);
        else summary(g);
        buttons(g, mouseX, mouseY);
    }

    private void header(GuiGraphics g, int mx, int my) {
        int x = gx0;
        Draw.text(g, Draw.hud((lobby ? Component.translatable("gwopvp.loadout.lobby_tag") : Component.translatable("gwopvp.loadout.tag"))
                .getString().toUpperCase(Locale.ROOT)), x, 8, 0.8f, CYAN, -1, false);
        Draw.text(g, Draw.title(Component.translatable(perkTab ? "gwopvp.loadout.perks_title" : "gwopvp.loadout.weapons_title")
                .getString().toUpperCase(Locale.ROOT)), x, 17, 1.5f, WHITE, -1, false);
        // tabs
        Component tw = Draw.hud(Component.translatable("gwopvp.loadout.tab_weapons", chosenWeapons.size(), maxWeapons).getString().toUpperCase(Locale.ROOT));
        Component tp = Draw.hud(Component.translatable("gwopvp.loadout.tab_perks", chosenPerks.size(), maxPerks).getString().toUpperCase(Locale.ROOT));
        int ty = 38, tx = x;
        tabW = new int[]{tx, ty - 2, tx + Draw.width(tw) + 12, ty + 12};
        tx = tabW[2] + 6;
        tabP = new int[]{tx, ty - 2, tx + Draw.width(tp) + 12, ty + 12};
        tab(g, tabW, tw, !perkTab, mx, my, true);
        tab(g, tabP, tp, perkTab, mx, my, maxPerks > 0 && !perks.isEmpty());
        g.fill(gx0, ty + 13, gx1, ty + 14, 0x30FFFFFF);
        // category chips
        chipRects.clear();
        chipCats.clear();
        if (perkTab) return;
        Set<String> cats = new LinkedHashSet<>();
        cats.add("");
        for (Weapon w : weapons) cats.add(w.category());
        int cx = gx0, cy = ty + 19;
        for (String c : cats) {
            Component label = Draw.hud(c.isEmpty() ? Component.translatable("gwopvp.loadout.all").getString().toUpperCase(Locale.ROOT) : catLabel(c));
            int w = (int) (Draw.width(label) * 0.7f) + 10;
            if (cx + w > gx1) break;
            int[] r = {cx, cy, cx + w, cy + 11};
            boolean sel = c.equals(category), hov = in(r, mx, my);
            g.fill(r[0], r[1], r[2], r[3], sel ? CYAN : (hov ? 0x60FFFFFF : 0x30FFFFFF));
            Draw.text(g, label, r[0] + 5, r[1] + 2.5f, 0.7f, sel ? DARK : 0xFFD6DEE4, -1, false);
            chipRects.add(r);
            chipCats.add(c);
            cx += w + 4;
        }
    }

    private void tab(GuiGraphics g, int[] r, Component label, boolean active, int mx, int my, boolean enabled) {
        int color = !enabled ? 0xFF4A545C : active ? WHITE : (in(r, mx, my) ? 0xFFD6DEE4 : GREY);
        Draw.text(g, label, r[0] + 6, r[1] + 3, 1f, color, -1, false);
        if (active) g.fill(r[0], r[3] - 1, r[2], r[3] + 1, CYAN);
    }

    private void grid(GuiGraphics g, int mx, int my) {
        g.enableScissor(gx0, gy0, gx1, gy1);
        int n = itemCount();
        List<Weapon> vis = perkTab ? null : visibleWeapons();
        for (int i = 0; i < n; i++) {
            int col = i % cols, row = i / cols;
            int x = gx0 + col * (cardW + gap);
            int y = gy0 + row * (cardH + gap) - Math.round(scroll);
            if (y + cardH < gy0 || y > gy1) continue;
            int[] r = {x, y, x + cardW, y + cardH};
            boolean hov = in(r, mx, my) && my >= gy0 && my <= gy1;
            if (perkTab) {
                Perk p = perks.get(i);
                card(g, r, hov, chosenPerks.indexOf(p.id()), "P", "PERK", Component.translatable(p.key()).getString(), icon(p.item(), true));
            } else {
                Weapon w = vis.get(i);
                if (hov) focus = w;
                card(g, r, hov, chosenWeapons.indexOf(w.id()), "", catLabel(w.category()), w.name(), icon(w.id(), false));
            }
        }
        g.disableScissor();
        // scroll bar
        float ch = contentHeight(), vh = gy1 - gy0;
        if (ch > vh) {
            int barH = Math.max(16, (int) (vh * vh / ch));
            int barY = gy0 + (int) ((vh - barH) * (scroll / (ch - vh)));
            g.fill(gx1 + 3, gy0, gx1 + 5, gy1, 0x20FFFFFF);
            g.fill(gx1 + 3, barY, gx1 + 5, barY + barH, 0x90FFFFFF);
        }
    }

    private void card(GuiGraphics g, int[] r, boolean hov, int slot, String badgePrefix, String tag, String name, ItemStack icon) {
        boolean sel = slot >= 0;
        int x0 = r[0], y0 = r[1], x1 = r[2], y1 = r[3];
        if (sel) g.fillGradient(x0, y0, x1, y1, 0xE0163A48, 0xE00F242E);
        else g.fill(x0, y0, x1, y1, hov ? 0xD0202C38 : 0xB0121A22);
        int border = sel ? CYAN : (hov ? 0x90FFFFFF : 0x28FFFFFF);
        g.renderOutline(x0, y0, x1 - x0, y1 - y0, border);
        if (sel) g.fill(x0, y0, x0 + 2, y1, CYAN);
        // category tag
        Draw.text(g, Draw.hud(tag), x0 + 5, y0 + 4, 0.6f, sel ? 0xFFBFEFF5 : GREY, -1, false);
        // item, scaled to fit
        if (!icon.isEmpty()) {
            float s = Math.min((y1 - y0 - 24) / 16f, (x1 - x0) * 0.55f / 16f);
            s = Math.max(1f, s);
            g.pose().pushPose();
            g.pose().translate((x0 + x1) / 2f - 8 * s, y0 + 11 + ((y1 - y0 - 24) - 16 * s) / 2f, 0);
            g.pose().scale(s, s, 1f);
            try {
                g.renderItem(icon, 0, 0);
            } catch (Throwable ignored) {
            }
            g.pose().popPose();
        }
        // name
        Component nc = Draw.hud(fit(name.toUpperCase(Locale.ROOT), (x1 - x0 - 10) / 0.85f));
        Draw.text(g, nc, x0 + 5, y1 - 11, 0.85f, WHITE, -1, false);
        // slot badge
        if (sel) {
            String b = badgePrefix + (slot + 1);
            Component bc = Draw.hud(b);
            int bw = (int) (Draw.width(bc) * 0.8f) + 6;
            g.fill(x1 - bw - 3, y0 + 3, x1 - 3, y0 + 13, CYAN);
            Draw.text(g, bc, x1 - bw, y0 + 4.5f, 0.8f, DARK, -1, false);
        }
    }

    private String fit(String s, float maxW) {
        if (Draw.width(Draw.hud(s)) <= maxW) return s;
        while (s.length() > 1 && Draw.width(Draw.hud(s + "...")) > maxW) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    /** Right panel: loadout slots and the stats of the focused weapon. */
    private void panel(GuiGraphics g, int mx, int my) {
        int x0 = px0, x1 = px1, y = 10;
        g.fill(x0, 6, x1, height - 34, 0x80080D12);
        g.fill(x0, 6, x1, 7, CYAN);
        Draw.text(g, Draw.hud(Component.translatable("gwopvp.loadout.your_loadout").getString().toUpperCase(Locale.ROOT)), x0 + 6, y + 2, 0.8f, CYAN, -1, false);
        y += 14;
        slotRects.clear();
        slotIds.clear();
        String[] names = {"gwopvp.loadout.primary", "gwopvp.loadout.secondary", "gwopvp.loadout.slot3"};
        for (int i = 0; i < maxWeapons; i++) {
            String id = i < chosenWeapons.size() ? chosenWeapons.get(i) : null;
            Weapon w = id == null ? null : weapon(id);
            y = slotRow(g, x0, x1, y, Component.translatable(names[Math.min(i, 2)]).getString(), w == null ? null : w.name(),
                    w == null ? ItemStack.EMPTY : icon(w.id(), false), id, mx, my);
        }
        for (int i = 0; i < maxPerks; i++) {
            String id = i < chosenPerks.size() ? chosenPerks.get(i) : null;
            Perk p = id == null ? null : perk(id);
            y = slotRow(g, x0, x1, y, Component.translatable("gwopvp.loadout.perk_n", i + 1).getString(),
                    p == null ? null : Component.translatable(p.key()).getString(), p == null ? ItemStack.EMPTY : icon(p.item(), true), id, mx, my);
        }
        // stats of the focused weapon
        if (focus != null && !perkTab && y + 70 < height - 34) {
            y += 6;
            g.fill(x0 + 6, y, x1 - 6, y + 1, 0x30FFFFFF);
            y += 5;
            Draw.text(g, Draw.hud(catLabel(focus.category())), x0 + 6, y, 0.65f, GREY, -1, false);
            y += 8;
            Draw.text(g, Draw.title(fit(focus.name().toUpperCase(Locale.ROOT), (x1 - x0 - 12) / 1.0f)), x0 + 6, y, 1f, WHITE, -1, false);
            y += 13;
            y = stat(g, x0, x1, y, "gwopvp.loadout.stat_damage", focus.damage() / maxDamage, String.format(Locale.ROOT, "%.0f", focus.damage()));
            y = stat(g, x0, x1, y, "gwopvp.loadout.stat_rate", focus.rpm() / maxRpm, String.format(Locale.ROOT, "%.0f", focus.rpm()));
            y = stat(g, x0, x1, y, "gwopvp.loadout.stat_range", focus.range() / maxRange, String.format(Locale.ROOT, "%.0f", focus.range()));
            stat(g, x0, x1, y, "gwopvp.loadout.stat_mag", focus.mag() / maxMag, String.format(Locale.ROOT, "%.0f", focus.mag()));
        }
    }

    private int slotRow(GuiGraphics g, int x0, int x1, int y, String label, String value, ItemStack icon, String id, int mx, int my) {
        int[] r = {x0 + 4, y, x1 - 4, y + 20};
        boolean hov = id != null && in(r, mx, my);
        g.fill(r[0], r[1], r[2], r[3], hov ? 0x60FF4A4A : 0x18FFFFFF);
        Draw.text(g, Draw.hud(label.toUpperCase(Locale.ROOT)), r[0] + 4, y + 2, 0.6f, GREY, -1, false);
        int tx = r[0] + 4;
        if (!icon.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(r[2] - 22, y + 2, 0);
            try {
                g.renderItem(icon, 0, 0);
            } catch (Throwable ignored) {
            }
            g.pose().popPose();
        }
        String v = value == null ? "- " + Component.translatable("gwopvp.loadout.empty").getString().toUpperCase(Locale.ROOT) + " -" : value.toUpperCase(Locale.ROOT);
        Draw.text(g, Draw.hud(fit(v, (r[2] - r[0] - 30) / 0.85f)), tx, y + 10, 0.85f, value == null ? 0xFF5C6870 : WHITE, -1, false);
        if (id != null) {
            slotRects.add(r);
            slotIds.add(id);
        }
        return y + 23;
    }

    private int stat(GuiGraphics g, int x0, int x1, int y, String key, float frac, String value) {
        Draw.text(g, Draw.hud(Component.translatable(key).getString().toUpperCase(Locale.ROOT)), x0 + 6, y, 0.65f, 0xFFD6DEE4, -1, false);
        Draw.text(g, Draw.hud(value), x1 - 6, y, 0.65f, GREY, 1, false);
        int by = y + 7, bx0 = x0 + 6, bx1 = x1 - 6;
        g.fill(bx0, by, bx1, by + 2, 0x30FFFFFF);
        g.fill(bx0, by, bx0 + (int) ((bx1 - bx0) * Mth.clamp(frac, 0f, 1f)), by + 2, CYAN);
        return y + 12;
    }

    /** Narrow screens: one line with the chosen weapons above the buttons. */
    private void summary(GuiGraphics g) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < chosenWeapons.size(); i++) {
            Weapon w = weapon(chosenWeapons.get(i));
            if (w != null) b.append(i > 0 ? "  /  " : "").append(i + 1).append(": ").append(w.name().toUpperCase(Locale.ROOT));
        }
        Draw.text(g, Draw.hud(fit(b.toString(), (width - 24) / 0.8f)), gx0, height - 44, 0.8f, 0xFFBFEFF5, -1, false);
    }

    private void buttons(GuiGraphics g, int mx, int my) {
        boolean hovE = in(btnEquip, mx, my), hovB = in(btnBack, mx, my);
        g.fill(btnEquip[0], btnEquip[1], btnEquip[2], btnEquip[3], hovE ? 0xFF7CEEF6 : CYAN);
        Draw.text(g, Draw.hud(Component.translatable(lobby ? "gwopvp.loadout.lobby_save" : "gwopvp.loadout.equip").getString().toUpperCase(Locale.ROOT)),
                (btnEquip[0] + btnEquip[2]) / 2f, btnEquip[1] + 5, 1f, DARK, 0, false);
        g.fill(btnBack[0], btnBack[1], btnBack[2], btnBack[3], hovB ? 0xC0303C48 : 0xA0182028);
        g.renderOutline(btnBack[0], btnBack[1], btnBack[2] - btnBack[0], btnBack[3] - btnBack[1], 0x50FFFFFF);
        Draw.text(g, Draw.hud(Component.translatable("gwopvp.loadout.back").getString().toUpperCase(Locale.ROOT)),
                (btnBack[0] + btnBack[2]) / 2f, btnBack[1] + 5, 1f, WHITE, 0, false);
        String hint = lobby ? "gwopvp.loadout.lobby_hint" : (maxPerks <= 0 ? "gwopvp.loadout.no_perks" : "gwopvp.loadout.hint");
        Draw.text(g, Draw.hud(fit(Component.translatable(hint).getString(), (btnBack[0] - gx0 - 8) / 0.7f)), gx0, height - 21, 0.7f, GREY, -1, false);
    }

    // =====================================================================
    // input
    // =====================================================================

    private static boolean in(int[] r, double x, double y) {
        return r != null && x >= r[0] && x < r[2] && y >= r[1] && y < r[3];
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (in(btnEquip, mx, my)) { click(); save(); return true; }
        if (in(btnBack, mx, my)) { click(); onClose(); return true; }
        if (in(tabW, mx, my)) { perkTab = false; scroll = 0; click(); return true; }
        if (in(tabP, mx, my) && maxPerks > 0 && !perks.isEmpty()) { perkTab = true; scroll = 0; click(); return true; }
        for (int i = 0; i < chipRects.size(); i++) {
            if (in(chipRects.get(i), mx, my)) { category = chipCats.get(i); scroll = 0; clampScroll(); click(); return true; }
        }
        for (int i = 0; i < slotRects.size(); i++) {
            if (in(slotRects.get(i), mx, my)) {
                String id = slotIds.get(i);
                if (!chosenWeapons.remove(id)) chosenPerks.remove(id);
                click();
                return true;
            }
        }
        if (mx >= gx0 && mx < gx1 && my >= gy0 && my < gy1) {
            pressInGrid = true;
            dragged = false;
            pressY = my;
            pressScroll = scroll;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (pressInGrid) {
            if (Math.abs(my - pressY) > 4) dragged = true;
            if (dragged) {
                scroll = (float) (pressScroll - (my - pressY));
                clampScroll();
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (pressInGrid) {
            pressInGrid = false;
            if (!dragged) toggleAt(mx, my);
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll -= (float) dy * 24f;
        clampScroll();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void toggleAt(double mx, double my) {
        int col = (int) ((mx - gx0) / (cardW + gap));
        int row = (int) ((my - gy0 + scroll) / (cardH + gap));
        if (col < 0 || col >= cols) return;
        int idx = row * cols + col;
        float cx = (float) (mx - gx0 - col * (cardW + gap)), cy = (float) (my - gy0 + scroll - row * (cardH + gap));
        if (cx > cardW || cy > cardH) return;
        if (perkTab) {
            if (idx >= perks.size()) return;
            toggle(chosenPerks, perks.get(idx).id(), maxPerks);
        } else {
            List<Weapon> vis = visibleWeapons();
            if (idx >= vis.size()) return;
            focus = vis.get(idx);
            toggle(chosenWeapons, focus.id(), maxWeapons);
        }
        click();
    }

    private static void toggle(List<String> list, String id, int max) {
        if (max <= 0) return;
        if (list.remove(id)) return;
        if (list.size() >= max) list.remove(0);
        list.add(id);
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
    public boolean isPauseScreen() {
        return false;
    }
}

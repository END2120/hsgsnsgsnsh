package end2120.gwopvp.item;

import end2120.gwopvp.ArenaData;
import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.net.Net;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Places spawn points (A-F) or objectives (A/B).
 * Use on a block: set the selected letter there (use again on the same spot to remove it).
 * Sneak + use: select the next letter. Markers are only drawn while holding a marker item.
 */
public final class MarkerItem extends Item {
    public enum Kind {
        SPAWN(ArenaData.SPAWN_LETTERS, "gwopvp.marker.spawn"),
        OBJECTIVE(ArenaData.OBJECTIVE_LETTERS, "gwopvp.marker.objective"),
        LOBBY_SPAWN("L", "gwopvp.marker.lobby_spawn"),
        ARENA_AREA("12", "gwopvp.marker.arena_corner"),
        ARENA_RESPAWN("R", "gwopvp.marker.arena_respawn"),
        BOMB_START("B", "gwopvp.marker.bomb_start");

        public final String letters;
        public final String labelKey;

        Kind(String letters, String labelKey) {
            this.letters = letters;
            this.labelKey = labelKey;
        }

        public Map<Character, ArenaData.Marker> map(ArenaData d) {
            return switch (this) {
                case SPAWN -> d.spawns;
                case OBJECTIVE -> d.objectives;
                case ARENA_AREA -> d.arena;
                default -> d.points;
            };
        }
    }

    public final Kind kind;

    public MarkerItem(Properties props, Kind kind) {
        super(props);
        this.kind = kind;
    }

    public String letters() {
        return kind.letters;
    }

    public char letter(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        int i = cd == null ? 0 : cd.copyTag().getInt("gwopvp_letter");
        String l = letters();
        return l.charAt(Math.floorMod(i, l.length()));
    }

    private void cycle(ItemStack stack) {
        int next = (letters().indexOf(letter(stack)) + 1) % letters().length();
        CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.putInt("gwopvp_letter", next));
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(getDescriptionId(stack), String.valueOf(letter(stack)));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        if (kind == Kind.BOMB_START) lines.add(Component.translatable("item.gwopvp.bomb_start_marker.tip").withStyle(ChatFormatting.GOLD));
        if (kind == Kind.ARENA_AREA) lines.add(Component.translatable("item.gwopvp.arena_area_marker.tip").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("item.gwopvp.marker.tip1").withStyle(ChatFormatting.GRAY));
        if (letters().length() > 1) lines.add(Component.translatable("item.gwopvp.marker.tip2").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.gwopvp.marker.admin").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide && player instanceof ServerPlayer sp && !GwoPvp.isAdmin(sp)) {
                sp.displayClientMessage(GwoPvp.noPermission(), true);
                return InteractionResultHolder.fail(stack);
            }
            if (!level.isClientSide && player instanceof ServerPlayer sp && letters().length() > 1) {
                cycle(stack);
                sp.displayClientMessage(Component.translatable("gwopvp.msg.marker_selected", label(stack)), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!GwoPvp.isAdmin(sp)) {
            sp.displayClientMessage(GwoPvp.noPermission(), true);
            return InteractionResult.FAIL;
        }
        if (sp.isShiftKeyDown() && letters().length() > 1) {
            cycle(stack);
            sp.displayClientMessage(Component.translatable("gwopvp.msg.marker_selected", label(stack)), true);
            return InteractionResult.SUCCESS;
        }
        BlockPos pos = ctx.getClickedPos().relative(ctx.getClickedFace());
        ArenaData data = ArenaData.get(sp.server);
        Map<Character, ArenaData.Marker> map = kind.map(data);
        char c = letter(stack);
        ArenaData.Marker old = map.get(c);
        if (old != null && old.pos().equals(pos) && old.dim().equals(level.dimension())) {
            map.remove(c);
            sp.displayClientMessage(Component.translatable("gwopvp.msg.marker_removed", label(stack)), true);
        } else {
            float yaw = Math.round(sp.getYRot() / 45f) * 45f;
            map.put(c, new ArenaData.Marker(level.dimension(), pos, yaw));
            sp.displayClientMessage(Component.translatable("gwopvp.msg.marker_set", label(stack), pos.toShortString()), true);
        }
        data.setDirty();
        syncMarkers(sp.server);
        return InteractionResult.SUCCESS;
    }

    private Component label(ItemStack stack) {
        return Component.translatable(kind.labelKey, String.valueOf(letter(stack)));
    }

    public static void syncMarkers(MinecraftServer server) {
        CompoundTag t = ArenaData.get(server).markersTag();
        Net.sendAll(server, "markers", t);
    }

    public static void syncMarkers(ServerPlayer sp) {
        Net.send(sp, "markers", ArenaData.get(sp.server).markersTag());
    }
}

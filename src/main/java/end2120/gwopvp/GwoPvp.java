package end2120.gwopvp;

import end2120.gwopvp.item.MarkerItem;
import end2120.gwopvp.net.Net;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(GwoPvp.MODID)
public final class GwoPvp {
    public static final String MODID = "gwopvp";
    public static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredItem<MarkerItem> SPAWN_MARKER = ITEMS.registerItem("spawn_marker",
            p -> new MarkerItem(p, MarkerItem.Kind.SPAWN), new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    public static final DeferredItem<MarkerItem> OBJECTIVE_MARKER = ITEMS.registerItem("objective_marker",
            p -> new MarkerItem(p, MarkerItem.Kind.OBJECTIVE), new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    public static final DeferredItem<MarkerItem> LOBBY_SPAWN_MARKER = ITEMS.registerItem("lobby_spawn_marker",
            p -> new MarkerItem(p, MarkerItem.Kind.LOBBY_SPAWN), new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    public static final DeferredItem<MarkerItem> ARENA_AREA_MARKER = ITEMS.registerItem("arena_area_marker",
            p -> new MarkerItem(p, MarkerItem.Kind.ARENA_AREA), new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    public static final DeferredItem<MarkerItem> ARENA_RESPAWN_MARKER = ITEMS.registerItem("arena_respawn_marker",
            p -> new MarkerItem(p, MarkerItem.Kind.ARENA_RESPAWN), new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    public static final DeferredItem<MarkerItem> BOMB_START_MARKER = ITEMS.registerItem("bomb_start_marker",
            p -> new MarkerItem(p, MarkerItem.Kind.BOMB_START), new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    public static final DeferredItem<Item> BOMB = ITEMS.registerItem("bomb",
            Item::new, new Item.Properties().stacksTo(1).rarity(Rarity.RARE));

    public GwoPvp(IEventBus modBus, ModContainer container) {
        ITEMS.register(modBus);
        Sounds.SOUNDS.register(modBus);
        modBus.addListener(Net::register);
        modBus.addListener(GwoPvp::creativeTab);
        NeoForge.EVENT_BUS.register(ServerEvents.class);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES || e.getTabKey() == CreativeModeTabs.OP_BLOCKS) {
            e.accept(SPAWN_MARKER.get());
            e.accept(OBJECTIVE_MARKER.get());
            e.accept(BOMB_START_MARKER.get());
            e.accept(LOBBY_SPAWN_MARKER.get());
            e.accept(ARENA_AREA_MARKER.get());
            e.accept(ARENA_RESPAWN_MARKER.get());
            e.accept(BOMB.get());
        }
    }

    /** Ops, or the host of an integrated (LAN / Essential) world. */
    public static boolean isAdmin(ServerPlayer sp) {
        return sp.hasPermissions(2) || sp.server.isSingleplayerOwner(sp.getGameProfile());
    }

    public static Component noPermission() {
        return Component.translatable("gwopvp.msg.no_permission");
    }
}

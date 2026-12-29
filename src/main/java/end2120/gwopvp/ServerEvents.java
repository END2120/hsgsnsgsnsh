package end2120.gwopvp;

import com.sgr792.gwo.api.event.AttachmentsChangedEvent;
import com.sgr792.gwo.api.event.GunShootEvent;
import com.sgr792.gwo.api.event.MeleeAttackEvent;
import com.sgr792.gwo.api.event.WeaponDamageEvent;
import end2120.gwopvp.command.PvpCommand;
import end2120.gwopvp.game.Game;
import end2120.gwopvp.game.GamePlayer;
import end2120.gwopvp.game.Lobby;
import end2120.gwopvp.game.PlayerStore;
import end2120.gwopvp.item.MarkerItem;
import end2120.gwopvp.net.Net;
import java.util.Iterator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Game-wide server events. */
public final class ServerEvents {
    private ServerEvents() {}

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        PvpCommand.register(e.getDispatcher());
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent e) {
        Game.current = null;
        ArenaData data = ArenaData.get(e.getServer());
        end2120.gwopvp.bot.Bots.sync(e.getServer());
        if (!data.savedRules.isEmpty()) {
            // the server stopped during a match: put the rules back
            Game.restoreRules(e.getServer(), data.savedRules);
            data.savedRules = new CompoundTag();
            data.setDirty();
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        end2120.gwopvp.bot.Bots.removeAll(e.getServer()); // before the player list saves and disconnects everyone
        if (Game.current != null) Game.current.finish();
        Game.current = null;
        Lobby.clear();
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (Game.current != null && Game.current.server == e.getServer()) Game.current.tick();
        else if (Lobby.active(e.getServer())) Lobby.tick(e.getServer());
        end2120.gwopvp.bot.Bots.tick(e.getServer());
    }

    // ------------------------------------------------------------ players
    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        MarkerItem.syncMarkers(sp);
        Net.syncEnabled(sp);
        if (Game.current != null) {
            Game.current.onLogin(sp);
        } else {
            if (PlayerStore.hasSnapshot(sp)) PlayerStore.restore(sp);
            else end2120.gwopvp.game.Effects.clearModifiers(sp);
            if (Lobby.active(sp.server)) {
                Lobby.equipLoadout(sp);
                if (!Lobby.isHost(sp)) Lobby.teleportToLobby(sp);
            }
            CompoundTag off = new CompoundTag();
            off.putBoolean("active", false);
            Net.send(sp, "state", off);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (Game.current != null && e.getEntity() instanceof ServerPlayer sp) Game.current.onLogout(sp);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || e.isEndConquered()) return;
        if (Game.current != null) Game.current.onRespawn(sp);
        else if (Lobby.active(sp.server)) Lobby.onRespawn(sp);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone e) {
        CompoundTag old = e.getOriginal().getPersistentData();
        if (old.contains(PlayerStore.ROOT, Tag.TAG_COMPOUND)) {
            e.getEntity().getPersistentData().put(PlayerStore.ROOT, old.getCompound(PlayerStore.ROOT).copy());
        }
        if (e.isWasDeath() && e.getEntity() instanceof ServerPlayer sp) Lobby.onClone(sp);
    }

    // ------------------------------------------------------------ damage
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void incoming(LivingIncomingDamageEvent e) {
        Game g = Game.current;
        if (!(e.getEntity() instanceof ServerPlayer victim)) return;
        if (g == null) {
            if (Lobby.active(victim.server) && Lobby.blocksDamage(victim, e.getSource().getEntity())) e.setCanceled(true);
            return;
        }
        if (g.blocksDamage(victim, e.getSource().getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void incomingAfter(LivingIncomingDamageEvent e) {
        Game g = Game.current;
        if (g == null || e.isCanceled() || !(e.getEntity() instanceof ServerPlayer victim)) return;
        g.onDamaged(victim, e.getSource().getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void weaponDamage(WeaponDamageEvent.Pre e) {
        Game g = Game.current;
        if (!(e.getTarget() instanceof ServerPlayer victim)) return;
        if (g == null) {
            if (Lobby.active(victim.server) && Lobby.blocksDamage(victim, e.getAttacker())) e.setCanceled(true);
            return;
        }
        if (g.blocksDamage(victim, e.getAttacker())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void weaponDamageAfter(WeaponDamageEvent.Pre e) {
        Game g = Game.current;
        if (g == null || e.isCanceled() || !(e.getTarget() instanceof ServerPlayer victim)) return;
        g.onHeadshotHit(victim, e.getAttacker(), e.isHeadshot());
        g.onDamaged(victim, e.getAttacker());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent e) {
        Game g = Game.current;
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer sp)) return;
        if (g == null) {
            if (Lobby.active(sp.server)) Lobby.onDeath(sp); // nothing is lost in the lobby
            return;
        }
        g.onDeath(sp, e.getSource());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void drops(LivingDropsEvent e) {
        if (e.getEntity() instanceof ServerPlayer lp && Game.current == null && Lobby.keepsItems(lp)) {
            e.setCanceled(true);
            return;
        }
        Game g = Game.current;
        if (g == null || !(e.getEntity() instanceof ServerPlayer sp) || !g.players.containsKey(sp.getUUID())) return;
        for (Iterator<ItemEntity> it = e.getDrops().iterator(); it.hasNext(); ) {
            ItemEntity ie = it.next();
            ItemStack st = ie.getItem();
            if (st.is(GwoPvp.BOMB.get()) && g.mode == Mode.SEARCH_AND_DESTROY && g.bomb != Game.BombState.PLANTED) {
                g.trackBombEntity(ie);
            } else {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void xp(LivingExperienceDropEvent e) {
        if (e.getEntity() instanceof ServerPlayer lp && Game.current == null && Lobby.keepsItems(lp)) {
            e.setCanceled(true);
            return;
        }
        if (Game.current != null && e.getEntity() instanceof ServerPlayer sp && Game.current.players.containsKey(sp.getUUID())) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void toss(ItemTossEvent e) {
        Game g = Game.current;
        if (g == null || !(e.getPlayer() instanceof ServerPlayer sp) || !Game.participant(sp)) return;
        ItemStack st = e.getEntity().getItem();
        if (st.is(GwoPvp.BOMB.get()) && g.mode == Mode.SEARCH_AND_DESTROY) {
            g.trackBombEntity(e.getEntity());
            return;
        }
        // keep the kit in the inventory
        e.setCanceled(true);
        if (!sp.getInventory().add(st.copy())) sp.drop(st.copy(), false);
        sp.inventoryMenu.broadcastChanges();
    }

    @SubscribeEvent
    public static void pickup(ItemEntityPickupEvent.Pre e) {
        Game g = Game.current;
        if (g == null || !(e.getPlayer() instanceof ServerPlayer sp)) return;
        ItemStack st = e.getItemEntity().getItem();
        if (st.is(GwoPvp.BOMB.get())) {
            if (!g.canPickUpBomb(sp)) e.setCanPickup(TriState.FALSE);
            else g.markDirty();
        } else if (Game.participant(sp)) {
            e.setCanPickup(TriState.FALSE);
        }
    }

    // ------------------------------------------------------------ freeze
    @SubscribeEvent
    public static void shoot(GunShootEvent.Pre e) {
        if (Game.current != null && Game.current.frozen(e.getPlayer())) e.setCanceled(true);
    }

    /** Infinite ammo in the lobby. */
    @SubscribeEvent
    public static void shot(GunShootEvent.Post e) {
        end2120.gwopvp.bot.Bots.onShot(e.getPlayer());
        if (Game.current == null && e.getPlayer() != null && Lobby.active(e.getPlayer().server)) {
            Lobby.refill(e.getWeapon());
            // the event may carry a copy: also top up the gun actually in hand
            var id = end2120.gwopvp.compat.GwoCompat.weaponId(e.getWeapon());
            for (var hand : net.minecraft.world.InteractionHand.values()) {
                ItemStack held = e.getPlayer().getItemInHand(hand);
                if (held != e.getWeapon() && id != null && id.equals(end2120.gwopvp.compat.GwoCompat.weaponId(held))) Lobby.refill(held);
            }
            e.getPlayer().inventoryMenu.broadcastChanges();
        }
    }

    @SubscribeEvent
    public static void melee(MeleeAttackEvent.Pre e) {
        if (Game.current != null && Game.current.frozen(e.getPlayer())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void attack(AttackEntityEvent e) {
        if (Game.current != null && e.getEntity() instanceof ServerPlayer sp && Game.current.frozen(sp)) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void attachments(AttachmentsChangedEvent e) {
        Game g = Game.current;
        if (g == null || e.getPlayer() == null) return;
        GamePlayer gp = Game.player(e.getPlayer());
        if (gp != null && gp.participant) g.onAttachmentsChanged(e.getPlayer(), e.getWeapon());
    }
}

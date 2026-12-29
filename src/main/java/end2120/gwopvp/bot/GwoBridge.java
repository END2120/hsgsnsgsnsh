package end2120.gwopvp.bot;

import com.sgr792.gwo.item.GunData;
import end2120.gwopvp.GwoPvp;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Lets a bot use GWO weapons exactly like a player: the requests a client would send (fire, aim, pre-fire,
 * fire loop release) are handed to GWO's own server handlers with a stand-in payload context, so rate limits,
 * spread, hit detection, sounds and third-person effects all stay GWO's. Bots are marked as verified clients.
 * If GWO's internals differ (another version), {@link #ready()} is false and bots fall back to plain hitscan.
 */
final class GwoBridge {
    private GwoBridge() {}

    private static boolean tried, ok;
    private static Method handleFire, handleAim, handleRelease, handlePrepare;
    private static Constructor<?> fireCtor, aimCtor, releaseCtor, prepareCtor;
    private static Object handSingle;
    private static Set<UUID> verified;

    @SuppressWarnings("unchecked")
    static boolean ready() {
        if (tried) return ok;
        tried = true;
        try {
            Class<?> payloads = Class.forName("com.sgr792.gwo.network.ModPayloads");
            Class<?> fire = inner(payloads, "FirePayload");
            Class<?> aim = inner(payloads, "AimStatePayload");
            Class<?> release = inner(payloads, "FireLoopReleasePayload");
            Class<?> prepare = inner(payloads, "FirePreparePayload");
            Class<?> hand = Class.forName("com.sgr792.gwo.item.WeaponHand");
            handSingle = hand.getField("SINGLE").get(null);
            fireCtor = fire.getConstructor(String.class, long.class, long.class, Vec3.class, Vec3.class, hand);
            aimCtor = aim.getConstructor(String.class, boolean.class);
            releaseCtor = release.getConstructor(String.class);
            prepareCtor = prepare.getConstructor(String.class);
            Class<?> fireHandler = Class.forName("com.sgr792.gwo.network.ServerFirePayloadHandler");
            handleFire = access(fireHandler.getDeclaredMethod("handleFire", fire, IPayloadContext.class));
            handleAim = access(fireHandler.getDeclaredMethod("handleAimState", aim, IPayloadContext.class));
            handleRelease = access(fireHandler.getDeclaredMethod("handleFireLoopRelease", release, IPayloadContext.class));
            Class<?> support = Class.forName("com.sgr792.gwo.network.ServerPayloadSupport");
            handlePrepare = access(support.getDeclaredMethod("handleFirePrepare", prepare, IPayloadContext.class));
            Field f = support.getDeclaredField("VERIFIED_CLIENTS");
            f.setAccessible(true);
            verified = (Set<UUID>) f.get(null);
            ok = true;
        } catch (Throwable t) {
            GwoPvp.LOGGER.warn("GWO PvP bots: GWO firing bridge unavailable, bots use simple hitscan ({})", t.toString());
            ok = false;
        }
        return ok;
    }

    private static Class<?> inner(Class<?> outer, String name) throws ClassNotFoundException {
        return Class.forName(outer.getName() + "$" + name);
    }

    private static Method access(Method m) {
        m.setAccessible(true);
        return m;
    }

    /** GWO only accepts requests from clients that passed its content check: count the bot as one. */
    static void verify(ServerPlayer bot) {
        if (ready()) verified.add(bot.getUUID());
    }

    static void unverify(UUID id) {
        if (ready()) verified.remove(id);
    }

    /** One shot along the bot's current look direction. seq must grow with every request. */
    static boolean fire(ServerPlayer bot, ItemStack gun, long seq, double range) {
        if (!ready()) return false;
        try {
            verified.add(bot.getUUID());
            Vec3 dir = bot.getLookAngle();
            Vec3 end = bot.getEyePosition().add(dir.scale(range));
            Object payload = fireCtor.newInstance(GunData.identityId(gun), seq, seq, dir, end, handSingle);
            handleFire.invoke(null, payload, context(bot));
            return true;
        } catch (Throwable t) {
            GwoPvp.LOGGER.debug("bot fire failed", t);
            return false;
        }
    }

    static void aim(ServerPlayer bot, ItemStack gun, boolean aiming) {
        call(handleAim, aimCtor, bot, gun, aiming);
    }

    static void prepare(ServerPlayer bot, ItemStack gun) {
        call(handlePrepare, prepareCtor, bot, gun, null);
    }

    static void releaseTrigger(ServerPlayer bot, ItemStack gun) {
        call(handleRelease, releaseCtor, bot, gun, null);
    }

    private static void call(Method handler, Constructor<?> ctor, ServerPlayer bot, ItemStack gun, Boolean flag) {
        if (!ready()) return;
        try {
            String id = GunData.identityId(gun);
            Object payload = flag == null ? ctor.newInstance(id) : ctor.newInstance(id, flag);
            handler.invoke(null, payload, context(bot));
        } catch (Throwable t) {
            GwoPvp.LOGGER.debug("bot weapon request failed", t);
        }
    }

    /** Minimal payload context: the bot as sender, work runs at once (we are on the server thread). */
    private static IPayloadContext context(ServerPlayer bot) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(), new Class<?>[]{IPayloadContext.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "player" -> bot;
                    case "listener" -> bot.connection;
                    case "connection" -> bot.connection.getConnection();
                    case "flow" -> PacketFlow.SERVERBOUND;
                    case "protocol" -> ConnectionProtocol.PLAY;
                    case "enqueueWork" -> {
                        Object a = args[0];
                        if (a instanceof Runnable r) {
                            r.run();
                            yield CompletableFuture.completedFuture(null);
                        }
                        yield CompletableFuture.completedFuture(((Supplier<?>) a).get());
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "GwoPvpBotContext";
                    default -> defaultValue(method.getReturnType());
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == void.class) return null;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == char.class) return '\0';
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        return 0;
    }
}

package end2120.gwopvp.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import net.minecraft.client.KeyMapping;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

public final class KeyBinds {
    private KeyBinds() {}

    public static final String CATEGORY = "key.categories.gwopvp";
    public static final KeyMapping LOADOUT = new KeyMapping("key.gwopvp.loadout", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, CATEGORY);
    /** Own plant / defuse key. Unbound by default when GWO Infinite Ammo's weapon-interact key (H) exists, which is used instead. */
    public static final KeyMapping INTERACT = new KeyMapping("key.gwopvp.interact", InputConstants.Type.KEYSYM,
            patchPresent() ? InputConstants.UNKNOWN.getValue() : GLFW.GLFW_KEY_H, CATEGORY);

    private static KeyMapping patchUse;
    private static boolean patchLooked;

    static boolean patchPresent() {
        return ModList.get() != null && ModList.get().isLoaded("gwo_infinite_ammo");
    }

    public static void register(RegisterKeyMappingsEvent e) {
        e.register(LOADOUT);
        e.register(INTERACT);
    }

    /** GWO Infinite Ammo's "interact while holding a weapon" key. */
    static KeyMapping patchUse() {
        if (!patchLooked) {
            patchLooked = true;
            try {
                Class<?> c = Class.forName("gwopatch.infiniteammo.client.WeaponInteraction");
                Field f = c.getDeclaredField("USE");
                f.setAccessible(true);
                patchUse = (KeyMapping) f.get(null);
            } catch (Throwable t) {
                patchUse = null;
            }
        }
        return patchUse;
    }

    public static boolean interactDown() {
        KeyMapping p = patchUse();
        return INTERACT.isDown() || (p != null && p.isDown());
    }

    public static String interactName() {
        KeyMapping p = patchUse();
        KeyMapping k = !INTERACT.isUnbound() || p == null ? INTERACT : p;
        return k.getTranslatedKeyMessage().getString();
    }
}

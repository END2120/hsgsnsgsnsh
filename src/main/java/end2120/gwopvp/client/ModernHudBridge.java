package end2120.gwopvp.client;

import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;

/** Layout numbers of Modern HUD's status bars (bottom-left), read via reflection. */
public final class ModernHudBridge {
    /** How far (in Modern HUD units) the food / armor rows move up to make room for the plates. */
    public static final int ROW_SHIFT = 12;

    private static Boolean present;
    private static Method scaleMethod;

    private ModernHudBridge() {}

    public static boolean active() {
        if (present == null) {
            present = ModList.get() != null && ModList.get().isLoaded("modernhud");
            if (present) {
                try {
                    scaleMethod = Class.forName("com.example.modernhud.Config").getMethod("scale");
                } catch (Throwable t) {
                    scaleMethod = null;
                }
            }
        }
        return present;
    }

    /** Modern HUD scale (UI_SCALE * config slider). */
    static float k() {
        if (scaleMethod != null) {
            try {
                return ((Number) scaleMethod.invoke(null)).floatValue();
            } catch (Throwable ignored) {
            }
        }
        return 1f;
    }

    /** Plate panel (96 x 12 source units) scaled to span the icon + health bar (86 units). */
    public static float plateScale() {
        return 86f * k() / 96f;
    }

    public static float plateX() {
        return 10f * k();
    }

    public static float plateY() {
        float k = k();
        int gh = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        float baseY = Math.round(gh / k) - 14f;
        return (baseY - 2f) * k - 12f * plateScale();
    }
}

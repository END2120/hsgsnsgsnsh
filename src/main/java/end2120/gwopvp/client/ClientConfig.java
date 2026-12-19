package end2120.gwopvp.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client options. The HUD offset is editable from Options > Video Settings. */
public final class ClientConfig {
    private ClientConfig() {}

    public static final int MAX_OFFSET = 240;

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.IntValue HUD_Y = B
            .comment("Vertical offset of the match status panel in the top-left corner (GUI pixels).",
                    "Raise it if a minimap or another mod draws in the same place.")
            .defineInRange("hudOffsetY", 0, 0, MAX_OFFSET);
    public static final ModConfigSpec SPEC = B.build();

    public static int hudOffsetY() {
        try {
            return HUD_Y.get();
        } catch (Exception e) {
            return 0;
        }
    }

    public static void setHudOffsetY(int v) {
        try {
            HUD_Y.set(Math.max(0, Math.min(MAX_OFFSET, v)));
            HUD_Y.save();
        } catch (Exception ignored) {
        }
    }
}

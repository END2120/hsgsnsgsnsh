package end2120.gwopvp.game;

import end2120.gwopvp.GwoPvp;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Attribute modifiers used during a match: +10 max health and the movement freeze. */
public final class Effects {
    public static final ResourceLocation HEALTH = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "match_health");
    public static final ResourceLocation FREEZE = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, "freeze");

    private Effects() {}

    /** Max health 20 -> 30. */
    public static void applyHealth(ServerPlayer sp) {
        AttributeInstance ai = sp.getAttribute(Attributes.MAX_HEALTH);
        if (ai != null && !ai.hasModifier(HEALTH)) {
            ai.addPermanentModifier(new AttributeModifier(HEALTH, 10.0, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    public static void setFrozen(ServerPlayer sp, boolean frozen) {
        set(sp, Attributes.MOVEMENT_SPEED, frozen);
        set(sp, Attributes.JUMP_STRENGTH, frozen);
    }

    private static void set(ServerPlayer sp, Holder<Attribute> attr, boolean on) {
        AttributeInstance ai = sp.getAttribute(attr);
        if (ai == null) return;
        boolean has = ai.hasModifier(FREEZE);
        if (on && !has) ai.addTransientModifier(new AttributeModifier(FREEZE, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else if (!on && has) ai.removeModifier(FREEZE);
    }

    public static void clearModifiers(ServerPlayer sp) {
        setFrozen(sp, false);
        AttributeInstance ai = sp.getAttribute(Attributes.MAX_HEALTH);
        if (ai != null && ai.hasModifier(HEALTH)) ai.removeModifier(HEALTH);
        if (sp.getHealth() > sp.getMaxHealth()) sp.setHealth(sp.getMaxHealth());
    }
}

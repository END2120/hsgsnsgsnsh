package end2120.gwopvp;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Match sounds (assets/gwopvp/sounds), provided by the user. */
public final class Sounds {
    private Sounds() {}

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, GwoPvp.MODID);

    /** Last 10 seconds of the match / round clock or the bomb. */
    public static final DeferredHolder<SoundEvent, SoundEvent> TIMER = reg("timer");
    /** 5-4-3-2-1 before the start. */
    public static final DeferredHolder<SoundEvent, SoundEvent> START_COUNT = reg("start_count");
    /** No-respawn modes: an enemy went down (not by your kill). */
    public static final DeferredHolder<SoundEvent, SoundEvent> ENEMY_DOWN_ALLY = reg("enemy_down_ally");
    /** No-respawn modes: an enemy went down by your kill (played after GWO's own kill sound). */
    public static final DeferredHolder<SoundEvent, SoundEvent> ENEMY_DOWN_SELF = reg("enemy_down_self");
    /** No-respawn modes: a teammate went down. */
    public static final DeferredHolder<SoundEvent, SoundEvent> ALLY_DOWN = reg("ally_down");
    /** ROUND WIN / VICTORY banners. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RESULT = reg("result");
    /** ROUND LOSS / DEFEAT / DRAW / SWITCHING SIDES banners (and FFA places other than 1st). */
    public static final DeferredHolder<SoundEvent, SoundEvent> RESULT_LOSS = reg("result_loss");

    private static DeferredHolder<SoundEvent, SoundEvent> reg(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, name);
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }
}

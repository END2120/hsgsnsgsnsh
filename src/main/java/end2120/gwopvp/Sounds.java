package end2120.gwopvp;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Original synthesized match sounds (assets/gwopvp/sounds). Replaceable with a resource pack. */
public final class Sounds {
    private Sounds() {}

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, GwoPvp.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> COUNTDOWN_TICK = reg("countdown_tick");
    public static final DeferredHolder<SoundEvent, SoundEvent> COUNTDOWN_FINAL = reg("countdown_final");
    public static final DeferredHolder<SoundEvent, SoundEvent> COUNTDOWN_GO = reg("countdown_go");
    public static final DeferredHolder<SoundEvent, SoundEvent> SCORE = reg("score");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOMB_BEEP = reg("bomb_beep");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOMB_BEEP_FINAL = reg("bomb_beep_final");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROUND_INTRO = reg("round_intro");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOMB_PLANTED = reg("bomb_planted");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOMB_DEFUSED = reg("bomb_defused");
    public static final DeferredHolder<SoundEvent, SoundEvent> ACTION_START = reg("action_start");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROUND_WIN = reg("round_win");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROUND_LOSS = reg("round_loss");
    public static final DeferredHolder<SoundEvent, SoundEvent> VICTORY = reg("victory");
    public static final DeferredHolder<SoundEvent, SoundEvent> DEFEAT = reg("defeat");
    public static final DeferredHolder<SoundEvent, SoundEvent> DRAW = reg("draw");
    public static final DeferredHolder<SoundEvent, SoundEvent> SWITCH_SIDES = reg("switch_sides");

    private static DeferredHolder<SoundEvent, SoundEvent> reg(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(GwoPvp.MODID, name);
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }
}

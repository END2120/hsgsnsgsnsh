package end2120.gwopvp.client.screen;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Slider + number box pair bound to one integer setting with a (possibly changing) range and step. */
public final class NumberControl {
    final IntSupplier min, max;
    final int step;
    final IntSupplier get;
    final IntConsumer set;
    final IntFunction<String> format;
    public final Slider slider;
    public final EditBox box;
    private boolean syncing;

    public NumberControl(IntSupplier min, IntSupplier max, int step, IntSupplier get, IntConsumer set, IntFunction<String> format) {
        this.min = min;
        this.max = max;
        this.step = step;
        this.get = get;
        this.set = set;
        this.format = format;
        this.slider = new Slider();
        this.box = new EditBox(Minecraft.getInstance().font, 0, 0, 40, 20, Component.empty());
        box.setMaxLength(5);
        box.setFilter(s -> s.isEmpty() || s.matches("-?\\d*"));
        box.setResponder(s -> {
            if (syncing || s.isEmpty() || s.equals("-")) return;
            try {
                apply(Integer.parseInt(s), false);
            } catch (NumberFormatException ignored) {
            }
        });
        sync();
    }

    int snap(int v) {
        int lo = min.getAsInt(), hi = max.getAsInt();
        v = Mth.clamp(v, lo, hi);
        return Mth.clamp(lo + Math.round((v - lo) / (float) step) * step, lo, hi);
    }

    void apply(int v, boolean updateBox) {
        v = snap(v);
        set.accept(v);
        syncing = true;
        slider.setFromValue(v);
        if (updateBox) box.setValue(String.valueOf(v));
        syncing = false;
    }

    /** Re-reads the value (and range) after something else changed. */
    public void sync() {
        int v = snap(get.getAsInt());
        set.accept(v);
        syncing = true;
        slider.setFromValue(v);
        if (!box.isFocused()) box.setValue(String.valueOf(v));
        syncing = false;
    }

    public final class Slider extends AbstractSliderButton {
        Slider() {
            super(0, 0, 100, 20, Component.empty(), 0);
        }

        void setFromValue(int v) {
            int lo = min.getAsInt(), hi = max.getAsInt();
            this.value = hi <= lo ? 0 : (v - lo) / (double) (hi - lo);
            updateMessage();
        }

        int current() {
            int lo = min.getAsInt(), hi = max.getAsInt();
            return snap((int) Math.round(lo + value * (hi - lo)));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(format.apply(current())));
        }

        @Override
        protected void applyValue() {
            if (syncing) return;
            int v = current();
            set.accept(v);
            syncing = true;
            box.setValue(String.valueOf(v));
            syncing = false;
        }
    }
}

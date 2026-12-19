package end2120.gwopvp.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

/** A scrolling list of "label ... widgets" rows. Rows can be greyed out with an enabled predicate. */
public class RowList extends ContainerObjectSelectionList<RowList.Row> {
    private final int rowWidth;

    public RowList(Minecraft mc, int width, int height, int y, int itemHeight, int rowWidth) {
        super(mc, width, height, y, itemHeight);
        this.rowWidth = rowWidth;
    }

    @Override
    public int getRowWidth() {
        return rowWidth;
    }

    public Row add(Component label, BooleanSupplier enabled, int[] widths, AbstractWidget... widgets) {
        Row r = new Row(label, enabled, widths, widgets);
        addEntry(r);
        return r;
    }

    public void refresh() {
        for (Row r : children()) r.refresh();
    }

    public static class Row extends ContainerObjectSelectionList.Entry<Row> {
        final Component label;
        final BooleanSupplier enabled;
        final List<AbstractWidget> widgets = new ArrayList<>();
        final int[] widths;
        public Runnable onRefresh;
        public net.minecraft.world.item.ItemStack icon = net.minecraft.world.item.ItemStack.EMPTY;
        public java.util.function.Supplier<Component> dynamicLabel;

        Row(Component label, BooleanSupplier enabled, int[] widths, AbstractWidget... ws) {
            this.label = label;
            this.enabled = enabled == null ? () -> true : enabled;
            this.widths = widths;
            for (AbstractWidget w : ws) widgets.add(w);
        }

        void refresh() {
            boolean on = enabled.getAsBoolean();
            for (AbstractWidget w : widgets) {
                w.active = on;
                if (w instanceof net.minecraft.client.gui.components.EditBox eb) eb.setEditable(on);
            }
            if (onRefresh != null) onRefresh.run();
        }

        @Override
        public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                           boolean hovered, float partialTick) {
            Minecraft mc = Minecraft.getInstance();
            boolean on = enabled.getAsBoolean();
            int lx = left;
            if (!icon.isEmpty()) {
                try {
                    g.renderItem(icon, left, top + (height - 16) / 2);
                } catch (Throwable ignored) {
                }
                lx += 20;
            }
            Component text = dynamicLabel != null ? dynamicLabel.get() : label;
            g.drawString(mc.font, text, lx, top + (height - 8) / 2, on ? 0xFFFFFFFF : 0xFF707070, false);
            int x = left + width;
            for (int i = widgets.size() - 1; i >= 0; i--) {
                AbstractWidget w = widgets.get(i);
                int ww = widths[i];
                x -= ww;
                w.setX(x);
                w.setY(top);
                w.setWidth(ww);
                w.render(g, mouseX, mouseY, partialTick);
                x -= 4;
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return widgets;
        }
    }
}

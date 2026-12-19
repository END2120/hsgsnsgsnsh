package gwopatch.infiniteammo.perk;

import net.minecraft.world.SimpleContainer;

public final class PerkContainer extends SimpleContainer {
    public static final int SIZE = 2;
    private PerkContainer() { super(2); }
    public Perk perkAt(int slot) { throw new AssertionError(); }
    public boolean has(Perk perk) { throw new AssertionError(); }
}

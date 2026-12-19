package com.sgr792.gwo.modular;

import java.util.List;
import net.minecraft.nbt.ListTag;

public final class ModuleTree {
    public static List<Unit> read(ListTag tag) { throw new AssertionError(); }
    public static ListTag write(List<Unit> units) { throw new AssertionError(); }

    public static final class Unit {
        public String nodeId() { throw new AssertionError(); }
        public String moduleId() { throw new AssertionError(); }
        public String slotName() { throw new AssertionError(); }
    }
}

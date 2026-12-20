package com.sgr792.gwo.content;

import java.util.Map;

public final class GunDefinition {
    public boolean isMeleeWeapon() { throw new AssertionError(); }
    public int magazineSize() { throw new AssertionError(); }
    public ModuleTree moduleTree() { throw new AssertionError(); }
    public String creativeCategory() { throw new AssertionError(); }
    public int creativeSort() { throw new AssertionError(); }

    public static final class ModuleTree {
        public boolean enabled() { throw new AssertionError(); }
        public Map<String, ModuleDefinition> modules() { throw new AssertionError(); }
    }

    public static final class ModuleDefinition {
        public String id() { throw new AssertionError(); }
        public String type() { throw new AssertionError(); }
        public String slot() { throw new AssertionError(); }
        public boolean defaultInstalled() { throw new AssertionError(); }
        public boolean embedded() { throw new AssertionError(); }
        public boolean creativeHidden() { throw new AssertionError(); }
    }
}

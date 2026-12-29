package com.sgr792.gwo.content;

import java.util.Map;

public final class GunDefinition {
    private final String category;

    GunDefinition(String category) { this.category = category; }

    public boolean isMeleeWeapon() { return category.equals("melee"); }
    public int magazineSize() { return 30; }
    public ModuleTree moduleTree() { return null; }
    public String creativeCategory() { return category; }
    public int creativeSort() { return 0; }

    public static final class ModuleTree {
        public boolean enabled() { return false; }
        public Map<String, ModuleDefinition> modules() { return Map.of(); }
    }

    public static final class ModuleDefinition {
        public String id() { return ""; }
        public String type() { return ""; }
        public String slot() { return ""; }
        public boolean defaultInstalled() { return false; }
        public boolean embedded() { return false; }
        public boolean creativeHidden() { return false; }
    }
}

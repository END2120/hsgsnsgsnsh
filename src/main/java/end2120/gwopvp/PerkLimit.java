package end2120.gwopvp;

/** How many of the two perk slots may be used. */
public enum PerkLimit {
    OFF(2), MINUS_ONE(1), NONE(0);

    public final int slots;

    PerkLimit(int slots) { this.slots = slots; }

    public String key() { return "gwopvp.perk_limit." + name().toLowerCase(java.util.Locale.ROOT); }

    public static PerkLimit byOrdinal(int i) {
        PerkLimit[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}

package end2120.gwopvp;

public enum TeamMode {
    AUTO, ADMIN, FREE;

    public String key() { return "gwopvp.team_mode." + name().toLowerCase(java.util.Locale.ROOT); }

    public static TeamMode byOrdinal(int i) {
        TeamMode[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}

package end2120.gwopvp;

/** Game modes and their configurable ranges. */
public enum Mode {
    DEATHMATCH("deathmatch", true, true, 120, 900, 1, 6, 0, 0),
    FREE_FOR_ALL("free_for_all", false, true, 60, 600, 1, 6, 0, 0),
    GUN_FIGHT("gun_fight", true, false, 60, 180, 1, 2, 1, 10),
    SEARCH_AND_DESTROY("search_and_destroy", true, false, 60, 180, 1, 6, 4, 12);

    public final String id;
    public final boolean teams;
    public final boolean respawn;
    public final int minTime, maxTime;      // seconds (per round for round modes)
    public final int minPlayers, maxPlayers; // per team (FFA: total)
    public final int minRounds, maxRounds;  // 0 = not a round mode

    Mode(String id, boolean teams, boolean respawn, int minTime, int maxTime, int minPlayers, int maxPlayers,
         int minRounds, int maxRounds) {
        this.id = id;
        this.teams = teams;
        this.respawn = respawn;
        this.minTime = minTime;
        this.maxTime = maxTime;
        this.minPlayers = minPlayers;
        this.maxPlayers = maxPlayers;
        this.minRounds = minRounds;
        this.maxRounds = maxRounds;
    }

    public boolean rounds() { return minRounds > 0; }

    public String key() { return "gwopvp.mode." + id; }

    public static Mode byOrdinal(int i) {
        Mode[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}

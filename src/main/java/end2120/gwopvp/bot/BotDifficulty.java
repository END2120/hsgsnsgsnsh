package end2120.gwopvp.bot;

import java.util.Locale;

/**
 * Bot skill levels. Reaction (ticks before the first shot), turn speed (degrees per tick), aim error
 * (degrees, shrinks while tracking), share of shots aimed at the head, burst length / pause, how far and how wide
 * they see, whether they aim down sights and strafe in fights.
 */
public enum BotDifficulty {
    EASY(16, 7f, 6.5f, 0.05f, 4, 16, 36, 100f, false, false),
    NORMAL(10, 11f, 3.6f, 0.2f, 8, 9, 52, 120f, true, false),
    HARD(6, 17f, 1.9f, 0.4f, 14, 5, 72, 150f, true, true),
    VETERAN(3, 26f, 0.9f, 0.6f, 40, 2, 96, 200f, true, true);

    public final int reaction;
    public final float turnSpeed, aimError, headBias;
    public final int burst, burstPause, viewRange;
    public final float fov;
    public final boolean ads, strafe;

    BotDifficulty(int reaction, float turnSpeed, float aimError, float headBias, int burst, int burstPause, int viewRange,
                  float fov, boolean ads, boolean strafe) {
        this.reaction = reaction;
        this.turnSpeed = turnSpeed;
        this.aimError = aimError;
        this.headBias = headBias;
        this.burst = burst;
        this.burstPause = burstPause;
        this.viewRange = viewRange;
        this.fov = fov;
        this.ads = ads;
        this.strafe = strafe;
    }

    public String key() { return "gwopvp.bot.difficulty." + name().toLowerCase(Locale.ROOT); }

    public static BotDifficulty byOrdinal(int i) {
        BotDifficulty[] v = values();
        return v[Math.floorMod(i, v.length)];
    }

    public static BotDifficulty parse(String s) {
        for (BotDifficulty d : values()) if (d.name().equalsIgnoreCase(s)) return d;
        return null;
    }
}

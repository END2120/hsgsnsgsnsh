package end2120.gwopvp.game;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Match state of one player. */
public final class GamePlayer {
    public final UUID id;
    public String name;
    /** 0 / 1 for team modes (FFA participants are all 0); ignored for spectators. */
    public int team;
    public boolean participant;
    public boolean alive;
    public int kills, deaths, assists, score, streak;
    /** FFA points (kills, no self-kill penalty). */
    public int points;
    public long boostUntil = -1;
    public long lastDamage = -100000;
    public final Set<UUID> contributors = new HashSet<>();
    public long respawnAt = -1;
    public Vec3 deathPos;
    public ResourceKey<Level> deathDim;
    public Action action;
    /** Saved plant progress per site letter, and defuse progress. */
    public final Map<Character, Float> plantProgress = new HashMap<>();
    public float defuseProgress;
    /** Last headshot hit received: attacker, tick. */
    public UUID headshotBy;
    public long headshotTick = -100;
    public boolean teamPicked;
    /** Last weapon hit received (fallback kill credit). */
    public UUID lastHitBy;
    public long lastHitTick = -100;

    public GamePlayer(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public enum ActionType { PLANT, DEFUSE }

    public static final class Action {
        public final ActionType type;
        public final char site;
        public float progress;
        public final Vec3 anchor;
        public final float yaw, pitch;

        public Action(ActionType type, char site, float progress, Vec3 anchor, float yaw, float pitch) {
            this.type = type;
            this.site = site;
            this.progress = progress;
            this.anchor = anchor;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }
}

package end2120.gwopvp.bot;

import com.sgr792.gwo.api.GwoApi;
import com.sgr792.gwo.item.GunData;
import end2120.gwopvp.ArenaData;
import end2120.gwopvp.Mode;
import end2120.gwopvp.compat.GwoCompat;
import end2120.gwopvp.game.Game;
import end2120.gwopvp.game.GamePlayer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The decisions of one bot, run every server tick before its movement is simulated. */
final class BotBrain {
    final UUID id;
    final String name;
    /** Preferred team (0 / 1). */
    final int team;
    BotDifficulty difficulty;
    private final Random random;

    // navigation
    private List<BlockPos> path = List.of();
    private int pathIndex, repathIn;
    private BlockPos pathGoal;
    private Vec3 stuckCheckPos;
    private int stuckCheckIn = 20, stuckTicks, sidestep;
    private float sidestepDir = 1;

    // combat
    private UUID target;
    private boolean aimHead;
    private int reactionLeft, trackTicks, errTimer;
    private float errYaw, errPitch;
    private boolean trigger, aiming;
    private int burstLeft, pauseLeft, reloadLeft;
    private double shotBudgetMs;
    private long seq = System.currentTimeMillis() * 1000L;
    private int strafeTimer;
    private float strafeDir = 1;
    private Vec3 lastSeenPos;
    private long lastSeenTick = -1000;

    // idle / objective
    private Vec3 holdPos;
    private int holdRound = -1;
    private int lookTimer;
    private float lookYaw, lookPitch;
    private Vec3 huntGoal;
    private int huntIn;

    BotBrain(UUID id, String name, int team, BotDifficulty difficulty) {
        this.id = id;
        this.name = name;
        this.team = team;
        this.difficulty = difficulty;
        this.random = new Random(id.getLeastSignificantBits() ^ System.nanoTime());
        this.burstLeft = difficulty.burst;
    }

    // =====================================================================
    // main loop
    // =====================================================================

    void tick(ServerPlayer bot, long now) {
        bot.xxa = 0;
        bot.zza = 0;
        bot.setJumping(false);
        bot.setSprinting(false);
        bot.setShiftKeyDown(false);

        Game game = Game.current;
        GamePlayer gp = game == null ? null : game.players.get(bot.getUUID());
        boolean fighting = game != null && gp != null && gp.participant && gp.alive && !bot.isSpectator() && bot.isAlive();
        if (!fighting || game.phase != Game.Phase.PLAYING || gp.action != null || game.frozen(bot)) {
            stopFiring(bot);
            setAiming(bot, false);
            target = null;
            if (bot.isAlive() && !bot.isSpectator() && (gp == null || gp.action == null)) lookAround(bot, now);
            return;
        }
        ItemStack gun = ensureGun(bot);
        tickReload(bot, gun);

        ServerPlayer enemy = (now + id.hashCode()) % 2 == 0 || target == null ? perceive(bot, game, gp, now) : currentTarget(bot, game, gp);
        if (enemy != null) {
            combat(bot, gun, enemy, now);
        } else {
            target = null;
            stopFiring(bot);
            setAiming(bot, false);
            objective(bot, game, gp, now);
        }
    }

    // =====================================================================
    // perception
    // =====================================================================

    private ServerPlayer perceive(ServerPlayer bot, Game game, GamePlayer gp, long now) {
        ServerPlayer best = null;
        double bestScore = Double.MAX_VALUE;
        for (ServerPlayer sp : bot.server.getPlayerList().getPlayers()) {
            if (sp == bot || sp.level() != bot.level() || sp.isSpectator() || !sp.isAlive()) continue;
            GamePlayer o = game.players.get(sp.getUUID());
            if (o == null || !o.participant || !o.alive || !game.enemies(gp, o)) continue;
            double dist = bot.distanceTo(sp);
            if (dist > difficulty.viewRange) continue;
            boolean hitByThem = sp.getUUID().equals(gp.lastHitBy) && game.tick - gp.lastHitTick < 60;
            boolean aware = dist < 5 || hitByThem || inView(bot, sp, difficulty.fov) || Bots.heard(sp, bot, now, 24);
            if (!aware || !visible(bot, sp)) continue;
            double score = dist - (sp.getUUID().equals(target) ? 8 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = sp;
            }
        }
        return best;
    }

    private ServerPlayer currentTarget(ServerPlayer bot, Game game, GamePlayer gp) {
        ServerPlayer sp = bot.server.getPlayerList().getPlayer(target);
        if (sp == null || sp.isSpectator() || !sp.isAlive() || sp.level() != bot.level()) return null;
        GamePlayer o = game.players.get(sp.getUUID());
        return o != null && o.alive && game.enemies(gp, o) ? sp : null;
    }

    private static boolean inView(ServerPlayer bot, ServerPlayer other, float fov) {
        Vec3 to = other.getEyePosition().subtract(bot.getEyePosition()).normalize();
        double dot = bot.getLookAngle().dot(to);
        return dot >= Math.cos(Math.toRadians(fov / 2f));
    }

    static boolean visible(ServerPlayer bot, ServerPlayer other) {
        Vec3 eye = bot.getEyePosition();
        return clearLine(bot, eye, other.getEyePosition()) || clearLine(bot, eye, other.position().add(0, other.getBbHeight() * 0.5, 0));
    }

    private static boolean clearLine(ServerPlayer bot, Vec3 from, Vec3 to) {
        HitResult r = bot.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bot));
        return r.getType() == HitResult.Type.MISS;
    }

    // =====================================================================
    // combat
    // =====================================================================

    private void combat(ServerPlayer bot, ItemStack gun, ServerPlayer enemy, long now) {
        if (!enemy.getUUID().equals(target)) {
            target = enemy.getUUID();
            reactionLeft = difficulty.reaction + random.nextInt(difficulty.reaction / 2 + 1);
            trackTicks = 0;
            aimHead = random.nextFloat() < difficulty.headBias;
            newError(enemy, 1.0f);
        }
        trackTicks++;
        lastSeenPos = enemy.position();
        lastSeenTick = now;
        double dist = bot.distanceTo(enemy);

        // aim point (head or chest) plus a drifting error that shrinks while tracking
        Vec3 point = new Vec3(enemy.getX(), aimHead ? enemy.getEyeY() - 0.08 : enemy.getY() + enemy.getBbHeight() * 0.55, enemy.getZ());
        if (--errTimer <= 0) newError(enemy, Math.max(0.3f, 1f - trackTicks / 50f));
        float[] exact = angles(bot.getEyePosition(), point);
        turnTo(bot, exact[0] + errYaw, exact[1] + errPitch, difficulty.turnSpeed);
        Vec3 aimDir = point.subtract(bot.getEyePosition()).normalize();
        double off = Math.toDegrees(Math.acos(Mth.clamp(bot.getLookAngle().dot(aimDir), -1, 1)));

        boolean wantAds = difficulty.ads && dist > (difficulty == BotDifficulty.NORMAL ? 14 : 7) && reloadLeft == 0;
        setAiming(bot, wantAds);

        double cone = Math.max(1.2, Math.toDegrees(Math.atan2(0.45, Math.max(1, dist))) + difficulty.aimError * 0.8);
        boolean ready = --reactionLeft <= 0 && reloadLeft == 0 && off < cone && GwoCompat.isWeapon(gun);
        if (ready && pauseLeft > 0) {
            pauseLeft--;
            ready = false;
        }
        if (ready) fireTick(bot, gun, enemy);
        else stopFiring(bot);

        // movement while fighting
        if (difficulty.strafe && !aiming) {
            if (--strafeTimer <= 0 || bot.horizontalCollision) {
                strafeDir = -strafeDir;
                strafeTimer = 12 + random.nextInt(24);
            }
            bot.xxa = strafeDir * 0.9f;
        } else if (difficulty.strafe) {
            if (--strafeTimer <= 0) {
                strafeDir = -strafeDir;
                strafeTimer = 20 + random.nextInt(30);
            }
            bot.xxa = strafeDir * 0.45f;
        }
        double range = weaponRange(gun);
        if (dist > range * 0.75) bot.zza = 0.7f;          // too far for this gun: close in
        else if (dist < 3.5) bot.zza = -0.6f;              // too close: back off a little
        if (bot.horizontalCollision && bot.onGround() && random.nextInt(8) == 0) bot.setJumping(true);
    }

    private void newError(ServerPlayer enemy, float scale) {
        Vec3 v = enemy.getDeltaMovement();
        float moving = (float) Math.min(1.0, Math.sqrt(v.x * v.x + v.z * v.z) * 5);
        float e = difficulty.aimError * scale * (1f + moving * 1.5f);
        errYaw = (float) (random.nextGaussian() * e);
        errPitch = (float) (random.nextGaussian() * e * 0.6f);
        errTimer = 8 + random.nextInt(8);
    }

    private void fireTick(ServerPlayer bot, ItemStack gun, ServerPlayer enemy) {
        if (!trigger) {
            trigger = true;
            shotBudgetMs = cooldownMs(gun);
            GwoBridge.prepare(bot, gun);
        }
        shotBudgetMs += 50;
        double cd = cooldownMs(gun);
        int shots = 0;
        while (shotBudgetMs >= cd && shots < 3) {
            shotBudgetMs -= cd;
            shots++;
            if (GunData.capacity(gun) > 0 && GunData.ammo(gun) <= 0) {
                startReload(bot, gun);
                return;
            }
            boolean sent = GwoBridge.fire(bot, gun, ++seq, weaponRange(gun));
            if (!sent) fallbackShot(bot, gun, enemy);
            if (--burstLeft <= 0) {
                burstLeft = difficulty.burst + random.nextInt(Math.max(1, difficulty.burst / 2));
                pauseLeft = difficulty.burstPause + random.nextInt(difficulty.burstPause + 1);
                stopFiring(bot);
                return;
            }
        }
    }

    private void stopFiring(ServerPlayer bot) {
        if (!trigger) return;
        trigger = false;
        shotBudgetMs = 0;
        ItemStack gun = bot.getMainHandItem();
        if (GwoCompat.isWeapon(gun)) GwoBridge.releaseTrigger(bot, gun);
    }

    private void setAiming(ServerPlayer bot, boolean on) {
        if (aiming == on) return;
        aiming = on;
        ItemStack gun = bot.getMainHandItem();
        if (GwoCompat.isWeapon(gun)) GwoBridge.aim(bot, gun, on);
    }

    private void tickReload(ServerPlayer bot, ItemStack gun) {
        if (reloadLeft <= 0) {
            if (GwoCompat.isWeapon(gun) && GunData.capacity(gun) > 0 && GunData.ammo(gun) <= 0) startReload(bot, gun);
            return;
        }
        if (--reloadLeft == 0 && GwoCompat.isWeapon(gun)) {
            GunData.setAmmo(gun, GunData.capacity(gun));
            bot.inventoryMenu.broadcastChanges();
        }
    }

    private void startReload(ServerPlayer bot, ItemStack gun) {
        stopFiring(bot);
        setAiming(bot, false);
        reloadLeft = 40 + random.nextInt(20);
    }

    /** Only if GWO's firing bridge is unavailable: a plain hit-scan with the weapon's base damage. */
    private void fallbackShot(ServerPlayer bot, ItemStack gun, ServerPlayer enemy) {
        Vec3 eye = bot.getEyePosition(), end = eye.add(bot.getLookAngle().scale(weaponRange(gun)));
        AABB box = enemy.getBoundingBox().inflate(0.1);
        var hit = box.clip(eye, end);
        if (hit.isEmpty() || !clearLine(bot, eye, hit.get())) return;
        ResourceLocation id = GwoCompat.weaponId(gun);
        float dmg = id == null ? 5f : Math.max(2f, GwoCompat.stats(id)[0]);
        enemy.hurt(bot.damageSources().playerAttack(bot), dmg);
        if (GunData.capacity(gun) > 0) GunData.setAmmo(gun, Math.max(0, GunData.ammo(gun) - 1));
    }

    private double cooldownMs(ItemStack gun) {
        ResourceLocation id = GwoCompat.weaponId(gun);
        double cd = 120;
        if (id != null) {
            try {
                var info = GwoApi.weapon(id).orElse(null);
                if (info != null && info.shotCooldownMs() > 0) cd = info.shotCooldownMs();
            } catch (Throwable ignored) {
            }
        }
        // semi-automatic and very slow guns: bots pull the trigger at a human pace
        double minimum = switch (difficulty) {
            case EASY -> 260;
            case NORMAL -> 180;
            case HARD -> 120;
            case VETERAN -> 70;
        };
        return Math.max(cd, Math.min(minimum, 400));
    }

    private static double weaponRange(ItemStack gun) {
        ResourceLocation id = GwoCompat.weaponId(gun);
        if (id != null) {
            try {
                var info = GwoApi.weapon(id).orElse(null);
                if (info != null && info.range() > 0) return Math.min(160, info.range());
            } catch (Throwable ignored) {
            }
        }
        return 64;
    }

    private static ItemStack ensureGun(ServerPlayer bot) {
        var inv = bot.getInventory();
        if (GwoCompat.isWeapon(inv.getSelected())) return inv.getSelected();
        for (int i = 0; i < 9; i++) {
            if (GwoCompat.isWeapon(inv.getItem(i))) {
                inv.selected = i;
                return inv.getItem(i);
            }
        }
        return inv.getSelected();
    }

    // =====================================================================
    // objectives and movement
    // =====================================================================

    private void objective(ServerPlayer bot, Game game, GamePlayer gp, long now) {
        Vec3 goal = null;
        boolean hold = false;
        if (game.mode == Mode.SEARCH_AND_DESTROY) {
            ArenaData data = ArenaData.get(bot.server);
            boolean attacker = gp.team == game.attackerTeam;
            if (game.bomb == Game.BombState.PLANTED && game.plantedPos != null && game.plantedLevel == bot.level()) {
                if (attacker) {
                    goal = guardPoint(game, game.plantedPos, 7);
                    hold = true;
                } else {
                    goal = game.plantedPos;
                    if (bot.position().distanceTo(game.plantedPos) <= Game.DEFUSE_RANGE - 0.6) {
                        game.interact(bot); // start defusing
                        return;
                    }
                }
            } else if (attacker) {
                char site = Bots.attackSite(game, data);
                ArenaData.Marker m = site == 0 ? null : data.objectives.get(site);
                if (Game.hasBomb(bot) && m != null) {
                    Vec3 sitePos = Vec3.atBottomCenterOf(m.pos());
                    if (Math.abs(bot.getX() - sitePos.x) < Game.PLANT_HALF - 0.6 && Math.abs(bot.getZ() - sitePos.z) < Game.PLANT_HALF - 0.6) {
                        game.interact(bot); // start planting
                        return;
                    }
                    goal = sitePos;
                } else {
                    Vec3 dropped = game.droppedBombPos();
                    if (dropped != null && Bots.closestAttackerBot(game, dropped) == bot) {
                        goal = dropped;
                    } else {
                        ServerPlayer carrier = game.bombCarrier == null ? null : bot.server.getPlayerList().getPlayer(game.bombCarrier);
                        if (carrier != null && carrier != bot && carrier.level() == bot.level()) {
                            goal = carrier.position();
                            if (bot.distanceTo(carrier) < 5) goal = null;
                        } else if (m != null) {
                            goal = guardPoint(game, Vec3.atBottomCenterOf(m.pos()), 6);
                        }
                    }
                }
            } else {
                ArenaData.Marker m = defendSite(data, game);
                if (m != null) {
                    goal = guardPoint(game, Vec3.atBottomCenterOf(m.pos()), 6);
                    hold = true;
                }
            }
        } else {
            // deathmatch modes: chase the last sighting, else hunt the nearest enemy (refreshed now and then)
            if (lastSeenPos != null && now - lastSeenTick < 100 && bot.position().distanceTo(lastSeenPos) > 2) {
                goal = lastSeenPos;
            } else {
                if (--huntIn <= 0 || huntGoal == null) {
                    huntGoal = nearestEnemyPos(bot, game, gp);
                    huntIn = 60 + random.nextInt(60);
                }
                goal = huntGoal;
            }
        }
        if (goal == null) {
            lookAround(bot, now);
            return;
        }
        double d = horizontal(bot.position(), goal);
        if (hold && d < 1.5) {
            lookAround(bot, now);
            return;
        }
        moveTo(bot, goal, !hold || d > 6);
    }

    private Vec3 guardPoint(Game game, Vec3 center, double radius) {
        if (holdRound != game.round || holdPos == null || holdPos.distanceTo(center) > radius + 2) {
            holdRound = game.round;
            double a = random.nextDouble() * Math.PI * 2, r = 2 + random.nextDouble() * (radius - 2);
            holdPos = center.add(Math.cos(a) * r, 0, Math.sin(a) * r);
        }
        return holdPos;
    }

    private ArenaData.Marker defendSite(ArenaData data, Game game) {
        List<Character> sites = new ArrayList<>(data.objectives.keySet());
        if (sites.isEmpty()) return null;
        sites.sort(Character::compare);
        int i = Math.floorMod(id.hashCode() + game.round, sites.size());
        return data.objectives.get(sites.get(i));
    }

    private Vec3 nearestEnemyPos(ServerPlayer bot, Game game, GamePlayer gp) {
        ServerPlayer best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerPlayer sp : bot.server.getPlayerList().getPlayers()) {
            if (sp == bot || sp.level() != bot.level() || sp.isSpectator()) continue;
            GamePlayer o = game.players.get(sp.getUUID());
            if (o == null || !o.alive || !game.enemies(gp, o)) continue;
            double d = bot.distanceToSqr(sp);
            if (d < bestD) {
                bestD = d;
                best = sp;
            }
        }
        if (best == null) return null;
        // easy bots are vaguer about where people are
        double spread = difficulty == BotDifficulty.EASY ? 10 : difficulty == BotDifficulty.NORMAL ? 5 : 2;
        return best.position().add((random.nextDouble() - 0.5) * spread, 0, (random.nextDouble() - 0.5) * spread);
    }

    private void moveTo(ServerPlayer bot, Vec3 goal, boolean sprint) {
        BlockPos goalPos = BlockPos.containing(goal);
        if (path.isEmpty() || pathGoal == null || pathGoal.distSqr(goalPos) > 4 || --repathIn <= 0) {
            path = BotNav.find(bot.level(), bot.blockPosition(), goalPos, 64);
            pathIndex = 0;
            pathGoal = goalPos;
            repathIn = 40 + random.nextInt(20);
        }
        while (pathIndex < path.size()) {
            BlockPos n = path.get(pathIndex);
            if (horizontal(bot.position(), Vec3.atBottomCenterOf(n)) < 0.45 && Math.abs(bot.getY() - n.getY()) < 1.2) pathIndex++;
            else break;
        }
        Vec3 next;
        double nextFloor;
        if (pathIndex < path.size()) {
            BlockPos n = path.get(pathIndex);
            next = Vec3.atBottomCenterOf(n);
            double fl = BotNav.floor(bot.level(), n);
            nextFloor = Double.isNaN(fl) ? n.getY() : fl;
        } else {
            next = goal;
            nextFloor = goal.y;
            if (horizontal(bot.position(), goal) < 0.8) return;
        }
        Vec3 dir = new Vec3(next.x - bot.getX(), 0, next.z - bot.getZ());
        if (sidestep > 0) {
            sidestep--;
            dir = new Vec3(-dir.z * sidestepDir, 0, dir.x * sidestepDir);
        }
        if (dir.lengthSqr() < 1e-4) return;
        float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90f;
        turnTo(bot, yaw, 4f, difficulty.turnSpeed * 1.6f);
        walk(bot, dir.normalize());
        boolean sprintNow = sprint && Math.abs(Mth.wrapDegrees(bot.getYRot() - yaw)) < 30;
        bot.setSprinting(sprintNow);
        double rise = nextFloor - bot.getY();
        if (bot.onGround() && ((rise > 0.6 && horizontal(bot.position(), next) < 1.7) || (bot.horizontalCollision && rise > -0.5))) {
            bot.setJumping(true);
        }
        tickStuck(bot);
    }

    private void tickStuck(ServerPlayer bot) {
        if (--stuckCheckIn > 0) return;
        stuckCheckIn = 20;
        Vec3 p = bot.position();
        if (stuckCheckPos != null && stuckCheckPos.distanceTo(p) < 0.5) {
            stuckTicks += 20;
            bot.setJumping(true);
            if (stuckTicks >= 60) {
                path = List.of();
                sidestep = 8 + random.nextInt(8);
                sidestepDir = random.nextBoolean() ? 1 : -1;
                stuckTicks = 0;
            }
        } else {
            stuckTicks = 0;
        }
        stuckCheckPos = p;
    }

    /** Converts a world direction into movement input relative to the current yaw. */
    private static void walk(ServerPlayer bot, Vec3 dir) {
        float yr = bot.getYRot() * Mth.DEG_TO_RAD;
        float sin = Mth.sin(yr), cos = Mth.cos(yr);
        float forward = (float) (-dir.x * sin + dir.z * cos);
        float strafe = (float) (dir.x * cos + dir.z * sin);
        float m = Math.max(Math.abs(forward), Math.abs(strafe));
        if (m > 1e-3) {
            forward /= m;
            strafe /= m;
        }
        bot.zza = forward;
        bot.xxa = strafe;
    }

    private void lookAround(ServerPlayer bot, long now) {
        if (--lookTimer <= 0) {
            lookTimer = 30 + random.nextInt(60);
            lookYaw = bot.getYRot() + (random.nextFloat() - 0.5f) * 160f;
            lookPitch = (random.nextFloat() - 0.5f) * 20f;
        }
        turnTo(bot, lookYaw, lookPitch, 4f);
    }

    private static void turnTo(ServerPlayer bot, float yaw, float pitch, float maxStep) {
        float dy = Mth.wrapDegrees(yaw - bot.getYRot());
        float dp = pitch - bot.getXRot();
        // ease in: big turns at full speed, small corrections slower so the aim settles instead of jittering
        float stepY = Mth.clamp(dy * 0.6f, -maxStep, maxStep);
        float stepP = Mth.clamp(dp * 0.6f, -maxStep, maxStep);
        float ny = bot.getYRot() + stepY;
        float np = Mth.clamp(bot.getXRot() + stepP, -89f, 89f);
        bot.setYRot(ny);
        bot.setXRot(np);
        bot.setYHeadRot(ny);
    }

    private static float[] angles(Vec3 from, Vec3 to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(dy, h) * Mth.RAD_TO_DEG);
        return new float[]{yaw, pitch};
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Clears per-life state after a respawn. */
    void onRespawn() {
        target = null;
        trigger = false;
        aiming = false;
        reloadLeft = 0;
        path = List.of();
        lastSeenPos = null;
        huntGoal = null;
    }
}

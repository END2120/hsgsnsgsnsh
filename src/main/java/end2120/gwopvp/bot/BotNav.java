package end2120.gwopvp.bot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Block-grid A* for a player-sized walker. A node is the block the feet are in. Moves: 8 directions on the same
 * level (no corner cutting), walking up slabs / stairs (0.6 step), jumping up one block, dropping up to 3 blocks.
 */
final class BotNav {
    private BotNav() {}

    private static final int MAX_NODES = 4000;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** Collision top of a block (0 = empty, 1 = full, 1.5 = fence...). */
    private static double top(Level level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        VoxelShape shape = s.getCollisionShape(level, p);
        return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
    }

    private static boolean hazard(Level level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) || s.is(net.minecraft.world.level.block.Blocks.FIRE)
                || s.is(net.minecraft.world.level.block.Blocks.CACTUS) || s.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                || s.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH) || s.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW);
    }

    private static boolean clear(Level level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.getCollisionShape(level, p).isEmpty() && !s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA);
    }

    /**
     * Height of the floor the player would stand on at this feet cell, in absolute y, or NaN if it cannot stand
     * there (no floor, no head room, hazard).
     */
    static double floor(Level level, BlockPos c) {
        double self = top(level, c);
        double base;
        if (self == 0) {
            double below = top(level, c.below());
            if (below < 0.5 || hazard(level, c.below())) return Double.NaN;
            base = c.getY() - 1 + Math.min(below, 1.0);
            if (below > 1.0) return Double.NaN; // a fence below: cannot stand inside it
        } else if (self <= 0.6) {
            base = c.getY() + self;
        } else {
            return Double.NaN;
        }
        if (hazard(level, c)) return Double.NaN;
        if (!clear(level, c.above())) return Double.NaN;
        if (base - c.getY() > 0.2 && !clear(level, c.above(2))) return Double.NaN;
        return base;
    }

    /** The feet cell for an arbitrary position: that block, or one of the two below if the player is airborne. */
    static BlockPos standCell(Level level, BlockPos p) {
        for (int dy = 0; dy >= -3; dy--) {
            BlockPos c = p.above(dy);
            if (!Double.isNaN(floor(level, c))) return c;
        }
        return null;
    }

    private record Node(BlockPos pos, double g, double f) {}

    /**
     * Path from start to (near) goal. If the goal is unreachable within the budget, the path to the explored node
     * closest to the goal. Empty list when nothing is reachable.
     */
    static List<BlockPos> find(Level level, BlockPos startRaw, BlockPos goalRaw, int maxDist) {
        BlockPos start = standCell(level, startRaw);
        if (start == null) return List.of();
        BlockPos goal = standCell(level, goalRaw);
        if (goal == null) goal = goalRaw;
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Map<BlockPos, Double> cost = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        open.add(new Node(start, 0, h(start, goal)));
        cost.put(start, 0d);
        BlockPos best = start;
        double bestH = h(start, goal);
        int expanded = 0;
        while (!open.isEmpty() && expanded < MAX_NODES) {
            Node n = open.poll();
            if (n.g > cost.getOrDefault(n.pos, Double.MAX_VALUE)) continue;
            expanded++;
            BlockPos cur = n.pos;
            double hh = h(cur, goal);
            if (hh < bestH) {
                bestH = hh;
                best = cur;
            }
            if (cur.equals(goal) || (Math.abs(cur.getX() - goal.getX()) <= 1 && Math.abs(cur.getZ() - goal.getZ()) <= 1
                    && Math.abs(cur.getY() - goal.getY()) <= 1)) {
                best = cur;
                break;
            }
            double curFloor = floor(level, cur);
            for (int[] d : DIRS) {
                boolean diag = d[0] != 0 && d[1] != 0;
                if (diag) {
                    // no corner cutting: both orthogonal cells must be walkable at this level
                    BlockPos a = cur.offset(d[0], 0, 0), b = cur.offset(0, 0, d[1]);
                    if (!clear(level, a) || !clear(level, a.above()) || !clear(level, b) || !clear(level, b.above())) continue;
                }
                for (int dy = 1; dy >= -3; dy--) {
                    BlockPos nb = cur.offset(d[0], dy, d[1]);
                    if (Math.abs(nb.getX() - start.getX()) > maxDist || Math.abs(nb.getZ() - start.getZ()) > maxDist) break;
                    double fl = floor(level, nb);
                    if (Double.isNaN(fl)) continue;
                    double rise = fl - curFloor;
                    double step;
                    if (rise > 1.3) continue;
                    if (rise > 0.6) {
                        // jump: needs head room above the current cell and no diagonal jumps
                        if (diag || !clear(level, cur.above(2))) continue;
                        step = 1.8;
                    } else if (rise < -0.6) {
                        // drop: the column above the landing cell up to our level must be open
                        boolean open2 = true;
                        for (int y = nb.getY() + 1; y <= cur.getY() + 1; y++) {
                            if (!clear(level, new BlockPos(nb.getX(), y, nb.getZ()))) {
                                open2 = false;
                                break;
                            }
                        }
                        if (!open2 || diag) continue;
                        step = 1.2 + 0.3 * (-rise);
                    } else {
                        step = diag ? 1.414 : 1.0;
                    }
                    if (level.getBlockState(nb).getFluidState().isSource() || !level.getBlockState(nb).getFluidState().isEmpty()) step += 3;
                    double g = n.g + step;
                    if (g < cost.getOrDefault(nb, Double.MAX_VALUE)) {
                        cost.put(nb, g);
                        parent.put(nb, cur);
                        open.add(new Node(nb, g, g + h(nb, goal)));
                    }
                    break; // the first standable cell from the top is the one we would walk onto
                }
            }
        }
        if (best.equals(start)) return List.of();
        List<BlockPos> path = new ArrayList<>();
        for (BlockPos p = best; p != null && !p.equals(start); p = parent.get(p)) path.add(p);
        Collections.reverse(path);
        return path;
    }

    private static double h(BlockPos a, BlockPos b) {
        int dx = Math.abs(a.getX() - b.getX()), dz = Math.abs(a.getZ() - b.getZ()), dy = Math.abs(a.getY() - b.getY());
        return Math.max(dx, dz) + 0.414 * Math.min(dx, dz) + dy * 0.8;
    }
}

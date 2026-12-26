package me.copimine.fabric.brew;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Free-form vanilla multiblock topology scanner (zero custom blocks or textures). */
public final class BrewGraph {
    public static final int MAX_VATS = 9;
    public static final int MAX_PIPES = 24;

    public static final byte OUT_NONE = 0;
    public static final byte OUT_BARREL = 1;
    public static final byte OUT_POWDER = 2;
    public static final byte OUT_RACK = 3;
    public static final byte OUT_PRESS = 4;

    public static final byte EXHAUST_INDOOR = 0;
    public static final byte EXHAUST_OUTDOOR = 1;
    public static final byte EXHAUST_WATER = 2;

    private static final Direction[] HORIZONTAL = {
        Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private BrewGraph() {}

    public record Exhaust(BlockPos pos, byte kind) {}

    public record Topology(
        BlockPos anchor,
        List<BlockPos> vats,
        List<BlockPos> heatBeds,
        List<BlockPos> collars,
        List<BlockPos> pipes,
        List<BlockPos> joints,
        BlockPos valvePos,
        boolean hasPhysicalValve,
        boolean valveOpenFromWorld,
        List<Exhaust> exhausts,
        BlockPos barrelPos,
        BlockPos powderPos,
        BlockPos rackPos,
        BlockPos pressPos,
        float heatPower,
        float shellBonus,
        float oxidation,
        boolean soulMode,
        int waterLevelMax
    ) {
        public int vatCount() { return vats.size(); }

        public BlockPos primaryOutputPos() {
            if (barrelPos != null) return barrelPos;
            if (powderPos != null) return powderPos;
            if (rackPos != null) return rackPos;
            if (pressPos != null) return pressPos;
            return null;
        }

        public byte primaryOutputKind() {
            if (barrelPos != null) return OUT_BARREL;
            if (powderPos != null) return OUT_POWDER;
            if (rackPos != null) return OUT_RACK;
            if (pressPos != null) return OUT_PRESS;
            return OUT_NONE;
        }

        public boolean hasOutdoorExhaust() {
            for (Exhaust e : exhausts) if (e.kind == EXHAUST_OUTDOOR) return true;
            return false;
        }

        public boolean hasWaterScrubber() {
            for (Exhaust e : exhausts) if (e.kind == EXHAUST_WATER) return true;
            return false;
        }

        public boolean containsStructureBlock(BlockPos p) {
            return vats.contains(p) || pipes.contains(p) || collars.contains(p)
                || (valvePos != null && valvePos.equals(p))
                || (barrelPos != null && barrelPos.equals(p))
                || (powderPos != null && powderPos.equals(p))
                || (rackPos != null && rackPos.equals(p))
                || (pressPos != null && pressPos.equals(p))
                || heatBeds.contains(p);
        }

        public int minX() {
            int m = anchor.getX();
            for (BlockPos p : vats) m = Math.min(m, p.getX());
            for (BlockPos p : pipes) m = Math.min(m, p.getX());
            return m - 2;
        }
        public int maxX() {
            int m = anchor.getX();
            for (BlockPos p : vats) m = Math.max(m, p.getX());
            for (BlockPos p : pipes) m = Math.max(m, p.getX());
            return m + 2;
        }
        public int minY() {
            int m = anchor.getY() - 2;
            for (BlockPos p : pipes) m = Math.min(m, p.getY() - 1);
            return m;
        }
        public int maxY() {
            int m = anchor.getY() + 2;
            for (BlockPos p : pipes) m = Math.max(m, p.getY() + 2);
            return m;
        }
        public int minZ() {
            int m = anchor.getZ();
            for (BlockPos p : vats) m = Math.min(m, p.getZ());
            for (BlockPos p : pipes) m = Math.min(m, p.getZ());
            return m - 2;
        }
        public int maxZ() {
            int m = anchor.getZ();
            for (BlockPos p : vats) m = Math.max(m, p.getZ());
            for (BlockPos p : pipes) m = Math.max(m, p.getZ());
            return m + 2;
        }
    }

    public static String blockPath(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    public static boolean isCauldron(BlockState s) {
        return s.is(Blocks.CAULDRON) || s.is(Blocks.WATER_CAULDRON);
    }

    public static int waterLevel(BlockState s) {
        if (!s.is(Blocks.WATER_CAULDRON)) return 0;
        return s.getValue(LayeredCauldronBlock.LEVEL);
    }

    public static boolean isHeatBlock(BlockState s) {
        if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.LAVA) || s.is(Blocks.MAGMA_BLOCK)) {
            return true;
        }
        if (s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)
            || s.is(Blocks.FURNACE) || s.is(Blocks.BLAST_FURNACE) || s.is(Blocks.SMOKER)) {
            return s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT);
        }
        return false;
    }

    public static boolean isSoulHeat(BlockState s) {
        return s.is(Blocks.SOUL_FIRE)
            || (s.is(Blocks.SOUL_CAMPFIRE) && s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT));
    }

    public static float heatWeight(BlockState s) {
        if (s.is(Blocks.LAVA) || s.is(Blocks.SOUL_FIRE)) return 1.35f;
        if (s.is(Blocks.BLAST_FURNACE) && s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT)) return 1.25f;
        if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_CAMPFIRE)) return 1.0f;
        if (s.is(Blocks.CAMPFIRE) || s.is(Blocks.FURNACE) || s.is(Blocks.SMOKER)) return 0.85f;
        if (s.is(Blocks.MAGMA_BLOCK)) return 0.55f;
        return 0f;
    }

    public static boolean isCollarBlock(BlockState s) {
        if (s.is(Blocks.IRON_BLOCK) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN)
            || s.is(Blocks.NETHER_BRICKS) || s.is(Blocks.RED_NETHER_BRICKS) || s.is(Blocks.RAW_COPPER_BLOCK)) {
            return true;
        }
        String p = blockPath(s);
        return p.contains("copper_block") || p.contains("cut_copper") || p.equals("deepslate_bricks")
            || p.equals("polished_deepslate") || p.equals("polished_blackstone_bricks");
    }

    public static boolean isPipeBlock(BlockState s) {
        if (s.is(Blocks.IRON_BARS) || s.is(Blocks.IRON_CHAIN)) return true;
        String p = blockPath(s);
        return p.contains("lightning_rod")
            || p.contains("copper_grate")
            || p.contains("copper_bars")
            || p.contains("copper_chain")
            || p.contains("copper_block")
            || p.contains("cut_copper") && !p.contains("stairs") && !p.contains("slab");
    }

    public static boolean isThinPipe(BlockState s) {
        String p = blockPath(s);
        return p.contains("lightning_rod") || p.contains("chain") || p.contains("bars");
    }

    public static float oxidationOf(BlockState s) {
        String p = blockPath(s);
        if (p.contains("oxidized_")) return 1.0f;
        if (p.contains("weathered_")) return 0.66f;
        if (p.contains("exposed_")) return 0.33f;
        return 0.0f;
    }

    public static boolean isPhysicalValve(BlockState s) {
        return s.is(Blocks.LEVER) || s.is(Blocks.TRIPWIRE_HOOK);
    }

    public static boolean isBarrel(BlockState s) {
        return s.is(Blocks.BARREL);
    }

    public static boolean isPowderTray(BlockState s) {
        return s.is(Blocks.IRON_TRAPDOOR) || s.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)
            || s.is(Blocks.SMOOTH_QUARTZ_SLAB) || s.is(Blocks.QUARTZ_SLAB);
    }

    public static boolean isRackBlock(BlockState s) {
        if (s.is(Blocks.IRON_BARS) || s.is(Blocks.IRON_CHAIN)) return true;
        String p = blockPath(s);
        return p.contains("copper_bars") || p.contains("copper_chain") || p.endsWith("_fence");
    }

    public static boolean isPressBlock(BlockState s) {
        return s.is(Blocks.ANVIL) || s.is(Blocks.CHIPPED_ANVIL) || s.is(Blocks.DAMAGED_ANVIL)
            || s.is(Blocks.SMITHING_TABLE);
    }

    /** Used by Room Merge BFS: air, steam-passable grates/bars/chains, open doors/trapdoors, non-solid blocks. */
    public static boolean isAirPassable(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState s = level.getBlockState(pos);
        if (s.isAir()) return true;
        if (s.is(Blocks.WATER) || s.is(Blocks.LAVA)) return false;
        if (s.hasProperty(BlockStateProperties.OPEN) && s.getValue(BlockStateProperties.OPEN)) return true;
        String p = blockPath(s);
        if (p.contains("grate") || p.contains("bars") || p.contains("chain") || p.contains("lightning_rod")
            || p.contains("fence") || p.contains("scaffolding")) return true;
        return s.getCollisionShape(level, pos).isEmpty();
    }

    public static Topology scan(Level level, BlockPos seed) {
        if (!level.hasChunkAt(seed) || !isCauldron(level.getBlockState(seed))) return null;

        // 1. Flood-fill horizontally connected cauldron vat (1..9 blocks).
        var vats = new ArrayList<BlockPos>(MAX_VATS);
        var vatSet = new LinkedHashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(seed.immutable());
        vatSet.add(seed.immutable());
        while (!queue.isEmpty() && vatSet.size() < MAX_VATS) {
            BlockPos cur = queue.poll();
            for (Direction d : HORIZONTAL) {
                BlockPos n = cur.relative(d);
                if (vatSet.size() >= MAX_VATS || vatSet.contains(n) || !level.hasChunkAt(n)) continue;
                if (isCauldron(level.getBlockState(n))) {
                    vatSet.add(n);
                    queue.add(n);
                }
            }
        }
        vats.addAll(vatSet);
        vats.sort(Comparator.comparingInt((BlockPos p) -> p.getX()).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ));
        BlockPos anchor = vats.getFirst();

        // 2. Heat beds underneath + collar shell touching vat + max water level.
        var heatBeds = new ArrayList<BlockPos>();
        var collarSet = new LinkedHashSet<BlockPos>();
        boolean soul = false;
        float heatSum = 0f;
        int maxWater = 0;
        for (BlockPos v : vats) {
            maxWater = Math.max(maxWater, waterLevel(level.getBlockState(v)));
            BlockPos b1 = v.below();
            if (level.hasChunkAt(b1)) {
                BlockState bs = level.getBlockState(b1);
                if (isHeatBlock(bs)) {
                    heatBeds.add(b1.immutable());
                    heatSum += heatWeight(bs);
                    if (isSoulHeat(bs)) soul = true;
                } else if (level.hasChunkAt(v.below(2))
                    && (bs.is(Blocks.SOUL_SAND) || bs.is(Blocks.SOUL_SOIL))
                    && level.getBlockState(v.below(2)).is(Blocks.SOUL_FIRE)) {
                    heatBeds.add(b1.immutable());
                    heatSum += 1.35f;
                    soul = true;
                }
            }
            for (Direction d : HORIZONTAL) {
                BlockPos n = v.relative(d);
                if (vatSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (isCollarBlock(ns)) collarSet.add(n.immutable());
            }
        }
        float heatPower = heatSum / Math.max(1f, (float) Math.sqrt(vats.size()));
        float shellBonus = Math.min(0.35f, collarSet.size() * 0.045f);

        // 3. Free-form 3D pipe BFS (up to 24 blocks) seeded from vat and collar faces.
        var pipeSet = new LinkedHashSet<BlockPos>();
        var pq = new ArrayDeque<BlockPos>();
        for (BlockPos v : vats) {
            for (Direction d : Direction.values()) {
                if (d == Direction.DOWN) continue;
                BlockPos n = v.relative(d);
                if (vatSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (isPipeBlock(ns) && pipeSet.size() < MAX_PIPES && pipeSet.add(n.immutable())) {
                    pq.add(n.immutable());
                }
            }
        }
        for (BlockPos c : collarSet) {
            if (pipeSet.size() >= MAX_PIPES) break;
            for (Direction d : Direction.values()) {
                BlockPos n = c.relative(d);
                if (vatSet.contains(n) || collarSet.contains(n) || pipeSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (isThinPipe(ns) && pipeSet.size() < MAX_PIPES && pipeSet.add(n.immutable())) {
                    pq.add(n.immutable());
                }
            }
        }

        float oxSum = 0f;
        BlockPos valvePos = null;
        boolean physValve = false;
        boolean valveOpenFromWorld = false;
        BlockPos barrelPos = null, powderPos = null, rackPos = null, pressPos = null;

        while (!pq.isEmpty()) {
            BlockPos cur = pq.poll();
            BlockState cs = level.getBlockState(cur);
            oxSum += oxidationOf(cs);
            for (Direction d : Direction.values()) {
                BlockPos n = cur.relative(d);
                if (vatSet.contains(n) || collarSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (!physValve && isPhysicalValve(ns)) {
                    valvePos = n.immutable();
                    physValve = true;
                    valveOpenFromWorld = ns.hasProperty(BlockStateProperties.POWERED) && ns.getValue(BlockStateProperties.POWERED);
                    continue;
                }
                if (barrelPos == null && isBarrel(ns)) barrelPos = n.immutable();
                if (powderPos == null && isPowderTray(ns)) powderPos = n.immutable();
                if (pressPos == null && isPressBlock(ns)) pressPos = n.immutable();
                if (!pipeSet.contains(n) && isPipeBlock(ns) && pipeSet.size() < MAX_PIPES) {
                    pipeSet.add(n.immutable());
                    pq.add(n.immutable());
                }
            }
        }

        // Also allow output modules right next to vat/collar (compact starter builds!).
        for (BlockPos v : vats) {
            for (Direction d : Direction.values()) {
                BlockPos n = v.relative(d);
                if (vatSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (!physValve && isPhysicalValve(ns)) {
                    valvePos = n.immutable();
                    physValve = true;
                    valveOpenFromWorld = ns.hasProperty(BlockStateProperties.POWERED) && ns.getValue(BlockStateProperties.POWERED);
                }
                if (barrelPos == null && isBarrel(ns)) barrelPos = n.immutable();
                if (powderPos == null && isPowderTray(ns)) powderPos = n.immutable();
                if (pressPos == null && isPressBlock(ns)) pressPos = n.immutable();
                if (d == Direction.UP) {
                    // Look 1-3 blocks above cauldron for a hanging smoking rack.
                    for (int h = 1; h <= 3; h++) {
                        BlockPos up = v.above(h);
                        if (level.hasChunkAt(up) && rackPos == null && isRackBlock(level.getBlockState(up))) {
                            rackPos = up.immutable();
                            break;
                        }
                    }
                }
            }
        }
        // Check rack near pipes or collars too.
        if (rackPos == null) {
            for (BlockPos p : pipeSet) {
                BlockState ps = level.getBlockState(p);
                if (isRackBlock(ps) && p.getY() >= anchor.getY() + 1) {
                    rackPos = p;
                    break;
                }
            }
        }

        // Also check physical levers near collars.
        if (!physValve) {
            outer:
            for (BlockPos c : collarSet) {
                for (Direction d : Direction.values()) {
                    BlockPos n = c.relative(d);
                    if (!level.hasChunkAt(n)) continue;
                    BlockState ns = level.getBlockState(n);
                    if (isPhysicalValve(ns)) {
                        valvePos = n.immutable();
                        physValve = true;
                        valveOpenFromWorld = ns.hasProperty(BlockStateProperties.POWERED) && ns.getValue(BlockStateProperties.POWERED);
                        break outer;
                    }
                }
            }
        }

        // 4. Identify pipe joints (elbows, tees, dead-end terminals) + exhaust points.
        var joints = new ArrayList<BlockPos>(8);
        var exhausts = new ArrayList<Exhaust>(8);
        for (BlockPos p : pipeSet) {
            int pipeNbrs = 0;
            int vatNbrs = 0;
            int axes = 0;
            boolean axX = false, axY = false, axZ = false;
            boolean openAir = false;
            boolean openWater = false;
            BlockPos bestAir = null;
            BlockPos bestWater = null;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (!level.hasChunkAt(n)) continue;
                if (pipeSet.contains(n)) {
                    pipeNbrs++;
                    if (d.getAxis() == Direction.Axis.X) axX = true;
                    if (d.getAxis() == Direction.Axis.Y) axY = true;
                    if (d.getAxis() == Direction.Axis.Z) axZ = true;
                } else if (vatSet.contains(n) || collarSet.contains(n)) {
                    vatNbrs++;
                } else {
                    BlockState ns = level.getBlockState(n);
                    if (ns.is(Blocks.WATER)) {
                        openWater = true;
                        if (bestWater == null) bestWater = n.immutable();
                    } else if (ns.isAir() && d != Direction.DOWN) {
                        openAir = true;
                        if (bestAir == null || d == Direction.UP) bestAir = n.immutable();
                    }
                }
            }
            if (axX) axes++;
            if (axY) axes++;
            if (axZ) axes++;
            boolean isElbowOrTee = axes >= 2 || pipeNbrs >= 3 || (pipeNbrs == 1 && vatNbrs == 1);
            if (isElbowOrTee && joints.size() < 8) joints.add(p);

            // Terminal pipe ends act as exhaust vents (water scrubber or open air / sky chimney).
            if (pipeNbrs <= 1 && exhausts.size() < 8) {
                if (openWater && bestWater != null) {
                    exhausts.add(new Exhaust(bestWater, EXHAUST_WATER));
                } else if (openAir && bestAir != null) {
                    boolean sky = BrewRoomManager.isOpenToSky(level, bestAir);
                    exhausts.add(new Exhaust(bestAir, sky ? EXHAUST_OUTDOOR : EXHAUST_INDOOR));
                }
            }
        }

        // Fallback virtual brass wheel valve mounts on first joint, else first pipe, else vat anchor rim.
        if (!physValve) {
            if (!joints.isEmpty()) valvePos = joints.getFirst();
            else if (!pipeSet.isEmpty()) valvePos = pipeSet.iterator().next();
            else valvePos = anchor;
        }

        var pipes = new ArrayList<>(pipeSet);
        float ox = pipes.isEmpty() ? 0f : oxSum / pipes.size();
        // Keep only non-air collars as list copy
        var collars = new ArrayList<>(collarSet);

        return new Topology(anchor, vats, heatBeds, collars, pipes, joints, valvePos, physValve,
            valveOpenFromWorld, exhausts, barrelPos, powderPos, rackPos, pressPos,
            heatPower, shellBonus, ox, soul, maxWater);
    }
}

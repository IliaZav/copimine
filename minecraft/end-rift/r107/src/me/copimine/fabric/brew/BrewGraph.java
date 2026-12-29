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

/**
 * Free-form vanilla multiblock topology scanner (R83):
 *  - Backward-compatible classic 1..9 horizontal cauldrons (starter mode).
 *  - Sculptural industrial boilers / smelters (copper, oxidized, blackstone, deepslate, iron, furnaces).
 *  - Banded chimneys & walls (lightning_rod, copper_trapdoor, hopper, *_wall, grates, bars, chains).
 *  - Sight-glass condenser columns (glass, stained_glass, glass_pane) for live liquid levels.
 *  - Large wooden casks (spruce/dark_oak planks, stairs, slabs, trapdoors, barrel) + tripwire_hook tap stream.
 *  - Overhead mechanical mixer frame (iron_bars, copper_bars, copper_grate, hopper, chain, fence).
 *  - Zero house-wall swallowing: masonry blocks join only above/beside active core or copper/furnace blocks.
 */
public final class BrewGraph {
    public static final int MAX_VATS = 25;
    public static final int MAX_PIPES = 64;
    public static final int MAX_SHELL = 48;
    public static final int MAX_GLASS = 16;
    public static final int MAX_CASK = 24;

    /** Optional historical herb form. Existing save buffers/items are preserved and can be collected once. */
    public static boolean offersHerbs(){return false;}
    public static final byte OUT_NONE = 0;
    public static final byte OUT_BARREL = 1;
    public static final byte OUT_POWDER = 2;
    public static final byte OUT_RACK = 3;
    public static final byte OUT_PRESS = 4;

    /** New cooked batches have a single recipe form. Existing inventory has no forced migration. */
    public static byte finalForm(String id){return switch(id==null?"":id){
        case "feta","borshevik","ashveil" -> OUT_POWDER;
        case "girion","sos","chups","soulfire" -> OUT_PRESS;
        default -> OUT_BARREL; // Kola, SBP, Drun, Voidtear and the ruined fallback.
    };}
    public static final byte EXHAUST_INDOOR = 0;
    public static final byte EXHAUST_OUTDOOR = 1;
    public static final byte EXHAUST_WATER = 2;

    public static final byte STYLE_COPPER = 0;
    public static final byte STYLE_OXIDIZED = 1;
    public static final byte STYLE_FORGE = 2;
    public static final byte STYLE_CASK = 3;

    private static final Direction[] HORIZONTAL = {
        Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private BrewGraph() {}

    public record Exhaust(BlockPos pos, byte kind) {}

    public record Branch(BlockPos core,int kind){}
    public record Topology(
        BlockPos anchor,
        List<BlockPos> vats,
        List<BlockPos> heatBeds,
        List<BlockPos> collars,
        List<BlockPos> pipes,
        List<BlockPos> joints,
        List<BlockPos> shell,
        List<BlockPos> glass,
        List<BlockPos> cask,
        BlockPos valvePos,
        BlockPos tapPos,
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
        int waterLevelMax,
        byte frontFace,
        byte styleKind,
        boolean hasMixer,
        boolean hasAutoMixer,
        List<Branch> branches
    ) {
        /** Original public ABI for callers built against R102. */
        public Topology(
        BlockPos anchor,
        List<BlockPos> vats,
        List<BlockPos> heatBeds,
        List<BlockPos> collars,
        List<BlockPos> pipes,
        List<BlockPos> joints,
        List<BlockPos> shell,
        List<BlockPos> glass,
        List<BlockPos> cask,
        BlockPos valvePos,
        BlockPos tapPos,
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
        int waterLevelMax,
        byte frontFace,
        byte styleKind,
        boolean hasMixer,
        boolean hasAutoMixer) { this(anchor,vats,heatBeds,collars,pipes,joints,shell,glass,cask,valvePos,tapPos,hasPhysicalValve,valveOpenFromWorld,exhausts,barrelPos,powderPos,rackPos,pressPos,heatPower,shellBonus,oxidation,soulMode,waterLevelMax,frontFace,styleKind,hasMixer,hasAutoMixer,List.of()); }
        public int vatCount() { return vats.size(); }

        public int pipeSpan() { return pipes.size(); }

        /** Passive condensation cooling bonus scaling smoothly across free-form pipe runs up to 64 blocks. */
        public float pipeCoolingBonus() { return Math.min(0.45f, pipes.size() * 0.012f); }

        /** Purity quality bonus from longer condenser coils (up to +12% purity at 30+ pipe blocks). */
        public float pipePurityBonus() { return Math.min(0.12f, pipes.size() * 0.004f); }

        /** Fuel savings from insulated copper/iron/blackstone factory shell (up to 30% less fuel burned). */
        public float fuelEfficiency() { return Math.min(0.30f, shellBonus * 0.68f); }

        /** Sight-glass inspection bonus widening golden stir window slightly. */
        public float sightWindowBonus() { return Math.min(0.030f, glass.size() * 0.006f); }

        public boolean isSculptural() { return shell.size() >= 6 || cask.size() >= 6 || !glass.isEmpty(); }

        public BlockPos primaryOutputPos() {
            if (barrelPos != null) return barrelPos;
            if (powderPos != null) return powderPos;
            if (offersHerbs()&&rackPos != null) return rackPos;
            if (pressPos != null) return pressPos;
            return null;
        }

        public byte primaryOutputKind() {
            if (barrelPos != null) return OUT_BARREL;
            if (powderPos != null) return OUT_POWDER;
            if (offersHerbs()&&rackPos != null) return OUT_RACK;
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
            return branches.stream().anyMatch(x->x.core().equals(p))||vats.contains(p) || pipes.contains(p) || collars.contains(p)
                || shell.contains(p) || glass.contains(p) || cask.contains(p)
                || (valvePos != null && valvePos.equals(p))
                || (tapPos != null && tapPos.equals(p))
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
            for (BlockPos p : shell) m = Math.min(m, p.getX());
            for (BlockPos p : cask) m = Math.min(m, p.getX());
            return m - 2;
        }
        public int maxX() {
            int m = anchor.getX();
            for (BlockPos p : vats) m = Math.max(m, p.getX());
            for (BlockPos p : pipes) m = Math.max(m, p.getX());
            for (BlockPos p : shell) m = Math.max(m, p.getX());
            for (BlockPos p : cask) m = Math.max(m, p.getX());
            return m + 2;
        }
        public int minY() {
            int m = anchor.getY() - 2;
            for (BlockPos p : pipes) m = Math.min(m, p.getY() - 1);
            for (BlockPos p : shell) m = Math.min(m, p.getY() - 1);
            return m;
        }
        public int maxY() {
            int m = anchor.getY() + 2;
            for (BlockPos p : pipes) m = Math.max(m, p.getY() + 2);
            for (BlockPos p : shell) m = Math.max(m, p.getY() + 2);
            return m;
        }
        public int minZ() {
            int m = anchor.getZ();
            for (BlockPos p : vats) m = Math.min(m, p.getZ());
            for (BlockPos p : pipes) m = Math.min(m, p.getZ());
            for (BlockPos p : shell) m = Math.min(m, p.getZ());
            for (BlockPos p : cask) m = Math.min(m, p.getZ());
            return m - 2;
        }
        public int maxZ() {
            int m = anchor.getZ();
            for (BlockPos p : vats) m = Math.max(m, p.getZ());
            for (BlockPos p : pipes) m = Math.max(m, p.getZ());
            for (BlockPos p : shell) m = Math.max(m, p.getZ());
            for (BlockPos p : cask) m = Math.max(m, p.getZ());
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

    public static boolean isFurnaceBlock(BlockState s) {
        return s.is(Blocks.FURNACE) || s.is(Blocks.BLAST_FURNACE) || s.is(Blocks.SMOKER);
    }

    public static boolean isHeatBlock(BlockState s) {
        if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.LAVA) || s.is(Blocks.MAGMA_BLOCK)) {
            return true;
        }
        if (s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE) || isFurnaceBlock(s)) {
            return s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT);
        }
        return false;
    }

    /** Visual glowing firebox core inside sculptural boilers (paired with real heat/furnace). */
    public static boolean isFireboxGlow(BlockState s) {
        return s.is(Blocks.SHROOMLIGHT) || s.is(Blocks.GLOWSTONE)
            || (s.is(Blocks.REDSTONE_LAMP) && s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT));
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

    public static boolean isCopperMaterial(BlockState s) {
        String p = blockPath(s);
        return p.contains("copper") && !p.contains("ore");
    }

    public static boolean isStrongShell(BlockState s) {
        if (s.is(Blocks.IRON_BLOCK) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN)
            || s.is(Blocks.RAW_COPPER_BLOCK) || s.is(Blocks.NETHER_BRICKS) || s.is(Blocks.RED_NETHER_BRICKS)
            || isFurnaceBlock(s)) {
            return true;
        }
        String p = blockPath(s);
        return p.contains("copper_block") || p.contains("cut_copper") || p.contains("chiseled_copper")
            || p.contains("copper_bulb") || p.endsWith("copper_grate")
            || p.equals("chiseled_polished_blackstone") || p.startsWith("chiseled_tuff");
    }

    public static boolean isCollarBlock(BlockState s) {
        if (isStrongShell(s)) return true;
        String p = blockPath(s);
        return p.equals("deepslate_bricks") || p.equals("polished_deepslate")
            || p.equals("deepslate_tiles") || p.equals("polished_blackstone_bricks")
            || p.equals("polished_blackstone") || p.equals("cracked_deepslate_bricks")
            || p.equals("tuff_bricks") || p.equals("polished_tuff");
    }

    /** Only masonry blocks directly welded around furnaces/copper/fireboxes join — stops room-wall bleed! */
    public static boolean isSculptedMasonry(BlockState s) {
        String p = blockPath(s);
        return p.equals("deepslate_bricks") || p.equals("polished_deepslate")
            || p.equals("deepslate_tiles") || p.equals("polished_blackstone_bricks")
            || p.equals("polished_blackstone") || p.equals("polished_blackstone_brick_stairs")
            || p.equals("polished_blackstone_brick_slab") || p.equals("deepslate_brick_stairs")
            || p.equals("deepslate_brick_slab") || p.equals("tuff_bricks")
            || p.equals("stone_brick_stairs") || p.equals("cracked_deepslate_bricks");
    }

    public static boolean isPipeBlock(BlockState s) {
        if (s.is(Blocks.IRON_BARS) || s.is(Blocks.IRON_CHAIN) || s.is(Blocks.HOPPER) || s.is(Blocks.IRON_TRAPDOOR)) {
            return true;
        }
        String p = blockPath(s);
        return p.contains("lightning_rod")
            || p.contains("copper_grate")
            || p.contains("copper_bars")
            || p.contains("copper_chain")
            || p.contains("copper_trapdoor")
            || p.contains("copper_block")
            || (p.contains("cut_copper") && !p.contains("stairs") && !p.contains("slab"))
            || p.equals("polished_blackstone_wall")
            || p.equals("polished_blackstone_brick_wall")
            || p.equals("deepslate_brick_wall")
            || p.equals("polished_deepslate_wall")
            || p.equals("deepslate_tile_wall")
            || p.equals("nether_brick_wall")
            || p.equals("stone_brick_wall")
            || p.equals("cobblestone_wall")
            || p.equals("brick_wall");
    }

    public static boolean isThinPipe(BlockState s) {
        String p = blockPath(s);
        return p.contains("lightning_rod") || p.contains("chain") || p.contains("bars")
            || p.endsWith("_wall") || p.equals("hopper");
    }

    public static boolean isSightGlass(BlockState s) {
        String p = blockPath(s);
        return p.equals("glass") || p.endsWith("stained_glass") || p.equals("tinted_glass")
            || p.endsWith("glass_pane");
    }

    public static boolean isCaskBlock(BlockState s) {
        if (s.is(Blocks.BARREL)) return true;
        String p = blockPath(s);
        return p.startsWith("spruce_") && (p.endsWith("_planks") || p.endsWith("_stairs") || p.endsWith("_slab") || p.endsWith("_trapdoor"))
            || p.startsWith("dark_oak_") && (p.endsWith("_planks") || p.endsWith("_stairs") || p.endsWith("_slab") || p.endsWith("_trapdoor"))
            || p.equals("stripped_spruce_log") || p.equals("stripped_dark_oak_log");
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

    public static boolean isBarrel(BlockState s) { return s.is(Blocks.BARREL); }

    public static boolean isPowderTray(BlockState s) {
        return s.is(Blocks.IRON_TRAPDOOR) || s.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)
            || s.is(Blocks.SMOOTH_QUARTZ_SLAB) || s.is(Blocks.QUARTZ_SLAB);
    }

    public static boolean isRackBlock(BlockState s) {
        if (s.is(Blocks.IRON_BARS) || s.is(Blocks.IRON_CHAIN) || s.is(Blocks.HOPPER)) return true;
        String p = blockPath(s);
        return p.contains("copper_bars") || p.contains("copper_chain") || p.contains("copper_grate") || p.endsWith("_fence");
    }

    /** Overhead axle shaft supporting an optional expensive vanilla Auto-Stirrer. */
    public static boolean isMixerAxle(BlockState s) {
        return isRackBlock(s) || blockPath(s).contains("lightning_rod");
    }

    /** Expensive precious-metal / heavy motor core required for an automatic stirrer. */
    public static boolean isAutoMixerCore(BlockState s) {
        if (s.is(Blocks.GOLD_BLOCK) || s.is(Blocks.DIAMOND_BLOCK)
            || s.is(Blocks.EMERALD_BLOCK) || s.is(Blocks.NETHERITE_BLOCK)) return true;
        String p = blockPath(s);
        return p.equals("heavy_core");
    }

    /** Mechanical redstone drive actuator paired with the motor core for automatic stirring. */
    public static boolean isAutoMixerActuator(BlockState s) {
        if (s.is(Blocks.REDSTONE_BLOCK) || s.is(Blocks.OBSERVER)
            || s.is(Blocks.PISTON) || s.is(Blocks.STICKY_PISTON)) return true;
        return blockPath(s).contains("copper_bulb");
    }

    public static boolean hasAutoMixerDrive(Level level, BlockPos axle) {
        var corePos = new ArrayList<BlockPos>(2);
        boolean hasActuator = false;
        for (Direction d : Direction.values()) {
            BlockPos n = axle.relative(d);
            if (!level.hasChunkAt(n)) continue;
            BlockState ns = level.getBlockState(n);
            if (isAutoMixerCore(ns)) corePos.add(n);
            if (isAutoMixerActuator(ns)) hasActuator = true;
        }
        if (corePos.isEmpty()) return false;
        if (hasActuator) return true;
        for (BlockPos cp : corePos) {
            for (Direction d : Direction.values()) {
                BlockPos n = cp.relative(d);
                if (level.hasChunkAt(n) && isAutoMixerActuator(level.getBlockState(n))) return true;
            }
        }
        return false;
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

    /** Allows locating a cauldron seed when clicking an attached furnace, barrel, lever, or shell block. */
    public static BlockPos findNearbyCauldronSeed(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        if (isCauldron(level.getBlockState(pos))) return pos.immutable();
        var visited = new HashSet<BlockPos>();
        var q = new ArrayDeque<BlockPos>();
        q.add(pos.immutable());
        visited.add(pos.immutable());
        while (!q.isEmpty() && visited.size() < 40) {
            BlockPos cur = q.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = cur.relative(d);
                if (visited.contains(n) || !level.hasChunkAt(n)) continue;
                if (Math.abs(n.getX() - pos.getX()) > 4 || Math.abs(n.getY() - pos.getY()) > 4 || Math.abs(n.getZ() - pos.getZ()) > 4) continue;
                BlockState ns = level.getBlockState(n);
                if (isCauldron(ns)) return n.immutable();
                if (isStrongShell(ns) || isCaskBlock(ns) || isPipeBlock(ns) || isSightGlass(ns) || isPhysicalValve(ns)) {
                    visited.add(n.immutable());
                    q.add(n.immutable());
                }
            }
        }
        // A service hatch on a sealed housing may be separated from its vat by air (arbitrary casing size).
        // Match only the selected exterior socket of a complete six-sided shell.
        if(blockPath(level.getBlockState(pos)).contains("chiseled_copper")){
            var considered=new HashSet<BlockPos>();
            for(int radius=2;radius<=7;radius++)for(int x=-Math.min(radius,5);x<=Math.min(radius,5);x++)
            for(int y=-3;y<=4;y++)for(int z=-Math.min(radius,5);z<=Math.min(radius,5);z++){
                if(Math.abs(x)+Math.abs(y)+Math.abs(z)!=radius)continue;
                var cand=pos.offset(x,y,z);
                if(considered.contains(cand)||!level.hasChunkAt(cand)||!isCauldron(level.getBlockState(cand)))continue;
                var t=scan(level,cand);if(t==null)continue;
                considered.addAll(t.vats());
                if(!t.shell().contains(pos))continue;
                var hatch=StillCircuit.service(level,t.vats(),t.shell(),t.pipes(),t.valvePos());
                if(hatch!=null&&pos.equals(hatch.pos()))return cand;
            }
        }
        return null;
    }

    /** A capped BFS alone makes one long line of vats look like distinct factories depending on the clicked end.
     * Inspect only the bounded, already-loaded fringe. Never load a remote chunk just to show a warning. */
    public static String limitReason(Level world,Topology topology){return limitReason(world,topology,false);}
    static String limitReason(Level world,Topology topology,boolean commissionedLegacyLine){
        if(topology==null)return null;
        // Never allow two separately heated roots to share a pipe or processing endpoint. Do not follow/load a neighbouring chunk.
        var ends=new HashSet<BlockPos>(topology.pipes()); for(var p:new BlockPos[]{topology.barrelPos(),topology.powderPos(),topology.pressPos()})if(p!=null)ends.add(p);
        for(var p:ends)for(var d:Direction.values()){var n=p.relative(d);if(!topology.vats().contains(n)&&world.hasChunkAt(n)&&isCauldron(world.getBlockState(n))&&world.hasChunkAt(n.below())&&isHeatBlock(world.getBlockState(n.below())))return "Одна линия соединяет два нагреваемых завода · раздели трубопроводы";}
        int x0=Integer.MAX_VALUE,z0=x0,x1=Integer.MIN_VALUE,z1=x1;
        for(var v:topology.vats()){x0=Math.min(x0,v.getX());x1=Math.max(x1,v.getX());z0=Math.min(z0,v.getZ());z1=Math.max(z1,v.getZ());}
        if((x1-x0>=5||z1-z0>=5)&&!(commissionedLegacyLine&&topology.vatCount()<=9))return "Котельная выходит за 5×5 · оставь между установками зазор";
        if(topology.vatCount()==MAX_VATS){var counted=new HashSet<>(topology.vats());
            for(var p:counted)for(var d:HORIZONTAL){var n=p.relative(d);if(!counted.contains(n)&&world.hasChunkAt(n)&&isCauldron(world.getBlockState(n)))
                return "Предел: 25 связанных чанов в 5×5 · отдели лишний чан зазором";}}
        if(topology.pipeSpan()==MAX_PIPES){var smoke=BrewFlues.network(world,topology.vats(),topology.shell()).reserved();var counted=new HashSet<>(topology.pipes());var known=new HashSet<BlockPos>(topology.shell());known.addAll(topology.vats());known.addAll(topology.collars());
            for(var p:counted)for(var d:Direction.values()){var n=p.relative(d);if(!counted.contains(n)&&!known.contains(n)&&!smoke.contains(n)&&world.hasChunkAt(n)){
               var b=world.getBlockState(n);if(isPipeBlock(b)&&!isPhysicalValve(b))return "Предел: 64 блока труб · отсоедини лишнюю секцию";}}}
        return null;
    }
    public static Topology scan(Level level, BlockPos seed) { return scan(level,seed,true); }
    static Topology legacyScan(Level level,BlockPos seed){return scan(level,seed,false);}
    private static Topology scan(Level level,BlockPos seed,boolean modules) {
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

        // 2. Heat beds underneath + collar shell touching vat + max water level + overhead mixer frame!
        var heatBeds = new ArrayList<BlockPos>();
        var heatSet = new LinkedHashSet<BlockPos>();
        var collarSet = new LinkedHashSet<BlockPos>();
        boolean soul = false;
        float heatSum = 0f;
        int maxWater = 0;
        boolean hasMixer = false;
        boolean hasAutoMixer = false;
        BlockPos rackPos = null;

        for (BlockPos v : vats) {
            maxWater = Math.max(maxWater, waterLevel(level.getBlockState(v)));
            BlockPos b1 = v.below();
            if (level.hasChunkAt(b1)) {
                BlockState bs = level.getBlockState(b1);
                if (isHeatBlock(bs)) {
                    if (heatSet.add(b1.immutable())) { heatBeds.add(b1.immutable()); heatSum += heatWeight(bs); }
                    if (isSoulHeat(bs)) soul = true;
                } else if (level.hasChunkAt(v.below(2))
                    && (bs.is(Blocks.SOUL_SAND) || bs.is(Blocks.SOUL_SOIL))
                    && level.getBlockState(v.below(2)).is(Blocks.SOUL_FIRE)) {
                    if (heatSet.add(b1.immutable())) { heatBeds.add(b1.immutable()); heatSum += 1.35f; }
                    soul = true;
                }
            }
            for (Direction d : HORIZONTAL) {
                BlockPos n = v.relative(d);
                if (vatSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (isCollarBlock(ns)) collarSet.add(n.immutable());
            }
            // Look 1-3 blocks above cauldron for hanging smoking rack, mixer axle, OR expensive Auto-Stirrer drive!
            for (int h = 1; h <= 3; h++) {
                BlockPos up = v.above(h);
                if (!level.hasChunkAt(up)) continue;
                BlockState us = level.getBlockState(up);
                if (isMixerAxle(us)) {
                    if (isRackBlock(us) && rackPos == null) rackPos = up.immutable();
                    hasMixer = true;
                    if (hasAutoMixerDrive(level, up)) hasAutoMixer = true;
                    // Also check one block further up in case axle extends vertically into the motor core!
                    BlockPos up2 = up.above();
                    if (!hasAutoMixer && level.hasChunkAt(up2) && isMixerAxle(level.getBlockState(up2)) && hasAutoMixerDrive(level, up2)) {
                        hasAutoMixer = true;
                    }
                    break;
                }
            }
        }

        // 3. Sculptural boiler / smelter shell BFS (strictly bounded & masonry-guarded against wall bleed!).
        var shellSet = new LinkedHashSet<BlockPos>();
        var sq = new ArrayDeque<BlockPos>();
        // Seed strictly from strong shell blocks (copper/iron/furnace/obsidian/chiseled) touching vats/heat/collars.
        for (BlockPos c : collarSet) {
            if (isStrongShell(level.getBlockState(c)) && shellSet.size() < MAX_SHELL && shellSet.add(c)) {
                sq.add(c);
            }
        }
        if(modules)for(var vat:vats){var cap=vat.above();if(level.hasChunkAt(cap)&&isStrongShell(level.getBlockState(cap))&&shellSet.size()<MAX_SHELL&&shellSet.add(cap))sq.add(cap);}
        for (BlockPos hb : heatBeds) {
            BlockState hs = level.getBlockState(hb);
            if (isFurnaceBlock(hs) && shellSet.size() < MAX_SHELL && shellSet.add(hb)) {
                sq.add(hb);
            }
            for (Direction d : HORIZONTAL) {
                BlockPos n = hb.relative(d);
                if (!level.hasChunkAt(n) || vatSet.contains(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (isStrongShell(ns) && shellSet.size() < MAX_SHELL && shellSet.add(n.immutable())) {
                    sq.add(n.immutable());
                }
            }
        }

        var glassSet = new LinkedHashSet<BlockPos>();
        int oxCount = 0;
        float oxSum = 0f;
        int copperCount = 0, forgeCount = 0;

        while (!sq.isEmpty() && shellSet.size() < MAX_SHELL) {
            BlockPos cur = sq.poll();
            BlockState cs = level.getBlockState(cur);
            if (isCopperMaterial(cs)) { copperCount++; oxSum += oxidationOf(cs); oxCount++; }
            else if (isFurnaceBlock(cs) || blockPath(cs).contains("deepslate") || blockPath(cs).contains("blackstone") || cs.is(Blocks.IRON_BLOCK)) {
                forgeCount++;
            }
            if (isHeatBlock(cs) && heatSet.add(cur)) {
                heatBeds.add(cur);
                heatSum += heatWeight(cs) * 0.65f;
                if (isSoulHeat(cs)) soul = true;
            }
            for (Direction d : Direction.values()) {
                BlockPos n = cur.relative(d);
                if (vatSet.contains(n) || shellSet.contains(n) || !level.hasChunkAt(n)) continue;
                if (Math.abs(n.getX() - anchor.getX()) > 3 || Math.abs(n.getZ() - anchor.getZ()) > 3) continue;
                if (n.getY() < anchor.getY() - 1 || n.getY() > anchor.getY() + 6) continue;
                BlockState ns = level.getBlockState(n);
                if (isSightGlass(ns) && glassSet.size() < MAX_GLASS) {
                    glassSet.add(n.immutable());
                    continue;
                }
                if (isFireboxGlow(ns)) {
                    // Glowing inner firebox blocks (shroomlight/glowstone) connect shell without adding heat.
                    if (shellSet.size() < MAX_SHELL && shellSet.add(n.immutable())) sq.add(n.immutable());
                    continue;
                }
                boolean strong = isStrongShell(ns);
                boolean weldedMasonry = n.getY() >= anchor.getY() && isSculptedMasonry(ns) && isStrongShell(cs);
                if ((strong || weldedMasonry) && shellSet.size() < MAX_SHELL && shellSet.add(n.immutable())) {
                    sq.add(n.immutable());
                }
            }
        }

        // Also capture sight-glass blocks directly touching vats (e.g. Stasis Pod window right beside cauldron!).
        for (BlockPos v : vats) {
            for (Direction d : Direction.values()) {
                BlockPos n = v.relative(d);
                if (level.hasChunkAt(n) && isSightGlass(level.getBlockState(n)) && glassSet.size() < MAX_GLASS) {
                    glassSet.add(n.immutable());
                }
            }
        }
        // Expand vertically adjacent sight glass (tall Stasis Pod / Create condenser column!).
        var gq = new ArrayDeque<>(glassSet);
        while (!gq.isEmpty() && glassSet.size() < MAX_GLASS) {
            BlockPos g = gq.poll();
            for (Direction d : new Direction[]{Direction.UP, Direction.DOWN}) {
                BlockPos n = g.relative(d);
                if (glassSet.contains(n) || !level.hasChunkAt(n)) continue;
                if (Math.abs(n.getY() - anchor.getY()) > 6) continue;
                if (isSightGlass(level.getBlockState(n))) {
                    glassSet.add(n.immutable());
                    gq.add(n.immutable());
                }
            }
        }

        var closedHull = modules ? ModuleCasings.envelope(level,vats) : Set.<BlockPos>of();
        if(modules){var hull=closedHull;if(!hull.isEmpty()){shellSet.clear();shellSet.addAll(hull.stream().sorted().toList());for(var p:hull)if(isSightGlass(level.getBlockState(p))&&glassSet.size()<MAX_GLASS)glassSet.add(p);}}
        float heatPower = heatSum / Math.max(1f, (float) Math.sqrt(vats.size()));
        float shellBonus = Math.min(0.45f, collarSet.size() * 0.045f + shellSet.size() * 0.025f);

        // 4. Free-form 3D pipe / chimney BFS (up to 64 blocks) seeded from vat, collar, and shell faces.
        var smoke=modules?BrewFlues.network(level,vats,shellSet).reserved():Set.<BlockPos>of();
        var pipeSet = new LinkedHashSet<BlockPos>();
        var pq = new ArrayDeque<BlockPos>();
        for (BlockPos v : vats) {
            for (Direction d : Direction.values()) {
                if (d == Direction.DOWN) continue;
                BlockPos n = v.relative(d);
                if (smoke.contains(n) || vatSet.contains(n) || shellSet.contains(n) || !level.hasChunkAt(n)) continue;
                if (isPipeBlock(level.getBlockState(n)) && pipeSet.size() < MAX_PIPES && pipeSet.add(n.immutable())) {
                    pq.add(n.immutable());
                }
            }
        }
        for (BlockPos c : collarSet) {
            if(modules&&!isStrongShell(level.getBlockState(c)))continue;
            if (pipeSet.size() >= MAX_PIPES) break;
            for (Direction d : Direction.values()) {
                BlockPos n = c.relative(d);
                if (smoke.contains(n) || vatSet.contains(n) || collarSet.contains(n) || shellSet.contains(n) || pipeSet.contains(n) || !level.hasChunkAt(n)) continue;
                if (isThinPipe(level.getBlockState(n)) && pipeSet.size() < MAX_PIPES && pipeSet.add(n.immutable())) {
                    pq.add(n.immutable());
                }
            }
        }
        for (BlockPos s : shellSet) {
            if(modules&&!isStrongShell(level.getBlockState(s)) && !(closedHull.contains(s) && ModuleCasings.instrumentSurface(level.getBlockState(s))))continue;
            if (pipeSet.size() >= MAX_PIPES) break;
            for (Direction d : Direction.values()) {
                BlockPos n = s.relative(d);
                if (smoke.contains(n) || vatSet.contains(n) || shellSet.contains(n) || pipeSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                String np = blockPath(ns);
                if ((isThinPipe(ns) || np.contains("copper_grate") || np.contains("copper_trapdoor"))
                    && pipeSet.size() < MAX_PIPES && pipeSet.add(n.immutable())) {
                    pq.add(n.immutable());
                }
            }
        }

        BlockPos valvePos = null;
        BlockPos tapPos = null;
        boolean physValve = false;
        boolean valveOpenFromWorld = false;
        BlockPos barrelPos = null, powderPos = null, pressPos = null;

        // A barrel, tray or press can be wired on either side. Traverse the opposite socket
        // only through a deliberately attached pipe; a row of barrels is not a free conduit.
        var crossed=new HashSet<BlockPos>();
        if(modules){var starts=new ArrayList<>(vats);starts.addAll(shellSet);for(var p:starts)for(var d:Direction.values()){
            var n=p.relative(d);if(level.hasChunkAt(n)&&StillCircuit.bridge(level.getBlockState(n))&&crossed.size()<16&&crossed.add(n))pq.add(n);}}
        var shellSearch=new ModuleCasings.Scan(level,vats);
        var stageSleeves=new HashSet<BlockPos>(); var housed=new HashSet<BlockPos>();
        while (!pq.isEmpty()) {
            BlockPos cur = pq.poll();
            BlockState cs = level.getBlockState(cur);
            if (isCopperMaterial(cs)) { oxSum += oxidationOf(cs); oxCount++; }
            for (Direction d : Direction.values()) {
                BlockPos n = cur.relative(d);
                if (smoke.contains(n) || vatSet.contains(n) || collarSet.contains(n) || shellSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                if(modules && !crossed.contains(cur) && !stageSleeves.contains(cur)){
                    var sk=shellSearch.touching(n);if(sk!=null){if(housed.size()<12 && housed.add(sk.core())){
                        var mc=sk.core();switch(sk.kind()){case OUT_BARREL->{if(barrelPos==null)barrelPos=mc;}case OUT_POWDER->{if(powderPos==null)powderPos=mc;}case OUT_PRESS->{if(pressPos==null)pressPos=mc;}case OUT_RACK->{if(rackPos==null)rackPos=mc;}}
                        crossed.add(mc);for(var skin:sk.casing())if(ModuleCasings.metal(level.getBlockState(skin))&&stageSleeves.add(skin))pq.add(skin);
                    }continue;}
                }
                if(modules && stageSleeves.contains(cur) &&
                    (!isThinPipe(ns)&&!blockPath(ns).endsWith("copper_grate")&&!blockPath(ns).endsWith("copper_trapdoor")
                    ||stageSleeves.contains(n)||housed.contains(n)))continue;
                if (isPhysicalValve(ns)) {
                    if (!physValve) {
                        valvePos = n.immutable();
                        physValve = true;
                        valveOpenFromWorld = ns.hasProperty(BlockStateProperties.POWERED) && ns.getValue(BlockStateProperties.POWERED);
                    }
                    if (tapPos == null && ns.is(Blocks.TRIPWIRE_HOOK)) tapPos = n.immutable();
                    continue;
                }
                if (barrelPos == null && isBarrel(ns)) barrelPos = n.immutable();
                if (powderPos == null && isPowderTray(ns)) powderPos = n.immutable();
                if (pressPos == null && isPressBlock(ns)) pressPos = n.immutable();
                if(modules && StillCircuit.bridge(ns) && !crossed.contains(cur) && crossed.size()<16 && crossed.add(n))pq.add(n);
                if(modules && crossed.contains(cur) && !isThinPipe(ns) && !blockPath(ns).contains("trapdoor") && !blockPath(ns).contains("grate"))continue;
                if (!pipeSet.contains(n) && isPipeBlock(ns) && pipeSet.size() < MAX_PIPES) {
                    pipeSet.add(n.immutable());
                    pq.add(n.immutable());
                }
            }
        }

        // Output modules & physical valves right next to vat, collars, OR boiler shell!
        var touchList = new ArrayList<BlockPos>(vatSet.size() + shellSet.size());
        touchList.addAll(vatSet);
        touchList.addAll(shellSet);
        for (BlockPos base : touchList) {
            for (Direction d : Direction.values()) {
                BlockPos n = base.relative(d);
                if (vatSet.contains(n) || shellSet.contains(n) || !level.hasChunkAt(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (isPhysicalValve(ns)) {
                    if (!physValve) {
                        valvePos = n.immutable();
                        physValve = true;
                        valveOpenFromWorld = ns.hasProperty(BlockStateProperties.POWERED) && ns.getValue(BlockStateProperties.POWERED);
                    }
                    if (tapPos == null && ns.is(Blocks.TRIPWIRE_HOOK)) tapPos = n.immutable();
                }
                if (barrelPos == null && isBarrel(ns)) barrelPos = n.immutable();
                if (powderPos == null && isPowderTray(ns)) powderPos = n.immutable();
                if (pressPos == null && isPressBlock(ns)) pressPos = n.immutable();
            }
        }

        if (rackPos == null) {
            for (BlockPos p : pipeSet) {
                if (isRackBlock(level.getBlockState(p)) && p.getY() >= anchor.getY() + 1) {
                    rackPos = p; break;
                }
            }
        }

        // 5. Huge wooden barrel cask detection (-Barrel- ref: spruce/dark_oak planks, stairs, slabs, trapdoors, barrel).
        var caskSet = new LinkedHashSet<BlockPos>();
        if (barrelPos != null) {
            var cq = new ArrayDeque<BlockPos>();
            caskSet.add(barrelPos);
            cq.add(barrelPos);
            while (!cq.isEmpty() && caskSet.size() < MAX_CASK) {
                BlockPos cur = cq.poll();
                for (Direction d : Direction.values()) {
                    BlockPos n = cur.relative(d);
                    if (caskSet.contains(n) || vatSet.contains(n) || shellSet.contains(n) || !level.hasChunkAt(n)) continue;
                    if (Math.abs(n.getX() - barrelPos.getX()) > 3 || Math.abs(n.getZ() - barrelPos.getZ()) > 3 || Math.abs(n.getY() - barrelPos.getY()) > 3) continue;
                    BlockState ns = level.getBlockState(n);
                    if (isCaskBlock(ns) && caskSet.size() < MAX_CASK) {
                        caskSet.add(n.immutable());
                        cq.add(n.immutable());
                    } else if (tapPos == null && ns.is(Blocks.TRIPWIRE_HOOK)) {
                        tapPos = n.immutable();
                        if (!physValve) {
                            valvePos = n.immutable();
                            physValve = true;
                        }
                    }
                }
            }
            // Only classify as sculptural cask if at least 2 wood/barrel blocks are built together!
            if (caskSet.size() < 2) caskSet.clear();
        }

        // Also check tripwire hook taps right above a cauldron or stained-glass stream!
        if (tapPos == null && !caskSet.isEmpty()) {
            for (BlockPos cb : caskSet) {
                for (Direction d : HORIZONTAL) {
                    BlockPos n = cb.relative(d);
                    if (level.hasChunkAt(n) && level.getBlockState(n).is(Blocks.TRIPWIRE_HOOK)) {
                        tapPos = n.immutable();
                        break;
                    }
                }
                if (tapPos != null) break;
            }
        }

        // 6. Identify pipe joints & exhaust points (outdoor sky chimney OR submerged water scrubber).
        var joints = new ArrayList<BlockPos>(8);
        var exhausts = new ArrayList<Exhaust>(8);
        for (BlockPos p : pipeSet) {
            int pipeNbrs = 0, vatNbrs = 0, axes = 0;
            boolean axX = false, axY = false, axZ = false;
            boolean openAir = false, openWater = false;
            BlockPos bestAir = null, bestWater = null;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (!level.hasChunkAt(n)) continue;
                if (pipeSet.contains(n)) {
                    pipeNbrs++;
                    if (d.getAxis() == Direction.Axis.X) axX = true;
                    if (d.getAxis() == Direction.Axis.Y) axY = true;
                    if (d.getAxis() == Direction.Axis.Z) axZ = true;
                } else if (vatSet.contains(n) || collarSet.contains(n) || shellSet.contains(n)) {
                    vatNbrs++;
                } else {
                    BlockState ns = level.getBlockState(n);
                    if (ns.is(Blocks.WATER) || (isCauldron(ns) && waterLevel(ns) > 0 && !vatSet.contains(n))) {
                        openWater = true;
                        if (bestWater == null) bestWater = n.immutable();
                    } else if ((ns.isAir() || blockPath(ns).contains("trapdoor")) && d != Direction.DOWN) {
                        openAir = true;
                        if (bestAir == null || d == Direction.UP) bestAir = n.immutable();
                    }
                }
            }
            if (axX) axes++; if (axY) axes++; if (axZ) axes++;
            if ((axes >= 2 || pipeNbrs >= 3 || (pipeNbrs == 1 && vatNbrs == 1)) && joints.size() < 8) joints.add(p);
            // Connected ports are sealed. They do not vent to the nearest air block.
            if (modules) for(var d:Direction.values()){
                var q=p.relative(d);
                if(stageSleeves.contains(q)||crossed.contains(q))vatNbrs++;
            }
            if (pipeNbrs <= 1 && (!modules||pipeNbrs+vatNbrs<2||openWater) && exhausts.size() < 8) {
                if (openWater && bestWater != null) {
                    exhausts.add(new Exhaust(bestWater, EXHAUST_WATER));
                } else if (openAir && bestAir != null) {
                    boolean sky = BrewRoomManager.isOpenToSky(level, bestAir);
                    exhausts.add(new Exhaust(bestAir, sky ? EXHAUST_OUTDOOR : EXHAUST_INDOOR));
                }
            }
        }

        // Virtual brass wheel mounts on first joint, else first pipe, else vat anchor rim.
        if (!physValve) {
            if (!joints.isEmpty()) valvePos = joints.getFirst();
            else if (!pipeSet.isEmpty()) valvePos = pipeSet.iterator().next();
            else valvePos = anchor;
        }

        // 7. Pick boiler front face (prefers lever/furnace side, else most open air direction).
        Direction bestFront = Direction.SOUTH;
        int bestScore = -1;
        for (Direction d : HORIZONTAL) {
            int score = 0;
            for (BlockPos s : shellSet) {
                BlockState ss = level.getBlockState(s);
                if (ss.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && ss.getValue(BlockStateProperties.HORIZONTAL_FACING) == d) {
                    score += 3;
                }
                BlockPos out = s.relative(d);
                if (level.hasChunkAt(out)) {
                    BlockState os = level.getBlockState(out);
                    if (os.isAir()) score += 2;
                    if (isPhysicalValve(os)) score += 6;
                }
            }
            if (score > bestScore) { bestScore = score; bestFront = d; }
        }

        if(modules){
            valvePos=FactoryFittings.safety(level,vats,shellSet,collarSet,valvePos);
            // A virtual valve is frequently the anchor itself. Treating it as a lever
            // hands vanilla all clicks at that vat, including ingredients and collection.
            physValve=valvePos!=null&&isPhysicalValve(level.getBlockState(valvePos));
            if(valvePos==null)valvePos=anchor;
            valveOpenFromWorld=physValve&&level.getBlockState(valvePos).getOptionalValue(BlockStateProperties.POWERED).orElse(false);
        }
        if(physValve&&valvePos!=null){
            var mount=level.getBlockState(valvePos);
            if(mount.hasProperty(BlockStateProperties.HORIZONTAL_FACING))bestFront=mount.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        float ox = oxCount == 0 ? 0f : oxSum / oxCount;
        byte styleKind;
        if (caskSet.size() >= 6 && shellSet.size() < 6) styleKind = STYLE_CASK;
        else if (ox >= 0.45f) styleKind = STYLE_OXIDIZED;
        else if (forgeCount > copperCount + 1) styleKind = STYLE_FORGE;
        else styleKind = STYLE_COPPER;

        var pipes = new ArrayList<>(pipeSet);
        var collars = new ArrayList<>(collarSet);
        var shell = new ArrayList<>(shellSet);
        var glass = new ArrayList<>(glassSet);
        var cask = new ArrayList<>(caskSet);

        var branches=new ArrayList<Branch>();
        if(modules){
            var declared=new HashSet<BlockPos>(crossed);declared.addAll(housed);var sorted=declared.stream().sorted().toList();
            for(var p:sorted){if(branches.size()>=12||!level.hasChunkAt(p)||p.equals(barrelPos)||p.equals(powderPos)||p.equals(pressPos)||p.equals(rackPos))continue;
                var st=level.getBlockState(p);int k=ModuleCasings.kind(st);if(k!=OUT_BARREL&&k!=OUT_POWDER&&k!=OUT_PRESS)continue;
                boolean joined=housed.contains(p);for(var dir:Direction.values()){var n=p.relative(dir);if(!pipeSet.contains(n))continue;var ns=level.getBlockState(n);
                 if(!ns.is(Blocks.HOPPER)&&isThinPipe(ns)&&!ModuleCasings.part(ns)){joined=true;break;}}
                if(joined)branches.add(new Branch(p.immutable(),k));}
        }
        return new Topology(anchor, vats, heatBeds, collars, pipes, joints, shell, glass, cask,
            valvePos, tapPos, physValve, valveOpenFromWorld, exhausts,
            barrelPos, powderPos, rackPos, pressPos,
            heatPower, shellBonus, ox, soul, maxWater,
            (byte) bestFront.get3DDataValue(), styleKind, hasMixer, hasAutoMixer,List.copyOf(branches));
    }
}

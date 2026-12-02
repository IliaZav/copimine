package me.copimine.endevent.runtime;

import me.copimine.endevent.domain.RiftRamTowerLayout;
import me.copimine.endevent.domain.RiftRamTowerLayout.Masonry;
import me.copimine.endevent.runtime.RiftRamTerrain.Cell;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockSupport;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Construction and the lava forge share one admission window on the main tower. */
final class RiftRamSiege {
    private static final int WALL_LIFE = 300;
    private static final int ROUTE_RADIUS = 29;
    private static final int RUN_UP = 10;

    record Hit(int slot, double fraction) { }
    private enum Phase { WARNING, BUILDING, SOLID, COLLAPSING }

    private static final class Cast {
        final int slot;
        final Map<Cell, Material> edits;
        final Masonry structure;
        final boolean temporary;
        final Location warning;
        Phase phase = Phase.WARNING;
        int nextTick;

        Cast(int slot, Map<Cell, Material> edits, Masonry structure,
             boolean temporary, Location warning, int nextTick) {
            this.slot = slot;
            this.edits = edits;
            this.structure = structure;
            this.temporary = temporary;
            this.warning = warning;
            this.nextTick = nextTick;
        }

        boolean forge() {
            return structure == null;
        }
    }

    private record Point(int x, int z) {
        Point step(int dx, int dz) { return new Point(x + dx, z + dz); }
    }

    private final RiftRamEncounter.Host host;
    private final Location tower;
    private final World world;
    private final Map<Integer, Cast> casts = new LinkedHashMap<>();
    private final Set<Integer> forged = new HashSet<>();
    private int stage;
    private int nextCast;
    private int constructionCount;
    private boolean cooling;

    RiftRamSiege(RiftRamEncounter.Host host, Location tower, int stage, int tick) {
        this.host = host;
        this.tower = tower.clone();
        world = tower.getWorld();
        this.stage = stage;
        nextCast = tick + 28;
    }

    boolean busy() {
        return casts.values().stream().anyMatch(cast -> cast.phase == Phase.WARNING || cast.phase == Phase.BUILDING);
    }

    boolean clean() {
        return casts.isEmpty();
    }

    void stage(int next, int tick) {
        stage = next;
        if (stage < 2) return;
        for (Cast cast : casts.values()) {
            if (cast.forge()) continue;
            cast.phase = Phase.COLLAPSING;
            cast.nextTick = tick + 25;
            warn(cast, host.players());
        }
        nextCast = tick + 30;
    }

    void cool(int tick) {
        cooling = true;
        for (Cast cast : casts.values()) {
            cast.phase = Phase.COLLAPSING;
            cast.nextTick = tick + (cast.forge() ? 40 : 0);
            if (cast.forge()) {
                world.playSound(cast.warning, Sound.BLOCK_FIRE_EXTINGUISH, 1.45F, .55F);
                warn(cast, host.players());
            }
        }
    }

    void tick(int tick, Ravager ram, List<Player> players, boolean mayBegin) {
        for (Cast cast : new ArrayList<>(casts.values())) {
            switch (cast.phase) {
                case WARNING -> {
                    if (tick >= cast.nextTick) {
                        if (ram != null && safe(cast, ram, players)
                                && host.beginSiegeTerrain(cast.slot, world, cast.edits)) {
                            cast.phase = Phase.BUILDING;
                            world.playSound(cast.warning, Sound.BLOCK_DEEPSLATE_BREAK, 1.65F, .63F);
                        } else {
                            casts.remove(cast.slot);
                        }
                    } else if (tick % 8 == 0) {
                        warn(cast, players);
                    }
                }
                case BUILDING -> {
                    RiftRamTerrain.Progress progress = host.advanceSiegeTerrain(cast.slot);
                    if (progress == RiftRamTerrain.Progress.SOLID) {
                        cast.phase = Phase.SOLID;
                        if (cast.forge()) forged.add(cast.slot);
                        cast.nextTick = cast.temporary ? tick + WALL_LIFE : Integer.MAX_VALUE;
                        world.playSound(cast.warning, cast.forge() ? Sound.BLOCK_LAVA_POP
                                : Sound.BLOCK_DEEPSLATE_PLACE, 1.6F, .54F);
                    } else if (progress == RiftRamTerrain.Progress.FAILED) {
                        cast.phase = Phase.COLLAPSING;
                        cast.nextTick = tick;
                    }
                }
                case SOLID -> {
                    if (tick >= cast.nextTick) retire(cast);
                }
                case COLLAPSING -> {
                    if (tick >= cast.nextTick) {
                        if (!retire(cast)) cast.nextTick = tick + 10;
                    }
                }
            }
        }
        if (cooling || !mayBegin || busy() || tick < nextCast || players.isEmpty()) return;
        int forgeSlot = RiftRamTerrain.STRUCTURE_SLOTS + stage;
        Cast next = forged.contains(forgeSlot) ? null : planForge(forgeSlot, tick, ram, players);
        if (next == null && stage < 2) next = planConstruction(tick, ram, players);
        nextCast = tick + (next == null ? 72 : 105);
        if (next == null) return;
        casts.put(next.slot, next);
        cue(next, players);
    }

    Hit firstContact(Location from, Vector motion, BoundingBox body) {
        Hit earliest = null;
        for (Cast cast : casts.values()) {
            if (cast.forge() || cast.phase != Phase.SOLID && cast.phase != Phase.COLLAPSING) continue;
            double fraction = RiftRamTowerLayout.contact(from.getX(), from.getY(), from.getZ(),
                    motion.getX(), motion.getY(), motion.getZ(),
                    body.getWidthX() * .5D, body.getHeight(), body.getWidthZ() * .5D, cast.structure);
            if (Double.isFinite(fraction) && (earliest == null || fraction < earliest.fraction))
                earliest = new Hit(cast.slot, fraction);
        }
        return earliest;
    }

    boolean shatter(Hit hit, List<Player> players) {
        Cast cast = casts.get(hit.slot);
        if (cast == null || !retire(cast)) return false;
        world.playSound(cast.warning, Sound.BLOCK_DEEPSLATE_BREAK, 1.8F, .52F);
        for (Player player : players) {
            if (near(player, cast.warning))
                player.spawnParticle(Particle.BLOCK, cast.warning.clone().add(0, 1, 0), 52, 1.7, .8, 1.7,
                        .11D, Material.POLISHED_BLACKSTONE_BRICKS.createBlockData());
        }
        return true;
    }

    boolean close() {
        boolean clean = true;
        for (Cast cast : new ArrayList<>(casts.values())) clean &= retire(cast);
        return clean;
    }

    private boolean retire(Cast cast) {
        if (!host.clearSiegeTerrain(cast.slot)) return false;
        casts.remove(cast.slot);
        return true;
    }

    private Cast planConstruction(int tick, Ravager ram, List<Player> players) {
        int slot = 0;
        while (casts.containsKey(slot) && slot < RiftRamTerrain.STRUCTURE_SLOTS) slot++;
        if (slot >= RiftRamTerrain.STRUCTURE_SLOTS) return null;
        boolean wall = constructionCount % 2 == 0;
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = (constructionCount + attempt) * 2.399963D;
            double distance = 10D + attempt % 3 * 2.0D;
            Location at = tower.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
            if (at.distanceSquared(ram.getLocation()) < 36D) continue;
            boolean horizontal = Math.abs(Math.sin(angle)) > Math.abs(Math.cos(angle));
            int width = wall ? (horizontal ? 7 : 1) : 3;
            int depth = wall ? (horizontal ? 1 : 7) : 3;
            int height = wall ? 3 : 6;
            int x = at.getBlockX() - width / 2;
            int y = at.getBlockY();
            int z = at.getBlockZ() - depth / 2;
            Masonry box = new Masonry(RiftRamTowerLayout.Section.CONSTRUCTION,
                    RiftRamTowerLayout.Finish.BRICK, x, y, z, width, height, depth);
            Map<Cell, Material> edits = new LinkedHashMap<>();
            for (int layer = 0; layer < height; layer++) {
                for (int column = x; column < x + width; column++) {
                    for (int row = z; row < z + depth; row++) {
                        Material finish = layer == height - 1 ? Material.DEEPSLATE_TILES
                                : layer == 0 ? Material.CHISELED_POLISHED_BLACKSTONE
                                : Material.POLISHED_BLACKSTONE_BRICKS;
                        edits.put(new Cell(column, y + layer, row), finish);
                    }
                }
            }
            Cast cast = new Cast(slot, edits, box, wall, at, tick + 30);
            if (safe(cast, ram, players)) {
                constructionCount++;
                return cast;
            }
        }
        return null;
    }

    private Cast planForge(int slot, int tick, Ravager ram, List<Player> players) {
        Location core = host.core();
        if (core == null) return null;
        double outward = Math.atan2(tower.getZ() - core.getZ(), tower.getX() - core.getX());
        Map<Cell, Material> edits = new LinkedHashMap<>();
        int channels = stage == 0 ? 2 : 1;
        Location warning = null;
        for (int channel = 0; channel < channels; channel++) {
            double turn = switch (stage) {
                case 0 -> channel == 0 ? -.67D : .81D;
                case 1 -> -1.43D;
                default -> 1.66D;
            };
            double angle = outward + turn;
            int length = stage == 0 ? 22 : 25;
            for (int step = 0; step < length; step++) {
                // Leave a full-width crossing between each of the channel's connected segments.
                if (step >= 7 && step <= 12) continue;
                double lateral = Math.sin(step * .23D + channel) * 2.1D;
                Location spine = offset(angle, step + 6D, lateral);
                int before = edits.size();
                for (int lane = -1; lane <= 1; lane++) {
                    Location point = spine.clone().add(-Math.sin(angle) * lane, 0, Math.cos(angle) * lane);
                    addForgeCell(edits, point);
                }
                if (warning == null && edits.size() > before) warning = spine;
                if (step == 4 || step == 16 || step == 19) {
                    for (int branch = 1; branch <= 5; branch++) {
                        double bank = (step % 3 == 1 ? 1D : -1D) * branch * .86D;
                        addForgeCell(edits, offset(angle, step + 6D + branch * .55D, lateral + bank));
                        addForgeCell(edits, offset(angle, step + 7D + branch * .55D, lateral + bank));
                    }
                }
            }
        }
        if (warning == null || edits.size() < 24) return null;
        Cast cast = new Cast(slot, edits, null, false, warning, tick + 40);
        return safe(cast, ram, players) ? cast : null;
    }

    private Location offset(double angle, double ahead, double lateral) {
        return tower.clone().add(Math.cos(angle) * ahead - Math.sin(angle) * lateral, -1,
                Math.sin(angle) * ahead + Math.cos(angle) * lateral);
    }

    private void addForgeCell(Map<Cell, Material> edits, Location at) {
        Cell cell = Cell.of(at);
        Location above = at.clone().add(0, 1, 0);
        if (!cell.loaded(world) || !host.inArena(above) || host.protectedCell(at)
                || host.protectedCell(above) || !above.getBlock().getType().isAir()) return;
        Block floor = cell.block(world);
        Block foundation = floor.getRelative(BlockFace.DOWN);
        if (!RiftRamTerrain.excavatable(floor.getType()) || !RiftRamTerrain.excavatable(foundation.getType())
                || !foundation.getBlockData().isFaceSturdy(BlockFace.UP, BlockSupport.FULL)) return;
        edits.put(cell, Material.LAVA);
    }

    private boolean safe(Cast cast, Ravager ram, List<Player> players) {
        if (!ram.isValid() || ram.isDead()) return false;
        if (cast.forge()) {
            for (Cell cell : cast.edits.keySet()) {
                Location at = new Location(world, cell.x() + .5D, cell.y() + 1, cell.z() + .5D);
                if (!RiftRamTerrain.excavatable(cell.block(world).getType()) || !at.getBlock().getType().isAir()
                        || ram.getLocation().distanceSquared(at) < 9D
                        || players.stream().anyMatch(player -> player.getWorld().equals(world)
                                && player.getLocation().distanceSquared(at) < 4D)) return false;
            }
        } else {
            Masonry box = cast.structure;
            BoundingBox volume = new BoundingBox(box.x(), box.y(), box.z(), box.x() + box.width(),
                    box.y() + box.height(), box.z() + box.depth());
            if (!world.getNearbyEntities(volume.expand(.85D, 0D, .85D),
                    actor -> actor instanceof LivingEntity && actor.isValid() && !actor.isDead()).isEmpty()) return false;
            for (Cell cell : cast.edits.keySet()) {
                Location at = new Location(world, cell.x() + .5D, cell.y(), cell.z() + .5D);
                if (!cell.loaded(world) || !host.inArena(at) || host.protectedCell(at)
                        || !cell.block(world).getType().isAir()) return false;
                if (cell.y() == box.y() && !at.subtract(0, 1, 0).getBlock().getBlockData()
                        .isFaceSturdy(BlockFace.UP, BlockSupport.FULL)) return false;
            }
        }
        return hasApproach(cast, ram, players);
    }

    private boolean hasApproach(Cast cast, Ravager ram, List<Player> players) {
        Point centre = new Point(tower.getBlockX(), tower.getBlockZ());
        int feetY = tower.getBlockY();
        BoundingBox body = ram.getBoundingBox();
        int height = (int) Math.ceil(body.getHeight());
        int radius = (int) Math.ceil(Math.max(body.getWidthX(), body.getWidthZ()) * .5D - .5D);
        Map<Point, Boolean> columns = new HashMap<>();
        java.util.function.Predicate<Point> wide = point -> {
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                if (!columns.computeIfAbsent(point.step(dx, dz), column -> columnOpen(column, feetY, height, cast)))
                    return false;
            }
            return true;
        };
        Point start = new Point(ram.getLocation().getBlockX(), ram.getLocation().getBlockZ());
        if (!wide.test(start)) return false;
        Set<Point> lures = new HashSet<>();
        for (int[] face : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int near = 4 + radius;
            boolean clear = true;
            for (int step = near; step <= near + RUN_UP; step++) {
                if (!wide.test(centre.step(face[0] * step, face[1] * step))) { clear = false; break; }
            }
            if (clear) lures.add(centre.step(face[0] * (near + RUN_UP), face[1] * (near + RUN_UP)));
        }
        if (lures.isEmpty() || !reachable(start, centre, lures, wide)) return false;
        java.util.function.Predicate<Point> walk = point -> columnOpen(point, feetY, 2, cast);
        for (Player player : players) {
            if (player.getWorld() != world || player.isDead()) continue;
            Location at = player.getLocation();
            if (Math.abs(at.getY() - feetY) > 2D) continue;
            Point feet = new Point(at.getBlockX(), at.getBlockZ());
            if (!walk.test(feet)) continue; // An open floor route cannot start on pre-existing terrain.
            if (Math.abs(feet.x - centre.x) > ROUTE_RADIUS - 1
                    || Math.abs(feet.z - centre.z) > ROUTE_RADIUS - 1) continue;
            if (!reachable(feet, centre, lures, walk)) return false;
        }
        return true;
    }

    private boolean columnOpen(Point point, int feetY, int height, Cast cast) {
        Cell floor = new Cell(point.x, feetY - 1, point.z);
        if (!floor.loaded(world) || cast.edits.containsKey(floor)
                || !floor.block(world).getBlockData().isFaceSturdy(BlockFace.UP, BlockSupport.FULL)) return false;
        for (int y = feetY; y < feetY + height; y++) {
            Cell cell = new Cell(point.x, y, point.z);
            if (cast.edits.containsKey(cell) || !host.inArena(new Location(world, point.x + .5D, y, point.z + .5D)))
                return false;
            Block block = cell.block(world);
            if (!block.isPassable() || block.isLiquid()) return false;
        }
        return true;
    }

    private static boolean reachable(Point start, Point centre, Set<Point> goals, java.util.function.Predicate<Point> open) {
        ArrayDeque<Point> queue = new ArrayDeque<>();
        Set<Point> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty() && seen.size() <= 3600) {
            Point point = queue.removeFirst();
            if (goals.contains(point)) return true;
            for (int[] direction : steps) {
                Point next = point.step(direction[0], direction[1]);
                if (Math.abs(next.x - centre.x) > ROUTE_RADIUS || Math.abs(next.z - centre.z) > ROUTE_RADIUS
                        || !seen.add(next) || !open.test(next)) continue;
                queue.addLast(next);
            }
        }
        return false;
    }

    private void cue(Cast cast, List<Player> players) {
        Location source = tower.clone().add(0, cast.forge() ? 2 : RiftRamTowerLayout.CONSTRUCTION_HEIGHT, 0);
        world.playSound(source, cast.forge() ? Sound.BLOCK_LAVA_AMBIENT : Sound.BLOCK_PISTON_EXTEND, 2.1F, .47F);
        for (int step = 0; step <= 14; step++) {
            double t = step / 14D;
            Location pulse = source.clone().add(cast.warning.toVector().subtract(source.toVector()).multiply(t))
                    .add(0, t * (1D - t) * 6D, 0);
            for (Player player : players) {
                if (near(player, pulse)) player.spawnParticle(cast.forge() ? Particle.FLAME : Particle.ELECTRIC_SPARK,
                        pulse, 4, .18D, .18D, .18D, .01D);
            }
        }
        warn(cast, players);
    }

    private void warn(Cast cast, List<Player> players) {
        int sample = 0;
        for (Cell cell : cast.edits.keySet()) {
            if (cast.forge() ? sample++ % 4 != 0 : cell.y() != cast.structure.y()) continue;
            Location effect = new Location(world, cell.x() + .5D, cell.y() + (cast.forge() ? 1.06D : .08D),
                    cell.z() + .5D);
            for (Player player : players) {
                if (near(player, effect)) player.spawnParticle(cast.forge() ? Particle.SMOKE : Particle.ASH,
                        effect, 3, .24D, .08D, .24D, .01D);
            }
        }
    }

    private static boolean near(Player player, Location at) {
        return player.getWorld().equals(at.getWorld()) && player.getLocation().distanceSquared(at) <= 48D * 48D;
    }
}

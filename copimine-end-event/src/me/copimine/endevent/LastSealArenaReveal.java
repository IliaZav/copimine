package me.copimine.endevent;

import me.copimine.endevent.runtime.MobileLastSeal;

import me.copimine.endevent.domain.ArenaEvacuationLadderPolicy;
import me.copimine.endevent.domain.LastSealSceneCompositionPolicy;
import me.copimine.endevent.domain.LastSealStructuralGeometryPolicy;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Changes only the cells pinned by a site plan. The journal also owns recovery without that plan. */
final class LastSealArenaReveal {
    static final int DURATION_TICKS = MobileLastSeal.REVEAL_TICKS;
    // The approved site mask is authored, not generated, so the ceiling has to
    // cover the full square->circle transformation: the concealed corridor plus
    // the four authored inner-square wall partitions (a 67x60 face pair on each
    // side is ~16.3k cells). The V6/V7 audit requires "the exact mask" be honoured
    // in bounded batches, never that a real mask be rejected for exceeding a
    // guess. BATCH bounds world writes per five-tick invocation, and the
    // 64-chunk span guard still
    // bounds chunk spread (the square alone spans 36 chunks), and MAX_BYTES
    // below bounds the journal/plan one atomic recovery can carry.
    static final int MAX_CELLS = 20_000;
    static final int MAX_BYTES = 3_000_000;
    private static final String VERSION = "last-seal-v1";
    private static final String VERSION_V2 = "last-seal-v2";
    private static final int BATCH = 512;
    private static final int FALL_TICKS = 22;
    private static final int ASCENT_TICKS = 54;

    record Square(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        boolean horizontal(int x, int z) { return x >= minX && x <= maxX && z >= minZ && z <= maxZ; }
        boolean contains(Location at) {
            return horizontal(at.getBlockX(), at.getBlockZ()) && at.getBlockY() >= minY && at.getBlockY() <= maxY;
        }
    }
    record Cell(int x, int y, int z) {
        Block block(World world) { return world.getBlockAt(x, y, z); }
        Location at(World world) { return new Location(world, x + .5, y, z + .5); }
        boolean loaded(World world) { return world.isChunkLoaded(x >> 4, z >> 4); }
    }
    private record Change(String kind, Cell cell, String original) {
        boolean wall() { return !kind.equals("fissure"); }
    }
    record CocoonPlacement(Location centre, Location hoverFeet, float radius) {}

    record Plan(UUID worldId, int x, int z, int radius, int floor, int rescueY, Cell landing,
                String digest, List<Change> changes, Square protectedSafeZone) {
        boolean horizontal(double px, double pz) {
            double dx = px - x - .5, dz = pz - z - .5;
            return dx * dx + dz * dz <= (double) radius * radius;
        }
    }
    private record CollapseCell(Change change, int tick) { }
    private record Fragment(BlockDisplay display, Transformation lift, Transformation apex, Transformation fall, long start, long end) { }

    private final Path planPath;
    private final Path coreVisuals;
    private final Path journal;
    private final List<Fragment> fragments = new ArrayList<>();
    private final LastSealSceneComposer environment = new LastSealSceneComposer();
    private boolean environmentStarted;
    private int environmentAttempts;
    private long nextEnvironmentAttempt;
    private boolean revealEffectsDegraded;

    LastSealSceneComposer environment() { return environment; }
    private List<CollapseCell> collapse = List.of();
    private Plan plan;
    private Square square;
    private long owner;
    private long startTick;
    private int next;
    private int lastBeat = -1;
    private boolean open;
    private long ascentStartTick = Long.MIN_VALUE;

    LastSealArenaReveal(Path directory) {
        planPath = directory.resolve("last-seal-arena.tsv");
        coreVisuals = directory.resolve("last-seal-core-visuals.tsv");
        journal = directory.resolve("last-seal-arena-journal.tsv");
    }

    boolean configured() { return Files.exists(planPath); }
    boolean needsRecovery() { return Files.exists(journal); }

    Plan preview(World world, Location core, Square original, Square corridor, Square safeZone,
                 Predicate<Location> protectedCell)
            throws IOException {
        return inspect(world, core, original, corridor, safeZone, protectedCell, null, false);
    }

    Plan previewBound(World world, Location core, Square original, Square corridor, Square safeZone,
                      Predicate<Location> protectedCell, String eventId) throws IOException {
        return inspect(world, core, original, corridor, safeZone, protectedCell, eventId, false);
    }

    Plan publishedGeometry(World world, Location core, Square original, Square corridor, Square safeZone,
                           Predicate<Location> protectedCell) throws IOException {
        return inspect(world, core, original, corridor, safeZone, protectedCell, null, false, true);
    }

    void bindCoreVisuals(World world, Location core, Square original, Square corridor, Square safeZone,
                         Predicate<Location> protectedCell, String eventId, String approved) throws IOException {
        if (needsRecovery() || plan != null || eventId == null || eventId.isBlank()) throw new IOException("unfinished Last Seal recovery");
        Plan captured = inspect(world, core, original, corridor, safeZone, protectedCell, null, true);
        if (!captured.digest().equalsIgnoreCase(approved)) throw new IOException("structural mask is not approved");
        String body = encodeChanges(captured.changes());
        String header = String.join("\t", "last-seal-core-v1", eventId, captured.digest(),
                digest(body.getBytes(StandardCharsets.UTF_8)));
        writeAtomic(coreVisuals, header + "\n" + body, true);
    }

    private Plan inspect(World world, Location core, Square original, Square corridor, Square safeZone,
                         Predicate<Location> protectedCell, String eventId, boolean capture) throws IOException {
        return inspect(world, core, original, corridor, safeZone, protectedCell, eventId, capture, false);
    }

    private Plan inspect(World world, Location core, Square original, Square corridor, Square safeZone,
                         Predicate<Location> protectedCell, String eventId, boolean capture,
                         boolean structuralOnly) throws IOException {
        if (world == null || core == null || original == null) throw new IOException("arena layout is unavailable");
        byte[] bytes = readBounded(planPath);
        List<String> lines = java.util.Arrays.asList(new String(bytes, StandardCharsets.UTF_8).split("\\R"));
        if (lines.isEmpty()) throw new IOException("missing Last Seal header");
        String[] header = lines.getFirst().split("\t", -1);
        try {
            if (header.length != 11 || !VERSION.equals(header[0])) throw new IOException("invalid Last Seal header");
            UUID id = UUID.fromString(header[1]);
            int x = number(header[2]), z = number(header[3]), radius = number(header[4]);
            int floor = number(header[5]), rescueY = number(header[6]);
            Cell landing = new Cell(number(header[7]), number(header[8]), number(header[9]));
            int expectedCount = number(header[10]);
            if (!world.getUID().equals(id) || core.getBlockX() != x || core.getBlockZ() != z
                    || radius < 8 || radius > 96 || floor < world.getMinHeight() + 5 || floor >= world.getMaxHeight() - 3
                    || rescueY < world.getMinHeight() + 4 || rescueY >= floor || expectedCount < 1 || expectedCount > MAX_CELLS
                    || !original.contains(landing.at(world)) || !structuralOnly && !safeLanding(landing, world)) {
                throw new IOException("world, Core, radius or rescue landing is invalid");
            }
            if ((corridor == null) != (safeZone == null))
                throw new IOException("concealed corridor and protected safe zone must both be configured");
            byte[] approval = corridor == null ? bytes
                    : (new String(bytes, StandardCharsets.UTF_8) + "\n" + corridor + "\n" + safeZone)
                            .getBytes(StandardCharsets.UTF_8);
            Plan candidate = new Plan(id, x, z, radius, floor, rescueY, landing, digest(approval), List.of(), safeZone);
            for (int sx : new int[]{original.minX(), original.maxX()}) {
                for (int sz : new int[]{original.minZ(), original.maxZ()}) {
                    if (!candidate.horizontal(sx + .5, sz + .5))
                        throw new IOException("the approved outer hall must enclose the four square corners");
                }
            }
            List<Change> changes = parseChanges(lines.subList(1, lines.size()));
            if (eventId != null && Files.exists(coreVisuals)) {
                changes = readCoreVisuals(changes, eventId, candidate.digest());
            }
            if (safeZone != null && safeZone.contains(landing.at(world)))
                throw new IOException("rescue landing cannot be in the protected safe zone");
            if (changes.size() != expectedCount || changes.stream().noneMatch(Change::wall))
                throw new IOException("wrong cell count or no wall segment");
            LastSealStructuralGeometryPolicy.Box squareBox = new LastSealStructuralGeometryPolicy.Box(
                    original.minX(), original.minY(), original.minZ(),
                    original.maxX(), original.maxY(), original.maxZ());
            LastSealStructuralGeometryPolicy.Box corridorBox = corridor == null ? null
                    : new LastSealStructuralGeometryPolicy.Box(corridor.minX(), corridor.minY(),
                            corridor.minZ(), corridor.maxX(), corridor.maxY(), corridor.maxZ());
            List<Change> visualStates = capture ? new ArrayList<>(changes.size()) : changes;
            for (Change change : changes) {
                Cell cell = change.cell();
                Location at = cell.at(world);
                boolean geometry = LastSealStructuralGeometryPolicy.cellKindApproved(
                        change.kind(), cell.x(), cell.y(), cell.z(), squareBox, floor, corridorBox);
                if (!geometry || !world.getWorldBorder().isInside(at)
                        || !candidate.horizontal(at.getX(), at.getZ()) || protectedCell.test(at)
                        || safeZone != null && safeZone.contains(at)) throw new IOException("unapproved or protected cell " + cell);
                if (structuralOnly) continue;
                if (!ensureLoaded(world, cell)) throw new IOException("unloaded cell " + cell);
                Block block = cell.block(world);
                String actual = block.getBlockData().getAsString();
                if (!block.getType().isSolid() || block.getState(false) instanceof TileState
                        || !capture && !actual.equals(change.original())) {
                    throw new IOException("site no longer matches original block at " + cell);
                }
                if (capture) visualStates.add(new Change(change.kind(), cell, actual));
            }
            return new Plan(id, x, z, radius, floor, rescueY, landing, candidate.digest(), List.copyOf(visualStates), safeZone);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("invalid Last Seal plan", invalid);
        }
    }

    private List<Change> readCoreVisuals(List<Change> structural, String eventId, String maskDigest)
            throws IOException {
        String encoded = new String(readBounded(coreVisuals), StandardCharsets.UTF_8);
        int end = encoded.indexOf('\n');
        if (end < 1) throw new IOException("missing core visual header");
        String[] header = encoded.substring(0, end).split("\t", -1);
        if (header.length != 4 || !header[0].equals("last-seal-core-v1"))
            throw new IOException("invalid core visual header");
        if (!header[1].equals(eventId)) return structural;
        String body = encoded.substring(end + 1);
        if (!header[2].equals(maskDigest) || !header[3].equals(digest(body.getBytes(StandardCharsets.UTF_8))))
            throw new IOException("core visual snapshot does not match the approved mask");
        List<Change> captured = parseChanges(java.util.Arrays.asList(body.split("\\R")));
        if (captured.size() != structural.size()) throw new IOException("core visual cell count changed");
        for (int i = 0; i < structural.size(); i++) {
            Change expected = structural.get(i), visual = captured.get(i);
            if (!expected.kind().equals(visual.kind()) || !expected.cell().equals(visual.cell()))
                throw new IOException("core visual cell outside the approved mask");
        }
        return captured;
    }

    void begin(Plan checked, Square original, String approved, long generation, long tick) throws IOException {
        if (plan != null || needsRecovery() || !checked.digest().equalsIgnoreCase(approved))
            throw new IOException("missing approval for the exact manifest or unfinished recovery");
        writeJournal(checked, original);
        plan = checked;
        collapse = checked.changes().stream()
                .map(change -> new CollapseCell(change, collapseTick(checked, change)))
                .sorted(Comparator.comparingInt(CollapseCell::tick))
                .toList();
        open = false;
        square = original;
        owner = generation;
        startTick = tick;
        next = 0;
        lastBeat = -1;
        ascentStartTick = Long.MIN_VALUE;
    }

    boolean active(long generation) { return plan != null && owner == generation; }
    boolean playing(long generation, long tick) {
        return active(generation) && (!open || tick - startTick < DURATION_TICKS);
    }
    Plan opened(long generation) { return active(generation) && open ? plan : null; }
    /**
     * The authored plan the attempt is running with, whether or not the hall
     * has been revealed yet. V7-80 needs the final hall radius before the
     * reveal to announce the whole transfer volume at bind time.
     */
    Plan plan() { return plan; }
    boolean sceneReady(long generation) { return active(generation) && environmentStarted; }
    boolean ascensionStarted(long generation) {
        return active(generation) && ascentStartTick != Long.MIN_VALUE;
    }

    double ascentProgress(long generation, long tick) {
        return ascensionStarted(generation) ? Math.clamp((tick - ascentStartTick) / (double) ASCENT_TICKS, 0, 1) : 0;
    }

    boolean takeAscension(long generation, long tick) {
        if (!active(generation) || !open || !environmentStarted
                || ascensionStarted(generation) || tick - startTick < 162) return false;
        ascentStartTick = tick;
        return true;
    }

    boolean protects(Location at, long generation) {
        return active(generation) && plan.protectedSafeZone() != null && at.getWorld() != null
                && at.getWorld().getUID().equals(plan.worldId()) && plan.protectedSafeZone().contains(at);
    }

    boolean contains(Location at, long generation) {
        return active(generation) && open && at.getWorld() != null && at.getWorld().getUID().equals(plan.worldId())
                && (plan.protectedSafeZone() == null || !plan.protectedSafeZone().contains(at))
                && plan.horizontal(at.getX(), at.getZ()) && at.getY() >= plan.floor()
                && at.getY() < square.maxY() + 1.0;
    }

    void tick(World world, Location core, long generation, long now,
              Predicate<Location> protectedCell) throws IOException {
        if (!active(generation)) return;
        if (!world.getUID().equals(plan.worldId())) throw new IOException("arena world changed");
        fragments.removeIf(fragment -> {
            if (fragment.display().isValid() && now >= fragment.start()) {
                long elapsed = now - fragment.start();
                boolean lift = elapsed < 10;
                boolean suspend = !lift && elapsed < 20;
                int duration = lift ? 10 : suspend ? 9 : FALL_TICKS;
                if (fragment.display().getInterpolationDuration() != duration) runRevealEffect(() -> {
                    fragment.display().setInterpolationDelay(0);
                    fragment.display().setInterpolationDuration(duration);
                    fragment.display().setTransformation(lift ? fragment.lift() : suspend ? fragment.apex() : fragment.fall());
                    if (suspend) {
                        Location tip = fragment.display().getLocation().add(
                                fragment.lift().getTranslation().x, fragment.lift().getTranslation().y,
                                fragment.lift().getTranslation().z);
                        world.spawnParticle(Particle.END_ROD, tip, 2, .14, .14, .14, .03);
                    }
                });
            }
            if (fragment.end() > now) return false;
            fragment.display().remove();
            return true;
        });
        long age = now - startTick;
        runRevealEffect(() -> beat(world, core, age, protectedCell));
        if (age >= 10 && age <= DURATION_TICKS && age % 5 == 0)
            runRevealEffect(() -> outerRupture(world, age, protectedCell));
        if (next < collapse.size()) {
            CollapseCell lead = collapse.get(next);
            if (lead.tick() - age >= 1 && lead.tick() - age <= 12 && age % 10 < 5)
                runRevealEffect(() -> crumble(world, lead.change().cell().at(world).add(0, .55, 0),
                        lead.change().wall(), false));
            for (int i = 0; i < BATCH && next < collapse.size(); i++) {
                CollapseCell scheduled = collapse.get(next);
                if (age < scheduled.tick()) break;
                Change change = scheduled.change();
                Cell cell = change.cell();
                if (!ensureLoaded(world, cell)) throw new IOException("unloaded approved cell " + cell);
                Block block = cell.block(world);
                if (!block.getBlockData().getAsString().equals(change.original()) || block.getState(false) instanceof TileState)
                    throw new IOException("site was modified during reveal at " + cell);
                if (i % 96 == 0)
                    runRevealEffect(() -> crumble(world, cell.at(world).add(0, .55, 0), change.wall(), true));
                if (fragments.size() < 72 && ((next & 3) == 0 || !change.wall() && (next & 1) == 0))
                    runRevealEffect(() -> animate(world, block, change.wall(), now));
                block.setType(Material.AIR, false);
                next++;
            }
        }
        boolean justOpened = !open && next == collapse.size() && age >= 88;
        open = open || justOpened;
        if (open && !environmentStarted && environmentAttempts < 5 && now >= nextEnvironmentAttempt) {
            environmentAttempts++;
            nextEnvironmentAttempt = now + 20;
            Location floor = new Location(world, plan.x() + .5D, plan.floor() + 1D, plan.z() + .5D);
            try {
                environmentStarted = environment.start(floor, fissureScene(),
                        (at, envelope) -> visualEnvelopeClear(at, envelope, protectedCell),
                        (at, width) -> visualVolumeClear(at, width, at.getBlockY(), at.getBlockY(), protectedCell),
                        (at, width) -> sealFloorClear(at, width, protectedCell),
                        approvedCavityAnchors(world, protectedCell), Bukkit.getLogger());
            } catch (RuntimeException failure) {
                environment.stop();
                Bukkit.getLogger().log(java.util.logging.Level.WARNING, "LAST_SEAL_SCENE_ADMISSION_FAILED", failure);
            }
        }
        if (open && !environmentStarted && environmentAttempts == 5 && now >= nextEnvironmentAttempt) {
            environmentAttempts++;
            Bukkit.getLogger().warning("LAST_SEAL_SCENE_DEGRADED visual admission exhausted");
        }
        if (open) {
            runRevealEffect(() -> environment.tick(now, Bukkit.getLogger()));
            if (age % 10 == 0) runRevealEffect(() -> renderOpenFissures(world, age, protectedCell));
            if (age % 5 == 0 && age >= 110) runRevealEffect(() -> horizon(world,age,protectedCell));
        }
        if (age >= 100) {
            for (Player player : world.getPlayers()) {
                Location at = player.getLocation();
                if (protects(at, generation)) continue;
                if (at.getY() < plan.rescueY() && at.getY() >= plan.rescueY() - 4
                        && player.getVelocity().getY() < -.04D && player.getFallDistance() >= 1.0F
                        && plan.horizontal(at.getX(), at.getZ())
                        && plan.changes().stream().anyMatch(change -> !change.wall()
                        && Math.abs(change.cell().x() - at.getBlockX()) <= 1
                        && Math.abs(change.cell().z() - at.getBlockZ()) <= 1)) {
                    evacuate(player, plan.landing(), world);
                }
            }
        }
    }

    CocoonPlacement fitCocoon(Location anchor, double chestOffset,
                              Predicate<Location> protectedCell, Predicate<Location> bodyClear) {
        if (plan == null || !open) return null;
        for (float radius = 10.25F; radius >= 3.25F; radius -= .5F) {
            double shellHeight = radius * 1.045D + .55D;
            // The Core's protected volume remains below the shell even when
            // the room fits a full-size cocoon. Use the same fit for the actor.
            double low = plan.floor() + 5.25D + shellHeight;
            double high = square.maxY() - shellHeight;
            if (high < low) continue;
            double preferred = Math.clamp(anchor.getY(), low, high);
            for (int offset : new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4}) {
                double y = preferred + offset;
                if (y < low || y > high) continue;
                Location centre = anchor.clone();
                centre.setY(y);
                Location hover = centre.clone().subtract(0D, chestOffset, 0D);
                if (bodyClear.test(hover) && visualVolumeClear(centre, radius * 1.12D,
                        (int) Math.floor(y - shellHeight), (int) Math.floor(y + shellHeight), protectedCell)) {
                    return new CocoonPlacement(centre, hover, radius);
                }
            }
        }
        return null;
    }

    private boolean visualEnvelopeClear(Location at, double envelope, Predicate<Location> protectedCell) {
        if (at.getY() - envelope < plan.floor() + 4.0D
                || at.getY() + envelope >= square.maxY()) return false;
        return visualVolumeClear(at, envelope, (int) Math.floor(at.getY() - envelope),
                (int) Math.floor(at.getY() + envelope), protectedCell);
    }

    private boolean visualVolumeClear(Location at, double envelope, int minY, int maxY,
                                      Predicate<Location> protectedCell) {
        World world = at.getWorld();
        int minX = (int)Math.floor(at.getX() - envelope), maxX = (int)Math.floor(at.getX() + envelope);
        int minZ = (int)Math.floor(at.getZ() - envelope), maxZ = (int)Math.floor(at.getZ() + envelope);
        Location cell = new Location(world, 0, 0, 0);
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            if (!plan.horizontal(x, z) || !plan.horizontal(x + 1D, z + 1D)
                    || !plan.horizontal(x + 1D, z) || !plan.horizontal(x, z + 1D)
                    || !world.isChunkLoaded(x >> 4, z >> 4)) return false;
            for (int y = minY; y <= maxY; y++) {
                Block block = world.getBlockAt(x, y, z);
                cell.set(x + .5D, y + .5D, z + .5D);
                if (protectedCell.test(cell) || protects(cell, owner)
                        || !block.isPassable() || block.isLiquid()) return false;
            }
        }
        return true;
    }

    private boolean sealFloorClear(Location at, double width, Predicate<Location> protectedCell) {
        int y = at.getBlockY();
        if (!visualVolumeClear(at, width, y, y, protectedCell)) return false;
        World world = at.getWorld();
        int x0 = (int) Math.floor(at.getX() - width), x1 = (int) Math.floor(at.getX() + width);
        int z0 = (int) Math.floor(at.getZ() - width), z1 = (int) Math.floor(at.getZ() + width);
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (!world.getBlockAt(x, y - 1, z).getType().isSolid()) return false;
            }
        }
        return true;
    }

    private List<Location> approvedCavityAnchors(World world, Predicate<Location> protectedCell) {
        List<Location> accepted = new ArrayList<>();
        for (Cell cell : fissureEdges) {
            if (accepted.size() == 18) break;
            if (cell.y() != plan.floor() || !cell.loaded(world) || !cell.block(world).getType().isAir()) continue;
            Location rim = cell.at(world).add(0, .96, 0);
            if (protectedCell.test(rim) || protects(rim, owner)
                    || protectedCell.test(rim.clone().subtract(0, .9, 0))) continue;
            accepted.add(rim);
        }
        return List.copyOf(accepted);
    }

    private void renderOpenFissures(World world, long age, Predicate<Location> protectedCell) {
        if (fissureEdges.isEmpty()) return;
        int first = Math.floorMod(age / 12L * 11L, fissureEdges.size());
        for (int offset = 0; offset < Math.min(8, fissureEdges.size()); offset++) {
            Cell cell = fissureEdges.get((first + offset) % fissureEdges.size());
            if (!cell.loaded(world) || !cell.block(world).getType().isAir()) continue;
            Location rim = cell.at(world).add(0, .84D, 0);
            if (protectedCell.test(rim) || protects(rim, owner)) continue;
            world.spawnParticle(Particle.DUST, rim, 3, .21D, .06D, .21D, 0, FISSURE_EDGE);
            for (int layer = 1; layer <= 4; layer++) {
                Location depth = rim.clone().subtract(0, layer * .67D, 0);
                if (!depth.getBlock().isPassable() || protects(depth, owner) || protectedCell.test(depth)) break;
                if (layer == 1) world.spawnParticle(Particle.ELECTRIC_SPARK, depth, 2, .15D, .23D, .15D, .02D);
                else world.spawnParticle(Particle.DUST, depth, 2, .15D, .23D, .15D, 0D, FISSURE_DEPTH);
            }
            if (offset == 0 && age % 60 == 0) {
                world.playSound(rim, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.BLOCKS, .42F, .51F);
            }
        }
    }

    private static final Particle.DustOptions FISSURE_EDGE = new Particle.DustOptions(Color.fromRGB(0xc77dff), 1.35F);
    private static final Particle.DustOptions FISSURE_DEPTH = new Particle.DustOptions(Color.fromRGB(0x6d2fa0), 1.10F);
    private List<Cell> fissureEdges = List.of();

    private LastSealSceneCompositionPolicy.Scene fissureScene() {
        if (fissureScene == null) {
            fissureEdges = plan.changes().stream().filter(change -> !change.wall()).map(Change::cell).toList();
            fissureScene = LastSealSceneCompositionPolicy.compose(
                    plan.digest().hashCode(), plan.radius());
        }
        return fissureScene;
    }

    private LastSealSceneCompositionPolicy.Scene fissureScene;

    private static int collapseTick(Plan plan, Change change) {
        Cell cell = change.cell();
        if (!change.wall()) {
            double distance = Math.hypot(cell.x() - plan.x(), cell.z() - plan.z());
            return 78 + (int) (22 * Math.min(1, distance / plan.radius()));
        }
        double angle = Math.atan2(cell.z() - plan.z(), cell.x() - plan.x());
        double sweep = (angle + Math.PI) / (2 * Math.PI);
        int verticalDelay = Math.clamp(plan.floor() + 12 - cell.y(), 0, 12);
        return 24 + (int) (38 * sweep) + verticalDelay;
    }

    private void runRevealEffect(Runnable effect) {
        if (revealEffectsDegraded) return;
        try {
            effect.run();
        } catch (RuntimeException failure) {
            revealEffectsDegraded = true;
            Bukkit.getLogger().log(java.util.logging.Level.WARNING,
                    "LAST_SEAL_REVEAL_EFFECT_DEGRADED generation=" + owner, failure);
        }
    }

    private static void crumble(World world, Location center, boolean wall, boolean impact) {
        world.playSound(center, collapseSound(wall, impact), SoundCategory.BLOCKS,
                impact ? 1.95f : .68f, wall ? .62f : .86f);
        world.spawnParticle(Particle.LARGE_SMOKE, center, impact ? 14 : 4,
                impact ? .9 : .4, .3, impact ? .9 : .4, .035);
        world.spawnParticle(Particle.DUST, center, impact ? 16 : 7, .7, wall ? .6 : .24, .7, 0,
                new Particle.DustOptions(Color.fromRGB(wall ? 0x946680 : 0xca68ff), impact ? 1.35f : .85f));
        if (impact) {
            world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.BLOCKS,
                    wall ? 1.35f : .94f, wall ? .53f : .72f);
            world.spawnParticle(Particle.ELECTRIC_SPARK, center.clone().add(0, wall ? 1.2 : .38, 0),
                    wall ? 11 : 7, .55, wall ? .85 : .18, .55, .075);
            if (!wall) world.spawnParticle(Particle.DRAGON_BREATH, center, 5, .48, .14, .48, .026, 1.0F);
        }
    }

    private static Sound collapseSound(boolean wall, boolean impact) {
        if (wall) return impact ? Sound.BLOCK_DEEPSLATE_BREAK : Sound.BLOCK_DEEPSLATE_HIT;
        return impact ? Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE : Sound.BLOCK_AMETHYST_BLOCK_HIT;
    }

    // Eight falling arcs fan out from the vault. When the walls open their
    // tips race around the outer floor, then the light returns to the centre.
    // Two counter-rotating crowns above the outer ring. The arcs grow upwards
    // from the exposed wall line and never mark the floor as a damaging zone.
    private void horizon(World world, long age, Predicate<Location> protectedCell) {
        double reveal=Math.clamp((age-110)/105D,0,1);
        double h=Math.min(24D,square.maxY()-plan.floor()-4D);
        if(h<8) return;
        int pillars=12;
        for(int i=0;i<pillars;i++) {
            double phase=Math.PI*2*i/pillars;
            double wave=age*.037+phase*3;
            double lift=Math.clamp(reveal*1.35-.32*(i%3)*.5,0,1);
            int steps=age<=240 ? 9 : 5;
            for(int j=0;j<steps;j++) {
                double u=(j+((age/5)%4)*.25)/steps;
                double r=plan.radius()*(.956-.22*u*u);
                double angle=phase+Math.pow(u,2)*.48*(i%2==0?1:-1)+.07*Math.sin(wave)*u;
                double y=4+h*(.8+.12*Math.sin(wave))*u*lift;
                Location point=new Location(world,plan.x()+.5+Math.cos(angle)*r,plan.floor()+y,
                        plan.z()+.5+Math.sin(angle)*r);
                if(!world.isChunkLoaded(point.getBlockX()>>4,point.getBlockZ()>>4)
                        || protects(point,owner) || protectedCell.test(point) || !point.getBlock().isPassable()) continue;
                if(j==steps-1) world.spawnParticle(Particle.END_ROD,point,2,.08,.08,.08,.009);
                else world.spawnParticle(Particle.DUST,point,1,.04,.05,.04,0,i%2==0?FISSURE_EDGE:FISSURE_DEPTH);
            }
        }
    }

    private void outerRupture(World world, long age, Predicate<Location> protectedCell) {
        for (int arm = 0; arm < 8; arm++) {
            for (int tail = 0; tail < 10; tail++) {
                double time = age - tail * 2 - (arm % 2) * 6;
                if (time < 10 || time > 216) continue;
                double drop = Math.min(1, (time - 10) / 115);
                double recall = Math.max(0, (time - 172) / 44);
                double radius = (13.5 + (plan.radius() * .91 - 13.5) * drop)
                        * (1 - recall * recall);
                double height = Math.min(27D, square.maxY() - plan.floor() - 3D) * (1 - drop * drop) + .4 + 5 * Math.sin(Math.PI * recall);
                double theta = arm * Math.PI / 4 + .85 * drop
                        + Math.max(0, time - 125) * .027 + .5 * recall;
                Location point = new Location(world, plan.x() + .5 + radius * Math.cos(theta),
                        plan.floor() + 1 + height, plan.z() + .5 + radius * Math.sin(theta));
                if (!plan.horizontal(point.getX(), point.getZ())
                        || !world.isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4)
                        || point.getY() >= square.maxY() || protects(point, owner)
                        || protectedCell.test(point) || !point.getBlock().isPassable()) continue;
                if (tail == 0) world.spawnParticle(Particle.END_ROD, point, 2, .08, .08, .08, .015);
                else world.spawnParticle(Particle.DUST, point, 1, .04, .04, .04, 0,
                        tail < 5 ? FISSURE_EDGE : FISSURE_DEPTH);
            }
        }
    }

    private void beat(World world, Location core, long age, Predicate<Location> protectedCell) {
        int beat = open && age >= DURATION_TICKS - 20 ? 4 : open ? 3 : age >= 82 ? 2 : age >= 24 ? 1 : 0;
        // Two counter-wound streams climb from the Core as the wall gives way.
        if (age >= 15 && age <= 165) {
            double progress = (age - 15) / 150D;
            double height = Math.min(27D, square.maxY() - core.getY() - 2);
            for (int arm = 0; arm < 2; arm++) for (int i = 0; i < 16; i++) {
                double t = progress - i * .009D;
                if (t <= 0 || height < 8) continue;
                double yaw = arm * Math.PI + t * Math.PI * 4;
                double radius = 2 + 8 * Math.sin(Math.PI * t);
                Location at = core.clone().add(radius * Math.cos(yaw), height * t, radius * Math.sin(yaw));
                if (!world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4) || !at.getBlock().isPassable()) continue;
                world.spawnParticle(Particle.DUST, at, 1, .06, .06, .06, 0,
                        new Particle.DustOptions(Color.fromRGB(i < 4 ? 0xffe6ad : 0xb682ff), 1.9F - i * .06F));
            }
        }
        // Match the slam and chest release. One bounded non-damaging front per beat.
        if ((age >= 60 && age <= 95) || (age >= 150 && age <= 205)) {
            double phase = age<100 ? (age-60)/35D : (age-150)/55D;
            double radius = 2+(age<100 ? 1-Math.pow(1-phase,2) : phase)*(plan.radius()-3);
            for (int i=0;i<48;i++) {
                double angle = (i+phase)*Math.PI/24;
                double y = .2 + (age<100 ? .5 : 3.8)*Math.sin(Math.PI*phase)
                        * (.70+.30*Math.cos(8*angle));
                Location at = new Location(world,plan.x()+.5+radius*Math.cos(angle),
                        plan.floor()+1+y,plan.z()+.5+radius*Math.sin(angle));
                if (!world.isChunkLoaded(at.getBlockX()>>4,at.getBlockZ()>>4)
                        || !at.getBlock().isPassable() || protectedCell.test(at)) continue;
                world.spawnParticle(Particle.DUST,at,1,.04,.05,.04,0,age<100 ? FISSURE_DEPTH : FISSURE_EDGE);
            }
        }
        if (beat <= lastBeat) return;
        lastBeat = beat;
        Sound cue = switch (beat) {
            case 0 -> Sound.ENTITY_WARDEN_HEARTBEAT;
            case 1 -> Sound.BLOCK_DEEPSLATE_BREAK;
            case 2 -> Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE;
            case 3 -> Sound.ENTITY_WARDEN_ROAR;
            default -> Sound.BLOCK_BEACON_POWER_SELECT;
        };
        if (beat == 2) world.playSound(core, "copimineclient:score/vault", SoundCategory.HOSTILE, 1.35F, .87F);
        world.playSound(core, cue, SoundCategory.HOSTILE, beat == 1 ? 2.5f : 1.4f, .66f + .07f * beat);
    }

    private void animate(World world, Block block, boolean wall, long tick) {
        Location at = block.getLocation();
        BlockDisplay shard = world.spawn(at, BlockDisplay.class, display -> {
            display.setBlock(block.getBlockData());
            display.setPersistent(false);
            display.setBrightness(new Display.Brightness(12, 12));
            display.setViewRange(1.15f);
            display.setInterpolationDuration(0);
            display.setInterpolationDelay(-1);
        });
        double dx = at.getX() - plan.x(), dz = at.getZ() - plan.z();
        double length = Math.max(1, Math.hypot(dx, dz));
        float nx = (float) (dx / length), nz = (float) (dz / length);
        int hash = Math.floorMod(block.getX() * 31 + block.getY() * 17 + block.getZ() * 13, 11);
        float drift = (hash - 5) * .19F;
        float rise = wall ? Math.max(0, Math.min(1.4F + hash * .13F, square.maxY() - block.getY() - 2)) : .65F;
        float travel = wall ? 1.48F + .13F * hash : .64F;
        var axis = new Vector3f(nz, .3F, -nx).normalize();
        var lift = new Transformation(new Vector3f(nx * travel - nz * drift, rise, nz * travel + nx * drift),
                new Quaternionf().rotateAxis(.48F + hash * .05F, axis), new Vector3f(.91F), new Quaternionf());
        var fall = new Transformation(new Vector3f(nx * 2.2F - nz * drift, wall ? -2.6F : -4F, nz * 2.2F + nx * drift),
                new Quaternionf().rotateAxis(1.95F + hash * .08F, axis), new Vector3f(.38F), new Quaternionf());
        // Each wall peels in a tangent, hangs for a beat, then drops through the breach.
        float shear = Math.copySign(wall ? 1.65F : .84F, nx*nz);
        float crest = Math.min(rise + (wall ? 1.25F : .85F), Math.max(0,square.maxY()-block.getY()-2));
        var apex = new Transformation(new Vector3f(nx*travel-nz*shear,crest,nz*travel+nx*shear),
                new Quaternionf().rotateAxis(1.13F+hash*.062F,axis),new Vector3f(.83F),new Quaternionf());
        fragments.add(new Fragment(shard, lift, apex, fall, tick + 5, tick + FALL_TICKS + 26));
        world.spawnParticle(Particle.BLOCK, at.clone().add(.5, .5, .5), 10,
                .34, .30, .34, .035, block.getBlockData());
        if (!wall) world.spawnParticle(Particle.DUST, at.clone().add(.5, .2, .5), 12,
                .42, .40, .42, 0, new Particle.DustOptions(Color.fromRGB(157, 70, 231), 1.25f));
    }

    private record Restoration(World world, List<Change> changes, Set<Long> restoredCells) { }

    private Restoration restoration;
    private int restorationCursor;

    boolean restoring() {
        return restoration != null;
    }

    boolean obstructsRestoration(Player player, Location from, Location to) {
        if (restoration == null || to.getWorld() != restoration.world()) return false;
        BoundingBox body = player.getBoundingBox().clone().shift(
                to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
        for (int x = (int) Math.floor(body.getMinX()); x <= Math.floor(Math.nextDown(body.getMaxX())); x++) {
            for (int z = (int) Math.floor(body.getMinZ()); z <= Math.floor(Math.nextDown(body.getMaxZ())); z++) {
                for (int y = (int) Math.floor(body.getMinY()); y <= Math.floor(Math.nextDown(body.getMaxY())); y++) {
                    if (restoration.restoredCells().contains(cellKey(x, y, z))) return true;
                }
            }
        }
        return false;
    }

    void restore() throws IOException {
        restoreNext(false);
    }

    boolean restoreNext(boolean animated) throws IOException {
        if (restoration == null) {
            restoration = prepareRestoration();
            restorationCursor = 0;
        }
        if (restoration == null) return true;
        World world = restoration.world();
        List<Change> changes = restoration.changes();
        int stop = animated ? Math.min(changes.size(), restorationCursor + BATCH) : changes.size();
        List<BoundingBox> liveBodies = world.getPlayers().stream()
                .filter(player -> !player.isDead()).map(Player::getBoundingBox).toList();
        int previousStage = -1;
        for (; restorationCursor < stop; restorationCursor++) {
            Change change = changes.get(restorationCursor);
            Block block = change.cell().block(world);
            if (block.getBlockData().getAsString().equals(change.original())) continue;
            if (!block.getType().isAir()) throw new IOException("non-owned restoration block at " + change.cell());
            Cell cell = change.cell();
            var volume = new BoundingBox(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
            if (liveBodies.stream().anyMatch(volume::overlaps)) {
                throw new IOException("restoration doorway occupied at " + change.cell());
            }
            block.setBlockData(Bukkit.createBlockData(change.original()), false);
            if (animated && (restorationCursor % 53 == 0 || previousStage != (change.wall() ? 1 : 0))) {
                Location at = block.getLocation().add(.5D, .5D, .5D);
                world.spawnParticle(Particle.BLOCK, at, 7, .45D, .45D, .45D, .025D, block.getBlockData());
                if (previousStage >= 0 && previousStage != (change.wall() ? 1 : 0)) {
                    world.playSound(at, Sound.BLOCK_DEEPSLATE_PLACE, SoundCategory.BLOCKS, 1.35F, .65F);
                }
            }
            previousStage = change.wall() ? 1 : 0;
        }
        if (restorationCursor < changes.size()) return false;
        world.save();
        Files.delete(journal);
        restoration = null;
        restorationCursor = 0;
        stopEnvironment();
        plan = null;
        open = false;
        return true;
    }

    /**
     * Idempotent teardown of the reveal's own scheduled work. The host calls
     * this whenever the seal scene is retired (abort, completed restoration,
     * boss cleanup) so no tick can outlive the arena it renders into.
     */
    public void stopEnvironment() {
        environment.stop();
        environmentStarted = false;
        environmentAttempts = 0;
        nextEnvironmentAttempt = 0;
        revealEffectsDegraded = false;
        fissureScene = null;
        fissureEdges = List.of();
    }

    private Restoration prepareRestoration() throws IOException {
        for (Fragment fragment : fragments) fragment.display().remove();
        fragments.clear();
        collapse = List.of();
        if (!needsRecovery()) { stopEnvironment(); plan = null; open = false; return null; }
        String contents = new String(readBounded(journal), StandardCharsets.UTF_8);
        List<String> lines = java.util.Arrays.asList(contents.split("\\R"));
        String[] header = lines.getFirst().split("\t", -1);
        // V2 persists the arena floor and exact vertical extent; a V1 journal
        // stored only horizontal bounds. Both are still recoverable, but a
        // legacy journal must not run the broad horizontal evacuation - see the
        // withinArenaVolume guard below (V7 A-02).
        boolean v2 = VERSION_V2.equals(header[0]);
        int baseFields = v2 ? 17 : 14;
        int safeFields = v2 ? 23 : 20;
        if ((header.length != baseFields && header.length != safeFields)
                || !(v2 || VERSION.equals(header[0])))
            throw new IOException("invalid arena recovery journal");
        try {
            World world = Bukkit.getWorld(UUID.fromString(header[1]));
            if (world == null) throw new IOException("arena journal world unavailable");
            Cell landing = new Cell(number(header[2]), number(header[3]), number(header[4]));
            int originalMinY = v2 ? number(header[12]) : world.getMinHeight();
            int originalMaxY = v2 ? number(header[13]) : world.getMaxHeight() - 1;
            Square original = new Square(number(header[7]), originalMinY, number(header[8]),
                    number(header[9]), originalMaxY, number(header[10]));
            int centerX = v2 ? number(header[14]) : number(header[11]);
            int centerZ = v2 ? number(header[15]) : number(header[12]);
            int radius = v2 ? number(header[16]) : number(header[13]);
            int safeBase = v2 ? 17 : 14;
            Square safeZone = header.length > safeBase
                    ? new Square(number(header[safeBase]), number(header[safeBase + 1]), number(header[safeBase + 2]),
                            number(header[safeBase + 3]), number(header[safeBase + 4]), number(header[safeBase + 5]))
                    : null;
            if (radius < 8 || radius > 96 || original.minX() > original.maxX() || original.minZ() > original.maxZ())
                throw new IOException("invalid recovery footprint");
            List<Change> changes = parseChanges(lines.subList(1, lines.size()));
            if (changes.size() != number(header[5])
                    || !digest((String.join("\n", lines.subList(1, lines.size())) + "\n").getBytes(StandardCharsets.UTF_8))
                        .equals(header[6])) throw new IOException("arena recovery journal checksum mismatch");
            for (Change change : changes) {
                Cell cell = change.cell();
                world.getChunkAt(cell.x() >> 4, cell.z() >> 4);
                Block block = cell.block(world);
                if (!block.getBlockData().getAsString().equals(change.original()) && !block.getType().isAir())
                    throw new IOException("non-owned block obstructs restoration at " + cell);
                Bukkit.createBlockData(change.original());
            }
            boolean wasRevealed = changes.stream().anyMatch(change -> change.cell().block(world).getType().isAir());
            // Build the changed-cell boxes once; recovery runs at a boundary, not
            // per tick, but the displacement decision itself is a pure policy and
            // is unit tested (V7 A-02).
            List<LastSealStructuralGeometryPolicy.Box> changedBoxes = changes.stream()
                    .map(change -> {
                        Cell cell = change.cell();
                        return new LastSealStructuralGeometryPolicy.Box(cell.x(), cell.y(), cell.z(),
                                cell.x() + 1, cell.y() + 1, cell.z() + 1);
                    })
                    .toList();
            LastSealStructuralGeometryPolicy.Box arenaBox = new LastSealStructuralGeometryPolicy.Box(
                    original.minX(), originalMinY, original.minZ(),
                    original.maxX(), originalMaxY, original.maxZ());
            List<int[]> ladder = restorationOffsets(Math.min(radius, 12));
            Set<Long> restoredCells = new HashSet<>();
            for (Change change : changes) {
                Cell cell = change.cell();
                restoredCells.add(cellKey(cell.x(), cell.y(), cell.z()));
            }
            List<Player> occupants = world.getPlayers().stream().filter(player -> !player.isDead()).toList();
            Map<Player, Cell> destinations = new LinkedHashMap<>();
            List<BoundingBox> reserved = new ArrayList<>();
            for (Player player : occupants) {
                Location at = player.getLocation();
                if (safeZone != null && safeZone.contains(at)) continue;
                BoundingBox body = player.getBoundingBox();
                if (!LastSealStructuralGeometryPolicy.recoveryEvacuation(
                        body.getMinX(), body.getMinY(), body.getMinZ(),
                        body.getMaxX(), body.getMaxY(), body.getMaxZ(),
                        at.getX(), at.getY(), at.getZ(),
                        changedBoxes, arenaBox, centerX, centerZ, radius, v2, wasRevealed)) continue;
                Cell spot = null;
                for (int[] offset : ladder) {
                    Cell candidate = new Cell(landing.x() + offset[0], landing.y(), landing.z() + offset[1]);
                    if (!original.contains(candidate.at(world)) || !candidate.loaded(world)
                            || !safeLanding(candidate, world)) continue;
                    BoundingBox moved = body.clone().shift(candidate.x() + .5D - at.getX(),
                            candidate.y() - at.getY(), candidate.z() + .5D - at.getZ());
                    if (!restorationLandingClear(world, moved, original, safeZone, restoredCells)
                            || reserved.stream().anyMatch(moved::overlaps)
                            || !world.getNearbyEntities(moved, actor -> actor != player && actor instanceof LivingEntity living
                                    && living.isValid() && !living.isDead() && moved.overlaps(living.getBoundingBox())).isEmpty()) continue;
                    spot = candidate;
                    reserved.add(moved);
                    break;
                }
                if (spot == null) throw new IOException("no distinct safe restoration landing for " + player.getUniqueId());
                destinations.put(player, spot);
            }
            for (var entry : destinations.entrySet()) evacuate(entry.getKey(), entry.getValue(), world);
            return new Restoration(world, changes.stream()
                    .sorted(Comparator.comparing(Change::wall).thenComparingInt(change -> change.cell().y()))
                    .toList(), Set.copyOf(restoredCells));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("invalid arena recovery data", invalid);
        }
    }

    private void writeJournal(Plan checked, Square original) throws IOException {
        String body = encodeChanges(checked.changes());
        Cell safe = checked.landing();
        // V2: floor, origMinY, origMaxY inserted after origXZ (indices 11-13)
        String header = String.join("\t", VERSION_V2, checked.worldId().toString(),
                "" + safe.x(), "" + safe.y(), "" + safe.z(),
                "" + checked.changes().size(), digest(body.getBytes(StandardCharsets.UTF_8)),
                "" + original.minX(), "" + original.minZ(),
                "" + original.maxX(), "" + original.maxZ(),
                "" + checked.floor(), "" + original.minY(), "" + original.maxY(),
                "" + checked.x(), "" + checked.z(), "" + checked.radius());
        Square safeZone = checked.protectedSafeZone();
        if (safeZone != null) header += "\t" + String.join("\t", "" + safeZone.minX(), "" + safeZone.minY(),
                "" + safeZone.minZ(), "" + safeZone.maxX(), "" + safeZone.maxY(), "" + safeZone.maxZ());
        writeAtomic(journal, header + "\n" + body, false);
    }

    private static String encodeChanges(List<Change> changes) {
        StringBuilder body = new StringBuilder();
        for (Change change : changes) {
            Cell c = change.cell();
            body.append(change.kind()).append('\t').append(c.x()).append('\t')
                    .append(c.y()).append('\t').append(c.z()).append('\t').append(change.original()).append('\n');
        }
        return body.toString();
    }

    private static void writeAtomic(Path file, String content, boolean replace) throws IOException {
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "last-seal-arena-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                ByteBuffer bytes = StandardCharsets.UTF_8.encode(content);
                while (bytes.hasRemaining()) channel.write(bytes);
                channel.force(true);
            }
            if (replace) Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static List<Change> parseChanges(List<String> lines) throws IOException {
        var parsed = new ArrayList<Change>();
        var seen = new HashSet<Cell>();
        boolean fissure = false;
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] fields = line.split("\t", -1);
            if (fields.length != 5 || !(fields[0].equals("wall") || fields[0].equals("fissure") || fields[0].equals("corridor"))
                    || fields[4].isBlank() || parsed.size() >= MAX_CELLS)
                throw new IOException("invalid arena cell");
            boolean wall = !fields[0].equals("fissure");
            if (wall && fissure) throw new IOException("walls must come before fissures");
            fissure |= !wall;
            Cell cell = new Cell(number(fields[1]), number(fields[2]), number(fields[3]));
            if (!seen.add(cell)) throw new IOException("duplicate arena cell " + cell);
            parsed.add(new Change(fields[0], cell, fields[4]));
        }
        long chunks = parsed.stream().map(change -> {
            Cell cell = change.cell();
            return ((long) (cell.x() >> 4) << 32) | ((cell.z() >> 4) & 0xffffffffL);
        }).distinct().count();
        if (chunks > 64) throw new IOException("arena cells span too many chunks");
        return List.copyOf(parsed);
    }

    /**
     * Load the cell's chunk before any block read. A reveal can legitimately
     * start while a player stands at one edge of the 69x61 square, so the far
     * chunks of the authored mask are not guaranteed loaded yet. The mask is
     * already bounded to {@link #MAX_CELLS} cells and 64 chunk columns by
     * {@link #parseChanges}, so this forces at most that bounded set and never a
     * whole-dimension load. Returning the real post-load state keeps a genuinely
     * unavailable chunk a hard failure instead of silently skipping a cell.
     */
    private static boolean ensureLoaded(World world, Cell cell) {
        world.getChunkAt(cell.x() >> 4, cell.z() >> 4);
        return world.isChunkLoaded(cell.x() >> 4, cell.z() >> 4);
    }

    private static boolean safeLanding(Cell p, World world) {
        if (!ensureLoaded(world, p) || p.y() <= world.getMinHeight() || p.y() >= world.getMaxHeight() - 1
                || !world.getWorldBorder().isInside(p.at(world))) return false;
        Block feet = p.block(world);
        Block below = feet.getRelative(0, -1, 0);
        return feet.getType().isAir() && feet.getRelative(0, 1, 0).getType().isAir()
                && below.getType().isSolid() && !below.isLiquid()
                && below.getType() != Material.MAGMA_BLOCK && below.getType() != Material.CAMPFIRE;
    }

    private static List<int[]> restorationOffsets(int radius) {
        List<int[]> offsets = new ArrayList<>(ArenaEvacuationLadderPolicy.offsetsWithin(
                radius, ArenaEvacuationLadderPolicy.MAX_OFFSETS));
        Set<Long> seen = new HashSet<>();
        for (int[] offset : offsets) seen.add(cellKey(offset[0], 0, offset[1]));
        for (int ring = 1; ring <= radius; ring++) {
            for (int x = -ring; x <= ring; x++) {
                for (int z = -ring; z <= ring; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) == ring && seen.add(cellKey(x, 0, z))) {
                        offsets.add(new int[]{x, z});
                    }
                }
            }
        }
        return offsets;
    }

    private static boolean restorationLandingClear(World world, BoundingBox body, Square arena,
                                                   Square protectedZone, Set<Long> restoredCells) {
        int maxX = (int) Math.floor(Math.nextDown(body.getMaxX()));
        int maxY = (int) Math.floor(Math.nextDown(body.getMaxY()));
        int maxZ = (int) Math.floor(Math.nextDown(body.getMaxZ()));
        for (int x = (int) Math.floor(body.getMinX()); x <= maxX; x++) {
            for (int z = (int) Math.floor(body.getMinZ()); z <= maxZ; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) return false;
                int feetY = (int) Math.floor(body.getMinY());
                Block floor = world.getBlockAt(x, feetY - 1, z);
                if (!floor.getType().isSolid() || floor.isLiquid()
                        || floor.getType() == Material.MAGMA_BLOCK || floor.getType() == Material.CAMPFIRE
                        || floor.getType() == Material.SOUL_CAMPFIRE) return false;
                for (int y = feetY; y <= maxY; y++) {
                    Cell cell = new Cell(x, y, z);
                    Location at = cell.at(world);
                    if (!arena.contains(at) || protectedZone != null && protectedZone.contains(at)
                            || restoredCells.contains(cellKey(x, y, z)) || !cell.block(world).getType().isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static long cellKey(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private static void evacuate(Player player, Cell p, World world) throws IOException {
        if (!safeLanding(p, world) || !player.teleport(p.at(world)))
            throw new IOException("approved arena rescue landing is obstructed");
        player.setFallDistance(0);
        player.setVelocity(new org.bukkit.util.Vector());
    }

    private static int number(String text) { return Integer.parseInt(text); }

    private static byte[] readBounded(Path path) throws IOException {
        try (var stream = Files.newInputStream(path)) {
            byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
            if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("invalid arena file size");
            return bytes;
        }
    }

    private static String digest(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
}

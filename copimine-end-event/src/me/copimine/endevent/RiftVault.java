package me.copimine.endevent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Eight suspended keystones and a central lantern echo the eight courses of the floor seal.
 *
 * <p>Pure presentation: no world blocks are edited. Validated ceiling clearance is cached per
 * sector for the active generation so obstructed ceilings never trigger repeated 2,704-block
 * volume scans, and progressive 20% / 10% milestones drive a four-stage collapse
 * ({@code CRACK -> SHEAR -> PLUNGE -> RETIRED}) that shatters and retires fallen lower ribs while
 * leaving jagged broken vault stubs overhead.</p>
 */
final class RiftVault {
    enum CollapseStage {
        INTACT,
        CRACK,
        SHEAR,
        PLUNGE,
        RETIRED
    }

    static final long CRACK_END_TICKS = 15L;
    static final long SHEAR_END_TICKS = 32L;
    static final long PLUNGE_END_TICKS = 70L;
    static final long COLLAPSE_ACTIVE_WINDOW_TICKS = 95L;

    private static final double CLEARANCE_UNKNOWN = Double.NaN;
    private static final double CLEARANCE_OBSTRUCTED = -1.0D;
    private static final double CLEARANCE_UNLOADED = -2.0D;

    private static final Material[] COURSE = {
            Material.CRYING_OBSIDIAN,
            Material.PEARLESCENT_FROGLIGHT,
            Material.AMETHYST_BLOCK,
            Material.GILDED_BLACKSTONE,
            Material.END_ROD
    };
    private static final Material[] HEART = {
            Material.SEA_LANTERN,
            Material.AMETHYST_BLOCK,
            Material.PEARLESCENT_FROGLIGHT,
            Material.CRYING_OBSIDIAN,
            Material.OCHRE_FROGLIGHT
    };

    private record Piece(int sector, int layer, BlockDisplay display) {}

    private final List<Piece> pieces = new ArrayList<>();
    private final long[] retry = new long[9];
    private final double[] cachedClearY = new double[9];
    private long owner = Long.MIN_VALUE;
    private long next;
    private long brokenAt;
    private int station;
    private int broken;
    private int shatteredMask;
    private double ringRadius = 13.5D;
    private Location center;

    RiftVault() {
        Arrays.fill(cachedClearY, CLEARANCE_UNKNOWN);
    }

    static CollapseStage collapseStage(int currentMilestone, int sectorMilestone, long elapsedTicks) {
        if (currentMilestone < sectorMilestone) {
            return CollapseStage.INTACT;
        }
        if (currentMilestone > sectorMilestone || elapsedTicks >= PLUNGE_END_TICKS) {
            return CollapseStage.RETIRED;
        }
        if (elapsedTicks < CRACK_END_TICKS) {
            return CollapseStage.CRACK;
        }
        if (elapsedTicks < SHEAR_END_TICKS) {
            return CollapseStage.SHEAR;
        }
        return CollapseStage.PLUNGE;
    }

    static long cadenceTicks(long reveal, int collapse, long sinceCollapseTicks) {
        boolean revealAnimating = reveal >= 0L && reveal <= 240L;
        boolean collapseAnimating = collapse > 0 && sinceCollapseTicks >= 0L
                && sinceCollapseTicks <= COLLAPSE_ACTIVE_WINDOW_TICKS;
        return revealAnimating || collapseAnimating ? 5L : 10L;
    }

    static double ringRadiusForArena(double arenaRadius) {
        if (!Double.isFinite(arenaRadius) || arenaRadius <= 0.0D) {
            return 13.5D;
        }
        return Math.clamp(arenaRadius * 0.46D, 13.5D, 24.0D);
    }

    private static boolean detachesOnCollapse(int sector, int layer) {
        return sector != 0 && layer <= 2;
    }

    void clear() {
        for (Piece piece : pieces) {
            piece.display.remove();
        }
        pieces.clear();
        station = 0;
        broken = 0;
        shatteredMask = 0;
        Arrays.fill(retry, 0L);
        Arrays.fill(cachedClearY, CLEARANCE_UNKNOWN);
        center = null;
        next = 0L;
        brokenAt = 0L;
        ringRadius = 13.5D;
    }

    void tick(Location floor, int ceiling, long generation, long now, long reveal, int collapse,
              Predicate<Location> protectedCell) {
        tick(floor, ceiling, 29.0D, generation, now, reveal, collapse, protectedCell);
    }

    void tick(Location floor, int ceiling, double arenaRadius, long generation, long now, long reveal,
              int collapse, Predicate<Location> protectedCell) {
        double targetRadius = ringRadiusForArena(arenaRadius);
        if (center != null && (owner != generation || !sameAnchor(center, floor))) {
            clear();
        }
        if (center == null) {
            center = floor.clone();
            owner = generation;
            ringRadius = targetRadius;
        } else if (Math.abs(targetRadius - ringRadius) >= 1.5D) {
            // Re-anchor cleanly when the outer Last Seal hall opens to a wider circle.
            for (Piece piece : pieces) {
                piece.display.remove();
            }
            pieces.clear();
            Arrays.fill(retry, 0L);
            Arrays.fill(cachedClearY, CLEARANCE_UNKNOWN);
            ringRadius = targetRadius;
            next = now;
        }
        if (collapse != broken) {
            broken = collapse;
            brokenAt = now;
            next = now;
            if (collapse == 0) {
                shatteredMask = 0;
            }
            World world = center.getWorld();
            if (world != null) {
                Location overhead = center.clone().add(0.0D, 14.0D, 0.0D);
                world.playSound(overhead, Sound.BLOCK_AMETHYST_BLOCK_BREAK,
                        SoundCategory.BLOCKS, 2.8F, broken == 1 ? 0.75F : 0.5F);
                world.playSound(overhead, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE,
                        SoundCategory.BLOCKS, 2.2F, broken == 1 ? 0.68F : 0.48F);
            }
        }
        if (now < next) {
            return;
        }
        long cadence = cadenceTicks(reveal, broken, now - brokenAt);
        next = now + cadence;

        int slot = station++ % 9;
        pieces.removeIf(piece -> !piece.display.isValid());
        int expectedLayers = expectedLayerCount(slot, now);
        long presentLayers = pieces.stream().filter(piece -> piece.sector == slot).count();
        if (expectedLayers > 0 && presentLayers < expectedLayers && now >= retry[slot]) {
            double clearY = resolveClearY(slot, floor, ceiling, now, protectedCell);
            if (clearY >= floor.getY() + 24.0D) {
                pieces.removeIf(piece -> {
                    if (piece.sector != slot) return false;
                    piece.display.remove();
                    return true;
                });
                Location at = anchor(slot);
                at.setY(clearY);
                Material[] palette = slot == 0 ? HEART : COURSE;
                for (int layer = 0; layer < palette.length; layer++) {
                    if (isLayerRetired(slot, layer, now)) {
                        continue;
                    }
                    Material material = palette[layer];
                    BlockDisplay display = at.getWorld().spawn(at, BlockDisplay.class, entity -> {
                        entity.setPersistent(false);
                        entity.setViewRange(2.4F);
                        entity.setBlock(material.createBlockData());
                        entity.setBrightness(new Display.Brightness(15, 15));
                    });
                    Piece piece = new Piece(slot, layer, display);
                    pieces.add(piece);
                    pose(piece, now, reveal, (int) cadence, false);
                }
            }
        }

        List<Piece> retiredNow = null;
        for (Piece piece : pieces) {
            if (!pose(piece, now, reveal, (int) cadence, true)) {
                if (retiredNow == null) {
                    retiredNow = new ArrayList<>(6);
                }
                retiredNow.add(piece);
            }
        }
        if (retiredNow != null) {
            for (Piece piece : retiredNow) {
                piece.display.remove();
            }
            pieces.removeAll(retiredNow);
        }
    }

    private static boolean sameAnchor(Location a, Location b) {
        return a != null && b != null && a.getWorld() == b.getWorld()
                && a.getBlockX() == b.getBlockX()
                && a.getBlockY() == b.getBlockY()
                && a.getBlockZ() == b.getBlockZ();
    }

    private int sectorMilestone(int slot) {
        return slot == 0 ? 2 : (slot % 2 == 0 ? 2 : 1);
    }

    private boolean isLayerRetired(int slot, int layer, long now) {
        if (!detachesOnCollapse(slot, layer)) {
            return false;
        }
        long elapsed = now - brokenAt - layer * 3L;
        return collapseStage(broken, sectorMilestone(slot), elapsed) == CollapseStage.RETIRED;
    }

    private int expectedLayerCount(int slot, long now) {
        if (cachedClearY[slot] == CLEARANCE_OBSTRUCTED) {
            return 0;
        }
        Material[] palette = slot == 0 ? HEART : COURSE;
        int count = 0;
        for (int layer = 0; layer < palette.length; layer++) {
            if (!isLayerRetired(slot, layer, now)) {
                count++;
            }
        }
        return count;
    }

    private double resolveClearY(int slot, Location floor, int ceiling, long now,
                                 Predicate<Location> protectedCell) {
        double cached = cachedClearY[slot];
        if (!Double.isNaN(cached) && cached != CLEARANCE_UNLOADED) {
            return cached;
        }
        Location at = anchor(slot);
        at.setY(Math.min(ceiling - 6.0D, floor.getY() + 31.0D));
        boolean unloaded = false;
        while (at.getY() >= floor.getY() + 24.0D) {
            int state = checkVolume(at, protectedCell);
            if (state == 1) {
                cachedClearY[slot] = at.getY();
                retry[slot] = now + 400L;
                return at.getY();
            }
            if (state == -1) {
                unloaded = true;
                break;
            }
            at.subtract(0.0D, 4.0D, 0.0D);
        }
        if (unloaded) {
            cachedClearY[slot] = CLEARANCE_UNLOADED;
            retry[slot] = now + 100L;
            return CLEARANCE_UNLOADED;
        }
        cachedClearY[slot] = CLEARANCE_OBSTRUCTED;
        retry[slot] = Long.MAX_VALUE;
        return CLEARANCE_OBSTRUCTED;
    }

    private Location anchor(int slot) {
        double angle = (slot - 1) * Math.PI / 4.0D;
        double radius = slot == 0 ? 0.0D : ringRadius;
        return center.clone().add(radius * Math.cos(angle), 0.0D, radius * Math.sin(angle));
    }

    /** @return {@code 1} if clear, {@code 0} if obstructed/protected, {@code -1} if chunk unloaded. */
    private static int checkVolume(Location at, Predicate<Location> protectedCell) {
        World world = at.getWorld();
        if (world == null) {
            return 0;
        }
        Location cell = at.clone();
        for (int x = at.getBlockX() - 6; x <= at.getBlockX() + 6; x++) {
            for (int z = at.getBlockZ() - 6; z <= at.getBlockZ() + 6; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                    return -1;
                }
                for (int y = at.getBlockY() - 10; y <= at.getBlockY() + 5; y++) {
                    cell.set(x + 0.5D, y + 0.5D, z + 0.5D);
                    if (!world.getBlockAt(x, y, z).getType().isAir() || protectedCell.test(cell)) {
                        return 0;
                    }
                }
            }
        }
        return 1;
    }

    /** @return {@code false} when a detached rib finishes its plunge and must be retired. */
    private boolean pose(Piece piece, long now, long reveal, int interpolationTicks, boolean interpolate) {
        int slot = piece.sector;
        int layer = piece.layer;
        int milestone = sectorMilestone(slot);
        long collapseElapsed = now - brokenAt - layer * 3L;
        CollapseStage stage = collapseStage(broken, milestone, collapseElapsed);
        boolean detaches = detachesOnCollapse(slot, layer);
        if (detaches && stage == CollapseStage.RETIRED) {
            emitShatterOnce(piece);
            return false;
        }

        float angle = (float) ((slot - 1) * Math.PI / 4.0D);
        float open = smooth((reveal - 24L - slot * 6L) / 80.0F);
        float pulse = (float) Math.sin(now * 0.047D + angle);
        float speed = reveal < 0L ? now * 0.009F : now * 0.009F + Math.min(reveal, 240L) * 0.015F;

        float crackProgress = stage == CollapseStage.INTACT ? 0.0F
                : stage == CollapseStage.CRACK ? smooth(collapseElapsed / (float) CRACK_END_TICKS) : 1.0F;
        float shearProgress = stage == CollapseStage.INTACT || stage == CollapseStage.CRACK ? 0.0F
                : stage == CollapseStage.SHEAR
                ? smooth((collapseElapsed - CRACK_END_TICKS) / (float) (SHEAR_END_TICKS - CRACK_END_TICKS))
                : 1.0F;
        float plungeProgress = stage == CollapseStage.PLUNGE
                ? Math.clamp((collapseElapsed - SHEAR_END_TICKS)
                / (float) (PLUNGE_END_TICKS - SHEAR_END_TICKS), 0.0F, 1.0F)
                : (stage == CollapseStage.RETIRED ? 1.0F : 0.0F);

        var spin = new Quaternionf();
        Vector3f size;
        Vector3f shift;
        BlockDisplay display = piece.display;

        if (slot == 0) {
            float heartDrop = open * 2.0F + crackProgress * 1.4F + shearProgress * 2.1F;
            float wobble = stage == CollapseStage.CRACK ? (float) Math.sin(now * 1.3D + layer) * 0.22F : 0.0F;
            spin.rotateY((layer % 2 == 0 ? speed : -speed) * (1.0F + 0.65F * crackProgress) + layer * 1.57F);
            if (layer < 2) {
                spin.rotateZ(0.785F + 0.22F * shearProgress).rotateX(0.615F + 0.18F * crackProgress);
                size = new Vector3f((layer == 0 ? 3.8F : 3.45F) + open + pulse * 0.18F + 0.35F * crackProgress);
                shift = new Vector3f(wobble, -0.5F - heartDrop + pulse * 0.35F, -wobble);
            } else {
                spin.rotateZ((layer - 3) * (0.28F + 0.33F * open + 0.42F * shearProgress));
                size = new Vector3f(9.8F + 1.4F * open, layer == 3 ? 0.85F : 0.4F, 0.55F);
                shift = new Vector3f(0.0F, -1.0F - heartDrop, 0.0F);
            }
        } else {
            var radial = new Quaternionf().rotateY(-angle);
            float baseDrop = open * (slot % 2 == 0 ? 1.8F : 0.8F);
            float y = switch (layer) {
                case 0 -> 0.0F;
                case 1 -> -0.85F;
                case 2 -> -2.35F + pulse * 0.42F;
                case 3 -> 1.15F;
                default -> 2.9F;
            };
            float hand = slot % 2 == 0 ? 1.0F : -1.0F;
            float tremor = stage == CollapseStage.CRACK
                    ? (float) Math.sin(now * 1.7D + slot * 2.1D + layer) * 0.28F * crackProgress
                    : 0.0F;

            if (detaches) {
                double maxDrop = Math.max(6.0D, display.getLocation().getY() - (center.getY() + 1.6D) + y);
                float gravityDrop = (float) (maxDrop * plungeProgress * plungeProgress);
                float outward = open * 1.35F + crackProgress * 0.55F + shearProgress * 1.85F + plungeProgress * 2.4F;
                float shrink = plungeProgress > 0.82F ? Math.max(0.22F, 1.0F - (plungeProgress - 0.82F) / 0.22F) : 1.0F;
                shift = radial.transform(new Vector3f(outward + tremor,
                        y - baseDrop - crackProgress * 0.45F - shearProgress * 1.65F - gravityDrop,
                        tremor * 0.6F));
                spin.set(radial)
                        .rotateX(hand * (0.16F * open + 0.32F * crackProgress + 0.95F * shearProgress + 2.35F * plungeProgress))
                        .rotateZ(hand * (0.48F * shearProgress + 1.45F * plungeProgress));
                size = switch (layer) {
                    case 0 -> new Vector3f(2.4F, 1.45F, 9.5F).mul(shrink);
                    case 1 -> new Vector3f(1.35F, 0.38F, 8.8F).mul(shrink);
                    default -> {
                        spin.rotateY(speed).rotateZ(0.785F).rotateX(0.615F);
                        yield new Vector3f((1.8F + 0.55F * open) * shrink);
                    }
                };
            } else {
                // Upper keystone capital stays overhead as a jagged, canted vault stub after lower ribs shear away.
                float stubRecoil = shearProgress * 0.65F - plungeProgress * 0.25F;
                shift = radial.transform(new Vector3f(open * 1.35F + tremor * 0.5F,
                        y - baseDrop - crackProgress * 0.35F + stubRecoil, 0.0F));
                spin.set(radial)
                        .rotateX(hand * (0.16F * open + 0.42F * crackProgress + 0.28F * shearProgress))
                        .rotateZ(-hand * 0.24F * shearProgress);
                size = layer == 3
                        ? new Vector3f(2.65F, 0.9F, 3.8F)
                        : new Vector3f(2.3F, 3.6F, 2.3F);
            }
        }

        shift.add(spin.transform(new Vector3f(size).mul(-0.5F)));
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(interpolate ? interpolationTicks : 0);
        display.setTransformation(new Transformation(shift, spin, size, new Quaternionf()));

        if (interpolate && layer == 2) {
            World world = display.getWorld();
            if (world != null) {
                if (stage == CollapseStage.CRACK || stage == CollapseStage.SHEAR) {
                    Location fracture = display.getLocation().add(0.0D, -2.5D - open * 1.8D, 0.0D);
                    world.spawnParticle(Particle.ELECTRIC_SPARK, fracture, 6, 0.85D, 0.7D, 0.85D, 0.08D);
                    world.spawnParticle(Particle.END_ROD, fracture, 4, 0.55D, 0.6D, 0.55D, 0.04D);
                } else if (stage == CollapseStage.PLUNGE) {
                    double maxDrop = Math.max(6.0D, display.getLocation().getY() - (center.getY() + 1.6D));
                    Location trail = display.getLocation().add(0.0D, -2.0D - maxDrop * plungeProgress * plungeProgress, 0.0D);
                    world.spawnParticle(Particle.CLOUD, trail, 3, 0.6D, 0.5D, 0.6D, 0.03D);
                    world.spawnParticle(Particle.END_ROD, trail, 3, 0.45D, 0.5D, 0.45D, 0.04D);
                } else if (reveal >= 30L && reveal <= 150L) {
                    Location spark = display.getLocation().add(0.0D, -3.0D - open * 2.0D, 0.0D);
                    world.spawnParticle(Particle.END_ROD, spark, 3, 0.45D, 0.6D, 0.45D, 0.025D);
                }
            }
        }
        return true;
    }

    private void emitShatterOnce(Piece piece) {
        int bit = 1 << piece.sector;
        if ((shatteredMask & bit) != 0 || center == null) {
            return;
        }
        shatteredMask |= bit;
        World world = piece.display.getWorld();
        if (world == null) {
            return;
        }
        Location impact = piece.display.getLocation().clone();
        impact.setY(center.getY() + 1.25D);
        world.spawnParticle(Particle.CLOUD, impact, 22, 1.9D, 0.55D, 1.9D, 0.09D);
        world.spawnParticle(Particle.END_ROD, impact, 18, 1.6D, 1.1D, 1.6D, 0.14D);
        world.spawnParticle(Particle.ELECTRIC_SPARK, impact, 20, 1.5D, 0.9D, 1.5D, 0.18D);
        world.playSound(impact, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, SoundCategory.BLOCKS, 2.2F, 0.58F);
        world.playSound(impact, Sound.BLOCK_DEEPSLATE_BRICKS_BREAK, SoundCategory.BLOCKS, 2.0F, 0.52F);
    }

    private static float smooth(float t) {
        t = Math.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}

package me.copimine.endevent;

import me.copimine.endevent.domain.LastSealSceneCompositionPolicy;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.logging.Level;
import org.bukkit.Bukkit;

/**
 * Master V7 §22.7.2–§22.7.4: the bounded server fallback for the Last Seal
 * collision-of-worlds scene.
 *
 * <p>Plates, debris and broken seal fragments are ordinary {@link BlockDisplay}
 * entities, so the scene is real 3D and does not depend on a custom shader or
 * the client mod. Only the authored, seeded masses from
 * {@link LastSealSceneCompositionPolicy} are spawned: no floor cell becomes a
 * display, nothing carries collision, damage, teleport or status, and every
 * display is removed by {@link #stop()} on any exit path.</p>
 *
 * <p>Poses are refreshed on a slow cadence with client-side interpolation, so a
 * 20-player raid pays for a handful of transforms per second rather than a
 * packet per display per tick.</p>
 */
final class LastSealSceneComposer {
    /** Two pose updates per second; the client interpolates between them. */
    static final int POSE_INTERVAL_TICKS = 10;
    private static final Material[] PLATE_MATERIALS = {
            Material.DEEPSLATE, Material.END_STONE, Material.OBSIDIAN,
            Material.CRACKED_DEEPSLATE_BRICKS, Material.SMOOTH_BASALT,
            Material.AMETHYST_BLOCK
    };
    private static final Material[] DEBRIS_MATERIALS = {
            Material.END_STONE, Material.DEEPSLATE, Material.OBSIDIAN,
            Material.AMETHYST_BLOCK, Material.END_STONE_BRICKS,
            Material.CRACKED_DEEPSLATE_TILES, Material.POLISHED_BLACKSTONE_BRICKS
    };

    private final List<BlockDisplay> displays = new ArrayList<>();
    private final List<LastSealSceneCompositionPolicy.Plate> plates = new ArrayList<>();
    private final List<LastSealSceneCompositionPolicy.Debris> debris = new ArrayList<>();
    private final List<LastSealSceneCompositionPolicy.Fragment> fragments = new ArrayList<>();
    private LastSealSceneCompositionPolicy.Scene scene;
    private Location origin;
    private long lastPoseTick = Long.MIN_VALUE;

    boolean start(World world, Location floorCentre, LastSealSceneCompositionPolicy.Scene composed,
                  long now, BiPredicate<Location, Double> placement) {
        if (world == null || floorCentre == null || !displays.isEmpty()) return !displays.isEmpty();
        if (!LastSealSceneCompositionPolicy.insideSite(composed)) {
            return false;
        }
        origin = floorCentre.clone();
        scene = composed;
        try {
            for (LastSealSceneCompositionPolicy.Plate plate : composed.plates()) {
                BlockDisplay display = spawn(world, point(plate.angle(), plate.distance(),
                                plate.height()), PLATE_MATERIALS[plate.index() % PLATE_MATERIALS.length],
                        new Vector3f((float) plate.width(), (float) plate.thickness(),
                                (float) plate.depth()),
                        new Quaternionf().rotateY((float) plate.yaw())
                                .rotateZ((float) plate.tilt()), placement, .4D);
                if (display != null) {
                    plates.add(plate);
                }
            }
            for (LastSealSceneCompositionPolicy.Debris shard : composed.debris()) {
                BlockDisplay display = spawn(world, point(shard.angle(), shard.distance(),
                                shard.height()), DEBRIS_MATERIALS[shard.index() % DEBRIS_MATERIALS.length],
                        new Vector3f((float) shard.scale()),
                        new Quaternionf().rotateY((float) (shard.angle() + shard.phase()))
                                .rotateX((float) (shard.phase() * 0.5D)), placement, shard.drift());
                if (display != null) {
                    debris.add(shard);
                }
            }
            for (LastSealSceneCompositionPolicy.Fragment fragment : composed.fragments()) {
                BlockDisplay display = spawn(world, point(fragment.angle(), fragment.distance(),
                                fragment.height()), Material.END_STONE_BRICK_SLAB,
                        new Vector3f((float) fragment.scale(), (float) (fragment.scale() * 0.45D),
                                (float) fragment.scale()),
                        new Quaternionf().rotateY((float) fragment.yaw())
                                .rotateZ((float) fragment.tilt()), placement, .12D);
                if (display != null) {
                    fragments.add(fragment);
                }
            }
        } catch (RuntimeException failure) {
            Bukkit.getLogger().log(Level.WARNING, "Last Seal decorative scene stopped", failure);
            stop();
            return false;
        }
        lastPoseTick = now - POSE_INTERVAL_TICKS;
        if (!displays.isEmpty()) {
            world.playSound(floorCentre, Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN,
                    SoundCategory.BLOCKS, 0.75F, 0.55F);
        }
        return !displays.isEmpty();
    }

    private BlockDisplay spawn(World world, Location at, Material material, Vector3f scale,
                               Quaternionf rotation, BiPredicate<Location, Double> placement, double drift) {
        double envelope = scale.length() * .5D + drift + .05D;
        if (!placement.test(at, envelope)) return null;
        BlockDisplay display = world.spawn(at, BlockDisplay.class, entity -> {
            entity.setBlock(material.createBlockData());
            entity.setPersistent(false);
            entity.setViewRange(2.6F);
            entity.setBrightness(new Display.Brightness(9, 12));
            entity.setInterpolationDuration(POSE_INTERVAL_TICKS);
            entity.setInterpolationDelay(0);
            entity.setTransformation(transformation(scale, rotation, 0.0D, 0.0D));
        });
        displays.add(display);
        return display;
    }

    void tick(long now) {
        if (displays.isEmpty() || scene == null) {
            return;
        }
        if (now - lastPoseTick < POSE_INTERVAL_TICKS) {
            return;
        }
        lastPoseTick = now;
        int cursor = 0;
        for (LastSealSceneCompositionPolicy.Plate plate : plates) {
            BlockDisplay display = displays.get(cursor++);
            double wave = Math.sin(now * 0.006D + plate.phase()) * 0.28D;
            display.setTransformation(transformation(
                    new Vector3f((float) plate.width(), (float) plate.thickness(),
                            (float) plate.depth()),
                    new Quaternionf().rotateY((float) (plate.yaw() + wave * 0.18D))
                            .rotateZ((float) (plate.tilt() + wave * 0.10D)),
                    wave, 0.10D * Math.cos(now * 0.004D + plate.phase())));
        }
        for (LastSealSceneCompositionPolicy.Debris shard : debris) {
            BlockDisplay display = displays.get(cursor++);
            double wave = Math.sin(now * 0.008D + shard.phase()) * shard.drift();
            display.setTransformation(transformation(
                    new Vector3f((float) shard.scale()),
                    new Quaternionf().rotateY((float) (shard.angle() + now * shard.spin()))
                            .rotateX((float) (shard.phase() + now * shard.spin() * 0.5D)),
                    wave, Math.cos(now * 0.005D + shard.phase()) * shard.drift()));
        }
        for (LastSealSceneCompositionPolicy.Fragment fragment : fragments) {
            BlockDisplay display = displays.get(cursor++);
            double wave = Math.sin(now * 0.004D + fragment.phase()) * 0.12D;
            display.setTransformation(transformation(
                    new Vector3f((float) fragment.scale(), (float) (fragment.scale() * 0.45D),
                            (float) fragment.scale()),
                    new Quaternionf().rotateY((float) (fragment.yaw() + wave))
                            .rotateZ((float) (fragment.tilt() + wave * 0.5D)),
                    0.0D, wave));
        }
    }

    private static Transformation transformation(Vector3f scale, Quaternionf rotation,
                                                 double driftX, double driftZ) {
        Vector3f translation = rotation.transform(new Vector3f(scale).mul(-.5F))
                .add((float) driftX, 0F, (float) driftZ);
        return new Transformation(translation, rotation, scale, new Quaternionf());
    }

    private Location point(double angle, double distance, double height) {
        return origin.clone().add(Math.cos(angle) * distance, height, Math.sin(angle) * distance);
    }

    void stop() {
        for (BlockDisplay display : displays) {
            if (display != null && display.isValid()) {
                display.remove();
            }
        }
        displays.clear();
        plates.clear();
        debris.clear();
        fragments.clear();
        scene = null;
        origin = null;
        lastPoseTick = Long.MIN_VALUE;
    }

    boolean active() {
        return !displays.isEmpty();
    }

    LastSealSceneCompositionPolicy.Scene scene() {
        return scene;
    }

    Location origin() {
        return origin == null ? null : origin.clone();
    }

    int budget() {
        return displays.size();
    }
}

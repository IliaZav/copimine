package me.copimine.endevent;

import me.copimine.endevent.domain.LastSealSceneCompositionPolicy;
import me.copimine.endevent.domain.SpellCastPacket.Lane;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.logging.Logger;

/** Owns an immutable set of validated scene anchors and a small vanilla fallback. */
final class LastSealSceneComposer {
    record Cue(String token, int index, int guardianSlot, List<Lane> lanes) {}
    private record Fallback(Location at, Material material, float scale, double yaw) {}

    private final List<Cue> cues = new ArrayList<>();
    private final Map<Fallback, BlockDisplay> fallback = new LinkedHashMap<>();
    private Location origin;
    private long seed;
    private long nextFallbackTick;

    boolean start(Location center, LastSealSceneCompositionPolicy.Scene scene,
                  BiPredicate<Location, Double> elevatedPlacement,
                  BiPredicate<Location, Double> floorPlacement, List<Location> cavityCells, Logger logger) {
        if (origin != null) return true;
        origin = center.clone();
        seed = scene.seed();
        List<Lane> islands = new ArrayList<>();
        List<Lane> debris = new ArrayList<>();
        int seals = 0;
        int fractures = 0;
        for (var plate : scene.plates()) {
            float scale = (float) Math.clamp(plate.width() + 4D, 6D, 9D);
            Location at = relocate(plate.angle(), plate.distance(), 13 + plate.height(),
                    scale * .85, elevatedPlacement);
            if (at == null) continue;
            islands.add(lane(at, plate.yaw(), scale, 0));
            fallback.put(new Fallback(at, Material.END_STONE_BRICKS, scale * .42F, plate.yaw()), null);
        }
        for (var shard : scene.debris()) {
            float scale = (float) (shard.scale() * 2.25);
            Location at = relocate(shard.angle(), shard.distance(), 7 + shard.height(),
                    scale * .9 + .6, elevatedPlacement);
            if (at != null) debris.add(lane(at, shard.phase(), scale, 0));
        }
        for (var fragment : scene.fragments()) {
            float scale = (float) (4.3 + fragment.scale() * 1.7);
            Location at = relocate(fragment.angle(), scene.radius() * .35, 9 + fragment.height(),
                    scale * .66 + 1.2, elevatedPlacement);
            if (at == null) continue;
            double tangent = fragment.angle() + Math.PI / 2;
            cues.add(new Cue("seal_rib", fragment.index(), fragment.index(),
                    List.of(lane(at, tangent, scale, 0))));
            seals++;
            if (fragment.index() % 2 == 0) {
                fallback.put(new Fallback(at, Material.CRYING_OBSIDIAN, scale * .38F, tangent), null);
            }
        }
        for (var fissure : scene.fissures()) {
            double start = scene.radius() * .18;
            float width = (float) Math.clamp(Math.abs(fissure.bend()) * .85 + 1.65, 1.65, 2.5);
            float length = (float) Math.min(fissure.length(), scene.radius() - start - width - 2);
            Location at = point(fissure.angle(), start, .04);
            // Retain the continuous validated prefix. In particular, no mesh enters a
            // protected room or crosses a retained wall to reach an aesthetic endpoint.
            double usable = 0;
            while (usable <= length && floorPlacement.test(
                    at.clone().add(Math.cos(fissure.angle()) * usable, 0,
                            Math.sin(fissure.angle()) * usable), (double) width)) usable += .5;
            length = (float) Math.min(length, usable - .5);
            if (length < 7) continue;
            // Encode the authored branch count with a narrow set of explicit tokens.
            String token = "seal_fracture_" + Math.clamp(fissure.branches(), 2, 4);
            cues.add(new Cue(token, fissure.index(), -1,
                    List.of(lane(at, fissure.angle(), width, length))));
            fractures++;
        }
        List<Lane> cavities = cavityCells.stream().map(at -> lane(at, 0, .49F, 0)).toList();
        addBatches("seal_fissure_cavity", cavities);
        addBatches("seal_island", islands);
        addBatches("seal_debris", debris);
        int planned = scene.displayBudget() + scene.fissures().size() + cavities.size();
        int accepted = islands.size() + debris.size() + seals + fractures + cavities.size();
        logger.info("LAST_SEAL_SCENE plan=" + LastSealSceneCompositionPolicy.digest(scene)
                + " planned=" + planned + " accepted=" + accepted + " rejected=" + (planned - accepted)
                + " islands=" + islands.size() + " debris=" + debris.size()
                + " ribs=" + seals + " fractures=" + fractures + " cavity_cells=" + cavities.size() + " signed_batches=" + cues.size());
        if (accepted == 0) stop();
        return accepted != 0;
    }

    private void addBatches(String token, List<Lane> lanes) {
        for (int index = 0; index < lanes.size(); index += 3) {
            cues.add(new Cue(token, index / 3, -1,
                    List.copyOf(lanes.subList(index, Math.min(index + 3, lanes.size())))));
        }
    }

    List<Cue> cues() { return cues; }
    long seed() { return seed; }
    Location origin() { return origin; }

    private Location relocate(double angle, double distance, double height, double envelope,
                              BiPredicate<Location, Double> placement) {
        for (int offset = 0; offset < 12; offset++) {
            double rotation = switch (offset % 4) {
                case 1 -> -.09;
                case 2 -> .09;
                case 3 -> .19;
                default -> 0;
            };
            Location at = point(angle + rotation, distance - offset / 4 * 1.8, height + offset / 4 * 3.0);
            if (placement.test(at, envelope)) return at;
        }
        return null;
    }

    private Location point(double angle, double distance, double height) {
        return origin.clone().add(Math.cos(angle) * distance, height, Math.sin(angle) * distance);
    }

    private static Lane lane(Location at, double yaw, float width, float length) {
        return new Lane((float) at.getX(), (float) at.getY(), (float) at.getZ(),
                (float) Math.cos(yaw), 0, (float) Math.sin(yaw), width, length);
    }

    void tick(long now, Logger logger) {
        if (origin == null || now < nextFallbackTick) return;
        nextFallbackTick = now + 40;
        int previous = (int) fallback.values().stream().filter(entity -> entity != null && entity.isValid()).count();
        for (var entry : fallback.entrySet()) {
            if (entry.getValue() != null && entry.getValue().isValid()) continue;
            Fallback piece = entry.getKey();
            World world = piece.at().getWorld();
            if (!world.isChunkLoaded(piece.at().getBlockX() >> 4, piece.at().getBlockZ() >> 4)) continue;
            try {
                entry.setValue(world.spawn(piece.at(), BlockDisplay.class, display -> {
                    display.setPersistent(false);
                    display.setBlock(piece.material().createBlockData());
                    display.setViewRange(1.8F);
                    display.setBrightness(new Display.Brightness(10, 12));
                    var rotation = new Quaternionf().rotateY((float) -piece.yaw());
                    var dimensions = new Vector3f(piece.scale(), piece.scale() * .42F, piece.scale() * .62F);
                    display.setTransformation(new Transformation(rotation.transform(
                            new Vector3f(dimensions).mul(-.5F)), rotation, dimensions, new Quaternionf()));
                }));
            } catch (RuntimeException failure) {
                logger.warning("LAST_SEAL_FALLBACK_SPAWN_FAILED " + failure.getMessage());
            }
        }
        int live = (int) fallback.values().stream().filter(entity -> entity != null && entity.isValid()).count();
        if (live != previous) logger.info("LAST_SEAL_FALLBACK rendered_entities=" + live + " planned=" + fallback.size());
    }

    void stop() {
        for (BlockDisplay display : fallback.values()) {
            if (display != null) display.remove();
        }
        fallback.clear();
        cues.clear();
        origin = null;
        nextFallbackTick = 0;
    }
}

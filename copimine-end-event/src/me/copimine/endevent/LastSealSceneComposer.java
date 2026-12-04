package me.copimine.endevent;

import me.copimine.endevent.domain.LastSealSceneCompositionPolicy;
import me.copimine.endevent.domain.SpellCastPacket;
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
import java.util.function.IntPredicate;
import java.util.logging.Logger;

/** Owns an immutable set of validated scene anchors and a small vanilla fallback. */
final class LastSealSceneComposer {
    private static final int SEAL_SECTORS = 8;
    record Cue(String token, int index, int guardianSlot, List<Lane> lanes) {}
    private record Fallback(Location at, Material material, float scale, double yaw,
                            int guardianSlot, int collapseMilestone) {}
    private record Placement(Location at, float scale) {}

    private final List<Cue> cues = new ArrayList<>();
    private final Map<Fallback, BlockDisplay> fallback = new LinkedHashMap<>();
    private final Map<Fallback, Integer> fallbackStages = new LinkedHashMap<>();
    private Location origin;
    private long seed;
    private long nextFallbackTick;

    boolean start(Location center, LastSealSceneCompositionPolicy.Scene scene,
                  BiPredicate<Location, Double> elevatedPlacement,
                  BiPredicate<Location, Double> floorPlacement, BiPredicate<Location, Double> sealPlacement,
                  List<Location> cavityCells, Logger logger) {
        if (origin != null) return true;
        origin = center.clone();
        seed = scene.seed();
        int sealSectors = addCentralSeal(scene.radius(), sealPlacement);
        List<Lane> islands = new ArrayList<>();
        List<Lane> debris = new ArrayList<>();
        int seals = 0;
        int fractures = 0;
        for (var plate : scene.plates()) {
            // Monument scale: the laid-out width now drives a 12-20 block mass
            // at 18.5+ blocks of lift, so the shifted world plates read from
            // the far rim instead of forming a small cluster over the Core.
            float scale = (float) Math.clamp(8D + plate.width() * 1.8D, 12D, 20D);
            Placement place = fit(plate.angle(), plate.distance(), 18.5D + plate.height(),
                    scale, .85D, elevatedPlacement);
            if (place == null) continue;
            int index = islands.size();
            islands.add(lane(place.at(), plate.yaw(), place.scale(), 0));
            int milestone = SpellCastPacket.lastSealCollapseMilestone(seedForIndex(index / 3), index % 3);
            fallback.put(new Fallback(place.at(), Material.END_STONE_BRICKS,
                    place.scale() * .75F, plate.yaw(), -1, milestone), null);
        }
        for (var shard : scene.debris()) {
            float scale = (float) (shard.scale() * 2.6D);
            Location at = relocate(shard.angle(), shard.distance(), 9D + shard.height(),
                    scale * .9 + .6, elevatedPlacement);
            if (at != null) debris.add(lane(at, shard.phase(), scale, 0));
        }
        for (var fragment : scene.fragments()) {
            // Broken monumental seal segments: 12-17 block silhouettes on the
            // authored ~24-29 block ring, lifted 18+ blocks so the broken seal
            // frames the whole phase instead of sitting on the floor.
            float scale = (float) Math.clamp(9D + fragment.scale() * 2.2D, 12D, 17D);
            float sealRadius = (float) fragment.distance();
            Placement place = fit(fragment.angle(), sealRadius, 18D + fragment.height(),
                    scale, .82D, elevatedPlacement);
            if (place == null) continue;
            double tangent = fragment.angle() + Math.PI / 2;
            cues.add(new Cue("seal_rib", fragment.index(), fragment.index(),
                    List.of(lane(place.at(), tangent, place.scale(), 0))));
            seals++;
            if (fragment.index() % 2 == 0) {
                int milestone = SpellCastPacket.lastSealCollapseMilestone(seedForIndex(fragment.index()), 0);
                fallback.put(new Fallback(place.at(), Material.CRYING_OBSIDIAN,
                        place.scale() * .65F, tangent, fragment.index(), milestone), null);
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
        int planned = scene.displayBudget() + scene.fissures().size() + cavities.size() + SEAL_SECTORS;
        int accepted = islands.size() + debris.size() + seals + fractures + cavities.size() + sealSectors;
        logger.info("LAST_SEAL_SCENE plan=" + LastSealSceneCompositionPolicy.digest(scene)
                + " planned=" + planned + " accepted=" + accepted + " rejected=" + (planned - accepted)
                + " islands=" + islands.size() + " debris=" + debris.size()
                + " ribs=" + seals + " fractures=" + fractures + " seal_sectors=" + sealSectors
                + " cavity_cells=" + cavities.size() + " signed_batches=" + cues.size());
        boolean readable = islands.size() >= 3 && seals >= 4 && fractures >= 3 && debris.size() >= 6
                && sealSectors >= 4;
        if (!readable) {
            logger.warning("LAST_SEAL_SCENE_INCOMPLETE islands=" + islands.size() + "/3 ribs=" + seals
                    + "/4 fractures=" + fractures + "/3 debris=" + debris.size() + "/6 seal="
                    + sealSectors + "/4");
            stop();
        }
        return readable;
    }

    private int addCentralSeal(double arenaRadius, BiPredicate<Location, Double> floorPlacement) {
        double outer = Math.clamp(arenaRadius * .43D, 15D, 20D);
        List<Cue> best = List.of();
        for (double inset : new double[]{0D, 1D, 2D}) {
            double radius = Math.max(15D, outer - inset);
            for (double offset : new double[]{0D, Math.PI / 16D}) {
                List<Cue> attempt = centralSealCourses(radius, offset, floorPlacement);
                if (attempt.size() > best.size()) best = attempt;
                if (best.size() == SEAL_SECTORS) break;
            }
            if (best.size() == SEAL_SECTORS) break;
        }
        cues.addAll(best);
        return best.size();
    }

    private List<Cue> centralSealCourses(double outer, double offset, BiPredicate<Location, Double> floorPlacement) {
        List<Cue> admitted = new ArrayList<>(SEAL_SECTORS);
        double sector = Math.PI * 2D / SEAL_SECTORS;
        for (int slot = 0; slot < SEAL_SECTORS; slot++) {
            double angle = slot * sector - sector * .5D + offset;
            List<Lane> courses = new ArrayList<>(2);
            for (double radius : new double[]{outer, outer - 3.15D}) {
                Location from = point(angle + .035D, radius, .028D);
                Location to = point(angle + sector - .035D, radius, .028D);
                double yaw = Math.atan2(to.getZ() - from.getZ(), to.getX() - from.getX());
                double length = from.distance(to);
                float width = radius == outer ? 1.18F : .68F;
                int samples = (int) Math.ceil(length / .5D);
                int clearStart = -1;
                int bestStart = 0;
                int bestLength = 0;
                for (int i = 0; i <= samples; i++) {
                    double along = length * i / samples;
                    if (floorPlacement.test(from.clone().add(Math.cos(yaw) * along, 0D,
                            Math.sin(yaw) * along), (double) width)) {
                        if (clearStart < 0) clearStart = i;
                        if (i - clearStart > bestLength) {
                            bestStart = clearStart;
                            bestLength = i - clearStart;
                        }
                    } else {
                        clearStart = -1;
                    }
                }
                float span = (float) (length * bestLength / samples);
                if (span < 2.5F) continue;
                double start = length * bestStart / samples;
                Location at = from.add(Math.cos(yaw) * start, 0D, Math.sin(yaw) * start);
                courses.add(lane(at, yaw, width, span));
            }
            if (!courses.isEmpty()) {
                admitted.add(new Cue("seal_dais", slot, slot, List.copyOf(courses)));
            }
        }
        return admitted;
    }

    private void addBatches(String token, List<Lane> lanes) {
        for (int index = 0; index < lanes.size(); index += 3) {
            cues.add(new Cue(token, index / 3, -1,
                    List.copyOf(lanes.subList(index, Math.min(index + 3, lanes.size())))));
        }
    }

    List<Cue> cues() { return cues; }
    long seedFor(Cue cue) { return seedForIndex(cue.index()); }
    private long seedForIndex(int index) { return seed * 0x9e3779b9L + index; }
    Location origin() { return origin; }

    private Placement fit(double angle, double distance, double height, float scale, double envelopeFactor,
                          BiPredicate<Location, Double> placement) {
        for (float factor : new float[]{1F, .85F, .7F, .55F}) {
            float candidateScale = scale * factor;
            Location at = relocate(angle, distance, height, candidateScale * envelopeFactor, placement);
            if (at != null) return new Placement(at, candidateScale);
        }
        return null;
    }

    private Location relocate(double angle, double distance, double height, double envelope,
                              BiPredicate<Location, Double> placement) {
        for (int offset = 0; offset < 12; offset++) {
            double rotation = switch (offset % 4) {
                case 1 -> -.09;
                case 2 -> .09;
                case 3 -> .19;
                default -> 0;
            };
            double adjustedHeight = height + switch (offset / 4) {
                case 1 -> -3.0D;
                case 2 -> 3.0D;
                default -> 0D;
            };
            Location at = point(angle + rotation, Math.max(0D, distance - offset / 4 * 1.8), adjustedHeight);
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
                    applyFallbackPose(display, piece, fallbackStages.getOrDefault(piece, 0), false);
                }));
            } catch (RuntimeException failure) {
                logger.warning("LAST_SEAL_FALLBACK_SPAWN_FAILED " + failure.getMessage());
            }
        }
        int live = (int) fallback.values().stream().filter(entity -> entity != null && entity.isValid()).count();
        if (live != previous) logger.info("LAST_SEAL_FALLBACK rendered_entities=" + live + " planned=" + fallback.size());
    }

    void updateFallback(IntPredicate destroyed, int collapse) {
        for (var entry : fallback.entrySet()) {
            Fallback piece = entry.getKey();
            int stage = piece.guardianSlot() >= 0 && (destroyed.test(piece.guardianSlot())
                    || piece.guardianSlot() == 6 && destroyed.test(7)) ? 1 : 0;
            if (collapse >= piece.collapseMilestone()) stage |= 2;
            int previous = fallbackStages.getOrDefault(piece, 0);
            if (stage == previous) continue;
            fallbackStages.put(piece, stage);
            BlockDisplay display = entry.getValue();
            if (display != null && display.isValid()) applyFallbackPose(display, piece, stage, true);
        }
    }

    private static void applyFallbackPose(BlockDisplay display, Fallback piece, int stage, boolean animate) {
        boolean broken = (stage & 1) != 0;
        boolean falling = (stage & 2) != 0;
        var rotation = new Quaternionf().rotateY((float) -piece.yaw() + (broken ? .28F : 0F))
                .rotateZ(falling ? (piece.collapseMilestone() == 1 ? -.39F : .32F) : broken ? .18F : 0F);
        float scale = piece.scale();
        var dimensions = new Vector3f(scale, scale * .42F, scale * .62F);
        Vector3f offset = rotation.transform(new Vector3f(dimensions).mul(-.5F));
        if (falling) offset.y -= scale * (piece.guardianSlot() >= 0 ? .4F : .59F);
        display.setBrightness(new Display.Brightness(stage == 0 ? 10 : 7, stage == 0 ? 12 : 9));
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(animate ? falling ? 48 : 32 : 0);
        display.setTransformation(new Transformation(offset, rotation, dimensions, new Quaternionf()));
    }

    void stop() {
        for (BlockDisplay display : fallback.values()) {
            if (display != null) display.remove();
        }
        fallback.clear();
        fallbackStages.clear();
        cues.clear();
        origin = null;
        nextFallbackTick = 0;
    }
}

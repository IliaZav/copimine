package me.copimine.endevent;

import java.util.ArrayList;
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

/** Eight suspended keystones echo the eight courses of the floor seal. No world edits. */
final class RiftVault {
    private static final Material[] COURSE = { Material.CRYING_OBSIDIAN, Material.PEARLESCENT_FROGLIGHT,
            Material.AMETHYST_BLOCK, Material.GILDED_BLACKSTONE, Material.END_ROD };
    private static final Material[] HEART = { Material.SEA_LANTERN, Material.AMETHYST_BLOCK,
            Material.PEARLESCENT_FROGLIGHT, Material.CRYING_OBSIDIAN, Material.OCHRE_FROGLIGHT };
    private record Piece(int sector, int layer, BlockDisplay display) {}
    private final List<Piece> pieces = new ArrayList<>();
    private long owner = Long.MIN_VALUE, next, brokenAt;
    private int station, broken;
    private final long[] retry = new long[9];
    private Location center;

    void clear() {
        for (Piece piece : pieces) piece.display.remove();
        pieces.clear();
        station = broken = 0;
        java.util.Arrays.fill(retry, 0);
        center = null;
        next = 0;
    }

    void tick(Location floor, int ceiling, long generation, long now, long reveal, int collapse,
              Predicate<Location> protectedCell) {
        if (center != null && (owner != generation || !center.equals(floor))) clear();
        if (center == null) {
            center = floor.clone();
            owner = generation;
        }
        if (collapse != broken) {
            broken = collapse;
            brokenAt = now;
            next = now;
            center.getWorld().playSound(center.clone().add(0, 14, 0), Sound.BLOCK_AMETHYST_BLOCK_BREAK,
                    SoundCategory.BLOCKS, 2.8F, broken == 1 ? .75F : .5F);
        }
        if (now < next) return;
        next = now + (reveal < 0 ? 10 : 5);
        // Admit one swept volume per update. Keep a missing sector dark in an obstructed room.
        int slot = station++ % 9;
        pieces.removeIf(piece -> !piece.display.isValid());
        if (now >= retry[slot] && pieces.stream().filter(piece -> piece.sector == slot).count() < 5) {
            retry[slot] = now + 400;
            pieces.removeIf(piece -> {
                if (piece.sector != slot) return false;
                piece.display.remove();
                return true;
            });
            Location at = anchor(slot);
            at.setY(Math.min(ceiling - 6, floor.getY() + 31));
            while (at.getY() >= floor.getY() + 24 && !clearVolume(at, protectedCell)) at.subtract(0, 4, 0);
            if (at.getY() >= floor.getY() + 24) {
                Material[] palette = slot == 0 ? HEART : COURSE;
                for (int layer = 0; layer < palette.length; layer++) {
                    Material material = palette[layer];
                    BlockDisplay display = at.getWorld().spawn(at, BlockDisplay.class, entity -> {
                        entity.setPersistent(false);
                        entity.setViewRange(2F);
                        entity.setBlock(material.createBlockData());
                        entity.setBrightness(new Display.Brightness(15, 15));
                    });
                    Piece piece = new Piece(slot, layer, display);
                    pieces.add(piece);
                    pose(piece, now, reveal, false);
                }
            }
        }
        for (Piece piece : pieces) pose(piece, now, reveal, true);
    }

    private Location anchor(int slot) {
        double angle = (slot - 1) * Math.PI / 4;
        double radius = slot == 0 ? 0 : 13.5;
        return center.clone().add(radius * Math.cos(angle), 0, radius * Math.sin(angle));
    }

    private static boolean clearVolume(Location at, Predicate<Location> protectedCell) {
        World world = at.getWorld();
        Location cell = at.clone();
        for (int x = at.getBlockX() - 6; x <= at.getBlockX() + 6; x++)
            for (int z = at.getBlockZ() - 6; z <= at.getBlockZ() + 6; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) return false;
                for (int y = at.getBlockY() - 10; y <= at.getBlockY() + 5; y++) {
                    cell.set(x + .5, y + .5, z + .5);
                    if (!world.getBlockAt(x, y, z).getType().isAir() || protectedCell.test(cell)) return false;
                }
            }
        return true;
    }

    private void pose(Piece piece, long now, long reveal, boolean interpolate) {
        int slot = piece.sector, layer = piece.layer;
        float angle = (float) ((slot - 1) * Math.PI / 4);
        float open = smooth((reveal - 24 - slot * 6) / 80F);
        int stage = slot % 2 == 0 ? 2 : 1;
        float fall = broken < stage ? 0 : broken > stage ? 1 : smooth((now - brokenAt - layer * 2) / 30F);
        float pulse = (float) Math.sin(now * .047 + angle);
        float speed = reveal < 0 ? now * .009F : now * .009F + reveal * .015F;
        var spin = new Quaternionf();
        Vector3f size;
        Vector3f shift;
        if (slot == 0) {
            // A rotating faceted lantern with crossed, independently precessing orbits.
            spin.rotateY((layer % 2 == 0 ? speed : -speed) + layer * 1.57F);
            if (layer < 2) {
                spin.rotateZ(.785F).rotateX(.615F);
                size = new Vector3f((layer == 0 ? 3.8F : 3.45F) + open + pulse * .18F);
                shift = new Vector3f(0, -.5F - open * 2 - fall * 2 + pulse * .35F, 0);
            } else {
                spin.rotateZ((layer - 3) * (.28F + .33F * open));
                size = new Vector3f(9.8F, layer == 3 ? .85F : .4F, .55F);
                shift = new Vector3f(0, -1F - 2 * open - fall * 2, 0);
            }
        } else {
            var radial = new Quaternionf().rotateY(-angle);
            float drop = open * (slot % 2 == 0 ? 1.8F : .8F) + fall * 3;
            float y = switch (layer) {
                case 0 -> 0;
                case 1 -> -.85F;
                case 2 -> -2.35F + pulse * .42F;
                case 3 -> 1.15F;
                default -> 2.9F;
            };
            shift = radial.transform(new Vector3f(open * 1.35F, y - drop, 0));
            spin.set(radial).rotateX((slot % 2 == 0 ? 1 : -1) * (.16F * open + .85F * fall));
            size = switch (layer) {
                case 0 -> new Vector3f(2.4F, 1.45F, 9.5F);
                case 1 -> new Vector3f(1.35F, .38F, 8.8F);
                case 2 -> {
                    spin.rotateY(speed).rotateZ(.785F).rotateX(.615F);
                    yield new Vector3f(1.8F + .55F * open);
                }
                case 3 -> new Vector3f(2.65F, .9F, 3.8F);
                default -> new Vector3f(2.3F, 3.6F, 2.3F);
            };
        }
        shift.add(spin.transform(new Vector3f(size).mul(-.5F)));
        BlockDisplay display = piece.display;
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(interpolate ? reveal < 0 ? 10 : 5 : 0);
        display.setTransformation(new Transformation(shift, spin, size, new Quaternionf()));
        if (interpolate && layer == 2 && (fall > 0 && fall < 1 || reveal >= 30 && reveal <= 150)) {
            Location spark = display.getLocation().add(0, -3 - open * 2 - fall * 3, 0);
            spark.getWorld().spawnParticle(Particle.END_ROD, spark, 3, .45, .6, .45, .025);
        }
    }

    private static float smooth(float t) {
        t = Math.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }
}

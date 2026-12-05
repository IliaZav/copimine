package me.copimine.endevent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The walls and vault rise with the same square heat stages as the floor. */
final class OverloadArenaScenery {
    private static final Material FRAME = Material.POLISHED_BLACKSTONE_BRICKS;
    private static final Material RIB = Material.POLISHED_BASALT;
    private static final Material EMBER = Material.MAGMA_BLOCK;
    private static final Material COPPER = Material.CUT_COPPER;
    private record Rise(BlockDisplay display, Transformation end) {}
    private final List<BlockDisplay> displays = new ArrayList<>();
    private final List<Rise> rising = new ArrayList<>();
    private int shownStage;

    void advance(World world, LastSealArenaReveal.Square room, int floor, double heat,
                 Predicate<Location> inside) {
        for (Rise rise : rising) {
            if (!rise.display().isValid()) continue;
            rise.display().setInterpolationDelay(0);
            rise.display().setTransformation(rise.end());
        }
        rising.clear();
        if (heat >= .30 && shownStage == 0) {
            shownStage++;
            walls(world, room, floor, inside);
        }
        if (heat >= .76 && shownStage == 1) {
            shownStage++;
            vault(world, room, floor, inside);
        }
    }

    void clear() {
        displays.forEach(BlockDisplay::remove);
        displays.clear();
        rising.clear();
        shownStage = 0;
    }

    private void walls(World world, LastSealArenaReveal.Square room, int floor, Predicate<Location> inside) {
        int height = room.maxY() - floor;
        if (height < 12) return;
        for (int face = 0; face < 4; face++) {
            boolean alongX = face < 2;
            int edge = switch (face) {
                case 0 -> room.minZ() + 1;
                case 1 -> room.maxZ() - 1;
                case 2 -> room.minX() + 1;
                default -> room.maxX() - 1;
            };
            int from = alongX ? room.minX() : room.minZ();
            int span = (alongX ? room.maxX() : room.maxZ()) - from;
            if (span < 18) continue;
            for (int bay = 1; bay <= 3; bay++) {
                int middle = from + span * bay / 4;
                int base = floor + 5;
                int pillar = Math.min(20, height - 8);
                wallPiece(world, inside, alongX, middle - 2, base, edge, 5, 2, FRAME);
                wallPiece(world, inside, alongX, middle - 1, base + 2, edge, 3, pillar, RIB);
                wallPiece(world, inside, alongX, middle, base + 3, edge, 1, pillar - 2, EMBER);
                wallPiece(world, inside, alongX, middle - 2, base + pillar + 2, edge, 5, 1, COPPER);
                wallPiece(world, inside, alongX, middle - 1, base + pillar + 3, edge, 3, 1, FRAME);
            }
        }
    }

    private void wallPiece(World world, Predicate<Location> inside, boolean alongX, int along, int y,
                           int edge, int width, int height, Material material) {
        int x = alongX ? along : edge;
        int z = alongX ? edge : along;
        int sx = alongX ? width : 1;
        int sz = alongX ? 1 : width;
        if (material == EMBER) {
            // Position the inlay 5 cm in front of the basalt on the room side.
            box(world, inside, x, y, z, sx, height, sz, material, .05F);
        } else {
            box(world, inside, x, y, z, sx, height, sz, material, 0F);
        }
    }

    private void vault(World world, LastSealArenaReveal.Square room, int floor, Predicate<Location> inside) {
        int maxX = room.maxX() - 2, minX = room.minX() + 2;
        int maxZ = room.maxZ() - 2, minZ = room.minZ() + 2;
        int xSpan = maxX - minX, zSpan = maxZ - minZ;
        int top = room.maxY() - 2;
        if (top < floor + 13 || Math.min(xSpan, zSpan) < 16) return;
        for (int bay = 1; bay <= 3; bay++) {
            int x = minX + xSpan * bay / 4;
            int z = minZ + zSpan * bay / 4;
            ceilingRib(world, inside, true, minX, z, xSpan, top);
            ceilingRib(world, inside, false, minZ, x, zSpan, top - 1);
        }
        int x = minX + xSpan / 2, z = minZ + zSpan / 2;
        box(world, inside, x - 3, top - 3, z - 3, 7, 1, 7, COPPER, 0F);
        box(world, inside, x - 2, top - 5, z - 2, 5, 2, 5, FRAME, 0F);
        box(world, inside, x - 1, top - 6, z - 1, 3, 1, 3, EMBER, 0F);
    }

    private void ceilingRib(World world, Predicate<Location> inside, boolean alongX, int start,
                            int across, int span, int top) {
        for (int section = 0; section < 3; section++) {
            int from = start + span * section / 3;
            int width = start + span * (section + 1) / 3 - from;
            int x = alongX ? from : across;
            int z = alongX ? across : from;
            box(world, inside, x, top, z, alongX ? width : 2, 1, alongX ? 2 : width, FRAME, 0F);
            box(world, inside, x, top - 1, z, alongX ? width : 1, 1, alongX ? 1 : width, EMBER, 0F);
        }
    }

    private void box(World world, Predicate<Location> inside, int x, int y, int z,
                     int width, int height, int depth, Material material, float oversize) {
        for (int bx = x; bx < x + width; bx++) {
            for (int bz = z; bz < z + depth; bz++) {
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) return;
                for (int by = y; by < y + height; by++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    if (!block.isPassable() || block.isLiquid() || !inside.test(block.getLocation())) return;
                }
            }
        }
        Location origin = new Location(world, x, y, z);
        BlockDisplay display = world.spawn(origin, BlockDisplay.class, body -> {
            body.setBlock(material.createBlockData());
            body.setPersistent(false);
            body.setViewRange(2F);
            body.setDisplayWidth(Math.max(width, depth) * 2F);
            body.setDisplayHeight(height * 2F);
            body.setTransformation(transform(.04F, width, depth, oversize));
            body.setInterpolationDuration(18);
            if (material == EMBER) body.setBrightness(new Display.Brightness(15, 9));
        });
        if (!display.isValid()) {
            display.remove();
            return;
        }
        displays.add(display);
        // Publish the opening scale first. The next heat step animates a
        // tracked display instead of bundling both poses into its spawn packet.
        rising.add(new Rise(display, transform(height, width, depth, oversize)));
    }

    private Transformation transform(float height, int width, int depth, float oversize) {
        return new Transformation(new Vector3f(-oversize / 2, 0, -oversize / 2),
                new Quaternionf(), new Vector3f(width + oversize, height, depth + oversize), new Quaternionf());
    }
}

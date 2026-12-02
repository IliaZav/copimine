package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;

/** The same boxes feed the visible masonry, journaled cells and charge collision. */
public final class RiftRamTowerLayout {
    public static final int CROWN_HEIGHT = 17;
    public static final int CANNON_HEIGHT = 11;
    public static final int CONSTRUCTION_HEIGHT = 6;

    public enum Section { BODY, FORGE, CONSTRUCTION, CANNON, CROWN }

    public enum Finish { TILE, BRICK, OBSIDIAN, CRYING, GILDED, AMETHYST, COPPER }

    public record Masonry(Section section, Finish finish, int x, int y, int z,
                          int width, int height, int depth) {
        public boolean contains(int cellX, int cellY, int cellZ) {
            return cellX >= x && cellX < x + width && cellY >= y && cellY < y + height
                    && cellZ >= z && cellZ < z + depth;
        }
    }

    private RiftRamTowerLayout() { }

    public static List<Masonry> forImpacts(int impacts) {
        if (impacts >= RiftRamPolicy.REQUIRED_IMPACTS) return List.of();
        return impacts < RiftRamPolicy.MINOR_PILLARS
                ? ordinary() : main(RiftRamPolicy.finalPillarStage(impacts));
    }

    private static List<Masonry> ordinary() {
        List<Masonry> layers = new ArrayList<>();
        layers.add(tier(Section.BODY, Finish.TILE, 5, 0, 1));
        layers.add(tier(Section.BODY, Finish.BRICK, 3, 1, 7));
        for (int x : new int[]{-2, 2}) for (int z : new int[]{-2, 2}) {
            layers.add(new Masonry(Section.BODY, Finish.OBSIDIAN, x, 1, z, 1, 8, 1));
        }
        layers.add(tier(Section.BODY, Finish.CRYING, 5, 8, 1));
        layers.add(tier(Section.BODY, Finish.TILE, 7, 9, 1));
        layers.add(tier(Section.BODY, Finish.AMETHYST, 3, 10, 1));
        return List.copyOf(layers);
    }

    private static List<Masonry> main(int damageStage) {
        List<Masonry> layers = new ArrayList<>();
        layers.add(tier(Section.FORGE, Finish.TILE, 7, 0, 1));
        layers.add(tier(Section.FORGE, Finish.GILDED, 5, 1, 1));
        layers.add(tier(Section.FORGE, Finish.OBSIDIAN, 3, 2, 14));
        layers.add(tier(Section.FORGE, Finish.CRYING, 5, 4, 1));
        if (damageStage < 2) {
            layers.add(tier(Section.CONSTRUCTION, Finish.BRICK, 7, 5, 1));
            layers.add(tier(Section.CONSTRUCTION, Finish.COPPER, 5, 6, 1));
            for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) {
                layers.add(new Masonry(Section.CONSTRUCTION, Finish.TILE, x, 6, z, 1, 3, 1));
            }
        }
        if (damageStage == 0) {
            layers.add(tier(Section.CANNON, Finish.TILE, 7, 9, 1));
            layers.add(tier(Section.CANNON, Finish.CRYING, 5, 12, 1));
            for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) {
                layers.add(new Masonry(Section.CANNON, Finish.OBSIDIAN, x, 10, z, 1, 3, 1));
            }
        }
        layers.add(tier(Section.CROWN, Finish.BRICK, 5, 15, 1));
        layers.add(tier(Section.CROWN, Finish.TILE, 9, 16, 1));
        for (int side : new int[]{-4, 4}) {
            for (int corner : new int[]{-4, 4}) {
                layers.add(new Masonry(Section.CROWN, Finish.CRYING, side, CROWN_HEIGHT,
                        corner, 1, 1, 1));
            }
        }
        return List.copyOf(layers);
    }

    private static Masonry tier(Section section, Finish finish, int size, int y, int height) {
        return new Masonry(section, finish, -size / 2, y, -size / 2, size, height, size);
    }

    /** Continuous sweep of a translated body against a masonry box. */
    public static double contact(double x, double y, double z, double dx, double dy, double dz,
                                 double radiusX, double height, double radiusZ, Masonry box) {
        double[] from = { x, y, z };
        double[] delta = { dx, dy, dz };
        double[] min = { box.x - radiusX, box.y - height, box.z - radiusZ };
        double[] max = { box.x + box.width + radiusX, box.y + box.height, box.z + box.depth + radiusZ };
        double entry = 0D;
        double exit = 1D;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(delta[axis]) < 1E-9D) {
                if (from[axis] <= min[axis] || from[axis] >= max[axis]) return Double.POSITIVE_INFINITY;
                continue;
            }
            double near = (min[axis] - from[axis]) / delta[axis];
            double far = (max[axis] - from[axis]) / delta[axis];
            entry = Math.max(entry, Math.min(near, far));
            exit = Math.min(exit, Math.max(near, far));
            if (entry > exit || exit <= 0D) return Double.POSITIVE_INFINITY;
        }
        return entry;
    }
}

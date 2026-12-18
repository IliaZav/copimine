package me.copimine.fabric.dungeon;

import me.copimine.dungeon.domain.Cuboid;

/** The editor expands the named face, independently of the order of the wand clicks. */
final class SelectionExpansion {
    private SelectionExpansion() {}

    static Cuboid apply(Cuboid box, String axis, int amount) {
        if (amount < 1 || amount > 256) throw new IllegalArgumentException("Шаг 1..256");
        int x0=box.minX(),y0=box.minY(),z0=box.minZ();
        int x1=box.maxX(),y1=box.maxY(),z1=box.maxZ();
        switch (axis) {
            case "down" -> y0-=amount;
            case "up" -> y1+=amount;
            case "west" -> x0-=amount;
            case "east" -> x1+=amount;
            case "north" -> z0-=amount;
            case "south" -> z1+=amount;
            default -> throw new IllegalArgumentException("Оси: down up west east north south");
        }
        return new Cuboid(x0,y0,z0,x1,y1,z1);
    }
}

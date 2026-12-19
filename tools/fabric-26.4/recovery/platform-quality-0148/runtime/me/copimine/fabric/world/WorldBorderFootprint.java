package me.copimine.fabric.world;

import net.minecraft.world.level.border.WorldBorder;

/** A detached projection using the same bounds and clipping rules as the live vanilla border. */
final class WorldBorderFootprint {
    private WorldBorderFootprint() {}

    static WorldBorder at(WorldBorder active,double x,double z,int radius) {
        var prediction=new WorldBorder();
        prediction.setAbsoluteMaxSize(active.getAbsoluteMaxSize());
        prediction.setCenter(x,z);
        prediction.setSize(radius*2.0);
        return prediction;
    }

    static WorldBorder startup(WorldBorder active,double spawnX,double spawnZ,int radius) {
        // Only a vanilla-default footprint needs its first spawn-centered setup.
        if(active.getSize()==WorldBorder.MAX_SIZE && active.getLerpTime()==0)
            return at(active,spawnX,spawnZ,radius);
        return at(active,active.getCenterX(),active.getCenterZ(),radius);
    }

    static boolean newlyExcludes(WorldBorder active,WorldBorder prediction,double x,double z) {
        return active.isWithinBounds(x,z)&&!prediction.isWithinBounds(x,z);
    }
}

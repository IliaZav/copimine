package me.copimine.fabric.world;
import net.minecraft.world.level.border.WorldBorder;

public final class WorldBorderFootprintFixture {
    public static void main(String[] args) {
        var virgin=new WorldBorder();
        var active=WorldBorderFootprint.startup(virgin,.5,.5,1000);
        result(active.getCenterX()==.5&&active.getSize()==2000,"virgin setup at spawn");
        var same=WorldBorderFootprint.at(active,.5,.5,1000);
        var moved=WorldBorderFootprint.at(active,900.5,.5,1000);
        var expanded=WorldBorderFootprint.at(active,900.5,.5,1200);
        result(active.getCenterX()==.5 && active.getSize()==2000,"preview changed live border");
        result(!WorldBorderFootprint.newlyExcludes(active,same,-350,.5),"no-op is not a relocation");
        result(WorldBorderFootprint.newlyExcludes(active,moved,-350,.5),"same-size recenter excludes actual player");
        result(WorldBorderFootprint.newlyExcludes(active,expanded,-350,.5),"wider recenter still excludes actual player");
        result(!WorldBorderFootprint.newlyExcludes(active,expanded,-2000,.5),"pre-existing exterior should not gate");
        result(!WorldBorderFootprint.newlyExcludes(active,expanded,-299.5,.5),"vanilla min edge is inclusive");
        result(!WorldBorderFootprint.newlyExcludes(active,expanded,0,.5),"harmless change doesn't block");
        var narrower=WorldBorderFootprint.at(expanded,900.5,.5,1000);
        result(WorldBorderFootprint.newlyExcludes(expanded,narrower,1900.5,.5),"vanilla max edge is exclusive");
        var restarted=WorldBorderFootprint.startup(active,900.5,.5,1000);
        result(restarted.getCenterX()==active.getCenterX(),"persisted border must not recenter on startup");
        active.setAbsoluteMaxSize(25000);
        var clamped=WorldBorderFootprint.at(active,24500,24400,1000);
        result(clamped.getAbsoluteMaxSize()==25000 && clamped.getMaxX()==25000 && clamped.getMaxZ()==25000,
                "preview followed exact vanilla hard limit");
        System.out.println("WORLD_BORDER_FOOTPRINT_PASS sameSize=true expansion=true noOp=true existingExterior=true edges=true startup=true");
    }
    private static void result(boolean yes,String message){if(!yes)throw new AssertionError(message);}
}

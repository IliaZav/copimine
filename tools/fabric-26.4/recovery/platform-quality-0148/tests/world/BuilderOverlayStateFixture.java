package me.copimine.fabric.dungeon;
import java.util.List;
import net.minecraft.core.BlockPos;

public final class BuilderOverlayStateFixture {
    public static void main(String[] args) {
        String world="minecraft:overworld",nether="minecraft:the_nether";
        var area=new EditorFrame.Box(world,0,60,0,3,65,3,0xff00ff77);
        var wrong=new EditorFrame.Box(nether,0,60,0,3,65,3,0xff00ff77);
        var none=new SelectionFrame(world,null,null);
        var readout=BuilderOverlayState.editor(new EditorFrame(none,false,List.of("REGION.demo:1"),List.of(area,wrong)));
        need(readout.visibleIn(world)&&readout.boxes().equals(List.of(area)),"saved areas must render without wand points");
        need(!readout.visibleIn(nether),"cross-world preview disabled");
        var first=readout.selected(new SelectionFrame(world,new BlockPos(2,62,2),null));
        need(first.visibleIn(world)&&first.boxes().size()==1,"selection must not discard current world boxes");
        var crossing=first.selected(new SelectionFrame(nether,BlockPos.ZERO,null));
        need(crossing.visibleIn(nether)&&crossing.boxes().isEmpty(),"old world's boxes must be cleared");
        need(first.selected(none)==BuilderOverlayState.EMPTY,"wire's explicit clearing event must hide all previews");
        need(!BuilderOverlayState.EMPTY.visibleIn(world),"new connection has no overlay");
        need(!BuilderOverlayState.editor(new EditorFrame(none,false,List.of(),List.of())).visibleIn(world),"empty layout needs no pass");
        System.out.println("DUNGEON_EDITOR_SNAPSHOT_PASS noWand=true correctDimension=true positionUpdates=true clear=true");
    }
    private static void need(boolean predicate,String message){if(!predicate)throw new AssertionError(message);}
}

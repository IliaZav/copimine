package me.copimine.fabric.event;

import me.copimine.fabric.GuardianGeyserFrame.Cell;

import java.util.ArrayList;
import java.util.List;

/** Flat loaded deck, no obstacles/ceiling: server planner's unclipped production geometry. */
public final class GeyserGalleryServerFixture {
    public record Geometry(int warning,int life,List<Cell> cells) {}
    private static GuardianGeyserPlan.Feet p(double x,double z){ return new GuardianGeyserPlan.Feet(x,0,z); }
    private static final GuardianGeyserPlan.Terrain FLOOR=new GuardianGeyserPlan.Terrain(){
        public GuardianGeyserPlan.Floor floor(int x,int z,double near,double rise){
            return new GuardianGeyserPlan.Floor(x,z,0,rise);
        }
        public boolean edge(GuardianGeyserPlan.Floor a,GuardianGeyserPlan.Floor b){return true;}
    };
    public static Geometry make(int kind){
        var k=GuardianGeyserPlan.Kind.values()[kind];
        var boss=kind==1?p(-10,0):p(0,0);
        var targets=switch(kind){
            case 0->List.of(p(-5,1),p(4,3),p(0,-4));
            case 1->List.of(p(.5,.2));
            case 2->List.of(p(.5,.5));
            default -> throw new IllegalArgumentException();
        };
        var party=new ArrayList<>(targets);
        if(kind==0)party.addAll(List.of(p(-11,11),p(11,-11)));
        var plan=GuardianGeyserPlan.plan(k,boss,targets,party,FLOOR,2);
        if(plan==null||plan.vents().size()!=new int[]{48,45,208}[kind])throw new AssertionError(plan);
        var cells=plan.vents().stream().map(v->new Cell(v.floor().x(),v.floor().z(),
                (float)v.floor().floor(),(float)v.floor().rise(),v.delay(),v.cluster())).toList();
        if(cells.stream().anyMatch(c->c.rise()!=k.rise))throw new AssertionError("incorrect rise");
        if(kind==1){
            var delays=cells.stream().map(Cell::delay).distinct().sorted().toList();
            if(!delays.equals(List.of(0,6,12,18,24)))throw new AssertionError(delays);
        }
        System.err.printf("FINAL_GALLERY kind=%s cells=%d clusters=%d rise=%d warn=%d life=%d%n",
                k,cells.size(),plan.clusterCount(),k.rise,k.warning,k.life());
        return new Geometry(k.warning,k.life(),cells);
    }
}

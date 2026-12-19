package me.copimine.fabric.event;

import static me.copimine.fabric.event.GuardianGeyserPlan.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;

public class GuardianGeyserPlanTest {
    private static final Feet BOSS=new Feet(.5,64,.5);
    private static final Feet TARGET=new Feet(4.5,64,.5);
    private static final Feet FAR=new Feet(-5.5,64,-4.5);
    private static final class Grid implements Terrain {
        int limit=32;
        double deck=64,ceiling=128;
        final Set<Key> missing=new HashSet<>();
        BiPredicate<Floor,Floor> edge=(a,b)->true;
        @Override public Floor floor(int x,int z,double near,double rise){
            if(Math.abs(x)>limit||Math.abs(z)>limit||missing.contains(new Key(x,z)))return null;
            return new Floor(x,z,deck,Math.min(rise,ceiling-deck));
        }
        @Override public boolean edge(Floor a,Floor b){return edge.test(a,b);}
    }

    private static Plan plan(Kind kind,Terrain terrain,Feet... people){
        var party=List.of(people);
        return GuardianGeyserPlan.plan(kind,BOSS,party,party,terrain,0);
    }

    private static void must(boolean condition,String name){
        if(!condition)throw new AssertionError(name);
    }

    public static void main(String[] args){
        var flat=new Grid();
        var solo=plan(Kind.NORMAL,flat,TARGET);
        must(solo!=null&&solo.vents().size()==9&&solo.clusterCount()==1,"solo 3x3");
        must(solo.byCell().containsKey(TARGET.key()),"normal covers selected feet");
        var duo=plan(Kind.NORMAL,flat,TARGET,FAR);
        must(duo!=null&&duo.vents().size()==18&&duo.clusterCount()==2,"two nonoverlapping 3x3");
        var five=List.of(TARGET,FAR,new Feet(7.5,64,7.5),new Feet(-8.5,64,4.5),new Feet(.5,68,.5));
        var four=GuardianGeyserPlan.plan(Kind.NORMAL,BOSS,five.subList(0,4),five,flat,0);
        must(four!=null&&four.vents().size()==48&&four.clusterCount()==3,"bounded party 4x4");
        var silent=GuardianGeyserPlan.plan(Kind.NORMAL,BOSS,List.of(TARGET),List.of(TARGET,FAR),flat,0);
        must(silent!=null&&silent.vents().size()==9&&!silent.byCell().containsKey(FAR.key()),
            "non-visible party member never becomes anchor");

        var line=plan(Kind.LINE,flat,TARGET,FAR);
        must(line!=null&&line.vents().size()==45&&line.clusterCount()==5,"line 5x3x3");
        for(int i=0;i<5;i++){
            int delay=i*6;
            must(line.vents().stream().filter(v->v.delay()==delay).count()==9,"line pulse "+i);
        }
        var superPlan=plan(Kind.SUPER,flat,TARGET,FAR);
        must(superPlan!=null&&superPlan.vents().size()==208&&superPlan.clusterCount()==1,"super diameter 16");
        must(superPlan.vents().stream().allMatch(v->v.floor().rise()==18),"nominal 18 blocks");
        must(Kind.NORMAL.life()==45&&Kind.LINE.life()==71&&Kind.SUPER.life()==88,"stage windows");

        var roof=new Grid();roof.ceiling=71.5;
        var capped=plan(Kind.SUPER,roof,TARGET);
        must(capped!=null&&capped.vents().stream().allMatch(v->v.floor().rise()==7.5),"roof caps announced geometry");
        roof.ceiling=69;
        must(plan(Kind.SUPER,roof,TARGET)==null,"no super under low roof");
        must(!revalidate(capped,64,List.of(TARGET),roof,0),"lower roof cancels frozen disc");
        var upstairs=new Grid();upstairs.deck=69;
        must(plan(Kind.NORMAL,upstairs,TARGET)==null,"no other deck plan");
        must(!revalidate(solo,64,List.of(TARGET),upstairs,0),"changed deck is not relocated");

        var vanished=new Grid();var seventh=line.vents().stream().filter(v->v.delay()==12).findFirst().orElseThrow();
        vanished.missing.add(seventh.floor().key());
        must(!revalidate(line,64,List.of(TARGET),vanished,12),"missing support cancels that delayed ignition");
        must(revalidate(line,64,List.of(TARGET),flat,12),"unchanged delayed ignition");
        var sealed=new Grid();
        sealed.edge=(a,b)->solo.byCell().containsKey(a.key())==solo.byCell().containsKey(b.key());
        must(!revalidate(solo,64,List.of(TARGET),sealed,0),"closed edges cancel trapped target");
        must(revalidate(solo,64,List.of(new Feet(TARGET.x(),69,TARGET.z())),sealed,0),
            "different floor doesn't incorrectly block floor route");
        var isolated=new Grid();isolated.limit=1;
        must(plan(Kind.NORMAL,isolated,BOSS)==null,"no cast over room without genuine outlet");
        var trench=new Grid();trench.limit=6;
        must(plan(Kind.LINE,trench,TARGET)==null,"line cannot cross unloaded/bounded outer arena");
        var disconnected=new Grid();
        disconnected.edge=(a,b)->(a.x()>=4)==(b.x()>=4);
        must(plan(Kind.SUPER,disconnected,TARGET)==null,"super cannot cross a dividing obstacle");

        var bystander=new Feet(3.2,64,.6);
        var outside=new Grid();
        outside.edge=(a,b)->!(a.key().equals(bystander.key())||b.key().equals(bystander.key()));
        must(!revalidate(solo,64,List.of(TARGET,bystander),outside,0),"all party members must have an escape");
        var over=new ArrayList<Feet>();for(int i=0;i<21;i++)over.add(TARGET);
        must(GuardianGeyserPlan.plan(Kind.NORMAL,BOSS,List.of(TARGET),over,flat,0)==null,"party bound");
        System.out.println("GEYSER_PLAN_PASS normal=9/18/48 line=45 super=208 clipped-roof=7.5 frozen-terrain-and-egress");
    }
}

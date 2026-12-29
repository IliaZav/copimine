package me.copimine.fabric.brew;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.server.level.*;

public class Pipework106 extends Plumbing104Trial {
    void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    public void onInitializeServer(){
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(++tick!=1)return;
            var w=server.overworld();
            try {
                for(int cx=8;cx<=10;cx++)for(int cz=8;cz<=10;cz++)w.setChunkForced(cx,cz,true);
                p=MatrixHeadless.connect(server,"LineBuilder",v);
                CapacityMatrix.lay(w,v,"campfire",1);
                for(int x=-2;x<=2;x++)for(int y=-1;y<=2;y++)for(int z=-2;z<=2;z++){
                    if(x==0&&z==0&&y<=0)continue;
                    boolean wall=Math.abs(x)==2||Math.abs(z)==2||y==-1||y==2;
                    b(w,v.offset(x,y,z),wall?"waxed_cut_copper":"air");
                }
                b(w,v.south(2),"chiseled_copper"); b(w,v.west(2),"glass");
                var start=v.above(3);var cap=start.east(2).above(3);
                var chimney=List.of(start,start.east(),start.east(2),start.east(2).above(),start.east(2).above(2));
                for(var a:chimney)b(w,a,"deepslate_brick_wall");
                b(w,cap,"copper_grate");b(w,cap.above(),"air");
                var tee=v.east(5);var east=tee.east(5);var north=tee.north(6);
                for(int i=3;i<9;i++)b(w,v.east(i),"lightning_rod");
                for(int i=1;i<=4;i++)b(w,tee.north(i),"lightning_rod");
                for(var a:List.of(east,north)){shell(w,a);b(w,a,"barrel");}
                var t=BrewGraph.scan(w,v);check(t.shell().size()>48,"truncated envelope "+t.shell().size());
                var flue=BrewFlues.network(w,t.vats(),t.shell());
                check(flue.open().size()==1&&flue.open().getFirst().shaft().equals(chimney),"bent flue "+flue);
                check(t.pipes().size()==10&&Collections.disjoint(t.pipes(),flue.reserved()),"line leakage "+t.pipes());
                check(t.exhausts().isEmpty(),"false pressure relief "+t.exhausts());
                var skins=ModuleCasings.views(w,StillCircuit.nodes(t));
                var circuit=StillCircuit.trace(w,t,skins);
                int a=StillCircuit.node(t,east),d=StillCircuit.node(t,north);
                check(skins.size()==2&&circuit.rootFeeds(a)&&circuit.rootFeeds(d),"sleeve sockets");
                var gate=new FactoryFittings.Gate(tee,tee.north(),130,false);
                var closed=StillCircuit.trace(w,t,skins,List.of(gate));
                check(closed.rootFeeds(a)&&!closed.rootFeeds(d),"wrong edge");
                b(w,cap.above(),"stone_bricks");
                var sealed=BrewGraph.scan(w,v);
                check(BrewFlues.find(w,sealed.vats(),sealed.shell()).isEmpty()&&sealed.pipes().equals(t.pipes()),"blocked cap");
                b(w,cap.above(),"air");b(w,east.west(),"glass");
                var glass=BrewGraph.scan(w,v);
                check(!StillCircuit.trace(w,glass,ModuleCasings.views(w,StillCircuit.nodes(glass))).rootFeeds(StillCircuit.node(glass,east)),"glass shortcut");
                b(w,east.west(),"waxed_cut_copper");
                click(w,v.south(2),"iron_ingot",true);
                var s=BrewLabModule.instance().stillAt(v);
                check(s!=null&&s.commissioned&&s.flues.equals(List.of(cap)),"hatch assembly "+s+" seed="+BrewGraph.findNearbyCauldronSeed(w,v.south(2)));
                var frame=s.toFrame(false);
                var all=new ArrayList<>(frame.receivers());all.addAll(s.branch.readouts(s));
                frame=frame.receivers(all);
                var view=PlantConnections.map(w,frame,s.sleeves,List.of());
                check(view.shell().size()==t.shell().size()&&view.windows().get(v.west(2))==Direction.WEST,"missing jacket");
                check(Integer.bitCount(view.masks().get(tee))==3&&view.routes().size()==2,"visible tee "+view.routes());
                var shut=PlantConnections.map(w,frame,s.sleeves,List.of(gate));
                check(shut.routes().containsKey(east)&&!shut.routes().containsKey(north),"flow across closed tap");
                // Second plant: oversized 7x5x7 boiler cabinet (3-block clearance) + oversized 5x4x5 barrel casing
                var v2=v.offset(0,0,22);
                CapacityMatrix.lay(w,v2,"campfire",1);
                for(int x=-3;x<=3;x++)for(int y=-1;y<=3;y++)for(int z=-3;z<=3;z++){
                    if(x==0&&z==0&&y<=0)continue;
                    boolean wall=Math.abs(x)==3||Math.abs(z)==3||y==-1||y==3;
                    b(w,v2.offset(x,y,z),wall?"waxed_cut_copper":"air");
                }
                b(w,v2.south(3),"chiseled_copper"); b(w,v2.west(3),"glass");
                var bigBarrel=v2.east(10);
                for(int x=-2;x<=2;x++)for(int y=-1;y<=2;y++)for(int z=-2;z<=2;z++){
                    if(x==0&&z==0&&y==0)continue;
                    boolean wall=Math.abs(x)==2||Math.abs(z)==2||y==-1||y==2;
                    b(w,bigBarrel.offset(x,y,z),wall?"waxed_cut_copper":"air");
                }
                b(w,bigBarrel.south(2),"chiseled_copper"); b(w,bigBarrel.north(2),"tinted_glass"); b(w,bigBarrel,"barrel");
                for(int i=4;i<=7;i++)b(w,v2.east(i),"lightning_rod");
                var t2=BrewGraph.scan(w,v2);
                check(t2!=null&&t2.shell().size()>140,"oversized boiler cabinet "+ (t2==null?0:t2.shell().size()));
                var skins2=ModuleCasings.views(w,StillCircuit.nodes(t2));
                check(skins2.size()==1&&skins2.getFirst().casing().size()>60,"oversized barrel casing "+skins2.size());
                check(StillCircuit.trace(w,t2,skins2).rootFeeds(StillCircuit.node(t2,bigBarrel)),"oversized feed");
                click(w,v2.south(3),"iron_ingot",true);
                var s2=BrewLabModule.instance().stillAt(v2);
                check(s2!=null&&s2.commissioned,"oversized hatch assembly seed="+BrewGraph.findNearbyCauldronSeed(w,v2.south(3)));
                System.out.println("PIPEWORK106_PASS hull="+t.shell().size()+" bigHull="+t2.shell().size()+" bigBarrel="+skins2.getFirst().casing().size()+" pipes=10 elbows=2 tees=1 caps=1 ports=2 issues=[]");
            }catch(Throwable ex){System.out.println("PIPEWORK106_FAIL "+ex);ex.printStackTrace();}
            server.halt(false);
        });
    }
}

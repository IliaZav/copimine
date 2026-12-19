package me.copimine.client;

import me.copimine.fabric.GuardianGeyserFrame;
import me.copimine.fabric.GuardianGeyserFrame.Cell;

import java.util.ArrayList;
import java.util.List;

public final class GuardianGeyserMeshContract {
    private static void must(boolean v,String m){if(!v)throw new AssertionError(m);}
    private static GuardianGeyserFrame frame(long gen,int cast,int kind,int state,int age,List<Cell> cells){
        int w=new int[]{23,25,50}[kind],l=new int[]{45,71,88}[kind];
        return new GuardianGeyserFrame(gen,cast,(byte)kind,(byte)state,age,w,l,"minecraft:overworld",cells);
    }
    private static List<Cell> patch(int x,int z,int w,int d,int group,int delay,float floor,float rise){
        var a=new ArrayList<Cell>();
        for(int i=0;i<w;i++)for(int j=0;j<d;j++)a.add(new Cell(x+i,z+j,floor,rise,delay,group));
        return a;
    }
    private static GuardianGeyserMesh.P eye(double x,double z){return new GuardianGeyserMesh.P(x,66,z);}
    private static long n(List<GuardianGeyserMesh.Face> faces,int tile){return faces.stream().filter(f->f.tile()==tile).count();}
    private static boolean inside(GuardianGeyserMesh.Face f,Cell c){
        for(var v:List.of(f.a(),f.b(),f.c(),f.d())){
            if(v.x()<c.x()-1e-6||v.x()>c.x()+1+1e-6||v.z()<c.z()-1e-6||v.z()>c.z()+1+1e-6
                    ||v.y()<c.floor()-1e-6||v.y()>c.floor()+c.rise()+1e-6)return false;
        }
        return true;
    }
    private static void bounds(List<GuardianGeyserMesh.Face> fs,List<Cell> cells){
        for(var f:fs){
            must(cells.stream().anyMatch(c->inside(f,c)),"face left a certified cell/ceiling: "+f);
            var n=f.normal();
            double len=n.x()*n.x()+n.y()*n.y()+n.z()*n.z();
            must(Double.isFinite(len)&&Math.abs(1-len)<1e-6,"unusable normal");
        }
    }

    private static void leases(List<Cell> cells){
        var l=new GuardianGeyserLease();
        long t=42_000_013;
        must(l.accept(frame(70,1,0,0,22,cells),t),"WARN at long world uptime");
        must(l.sample(t+3,1).age()<23,"warned render predicted the live transition");
        must(l.accept(frame(70,1,0,1,23,cells),t+3),"accept authoritative ignition");
        must(!l.accept(frame(70,1,0,0,20,cells),t+4),"reject reordered warning");
        must(!l.accept(frame(69,5,0,1,24,cells),t+4),"reject old world generation frame");
        must(!l.accept(frame(70,1,0,1,23,cells),t+17),"duplicate must not extend TTL");
        must(l.accept(frame(70,1,0,3,24,List.of()),t+17),"authoritative cancellation");
        must(l.sample(t+17,0)==null,"no cancelled ghost rendering");
        must(!l.accept(frame(70,1,0,1,26,cells),t+18),"reject cancelled cast resurrection");
        must(l.accept(frame(70,2,0,0,4,cells),t+18),"accept later cast");
        must(l.sample(t+52,0)!=null && l.sample(t+53,0)==null,"exact 34-tick payload lease");
        l.clear();must(l.sample(0,0)==null,"world reset");
        must(l.accept(frame(1,1,0,0,1,cells),1),"new world may use earlier generation");
    }

    public static void main(String[] args){
        var normals=patch(-3,-1,3,3,0,0,65,10);
        var plan=GuardianGeyserMesh.plan(normals,0);
        var warning=GuardianGeyserMesh.sample(plan,frame(70,1,0,0,20,normals),25,false,eye(0,0),c->true);
        must(n(warning,GuardianGeyserMesh.WARNING_TILE)==9&&n(warning,GuardianGeyserMesh.LIVE_TILE)==0,"all warning plates");
        must(warning.stream().noneMatch(f->f.center().y()>65.29),"large hot plume before release");
        var live=GuardianGeyserMesh.sample(plan,frame(70,1,0,1,28,normals),28,false,eye(0,0),c->true);
        must(n(live,GuardianGeyserMesh.LIVE_TILE)==9&&n(live,GuardianGeyserMesh.CORE_TILE)>0,"normal ignition");
        bounds(live,normals);
        leases(normals);

        var line=new ArrayList<Cell>();
        for(int i=0;i<5;i++)line.addAll(patch(i*3,-1,3,3,i,i*6,64+i%2*.25f,8));
        plan=GuardianGeyserMesh.plan(line,1);
        live=GuardianGeyserMesh.sample(plan,frame(70,2,1,1,25,line),34,false,eye(7,0),c->true);
        must(n(live,GuardianGeyserMesh.LIVE_TILE)==9&&n(live,GuardianGeyserMesh.WARNING_TILE)==36,"line must never ignite a later row early");
        live=GuardianGeyserMesh.sample(plan,frame(70,2,1,1,37,line),37,false,eye(7,0),c->true);
        must(n(live,GuardianGeyserMesh.LIVE_TILE)==27&&n(live,GuardianGeyserMesh.WARNING_TILE)==18,"real third pulse");
        bounds(live,line);
        var filtered=GuardianGeyserMesh.sample(plan,frame(70,2,1,1,37,line),37,false,eye(7,0),c->c.x()>=3);
        bounds(filtered,line.stream().filter(c->c.x()>=3).toList());
        must(n(filtered,GuardianGeyserMesh.LIVE_TILE)==18,"unloaded cell omitted without adding alternatives");

        var superCells=patch(-5,-5,10,10,0,0,65,18);
        plan=GuardianGeyserMesh.plan(superCells,2);
        var full=GuardianGeyserMesh.sample(plan,frame(70,3,2,1,59,superCells),59,false,eye(0,0),c->true);
        var low=GuardianGeyserMesh.sample(plan,frame(70,3,2,1,59,superCells),59,true,eye(0,0),c->true);
        must(n(full,GuardianGeyserMesh.LIVE_TILE)==100&&n(low,GuardianGeyserMesh.LIVE_TILE)==100,"low mode keeps whole danger footprint");
        must(low.size()<full.size()&&full.size()<=GuardianGeyserMesh.FULL_BUDGET&&low.size()<=GuardianGeyserMesh.LOW_BUDGET,"bounded submissions");
        bounds(full,superCells);
        var recover=GuardianGeyserMesh.sample(plan,frame(70,3,2,2,79,superCells),79,false,eye(0,0),c->true);
        must(n(recover,GuardianGeyserMesh.LIVE_TILE)==0&&n(recover,GuardianGeyserMesh.CORE_TILE)==0,"recovery cool, no ambiguous hot geometry");

        var holes=new ArrayList<Cell>();for(int i=0;i<384;i++)holes.add(new Cell((i%24)*2,((i/24)%16)*2,66,2,0,i%20));
        plan=GuardianGeyserMesh.plan(holes,2);
        low=GuardianGeyserMesh.sample(plan,frame(70,4,2,1,59,holes),59,true,eye(22,12),c->true);
        must(n(low,GuardianGeyserMesh.LIVE_TILE)==384&&low.size()<=GuardianGeyserMesh.LOW_BUDGET,"max packet still visible");
        bounds(low,holes);
        var far=patch(15_000_001,-15_000_001,3,3,0,0,-8.25f,.13f);
        low=GuardianGeyserMesh.sample(GuardianGeyserMesh.plan(far,0),frame(70,5,0,1,23,far),23,true,eye(15_000_000,-15_000_000),c->true);
        must(n(low,GuardianGeyserMesh.LIVE_TILE)==9,"long coordinates / low ceilings");
        bounds(low,far);
        System.out.println("GEYSER_CLIENT_MESH_CONTRACT_PASS variants=3 authority=true exactCells=true markerBudget=384 lowMax="
                +GuardianGeyserMesh.LOW_BUDGET+" fullMax="+GuardianGeyserMesh.FULL_BUDGET+" longClock=true");
    }
}

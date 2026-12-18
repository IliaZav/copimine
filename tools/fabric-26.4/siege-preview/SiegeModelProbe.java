package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import me.copimine.fabric.TowerMesh;
import me.copimine.fabric.TowerPose;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.monster.enderman.EndermanModel;
import net.minecraft.client.model.monster.skeleton.SkeletonModel;
import net.minecraft.client.model.monster.spider.SpiderModel;

/** Export checked runtime geometry without a Minecraft instance, Window or RenderSystem. */
public final class SiegeModelProbe {
    private static final int[][] FACES={
        {0,4,6,2,-1,0,0},{5,1,3,7,1,0,0},{1,0,2,3,0,0,-1},
        {4,5,7,6,0,0,1},{2,6,7,3,0,1,0},{0,1,5,4,0,-1,0}};
    private record Vertex(float x,float y,float z,float u,float v,float nx,float ny,float nz){}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static final class Collect implements VertexConsumer {
        final List<Vertex> vertices=new ArrayList<>();
        private float x,y,z,u,v,nx,ny,nz;
        @Override public VertexConsumer addVertex(float x,float y,float z){this.x=x;this.y=y;this.z=z;return this;}
        @Override public VertexConsumer setColor(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer setColor(int packed){return this;}
        @Override public VertexConsumer setUv(float u,float v){this.u=u;this.v=v;return this;}
        @Override public VertexConsumer setUv1(int u,int v){return this;}
        @Override public VertexConsumer setUv2(int u,int v){return this;}
        @Override public VertexConsumer setUv3(float u,float v){return this;}
        @Override public VertexConsumer setLineWidth(float width){return this;}
        @Override public VertexConsumer setNormal(float nx,float ny,float nz){
            this.nx=nx;this.ny=ny;this.nz=nz;
            // PoseStack already applied at addVertex; mirror Minecraft's entity-root transform to world up.
            vertices.add(new Vertex(-x,1.501f-y,z,u,v,-this.nx,-this.ny,this.nz));
            return this;
        }
    }

    private static List<Vertex> ram(int plates,int motion,float ticks){
        var model=new SiegeModel();
        var state=new SiegeModel.Frame();
        state.plates=plates;state.beats=5;state.elapsed=ticks;state.motion=motion;
        state.ageScale=state.scale=1;
        model.setupAnim(state);
        var c=new Collect();
        model.root().render(new PoseStack(),c,0xf000f0,0,-1);
        return c.vertices;
    }
    private static List<Vertex> tower(int stage,float progress,boolean collapse,int active,float kick){
        var result=new ArrayList<Vertex>();
        var pieces=TowerMesh.model(stage);
        for(int i=0;i<pieces.size();i++){
            var box=pieces.get(i);
            var p=TowerPose.piece(box,stage,i,progress,collapse,box.joint()==active?kick:0);
            float h=box.h()*p.verticalScale();
            if(p.y()+h<=0)continue;
            for(var face:FACES)for(int j=0;j<4;j++){
                int m=face[j];
                var uv=TowerPose.uv(box.tile(),face[4]==0?box.w():box.d(),face[5]==0?h:box.d(),j);
                result.add(new Vertex(p.x()+((m&1)==0?-.5f:.5f)*box.w(),Math.max(0,p.y()+((m&2)==0?0:h)),
                        p.z()+((m&4)==0?-.5f:.5f)*box.d(),uv.u(),uv.v(),face[4],face[5],face[6]));
            }
        }
        return result;
    }
    private static void rectangleLayout(int stage){
        var pieces=TowerMesh.model(stage);
        check(pieces.size()<=160,"mesh cap "+stage);
        double h=pieces.stream().mapToDouble(b->b.y()+b.h()).max().orElseThrow();
        check(Math.abs(h-(stage==7?3:11))<1e-4,"missed physical envelope "+stage+" "+h);
        for(var box:pieces){
            check(box.w()>0 && box.h()>0 && box.d()>0 && box.tile()>=0 && box.tile()<16,"bad box");
            double maxX=Math.abs(box.x())+box.w()/2, maxZ=Math.abs(box.z())+box.d()/2;
            if(box.joint()<TowerMesh.SOUTH)
                check(Math.max(maxX,maxZ)<=(stage==7?1.5001:2.5001),"non-cannon geometry crosses original envelope "+stage+" "+box);
            else check(stage==4 && Math.max(maxX,maxZ)<TowerMesh.CANNON_MUZZLE_RADIUS,"muzzle bore moved");
        }
        if(stage==3){
            for(var piece:pieces)if(piece.joint()==TowerMesh.MORTAR){
                check(piece.y()+piece.h()<=11,"mortar breaks old shape");
                check(Math.abs(piece.x())-piece.w()/2>=1.05f || Math.abs(piece.z())-piece.d()/2>=1.05f,"mortar bore obstructed");
            }
        }
        check(tower(stage,1,true,0,0).isEmpty(),"floating boxes at collapse end");
    }
    private static List<Vertex> creature(LayerDefinition definition){
        var c=new Collect();
        definition.bakeRoot().render(new PoseStack(),c,0xf000f0,0,-1);
        return c.vertices;
    }
    private static void export(PrintWriter out,String label,List<Vertex> vertices){
        check(vertices.size()%4==0,"not a quad stream "+label);
        check(vertices.stream().allMatch(v->Float.isFinite(v.x)&&Float.isFinite(v.y)&&Float.isFinite(v.z)
                && v.u>=0 && v.u<=1 && v.v>=0 && v.v<=1),"outside atlas "+label);
        out.println("M "+label);
        for(var v:vertices)out.printf("%.6f %.6f %.6f %.7f %.7f %.5f %.5f %.5f%n",v.x,v.y,v.z,v.u,v.v,v.nx,v.ny,v.nz);
    }
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        check(TowerPose.muzzle(0,4.65,false)==TowerMesh.SOUTH && TowerPose.muzzle(-4.65,0,false)==TowerMesh.WEST
                && TowerPose.muzzle(0,-4.65,false)==TowerMesh.NORTH && TowerPose.muzzle(4.65,0,false)==TowerMesh.EAST
                && TowerPose.muzzle(0,0,true)==TowerMesh.MORTAR,"wrong barrel selection");
        check(TowerPose.kick(-1)==0 && TowerPose.kick(2)>TowerPose.kick(8)&&TowerPose.kick(15)==0,"recoil timing");
        try(var out=new PrintWriter(args[0])){
            int previous=Integer.MAX_VALUE,previousOpen=-1;
            for(int i=0;i<8;i++){
                var ram=ram(i,0,-1);
                int forge=(int)ram.stream().filter(p->p.v>.5f && p.v<.89f).count();
                int openings=(int)ram.stream().filter(p->p.v>=.89f).count();
                check(forge<previous && (forge==0)==(i==7),"missing distinct plate transition "+i+": "+forge);
                check(openings>previousOpen && (openings==0)==(i==0),"exposed socket not tied to lost plate "+i);
                previous=forge;previousOpen=openings;
                export(out,"ram"+i,ram);
                rectangleLayout(i);
                export(out,"tower"+i,tower(i,1,false,0,0));
            }
            check(!ram(0,2,12).equals(ram(0,0,-1)),"no brace animation");
            check(!ram(7,4,3).equals(ram(7,0,-1)),"no impact animation");
            export(out,"ram_brace",ram(0,2,12));
            export(out,"ram_impact",ram(7,4,3));
            export(out,"tower_mortar_loading",tower(3,.68f,false,0,0));
            export(out,"tower_cannon_recoil",tower(4,1,false,TowerMesh.EAST,TowerPose.kick(2)));
            export(out,"garrison_blade",creature(EndermanModel.createBodyLayer()));
            export(out,"garrison_spider",creature(SpiderModel.createSpiderBodyLayer()));
            export(out,"garrison_bow",creature(SkeletonModel.createBodyLayer()));
            export(out,"garrison_spire",creature(SkeletonModel.createBodyLayer()));
        }
        System.out.println("SIEGE ASSET GEOMETRY PASS seven plate losses, 8 meshes, real barrel side, pose & atlas bounds");
    }
}

package me.copimine.fabric.dungeon;

import com.mojang.blaze3d.vertex.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

public final class BuilderOverlay {
    private static volatile SelectionFrame current;
    private static volatile java.util.List<EditorFrame.Box> boxes=java.util.List.of();
    public static void register(){
        var type=RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath("copimine","textures/selection.png"));
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->{current=null;boxes=java.util.List.of();});
        ClientPlayNetworking.registerGlobalReceiver(EditorFrame.ID,(frame,c)->{
            current=frame.selection();boxes=frame.boxes();
            var game=Minecraft.getInstance();
            game.gui.setScreen(new BuilderScreen(frame));
        });
        ClientPlayNetworking.registerGlobalReceiver(SelectionFrame.ID,(frame,c)->current=frame);
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            var frame=current;
            var world=Minecraft.getInstance().level;
            if(frame==null || world==null || (frame.a()==null && frame.b()==null)
                    || !world.dimension().identifier().toString().equals(frame.dimension()))return;
            Vec3 camera=ctx.levelState().cameraRenderState.pos;
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(),type,(pose,out)->{
                var list=boxes;
                if(list!=null)for(var b:list){
                    if(!b.dimension().equals(frame.dimension()))continue;
                    boxInts(pose,out,camera,b,0.006);
                }
                if(frame.a()!=null)box(pose,out,camera,frame.a(),frame.a(),0xd453ffe3,.027);
                if(frame.b()!=null)box(pose,out,camera,frame.b(),frame.b(),0xd4ffbf54,.029);
                if(frame.a()!=null&&frame.b()!=null)box(pose,out,camera,frame.a(),frame.b(),0x993fdcff,.012);
            });
        });
    }
    private static void boxInts(PoseStack.Pose pose,VertexConsumer out,Vec3 camera,EditorFrame.Box b,double pad){
        int color=(b.color()&0x00FFFFFF)|0x55000000;
        double[] lo={b.minX()-camera.x-pad,b.minY()-camera.y-pad,b.minZ()-camera.z-pad};
        double[] hi={b.maxX()+1-camera.x+pad,b.maxY()+1-camera.y+pad,b.maxZ()+1-camera.z+pad};
        for(int axis=0;axis<3;axis++){
            int u=(axis+1)%3,v=(axis+2)%3;
            for(int side=0;side<2;side++)for(int i=0;i<4;i++){
                boolean right=i==1||i==2,top=i>=2;
                float x=(float)(axis==0?(side==0?lo[0]:hi[0]):(u==0?right:top)?hi[0]:lo[0]);
                float y=(float)(axis==1?(side==0?lo[1]:hi[1]):(u==1?right:top)?hi[1]:lo[1]);
                float z=(float)(axis==2?(side==0?lo[2]:hi[2]):(u==2?right:top)?hi[2]:lo[2]);
                out.addVertex(pose,x,y,z).setColor(color)
                    .setUv(right?(float)Math.rint(hi[u]-lo[u]):0,top?(float)Math.rint(hi[v]-lo[v]):0)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose,0,1,0);
            }
        }
    }
    private static void box(PoseStack.Pose pose,VertexConsumer out,Vec3 camera,BlockPos a,BlockPos b,int color,double pad){
        double[] lo={Math.min(a.getX(),b.getX())-camera.x-pad,Math.min(a.getY(),b.getY())-camera.y-pad,
                Math.min(a.getZ(),b.getZ())-camera.z-pad};
        double[] hi={Math.max(a.getX(),b.getX())+1-camera.x+pad,Math.max(a.getY(),b.getY())+1-camera.y+pad,
                Math.max(a.getZ(),b.getZ())+1-camera.z+pad};
        for(int axis=0;axis<3;axis++) {
            int u=(axis+1)%3,v=(axis+2)%3;
            for(int side=0;side<2;side++)for(int i=0;i<4;i++){
                boolean right=i==1||i==2,top=i>=2;
                float x=(float)(axis==0?(side==0?lo[0]:hi[0]):(u==0?right:top)?hi[0]:lo[0]);
                float y=(float)(axis==1?(side==0?lo[1]:hi[1]):(u==1?right:top)?hi[1]:lo[1]);
                float z=(float)(axis==2?(side==0?lo[2]:hi[2]):(u==2?right:top)?hi[2]:lo[2]);
                out.addVertex(pose,x,y,z).setColor(color)
                    .setUv(right?(float)Math.rint(hi[u]-lo[u]):0,top?(float)Math.rint(hi[v]-lo[v]):0)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose,0,1,0);
            }
        }
    }
}

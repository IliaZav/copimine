package me.copimine.fabric;

import java.util.ArrayList;
import java.util.List;

/** Immutable local-space masonry. Each tier can move as a unit during a collapse. */
public final class TowerMesh {
    public record Box(float x,float y,float z,float w,float h,float d,int tile) {}
    private static final List<List<Box>> MODELS=List.of(build(0),build(4),build(5),build(6));
    private static final List<Box> BASTION=List.of(
        new Box(0,0,0,3,.48f,3,1),new Box(0,.48f,0,2.7f,1.52f,2.7f,0),
        new Box(0,1.3f,0,2.78f,.21f,2.78f,3),new Box(0,2,0,3,.38f,3,2),
        new Box(-1,2.38f,-1,.87f,.62f,.87f,1),new Box(1,2.38f,-1,.87f,.62f,.87f,1),
        new Box(-1,2.38f,1,.87f,.62f,.87f,1),new Box(1,2.38f,1,.87f,.62f,.87f,1));
    public static List<Box> model(int stage) {return stage==7?BASTION:MODELS.get(Math.clamp(stage-3,0,3));}
    private static List<Box> build(int stage) {
        List<Box> boxes=new ArrayList<>();
        boolean keep=stage>=4;
        float half=keep?3.5f:2.5f, height=keep?17:11;
        for(int i=0;i<height-1;i++){
            boolean belt=i==0 || i==1 || i%4==0 || i==height-2;
            float radius=belt?half:half-.36f;
            boxes.add(new Box(0,i,0,2*radius,.99f,2*radius,belt?1:0));
        }
        for(int a:new int[]{-1,1})for(int b:new int[]{-1,1}){
            float x=a*(half-.42f),z=b*(half-.42f);
            for(int i=1;i<height-1;i+=2){
                boxes.add(new Box(x,i,z,.85f,Math.min(1.96f,height-1-i),.85f,1));
                if(i%4==1)boxes.add(new Box(x,i,z,.91f,.23f,.91f,2));
            }
            boxes.add(new Box(x,height-1,z,.8f,1,.8f,3));
        }
        for(int side=0;side<4;side++){
            for(int row=2;row<height-2;row+=4) {
                if(keep && (row==10 || row==6))continue;
                panel(boxes,side,0,row,half-.33f,1.56f,1.96f,.16f,3);
                for(float x:new float[]{-1.08f,1.08f})
                    panel(boxes,side,x,row,half-.26f,.24f,2,.26f,2);
            }
            for(int j=-1;j<=1;j++)
                panel(boxes,side,j*1.14f,height-1,half-.32f,.74f,.71f,.64f,1);
            if(keep && stage<6) {
                for(int j=-1;j<=1;j++)
                    panel(boxes,side,j*1.3f,5.1f,half-.05f,1.18f,1.82f,.48f,2);
            }
            if(keep && stage==4) {
                panel(boxes,side,0,9.1f,half,2.4f,1.94f,.7f,1);
                panel(boxes,side,0,9.5f,half+.96f,1.16f,1.16f,2.16f,1);
                for(float q:new float[]{.42f,1.31f,1.95f})
                    panel(boxes,side,0,9.39f,half+q,1.38f,1.38f,.25f,2);
                panel(boxes,side,0,9.65f,half+2.09f,.84f,.84f,.06f,3);
            }
        }
        return List.copyOf(boxes);
    }
    private static void panel(List<Box> out,int side,float x,float y,float z,float w,float h,float d,int tile){
        float sign=side<2?1:-1;
        out.add(side%2==0?new Box(x,y,sign*z,w,h,d,tile):new Box(sign*z,y,x,d,h,w,tile));
    }
}

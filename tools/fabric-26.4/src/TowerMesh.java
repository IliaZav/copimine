package me.copimine.fabric;

import java.util.ArrayList;
import java.util.List;

/** Immutable local-space masonry. Each tier can move as a unit during a collapse. */
public final class TowerMesh {
    public record Box(float x,float y,float z,float w,float h,float d,int tile) {}
    static final double MORTAR_MUZZLE_RADIUS=1, MORTAR_MUZZLE_HEIGHT=11.1;
    private static final List<List<Box>> MODELS=java.util.stream.IntStream.range(0,7).mapToObj(TowerMesh::build).toList();
    private static final List<Box> BASTION=List.of(
        new Box(0,0,0,3,.48f,3,1),new Box(0,.48f,0,2.7f,1.52f,2.7f,0),
        new Box(0,1.3f,0,2.78f,.21f,2.78f,3),new Box(0,2,0,3,.38f,3,2),
        new Box(-1,2.38f,-1,.87f,.62f,.87f,1),new Box(1,2.38f,-1,.87f,.62f,.87f,1),
        new Box(-1,2.38f,1,.87f,.62f,.87f,1),new Box(1,2.38f,1,.87f,.62f,.87f,1));
    public static List<Box> model(int stage) {return stage==7?BASTION:MODELS.get(Math.clamp(stage,0,6));}
    private static List<Box> build(int stage) {
        List<Box> boxes=new ArrayList<>();
        boolean cannon=stage==4;
        float half=2.5f, height=11;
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
                if(stage==1 && row==6)continue;
                panel(boxes,side,0,row,half-.33f,1.56f,1.96f,.16f,3);
                for(float x:new float[]{-1.08f,1.08f})
                    panel(boxes,side,x,row,half-.26f,.24f,2,.26f,2);
            }
            for(int j=-1;j<=1;j++)
                panel(boxes,side,j*1.14f,height-1,half-.32f,.74f,.71f,.64f,1);
            if(stage==0 || stage==6) {
                for(int j=-1;j<=1;j++)
                    panel(boxes,side,j*1.3f,5.1f,half-.05f,1.18f,1.82f,.48f,2);
            }
            if(stage==1 || stage==2 || stage==5)
                for(int k=0;k<stage;k++)panel(boxes,side,(k-(stage-1)*.5f)*.55f,7,half,.28f,2.4f,.3f,2);
            if(stage==3)panel(boxes,side,0,8,half,1.4f,1.7f,.45f,1);
            if(stage==6)panel(boxes,side,0,2,half,.55f,6,.25f,2);
            if(cannon) {
                panel(boxes,side,0,9.0f,half,2.4f,1.94f,.7f,1);
                panel(boxes,side,0,9.5f,half+.96f,1.16f,1.16f,2.16f,1);
                for(float q:new float[]{.42f,1.31f,1.95f})
                    panel(boxes,side,0,9.39f,half+q,1.38f,1.38f,.25f,2);
                panel(boxes,side,0,9.65f,half+2.09f,.84f,.84f,.06f,3);
            }
        }
        if(stage==3){
            // Open loading bowl under the radial server muzzle. Leave the firing
            // bore unobstructed; all pieces fit the existing tower's 5×11 box.
            boxes.add(new Box(0,10,0,3.28f,.22f,3.28f,1));
            float rim=(float)MORTAR_MUZZLE_RADIUS+.38f;
            for(int sign:new int[]{-1,1}){
                boxes.add(new Box(sign*rim,10.22f,0,.4f,.55f,2.38f,0));
                boxes.add(new Box(0,10.22f,sign*rim,2.38f,.55f,.4f,0));
                boxes.add(new Box(sign*rim,10.76f,0,.5f,.19f,2.50f,2));
                boxes.add(new Box(0,10.76f,sign*rim,2.50f,.19f,.5f,2));
                for(int side:new int[]{-1,1})
                    boxes.add(new Box(sign*1.14f,10.22f,side*1.14f,.55f,.69f,.55f,1));
            }
        }
        return List.copyOf(boxes);
    }
    private static void panel(List<Box> out,int side,float x,float y,float z,float w,float h,float d,int tile){
        float sign=side<2?1:-1;
        out.add(side%2==0?new Box(x,y,sign*z,w,h,d,tile):new Box(sign*z,y,x,d,h,w,tile));
    }
}

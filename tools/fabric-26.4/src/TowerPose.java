package me.copimine.fabric;

/** Pure visual transform; never used to place the tower or evaluate collisions. */
public final class TowerPose {
    private TowerPose(){}
    public record Pose(float x,float y,float z,float verticalScale){}
    public static Pose piece(TowerMesh.Box b,int stage,int order,float progress,boolean collapse,float kick){
        float height=stage==7?3:11;
        float seed=(order*37%29)/29f;
        float delay=collapse?.25f*(1-b.y()/height)+.09f*seed:
                .27f*(b.y()/height)+.08f*seed;
        float p=progress>=1?1:Math.clamp((progress-delay)/(1-delay),0f,1f);
        float sink=collapse?b.y()-(b.y()+b.h())*p*p:b.y()-height*(1-p)*(1-p);
        if(collapse&&p==1)sink=-b.h(); // terminal frame must submit no residual slivers
        float drift=collapse?p*p*.46f:0;
        float x=b.x()*(1+drift),z=b.z()*(1+drift);
        if(!collapse){
            switch(b.joint()){
                case TowerMesh.MORTAR->sink-=kick*.24f;
                case TowerMesh.SOUTH->z-=kick*.42f;
                case TowerMesh.NORTH->z+=kick*.42f;
                case TowerMesh.EAST->x-=kick*.42f;
                case TowerMesh.WEST->x+=kick*.42f;
                default->{}
            }
        }
        return new Pose(x,sink,z,1f);
    }

    public static int muzzle(double x,double z,boolean mortar){
        if(mortar)return TowerMesh.MORTAR;
        if(Math.abs(x)>Math.abs(z))return x>0?TowerMesh.EAST:TowerMesh.WEST;
        return z>0?TowerMesh.SOUTH:TowerMesh.NORTH;
    }
    public static float kick(double age){
        if(age<0||age>=15)return 0;
        if(age<2)return (float)(.45+.275*age);
        float tail=(float)(1-(age-2)/13);
        return tail*tail;
    }
    public record UV(float u,float v){}
    public static UV uv(int tile,float width,float height,int corner){
        float scale=TowerMesh.TILE_EDGE, total=scale*TowerMesh.TILE_GRID;
        float u0=(tile%TowerMesh.TILE_GRID)*scale+1.5f,v0=(tile/TowerMesh.TILE_GRID)*scale+1.5f;
        float dx=Math.clamp(width*17,4,scale-3),dy=Math.clamp(height*17,4,scale-3);
        return new UV((u0+(corner==1||corner==2?dx:0))/total,
                (v0+(corner<2?dy:0))/total);
    }
}

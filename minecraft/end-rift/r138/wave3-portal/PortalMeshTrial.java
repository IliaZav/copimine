package me.copimine.client;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;
import me.copimine.client.WaveThreePortalMesh.*;
import net.minecraft.world.phys.Vec3;

public final class PortalMeshTrial {
    static int checks,samples;
    static List<Face> scene(boolean fix,int stage,int ix,int pct,int flags,boolean far,int side) {
        Floor floor=(x,z)->0;
        return fix?PortalSealMesh.sample(stage,ix,77,stage==1?130:stage==4?47:12,pct,flags,-1,far,floor,null,side)
                  :WaveThreeRitualMesh.sample(stage,ix,77,stage==1?130:stage==4?47:12,pct,flags,-1,far,floor,null,side);
    }
    static void req(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
    static double cross(Vec3 a,Vec3 b,Vec3 c){return (b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x);}
    // Front-projected native geometry, including depth, to check that the seal is not
    // hidden in the membrane or in the masonry. Not a game screenshot or a GPU test.
    static int[] raster(List<Face> geom,int side) {
        int w=240,h=250;int[] pixels=new int[w*h];double[] depths=new double[w*h];
        Arrays.fill(pixels,0xff121318);Arrays.fill(depths,-1e10);
        for(Face f:geom){Vec3[] vs={f.a().p(),f.b().p(),f.c().p(),f.d().p()};
           for(int[] ids:new int[][]{{0,1,2},{2,3,0}}){Vec3[] pt=new Vec3[3];
               for(int i=0;i<3;i++){Vec3 v=vs[ids[i]];pt[i]=new Vec3(w*.5+side*v.x*43, h-14-v.y*43,side*v.z);}
               var a=pt[0];var b=pt[1];var c=pt[2];double den=cross(a,b,c);if(Math.abs(den)<.001)continue;
               for(int y=Math.max(0,(int)Math.floor(Math.min(a.y,Math.min(b.y,c.y))));y<Math.min(h,Math.ceil(Math.max(a.y,Math.max(b.y,c.y))));y++)
                 for(int x=Math.max(0,(int)Math.floor(Math.min(a.x,Math.min(b.x,c.x))));x<Math.min(w,Math.ceil(Math.max(a.x,Math.max(b.x,c.x))));x++){
                   var p=new Vec3(x+.5,y+.5,0);double u=cross(b,c,p)/den,v=cross(c,a,p)/den,t=1-u-v;
                   if(Math.min(u,Math.min(v,t)) < -1e-6)continue;double z=u*a.z+v*b.z+t*c.z;int ix=y*w+x;
                   if(z>depths[ix]&&(f.tint()>>>24)>60){depths[ix]=z;pixels[ix]=0xff000000|(f.tint()&0xffffff);}
                 }
           }
        }return pixels;
    }
    public static void main(String[] args)throws Exception{
        for(int ix=0;ix<3;ix++)for(int side:new int[]{-1,1})for(boolean far:new boolean[]{false,true}) {
            int prev=0;
            for(int pct:new int[]{0,5,25,50,75,99,100}){var old=scene(false,2,ix,pct,1,far,side);var fixed=scene(true,2,ix,pct,1,far,side);
                int added=fixed.size()-old.size();req(added>=prev && (pct==0?added==0:added>=2) && added<=32,"arc count "+added);prev=added;
                req(fixed.subList(0,old.size()).equals(old),"stock geometry changed");
                for(var f:fixed.subList(old.size(),fixed.size())){req(f.layer()==WaveThreePortalMesh.DETAIL&&f.emissive(),"not emissive detail");for(var v:List.of(f.a(),f.b(),f.c(),f.d())){var p=v.p();req(Math.abs(p.x)<1.3&&p.y>.85&&p.y<3.8&&Math.abs(p.z)<.7,"off membrane");}
                  if(pct<100)req(cross(f.a().p(),f.b().p(),f.c().p())*side>0,"backfacing seal");
                }samples++;}
            for(int stage:new int[]{1,2,4})for(int flags:new int[]{0,4}){req(scene(true,stage,ix,40,flags,far,side).equals(scene(false,stage,ix,40,flags,far,side)),"inactive/initial/old close altered");samples++;}
            req(scene(true,2,ix,75,5,far,side).equals(scene(false,2,ix,75,5,far,side)),"hidden lease");
            req(scene(true,3,ix,100,2,far,side).size()>scene(false,3,ix,100,2,far,side).size(),"lost guard latch");
        }
        var preview=new BufferedImage(240*4,250*2,BufferedImage.TYPE_INT_ARGB);
        for(int j=0;j<2;j++){int side=j==0?1:-1;int k=0;
           for(int pct:new int[]{0,25,75,100}){int stage=pct==100?3:2, flags=pct==0?0:pct==100?2:1;
              int[] p=raster(scene(true,stage,1,pct,flags,false,side),side),base=raster(scene(false,stage,1,pct,flags,false,side),side);
              int diff=0;for(int a=0;a<p.length;a++)if(p[a]!=base[a])diff++;
              req(pct==0?diff==0:diff>60,"occluded effect pct="+pct+" side="+side+" changedPixels="+diff);
              preview.setRGB(k++*240,j*250,240,250,p,0,240);
              System.out.println("PORTAL_MESH_PIXELS pct="+pct+" side="+side+" newlyVisible="+diff);
           }
        }
        ImageIO.write(preview,"PNG",Path.of(args[0]).toFile());
        System.out.println("PORTAL_MESH_PASS samples="+samples+" assertions="+checks+" sides=2 stages=4 lod=2 maxExtraFaces=32 existingGeometryPreserved=true");
    }
}
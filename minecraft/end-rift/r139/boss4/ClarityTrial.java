package me.copimine.client;
import java.awt.*;
import java.awt.image.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SealVictoryFrame;
import me.copimine.fabric.event.*;
import net.minecraft.world.phys.Vec3;

/** Headless render pass through actual installed, compiled code; graphics/driver are not started. */
public final class ClarityTrial {
 static int checks=0;static void ok(boolean v,String m){checks++;if(!v)throw new AssertionError(m);}
 static final Vec3 ORIGIN=new Vec3(0,70,0);
 static final class Capture implements SealSceneMesh.Sink,RiftSpellGeometry.Sink {
   int faces,maxAlpha,whitePeak,discPeak,zoneAlpha;double ymax=-Double.MAX_VALUE,extent,whiteArea;
   double footprintSum; long hash=0xcbf29ce484222325L;
   BufferedImage im;Graphics2D g;
   Capture(){}
   Capture(boolean raster){if(raster){im=new BufferedImage(600,380,BufferedImage.TYPE_INT_RGB);g=im.createGraphics();g.setColor(new Color(28,26,34));g.fillRect(0,0,600,380);g.setColor(new Color(42,36,49));for(int x=0;x<600;x+=26)g.drawLine(x,0,x,380);for(int y=0;y<380;y+=26)g.drawLine(0,y,600,y);}}
   void any(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int tint){faces++;
    int alpha=tint>>>24,col=tint&0xffffff;maxAlpha=Math.max(alpha,maxAlpha);double area=b.subtract(a).cross(c.subtract(a)).length()*.5+c.subtract(a).cross(d.subtract(a)).length()*.5;
    for(Vec3 v:List.of(a,b,c,d)){if(!Double.isFinite(v.lengthSqr()))throw new AssertionError("nonfinite");ymax=Math.max(ymax,v.y);extent=Math.max(extent,v.distanceTo(ORIGIN));}
    if(col==0xffffff){whitePeak=Math.max(whitePeak,alpha);whiteArea=Math.max(whiteArea,area);}
    if(col==0xfff0ff)discPeak=Math.max(discPeak,alpha);
    if(col==0xff70d8 || col==0x9b46d4 || col==0xe05cff || col==0x7b2cbf){
     zoneAlpha=Math.max(zoneAlpha,alpha);footprintSum+=area;
     for(Vec3 v:List.of(a,b,c,d))for(double k:new double[]{v.x,v.y,v.z})hash=(hash^Double.doubleToLongBits(k))*1099511628211L;
    }
    if(im!=null){Color color=new Color((col>>16)&255,(col>>8)&255,col&255,alpha);g.setColor(color);
     int[] xs=new int[4],ys=new int[4];int i=0;
     for(var v:List.of(a,b,c,d)){xs[i]=(int)(300+v.x*19+v.z*4);ys[i]=(int)(250+.6*v.z*19-(v.y-70)*22);i++;}g.fillPolygon(xs,ys,4);}
   }
   public void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color,boolean light){any(a,b,c,d,color);}
   public void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,RiftSpellGeometry.Material mat,int color){any(a,b,c,d,color);}
   void save(String p)throws Exception{g.dispose();ImageIO.write(im,"png",new File(p));}
 }
 static ArenaFrame frame(int fam,boolean held,int engaged){var grips=held?List.of(
  new ArenaFrame.Grip(0,11,21,ORIGIN.add(7,0,1),1,10),new ArenaFrame.Grip(1,12,22,ORIGIN.add(-7,0,-1),4,8)):List.<ArenaFrame.Grip>of();
  return new ArenaFrame(1,400,"minecraft:overworld",5,3,0,0,0,0,fam,engaged,ORIGIN,58,List.of(),-1,0,SealClock.IDLE,grips);}
 static Capture combat(int fam,boolean hold,boolean rage,double time,boolean raster){Capture a=new Capture(raster); PhaseFourSpectacle.combat(a,frame(fam,hold,100),ORIGIN,7.5,rage,0,time,1);return a;}
 static Method method(Class<?> c,String n)throws Exception{for(Method m:c.getDeclaredMethods())if(m.getName().equals(n)){m.setAccessible(true);return m;}throw new NoSuchMethodException(n);}
 static void mainTest(String[] args)throws Exception{
  boolean green=args[0].equals("green");String dir=args[1];
  Capture b=combat(0,false,false,40,true), en=combat(0,false,true,40,true), gr=combat(5,true,true,40,true);
  b.save(dir+"-idle.png");en.save(dir+"-enraged.png");gr.save(dir+"-grip.png");
  if(green){for(int fam=0;fam<=9;fam++)for(boolean r:new boolean[]{false,true})for(double t=0;t<120;t+=1.75)ok(combat(fam,false,r,t,false).faces==0,"decor at idle or in spell without grips");
    ok(gr.faces>0,"real grip cues");ok(gr.faces<180,"no arena-wide throw ribbon");ok(gr.extent<10,"grip bounded");}
  else {ok(b.faces>0&&en.faces>b.faces,"red control: permanent sigil / frenzy cage");}
  Method cross=method(AbyssalSpecialRenderer.class,"drawCrossRibbons"),imp=method(AbyssalSpecialRenderer.class,"drawImplosionRibbons");
  long digest=17;int maxWarn=0,maxStrike=0;double sum=0;
  for(int t=0;t<=118;t++){Capture c=new Capture();cross.invoke(null,c,ORIGIN,58.,(double)t);int a=c.zoneAlpha;boolean live=(t>=45&&t<=55)||(t>=85&&t<=98);if(live)maxStrike=Math.max(maxStrike,a);else maxWarn=Math.max(maxWarn,a);digest=digest*31+c.hash;sum+=c.footprintSum;ok(c.faces>0,"cross footprint missing");}
  for(int t=0;t<=140;t++){Capture c=new Capture();imp.invoke(null,c,ORIGIN,58.,(double)t);int a=c.zoneAlpha;boolean live=(t>=55&&t<=65)||(t>=110&&t<=120);if(live)maxStrike=Math.max(maxStrike,a);else maxWarn=Math.max(maxWarn,a);digest=digest*31+c.hash;sum+=c.footprintSum;ok(c.faces>0,"implosion footprint missing");}
  if(green){ok(maxWarn<=23&&maxStrike<=45&&maxWarn>=12&&maxStrike>=28,"warning/strike fill "+maxWarn+"/"+maxStrike);}else ok(maxStrike>110,"R138 baseline fill");
  var v=new SealVictoryFrame(1,1,100,0,0,17,5,0,70,0,0,0,0,102,58,false);int vmax=0,white=0,disc=0;double area=0;
  for(int t=280;t<=370;t++){
   Capture c=new Capture();VictorySkyVortex.ejecta(c,v,t,2);
   vmax=Math.max(vmax,c.faces);white=Math.max(white,c.whitePeak);disc=Math.max(disc,c.discPeak);area=Math.max(area,c.whiteArea);
   if(t<284||t>366)ok(c.faces==0,"victory expiry");else if(t==290||t==315)ok(c.faces>200,"victory ring retained");
  }
  if(green)ok(white<=26&&disc<=82&&area<180,"bounded victory flash "+white+" "+disc+" "+area);else ok(white>240&&area>400,"red control: white blast");
  System.out.printf(Locale.ROOT,"PASS %s checks=%d idle=%d enrage=%d actualTwoGrips=%d warnAlpha=%d strikeAlpha=%d footprintHash=%016x footprintArea=%.2f victoryFaces=%d whiteFlashAlpha=%d discAlpha=%d whiteArea=%.1f%n",args[0],checks,b.faces,en.faces,gr.faces,maxWarn,maxStrike,digest,sum,vmax,white,disc,area);
 }
 public static void main(String[] args)throws Exception{mainTest(args);}
}
package me.copimine.client;
import java.awt.*;import java.awt.image.*;import java.io.*;import java.util.*;import java.util.List;
import net.minecraft.world.phys.Vec3;import me.copimine.fabric.*;import me.copimine.fabric.finalrift.GuardPose;
/** Two separate reference renders: actual grip clip stages on studio target; actual 4-socket strike rails. No game state, no artificial shape, no music. */
public class ArtistGripFilm extends SpellRenderFilm{
 record Panel(List<ArtistTentacleRig.Corner> data,String label){}
 static final String[] titles={"Предупреждение","Захват","Удержание","Бросок","Возврат"};
 static final String[] clips={"telegraph_grab","grab_success","hold","trow","retract"};
 static Panel phase(double t,boolean sweep){
  if(sweep){var raw=new ArrayList<ArtistTentacleRig.Corner>();var pose=ChameleonGuardianGeometry.GuardianPose.identity();
   var attack=new SealBodySweepFrame(11,17,100,15,SealBodySweepFrame.START,"minecraft:overworld",0,0,0,.7,SealAscensionLimbs.side(0));double a=t-9;
   for(int j=0;j<4;j++){boolean active=a>=0&&a<51;var joints=SealAscensionLimbs.points(j,Vec3.ZERO,0,pose,t+80,Double.NaN,active?attack:null,active?a:Double.NaN,1);
    var rig=SealAscensionLimbs.artist(j,GuardPose.scale(joints,Vec3.ZERO,GuardPose.MASS),Math.toRadians(90),t+80,(active&&SealAscensionLimbs.signed(j,attack))?a:Double.NaN,1,1);
    LastSealTentacleOverhaul.artistQuads(rig,true,(v,w,x,y)->Collections.addAll(raw,v,w,x,y));}
   return new Panel(raw,"Четыре действующих крепления · движение sweep из контроллера");
  }
  int st=0;double age=t;while(st<4){double len=20*KaguneArtistClips.duration(clips[st]);if(age<len)break;age-=len;st++;}
  // Use native gameplay presentation sampling; the test target only determines endpoint/direction in this isolated close-up.
  var input=new LastSealLimbMesh.Input(21,1,.6,1,0,5,new Vec3(3.2,1.3,1.8),80+t,20);
  int actual=st==4?5:st;var rig=ArtistTentacleRig.ordinary(input,actual,34,age);var raw=new ArrayList<ArtistTentacleRig.Corner>();
  LastSealTentacleOverhaul.artistQuads(rig,true,(a,b,c,d)->Collections.addAll(raw,a,b,c,d));
  return new Panel(raw,titles[st]+" · "+ArtistTentacleRig.bodyClip(21,actual,34,age,1,1).name());}
 static V v(ArtistTentacleRig.Corner p){return project(p.p(),p.u(),p.v());}
 public static void main(String[] args)throws Exception{
  boolean sweep=args[0].equals("sweep");String output=args[1],ff=args[2];atlas=tex("end_rift_tentacle_hd");double ticks=sweep?69:Arrays.stream(clips).mapToDouble(KaguneArtistClips::duration).sum()*20;int nf=(int)Math.ceil(ticks*1.5);
  double loX=1e9,hiX=-loX,loY=loX,hiY=hiX;for(int i=0;i<nf;i+=2){for(var c:phase(i*2./3.,sweep).data()){double x=c.p().dot(R),y=c.p().dot(U);loX=Math.min(loX,x);hiX=Math.max(hiX,x);loY=Math.min(loY,y);hiY=Math.max(hiY,y);}}
  scale=Math.min(750/(hiX-loX),342/(hiY-loY)); // R,U are orthogonal; solve for their midpoint.
  double u0=(hiX+loX)/2,u1=(hiY+loY)/2,dot=R.dot(U),det=R.lengthSqr()*U.lengthSqr()-dot*dot;Vec3 off=R.scale((u0*U.lengthSqr()-u1*dot)/det).add(U.scale((u1*R.lengthSqr()-u0*dot)/det));cx=off.x;cy=off.y;cz=off.z;baseline=263;
  screen=((DataBufferInt)canvas.getRaster().getDataBuffer()).getData();depth=new float[W*H];byte[] bytes=new byte[W*H*3];
  var proc=new ProcessBuilder(ff,"-n","-loglevel","error","-f","rawvideo","-pix_fmt","bgr24","-s",W+"x"+H,"-r","30","-i","pipe:0","-an","-c:v","libx264","-preset","veryfast","-crf","17","-pix_fmt","yuv420p","-movflags","+faststart",output).redirectError(ProcessBuilder.Redirect.INHERIT).start();
  int minVis=Integer.MAX_VALUE,maxVis=0;try(var stream=new BufferedOutputStream(proc.getOutputStream(),1<<20)){for(int i=0;i<nf;i++){Arrays.fill(screen,0x354351);Arrays.fill(depth,Float.NEGATIVE_INFINITY);var p=phase(i*2./3.,sweep);
    for(int k=0;k<p.data.size();k+=4)quad(v(p.data.get(k)),v(p.data.get(k+1)),v(p.data.get(k+2)),v(p.data.get(k+3)),-1,true);
    int vis=0;for(int pix:screen)if(pix!=0x354351)vis++;minVis=Math.min(vis,minVis);maxVis=Math.max(vis,maxVis);
    var g=canvas.createGraphics();g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);g.setColor(new Color(28,37,48));g.fillRect(0,0,W,61);g.setFont(new Font("Segoe UI",Font.BOLD,22));g.setColor(new Color(237,241,245));g.drawString(sweep?"IV  /  Кагуне: взмах":"IV  /  Кагуне: захват и бросок",24,38);g.setFont(new Font("Segoe UI",0,19));g.drawString(p.label,24,H-50);g.setFont(new Font("Segoe UI",0,15));g.setColor(new Color(209,222,230));g.drawString("Авторская геометрия, текстура и движения   •   изолированный рендер, не запись игры",24,H-21);g.dispose();
    for(int px=0,j=0;px<screen.length;px++){int rgb=screen[px];bytes[j++]=(byte)rgb;bytes[j++]=(byte)(rgb>>>8);bytes[j++]=(byte)(rgb>>>16);}stream.write(bytes);
  }}if(proc.waitFor()!=0||maxVis<1000||minVis<75)throw new IOException("invalid capture "+minVis+"/"+maxVis);System.out.println("ARTIST_FILM "+nf+" frames 30fps visiblePixels="+minVis+".."+maxVis+" modelFaces="+SealSceneKaguneMesh.faces().size()+" clips="+KaguneArtistClips.count());}
}

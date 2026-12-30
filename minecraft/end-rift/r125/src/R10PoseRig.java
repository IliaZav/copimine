package me.copimine.cinematic.r10;

import me.copimine.cinematic.r6.R6PoseRig.*;
import me.copimine.cinematic.r9.R9PoseRig;
import static me.copimine.cinematic.r6.R6PoseRig.ease;

/** R10 candidate only. Older 840/1200-tick scene and server masks stay byte-identical. */
public final class R10PoseRig {
 private R10PoseRig(){}
 public record Timing(int prologue,int extraBranch){
  public Timing {
   if(prologue<76||prologue>166||extraBranch<40||extraBranch>300||1200+prologue-38+extraBranch>1600)
    throw new IllegalArgumentException("Invalid R10 preset; scene maximum 80 seconds");
  }
  public int crack(){return prologue;}
  public int merge(){return prologue+(84-38)+(int)Math.round(extraBranch*.82);}
  public int open(){return prologue+66+extraBranch;}
  public int shift(){return open()-104;}
  public int play(int r9){return r9+shift();}
  public int total(){return play(1200);}
  public int roar(){return (int)Math.round(prologue*.5000);}
  public int roarEnd(){return (int)Math.round(prologue*.59615);}
  public int groundedBoth(){return (int)Math.round(prologue*.40384);}
 }
 public static final Timing DIRECTED=new Timing(104,100);
 public static final int TICKS=1366, CRACK=104, MERGE=232, OPEN=270, RIFT_FULL=306, ASCENT=342, APEX=490,
  PROLOGUE_ROAR=52,PROLOGUE_ROAR_END=62, CONTACT=532, CONTACT_OUT=696, EXTRACTION_END=716, SCREAM_END=717,
  ROOF=818,WALL=924,CORRIDOR=1032,DESCENT=1114,FEET=1294,HANDOFF=1366;
 public record Kneel(double bodyDrop,double bodyFront,double bodyPitch,double bodyYaw,double bodyRoll,
     double headPitch,double headYaw,double headRoll,double rightFootY,double leftFootY,double rightZ,double leftZ,
     double rightHipBlend,double leftHipBlend,double jaw,double weight){}
 static double env(double a,double b,double c,double d,double t){return ease(a,b,t)*(1-ease(c,d,t));}
 static double safe(double age){if(!Double.isFinite(age))throw new IllegalArgumentException("R10 age");return Math.max(0,age);}
 /** A private presentation remap before OPEN; all true later physical offsets retain tick-for-tick speed. */
 public static double sourceTime(Timing k,double age){
  double t=Math.min(k.total(),safe(age));
  if(t>=k.open())return t-k.shift();
  if(t<k.crack())return R9PoseRig.CRACK*t/k.crack();
  if(t<k.merge()){
   double z=(t-k.crack())/(k.merge()-k.crack());return R9PoseRig.CRACK+(R9PoseRig.MERGE-R9PoseRig.CRACK)*(z*.52+.48*ease(0,1,z));
  }
  double z=(t-k.merge())/(k.open()-k.merge());return R9PoseRig.MERGE+(R9PoseRig.OPEN-R9PoseRig.MERGE)*z;
 }
 public static Vec body(Stage s,double age){return body(s,DIRECTED,age);}
 public static Vec body(Stage s,Timing k,double age){return R9PoseRig.body(s,sourceTime(k,age));}
 public static int impact(int n){return DIRECTED.play(R9PoseRig.impact(n));}
 public static int impact(Timing k,int n){return k.play(R9PoseRig.impact(n));}
 private static Vec strikeAcross(Strike s){return s==Strike.ROOF?new Vec(1,0,.26).unit():new Vec(0,0,s==Strike.WALL?1:-1);}
 public static Vec strikeTip(Strike s,double age,Vec center){
  double t=safe(age),d=t-impact(s.ordinal());
  Vec legacy=R9PoseRig.strikeTip(s,sourceTime(DIRECTED,t),center);
  // Last two inward samples, physical contact and immediate recoil exactly retain the previous swept cells.
  if(d>=-2&&d<=6)return legacy;
  Vec a=strikeAcross(s),back=s.normal.cross(a).unit();
  double span=3.0+.71*s.ordinal(),load=window(-69,-41,-23,-2,d),recovery=window(6,19,30,53,d);
  return legacy.add(a.mul(span*(load-.42*recovery))).add(back.mul((s==Strike.ROOF?-1.38:1.55)*(load+.49*recovery)));
 }
 public static Vec strikeRail(Strike s,double age,double u,Vec root,Vec center){
  double d=safe(age)-impact(s.ordinal()),p=Math.clamp(u,0,1);
  Vec tip=strikeTip(s,age,center),across=strikeAcross(s),secondary=s.normal.cross(across).unit();
  double span=tip.sub(root).len(),bend=Math.clamp(span*.23,2,7),
    loaded=window(-68,-44,-19,-2,d),fast=window(-16,-4,1,7,d),carry=window(0,8,15,34,d);
  // Distal section leads; proximal weight keeps moving after the signed touch and settles against gravity.
  Vec c=root.add(across.mul((.64+.65*loaded-.38*carry)*bend)).add(new Vec(0,-bend*(1.15+.18*loaded),0));
  Vec h=tip.sub(s.normal.mul(Math.max(2,bend*(.91+.26*fast))))
    .add(across.mul((.34+.48*loaded+.68*carry)*bend)).add(secondary.mul((.31*loaded-.28*carry)*bend));
  return me.copimine.cinematic.r6.R6PoseRig.bez(root,c,h,tip,p);
 }
 private static double window(double a,double b,double c,double d,double t){return env(a,b,c,d,t);}
 /** Camera/hum effect clocks are never authority. Includes the independent roar and actual new tear. */
 public static double boundedPresentation(Timing k,double auth,double predicted){
  if(!Double.isFinite(auth))return 0;
  double a=Math.clamp(auth,0,k.total()),limit=Math.min(k.total(),a+8);
  for(int gate:new int[]{Math.round(k.prologue*.23f),k.groundedBoth(),k.roar(),k.roarEnd(),k.crack(),k.merge(),k.open(),k.play(140),k.play(366),
    k.play(500),k.play(501),k.play(530),k.play(550),k.play(551),k.play(559),k.play(578),k.play(592),k.play(614),
    impact(k,0),impact(k,1),impact(k,2),k.play(948),k.play(1128),k.total()})
   if(a<gate){limit=Math.min(limit,gate-1);break;}
  return Math.clamp(Double.isFinite(predicted)?predicted:a,a,Math.max(a,limit));
 }
 public static Kneel pose(Timing k,double age){
  double t=safe(age)*104/k.prologue();
  double drop=ease(4,36,t),recover=ease(62,95,t),weight=drop*(1-recover);
  double toeR=env(9,34,72,93,t),toeL=env(18,43,61,83,t);
  double fall=env(6,23,29,53,t),shortRoar=env(49.8,53.35,59,64,t),gaze=ease(81,104,t);
  double quiver=weight*(.92*Math.sin(t*.173)+.5*env(30,41,57,65,t)*Math.sin(t*.59));
  double headRaise=-32*gaze*(1-ease(114,146,t));
  return new Kneel(24.2*weight+1.08*quiver+1.95*env(30,40,63,75,t), -2.14*weight+1.55*fall, 6.5*weight+24*fall+4.4*shortRoar,
   -9.6*fall+5.0*env(53,66,74,89,t),10.7*fall-5.8*env(23,39,61,78,t),
   25*weight-19*shortRoar+headRaise+1.4*quiver, -7.5*fall+9*env(52,58,66,74,t), -4*fall+5.4*quiver,
   -3.2*toeR,-2.8*toeL,14.4*toeR,14.8*toeL,
   ease(6,24,t)*(1-ease(91,104,t)),ease(12,28,t)*(1-ease(90,104,t)),
   (25+4*Math.sin(t*.36))*shortRoar,Math.max(weight,Math.max(fall,gaze*(1-ease(114,146,t)))));
 }
 public static Shot camera(Stage s,Timing k,double age,double sector,Vec[] targets,double yaw){
  double t=safe(age),ref=sourceTime(k,t),p=t*104/k.prologue();
  Shot original=R9PoseRig.camera(s,ref,sector,targets,yaw);
  if(p>=133)return original;
  double knee=pose(k,t).weight(),angle=sector-.16*ease(11,58,p)+.11*ease(68,107,p);
  double distance=11.6-1.6*ease(7,38,p)+.58*ease(65,99,p);
  Vec eye=s.start().add(new Vec(distance*Math.cos(angle),4.12-.65*knee,distance*Math.sin(angle)));
  Vec neck=s.start().add(new Vec(0,3.54-1.14*knee,0)); 
  double follows=ease(83,133,p);
  return new Shot(eye.mix(original.eye(),follows),neck.mix(original.look(),follows));
 }
}

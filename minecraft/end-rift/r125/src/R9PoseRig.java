package me.copimine.cinematic.r9;

import me.copimine.cinematic.r6.R6PoseRig;
import me.copimine.cinematic.r6.R6PoseRig.*;
import me.copimine.cinematic.r7.R7PoseRig;
import static me.copimine.cinematic.r6.R6PoseRig.ease;

/** R9-only blocking. Authority supplies current effective age and proofs; this doesn't decide when the world changes. */
public final class R9PoseRig {
 private R9PoseRig(){}
 public static final int TICKS=1200, CRACK=38, MERGE=84, OPEN=104, RIFT_FULL=140;
 public static final int ASCENT=176, APEX=324, CONTACT=366, HOLD_FIRST=372, HOLD_LAST=500, EXTRACT_START=501,
   CONTACT_OUT=530, EXTRACTION_END=550, SCREAM_END=551;
 public static final int ROOF=652,WALL=758,CORRIDOR=866,DESCENT=948, FEET=1128,TAKE_CONTROL=1200;
 private static final int[] CONTACTS={ROOF,WALL,CORRIDOR}, BIRTHS={559,578,592,614};
 private static final int[] REACH={109,115,119,124,127,131}, ANCHOR={157,169,174,181,187,190};
 public static int impact(int n){return CONTACTS[n];}
 public static int birth(int n){return BIRTHS[n];}
 public static int anchor(int n){return ANCHOR[n];}
 public static double time(double t){if(!Double.isFinite(t))throw new IllegalArgumentException("non-finite clock");return Math.clamp(t,0,TICKS);}
 public static double window(double a,double b,double c,double d,double t){return ease(a,b,t)*(1-ease(c,d,t));}
 private static double integral(double u){return u*u*u*u*(2.5-3*u+u*u);}
 private static double transit(double t,double a,double b,double w){
  double u=Math.clamp((t-a)/(b-a),0,1);
  if(u<w)return integral(u/w)*w/(1-w);
  if(u>1-w)return 1-integral((1-u)/w)*w/(1-w);
  return (u-w*.5)/(1-w);
 }
 private static double h(double lo,double hi,double a,double b,double da,double db,double x){
  double p=Math.clamp((x-lo)/(hi-lo),0,1),v=p*p,w=v*p;
  return (2*w-3*v+1)*a+(w-2*v+p)*(hi-lo)*da+(-2*w+3*v)*b+(w-v)*(hi-lo)*db;
 }
 /** A held gate is an age, not a velocity. Clients must not advance 947/1127 past authoritative receipts. */
 public static double boundedPresentation(double authoritative,double predicted){
  if(!Double.isFinite(authoritative))return 0;
  double a=time(authoritative),hi=Math.min(TICKS,a+8);
  for(int gate:new int[]{CRACK,MERGE,OPEN,RIFT_FULL,CONTACT,HOLD_LAST,EXTRACT_START,CONTACT_OUT,EXTRACTION_END,SCREAM_END,BIRTHS[0],BIRTHS[1],BIRTHS[2],BIRTHS[3],ROOF,WALL,CORRIDOR,DESCENT,FEET,TAKE_CONTROL})
   if(a<gate){hi=Math.min(hi,gate-1);break;}
  return Math.clamp(Double.isFinite(predicted)?predicted:a,a,Math.max(a,hi));
 }
 /** Shared with the verified block contact detector. The contact keeps the old 1.4b/t swept tip. */
 public static Vec strikeTip(Strike k,double age,Vec center){
  return R6PoseRig.strikeTip(k,k.impact+time(age)-impact(k.ordinal()),center);
 }
 public static Vec strikeRail(Strike k,double age,double u,Vec roofRoot,Vec center){
  return R6PoseRig.strikeRail(k,k.impact+time(age)-impact(k.ordinal()),u,roofRoot,center);
 }
 public static Vec body(Stage s,double age){
  double t=time(age),hold=window(192,261,941,1110,t);
  double rise=transit(t,ASCENT,APEX,.27),fall=transit(t,DESCENT,FEET,.30);
  double min=Math.max(s.start().y(),s.land().y());
  double lift=Math.clamp(s.liftY(),min,Math.max(min,Math.min(s.ceilingY(),s.innerRoofY())-6.02));
  Vec carried=s.start().mix(s.center(),rise*.96).mix(s.land(),fall);
  double base=s.start().y()+(s.land().y()-s.start().y())*fall;
  double work=window(369,391,502,538,t),snap=window(CONTACT-.6,CONTACT+1.6,CONTACT+4.4,401,t),
   extraction=window(498,515,534,564,t), gasps=effort(t);
  double x=carried.x()+hold*(.21*Math.sin((t-177)*.027)+.046*Math.sin(t*.071))+.27*snap-.065*extraction+.060*gasps;
  double z=carried.z()+hold*.18*Math.sin(t*.020+.8)-.25*snap-.061*work+.17*extraction;
  double y=base+(lift-base)*rise*(1-fall)+hold*.083*Math.sin(t*.028)-.184*snap+.079*extraction-.034*gasps;
  return new Vec(x,Math.max(base,y),z);
 }
 public static double effort(double a){
  double t=time(a);
  // Three uneven bouts of resistance, not an idle swaying loop, easing into the physical extraction.
  double fights=window(369,389,401,419,t)+.73*window(415,436,449,470,t)+.53*window(465,482,499,517,t);
  return fights*(.67*Math.sin(t*.402+.2*Math.sin(t*.061))+.24*Math.sin(t*.859+.64));
 }
 public static double gripProgress(int i,double a){
  double t=time(a);
  return ease(REACH[i],ANCHOR[i],t)*(1-ease(1133+i*1.8,1185+i*1.4,t));
 }
 public static double needleReach(double a){double t=time(a);return ease(301,342,t)*(1-ease(534,EXTRACTION_END,t));}
 public static double needleDepth(double a){
  double t=time(a);
  if(t<CONTACT-3.6)return 3.34-1.10*ease(343,358,t);
  if(t<CONTACT-1)return h(CONTACT-3.6,CONTACT-1,2.24,1.51,0,-.42,t);
  if(t<CONTACT)return h(CONTACT-1,CONTACT,1.51,0,-.42,-.55,t);
  if(t<HOLD_FIRST)return h(CONTACT,HOLD_FIRST,0,-.86,-.55,0,t);
  if(t<=HOLD_LAST)return -.86-.073*effort(t);
  if(t<CONTACT_OUT)return -.86+.875*ease(HOLD_LAST,CONTACT_OUT,t);
  return .015+3.33*ease(CONTACT_OUT,545,t);
 }
 public static double growth(int i,double age){
  double q=time(age)-birth(i);
  return .19*ease(0,4.2,q)+.56*ease(2.8,14.4+i*.7,q)+.25*ease(8,38+i,q);
 }
 public static Vec kagunePoint(int i,double u,double age){
  // Each born keyframe has the original painted bones with its original, independently measured growth clock.
  double local=Math.max(0,time(age)-birth(i));
  return R7PoseRig.kagunePoint(i,u,R7PoseRig.birth(i)+local*.93);
 }
 public static Vec localRotation(String bone,double a){
  double t=time(a);
  double lift=window(160,270,954,1137,t),cross=window(218,307,945,1047,t);
  double bow=window(256,308,CONTACT,CONTACT+1.7,t),snap=window(CONTACT,CONTACT+1.65,392,421,t);
  double fracture=window(CONTACT,CONTACT+1.3,CONTACT+9,397,t),held=window(HOLD_FIRST,397,492,533,t),pull=window(500,518,539,566,t);
  double impact=window(1120,1130,1144,1174,t),relax=window(548,565,605,649,t);
  double pulse=0;for(int i=0;i<4;i++){double k=t-birth(i);pulse+=(i%2==0?1:-1)*window(-1,4.6,12,30,k);}
  double sh=effort(t),side=bone.startsWith("right")?1:-1;
  return switch(bone){
   case "body"->new Vec(-7*lift+2*bow-32*fracture-14*held+7*pull+6*pulse+3.4*sh+10*impact-4*relax,3*Math.sin(t*.036)*lift-6*fracture+5*pulse+1.1*sh,2*lift-11*fracture-4*held+8*pull-6*pulse+2.2*sh);
   case "head"->new Vec(8*lift+27*bow-47*snap-20*held+6*pull-8*pulse+8*sh-6*impact-3.2*relax,4*Math.sin(t*.047-.4)*lift-4*fracture-5*pulse, -4*lift+6*fracture+4*pull+6*pulse+2.0*sh);
   case "right_hand","left_hand"->new Vec((-19+2*side)*lift-9*cross-12*fracture+9*side*pull-4*side*pulse-6*impact+2*sh,side*(3*lift-1.4*cross+1.5*held+3*pulse),side*(-9*lift-58*cross-5*fracture+5*held-7*pull+6*pulse+1.8*sh));
   case "right_hand_low","left_hand_low"->new Vec(23*cross-8*lift-13*fracture+3*side*pull+5*side*pulse+2*Math.sin(t*.061-.8)*lift+sh*2.6,side*(5*cross-3*fracture),side*(-.8*cross-4*pulse+6*impact));
   case "right_leg","left_leg"->new Vec((side==1?13:6)*lift+12*fracture+5*held+4*side*pulse+15*impact+1.8*sh,side*(3*lift),side*(2*lift+6*fracture-2*impact));
   case "right_leg_low","left_leg_low"->new Vec((side==1?-18:-10)*lift-17*fracture+3*side*pulse-23*impact-2.0*sh,0,side*(2*lift+2*held));
   default->new Vec(0,0,0);
  };
 }
 public static double jaw(double a){
  double t=time(a);if(t<CONTACT)return 0;
  return (29+11*ease(CONTACT,CONTACT+5,t)+2.4*effort(t))*(1-ease(523,SCREAM_END+7,t));
 }
 public static double hips(double a){return ease(200,265,time(a))*(1-ease(1076,1174,time(a)));}
 private static final int[] NEW={0,CRACK,MERGE,OPEN,RIFT_FULL,ASCENT,APEX,CONTACT,HOLD_FIRST,HOLD_LAST,CONTACT_OUT,EXTRACTION_END,559,578,592,614,
    ROOF,WALL,CORRIDOR,DESCENT,FEET,TAKE_CONTROL};
 private static final int[] OLD={0,32,69,86,111,146,267,288,292,338,357,366,373,386,392,409,420,505,590,660,790,840};
 private static double rate(int i){if(i==0)return 1;if(i==NEW.length-1)return .7;double u=(OLD[i]-OLD[i-1])/(double)(NEW[i]-NEW[i-1]),v=(OLD[i+1]-OLD[i])/(double)(NEW[i+1]-NEW[i]);return 2*u*v/(u+v);}
 /** Only for already-approved legacy atmosphere cues: never use this to authorize contacts, jaw, body, growth or foley. */
 public static double artAge(double a){
  double t=time(a);int i=0;while(i<NEW.length-2&&t>NEW[i+1])i++;
  return h(NEW[i],NEW[i+1],OLD[i],OLD[i+1],rate(i),rate(i+1),t);
 }
 public static Shot camera(Stage s,double a,double sector,Vec[] targets,double yaw){
  double t=time(a),ref=artAge(t);
  double sweep=window(332,398,536,617,t);
  // Gentle 3/4 change reveals braced shoulders during the new resistance stanza, stays on the original camera side.
  double chosen=sector+.205*sweep-.06*window(442,489,534,571,t);
  Shot nativePath=R7PoseRig.camera(s,ref,chosen,targets,yaw);
  Vec drift=body(s,t).sub(R7PoseRig.body(s,ref));
  Vec e=nativePath.eye().add(drift.mul(.76)),l=nativePath.look().add(drift.mul(.92));
  return new Shot(new Vec(e.x(),Math.clamp(e.y(),s.land().y()+1.6,s.innerRoofY()-1.6),e.z()),l);
 }
}

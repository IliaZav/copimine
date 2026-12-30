package me.copimine.cinematic.r7;

import me.copimine.cinematic.r6.R6PoseRig;
import me.copimine.cinematic.r6.R6PoseRig.*;
import static me.copimine.cinematic.r6.R6PoseRig.ease;

/** Point trajectories for the independently signed +10 R7 laboratory encounter only.
 * Call after verifying layout/version, stage owner and effective theatre tick. */
public final class R7PoseRig {
 private R7PoseRig(){}
 public static final int TICKS=840, CONTACT=288, HOLD_FIRST=292,HOLD_LAST=338, EXTRACT_START=339, CONTACT_OUT=357, EXTRACTION_END=366;
 public static final int ASCENT=146,HEIGHT=267, DESCENT=660, FEET=790, RELEASE=840;
 private static final int[] BIRTH={373,386,392,409};
 private static final int[] ARRIVE={137,145,146,150,154,158};
 public static final int CRACK=32,MERGE=69,OPEN=86,RIFT_FULL=111;
 private static final int[] REACH={89,91,93,96,101,103};
 public static int birth(int i){return BIRTH[i];}
 public static int shoulderOn(int side){return ARRIVE[side];}
 public static double gripProgress(int i,double a){double t=tick(a);return ease(REACH[i],ARRIVE[i],t)*(1-ease(795+i*.9,831+i*.95,t));}
 static double hermite(double lo,double hi,double a,double b,double da,double db,double x){double t=Math.clamp((x-lo)/(hi-lo),0,1),v=t*t,w=v*t;return (2*w-3*v+1)*a+(w-2*v+t)*(hi-lo)*da+(-2*w+3*v)*b+(w-v)*(hi-lo)*db;}
 static double tick(double t){if(!Double.isFinite(t))throw new IllegalArgumentException("age");return Math.clamp(t,0,TICKS);}
 static double env(double a,double b,double c,double d,double t){return ease(a,b,t)*(1-ease(c,d,t));}
 static double integral(double u){return u*u*u*u*(2.5-3*u+u*u);}
 // Smooth acceleration/deceleration with a restrained constant-speed middle. Increasing height must
 // not shorten the setup or overcrank the lift. Exact endpoints and zero endpoint derivatives.
 static double travel(double t,double a,double b,double easeWidth){
  double u=Math.clamp((t-a)/(b-a),0,1);
  if(u<easeWidth)return integral(u/easeWidth)*easeWidth/(1-easeWidth);
  if(u>1-easeWidth)return 1-integral((1-u)/easeWidth)*easeWidth/(1-easeWidth);
  return (u-easeWidth*.5)/(1-easeWidth);
 }
 public static Vec body(Stage s,double a){
  double t=tick(a),rise=travel(t,ASCENT,HEIGHT,.26),fall=travel(t,DESCENT,FEET,.30);
  double lift=Math.clamp(s.liftY(),Math.max(s.start().y(),s.land().y()),Math.min(s.ceilingY(),s.innerRoofY())-6.02);
  Vec m=s.start().mix(s.center(),rise*.96).mix(s.land(),fall);
  double base=s.start().y()+(s.land().y()-s.start().y())*fall;
  double air=env(153,219,663,776,t), recoil=env(287.4,289.6,291.8,308,t),strain=env(290,306,333,360,t),resist=env(338,353,360,374,t);
  double x=m.x()+air*(.21*Math.sin((t-159)*.032)+.04*Math.sin(t*.076))+.24*recoil-.06*resist;
  double z=m.z()+air*.18*Math.sin(t*.021+.8)-.25*recoil-.054*strain+.14*resist;
  double y=base+(lift-base)*rise*(1-fall)+air*.083*Math.sin(t*.032)-.174*recoil+.067*resist;
  return new Vec(x,Math.max(base,y),z);
 }
 public static Vec strikeTip(Strike k,double a,Vec center){return R6PoseRig.strikeTip(k,a,center);}
 public static double growth(int i,double age){
  double t=tick(age)-birth(i);return .19*ease(0,3.8,t)+.56*ease(2.8,13.4+i*.6,t)+.25*ease(8,35+i,t);
 }
 public static double needleReach(double a){double t=tick(a);return ease(239,271,t)*(1-ease(357,EXTRACTION_END,t));}
 /** Positive = outside the skin along its posed dorsal normal; negative = under the surface.
  * The first actual signed penetration is the shared CONTACT cue. */
 public static double needleDepth(double a){
  double t=tick(a);
  if(t<284.4)return 3.34-1.10*ease(269,281,t);
  if(t<287)return hermite(284.4,287,2.24,1.51,0,-.42,t);
  if(t<CONTACT)return hermite(287,CONTACT,1.51,-.07,-.42,-.55,t);
  if(t<HOLD_FIRST)return hermite(CONTACT,HOLD_FIRST,-.07,-.86,-.55,0,t);
  if(t<=HOLD_LAST)return -.86-.055*env(292,301,328,HOLD_LAST,t)*Math.sin((t-292)*.153);
  if(t<CONTACT_OUT)return -.86+.875*ease(338,CONTACT_OUT,t);
  return .015+3.33*ease(CONTACT_OUT,363,t);
 }
 public static Vec localRotation(String b,double age){
  double t=tick(age);double lift=env(132,217,675,799,t),cross=env(182,251,653,742,t);
  double bow=env(211,250,CONTACT,289.5,t),snap=env(CONTACT,289.65,304,322,t);
  double fracture=env(CONTACT,289.3,293,310,t),held=env(291,305,335,358,t),pull=env(339,351,358,376,t),impact=env(781,791.5,799,827,t);
  double pulse=0;for(int i=0;i<4;i++){double k=t-birth(i);pulse+=(i%2==0?1:-1)*env(-1,4,11,26,k);}
  double sh=env(296,306,334,354,t)*(.70*Math.sin(t*.48)+.22*Math.sin(t*.91+.5));
  double side=b.startsWith("right")?1:-1;
  return switch(b){
   case "body" -> new Vec(-7*lift+2*bow-32*fracture-14*held+7*pull+6*pulse+3.4*sh+10*impact,3*Math.sin(t*.042)*lift-6*fracture+5*pulse,2*lift-11*fracture-4*held+8*pull-6*pulse);
   // Bedrock front is negative Z, +X rotates the gaze down. The snap does not fire before contact.
   case "head" -> new Vec(8*lift+27*bow-47*snap-20*held+6*pull-8*pulse+8*sh-6*impact,4*Math.sin(t*.052-.4)*lift-4*fracture-5*pulse,-4*lift+6*fracture+4*pull+6*pulse);
   case "right_hand","left_hand" -> new Vec((-19+2*side)*lift-9*cross-12*fracture+9*side*pull-4*side*pulse-6*impact,side*(3*lift-1.4*cross+1.5*held+3*pulse),
      side*(-9*lift-58*cross-5*fracture+5*held-7*pull+6*pulse));
   case "right_hand_low","left_hand_low" -> new Vec(23*cross-8*lift-13*fracture+3*side*pull+5*side*pulse+2*Math.sin(t*.075-.8)*lift,side*(5*cross-3*fracture),side*(-.8*cross-4*pulse+6*impact));
   case "right_leg","left_leg" -> new Vec((side==1?13:6)*lift+12*fracture+5*held+4*side*pulse+15*impact,side*(3*lift),side*(2*lift+6*fracture-2*impact));
   case "right_leg_low","left_leg_low" -> new Vec((side==1?-18:-10)*lift-17*fracture+3*side*pulse-23*impact,0,side*(2*lift+2*held));
   default -> new Vec(0,0,0);
  };
 }
 private static final double[] L={4.83,5.51,4.23,5.06}, CURL={.5,2.31,4.66,1.47}, SPREAD={.73,.91,1.02,.68}, DROP={.58,.44,-.13,-.25};
 public static Vec kagunePoint(int i,double u,double a){
  double t=tick(a),g=growth(i,t);u=Math.clamp(u,0,1);if(u==0||g==0)return new Vec(0,0,0);
  double s=i%2==0?1:-1, k=t-birth(i),turn=CURL[i],lag=(8+i)*u,d=ease(1+lag,29+i+lag,k);
  double wob=.17*Math.sin((t-365)*.065+turn-3.1*u)+.09*Math.sin(t*.103+2*turn-4*u),rebound=env(10+lag,19+lag,22+lag,43+lag,k);
  double ex=u*L[i]*g, x=s*ex*(.18+u*SPREAD[i]*d+.115*Math.sin(5.05*u+turn)*u*(1-d));
  double y=ex*(.17+.47*Math.sin(3.13*u)*(1-.32*d)+DROP[i]*d*u+(.22*wob+.24*rebound)*u);
  double z=ex*(.75-.28*u*d+.25*Math.sin(turn+4*u)*u*(1-d)+(.38*wob-.34*rebound)*u*u);
  return new Vec(x,y,z);
 }
 public static Shot camera(Stage s,double a,double sector,Vec[] targets){return camera(s,a,sector,targets,0);}
 /** During needle work retain a clear three-quarter view into its true direction of travel. */
 public static Shot camera(Stage s,double a,double sector,Vec[] targets,double bossYaw){
  double t=tick(a);Vec actor=body(s,t),focus=actor.add(new Vec(0,3.09+1.05*env(151,252,385,470,t),0));
  double dramatic=env(161,247,416,476,t),wide=env(375,498,619,729,t);
  double h=Math.max(0,actor.y()-s.land().y()),riseY=h*(.78+.07*dramatic)*(1-.09*wide);
  double distance=12.4-2.05*dramatic+.72*env(268,282,296,316,t)+6.7*wide,
      orbit=sector-.34*env(35,257,427,660,t)+.162*ease(666,782,t);
  double w=env(205,282,369,412,t),back=Math.toRadians(bossYaw)-Math.PI/2;
  double left=back+1.23,right=back-1.23;
  double dl=Math.atan2(Math.sin(left-orbit),Math.cos(left-orbit)),dr=Math.atan2(Math.sin(right-orbit),Math.cos(right-orbit));
  orbit+=(Math.abs(dl)<Math.abs(dr)?dl:dr)*w;
  Vec eye=s.center().add(new Vec(distance*Math.cos(orbit),0,distance*Math.sin(orbit)));
  eye=new Vec(eye.x(),Math.clamp(s.land().y()+4.63+riseY,s.land().y()+1.8,s.innerRoofY()-1.6),eye.z());
  Vec look=focus.add(new Vec(Math.cos(back)*.44*w,.25*w,Math.sin(back)*.44*w));
  double headRaise=env(17,37,105,149,t);
  look=look.mix(new Vec(s.start().x(),s.innerRoofY()-3.6,s.start().z()),.94*headRaise);
  if(targets!=null&&targets.length==3)for(Strike strike:Strike.values()){
   Vec hit=targets[strike.ordinal()];if(hit==null)continue;double g=env(strike.impact-46,strike.impact-4,strike.impact+5,strike.impact+39,t);if(g<=0)continue;
   Vec head=actor.add(new Vec(0,4.40,0)),mid=head.mix(hit,.50),up=new Vec(0,1,0);
   Vec dir=mid.sub(eye).unit(),side=dir.cross(up).unit(),vertical=side.cross(dir).unit();
   double extra=0;
   for(Vec o:new Vec[]{head,hit}){Vec q=o.sub(eye);double need=Math.max(2,Math.max(Math.abs(q.dot(side))/.65,Math.abs(q.dot(vertical))/.478));extra=Math.max(extra,need-q.dot(dir));}
   Vec candidate=eye.sub(dir.mul(extra+.38));double bound=s.radius()*.481-.18;
   double k2=Math.max(Math.max(Math.abs(candidate.x()-s.center().x())-bound,Math.abs(candidate.z()-s.center().z())-bound),Math.max(candidate.y()-(s.innerRoofY()-1.6),s.land().y()+1.6-candidate.y()));
   if(k2>0){Vec chord=hit.sub(head);Vec broad=new Vec(-chord.z(),0,chord.x()).unit();
    if(broad.dot(new Vec(Math.cos(sector),0,Math.sin(sector)))<0)broad=broad.mul(-1);
    double d=Math.clamp(Math.max(Math.hypot(chord.x(),chord.z())*.81,Math.abs(chord.y())*1.12)+1.2,9,bound);
    Vec rig=mid.add(broad.mul(d));rig=new Vec(Math.clamp(rig.x(),s.center().x()-bound,s.center().x()+bound),Math.clamp(mid.y()-8.3,s.land().y()+2,s.innerRoofY()-2.1),Math.clamp(rig.z(),s.center().z()-bound,s.center().z()+bound));
    candidate=candidate.mix(rig,ease(0,1.3,k2));
   }
   Vec v1=head.sub(candidate),v2=hit.sub(candidate);Vec aim=candidate.add(v1.unit().add(v2.unit()).unit().mul((v1.len()+v2.len())*.5));
   eye=eye.mix(candidate,g);look=look.mix(aim,g);
  }
  return new Shot(eye,look);
 }
}

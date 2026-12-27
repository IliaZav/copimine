package me.copimine.client;

import java.util.*;
import me.copimine.client.ChameleonGuardianGeometry.*;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;

/** Additive motion only. All author UVs, scales and gameplay sockets retain their original definitions. */
final class RiftMotion {
 static float curve(float t){float u=Math.clamp(t,0,1);return u*u*(3-2*u);}
 static float bell(float age,float center,float width){return curve(1-Math.abs(age-center)/Math.max(1,width));}
 static void add(Map<String,BoneDelta> map,String key,float x,float y,float z){
  if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z))return;
  x=Math.clamp(x,-9.5f,9.5f);y=Math.clamp(y,-9.5f,9.5f);z=Math.clamp(z,-9.5f,9.5f);
  var old=map.get(key);
  Point rot=old==null?null:old.rotation();
  if(rot!=null){x+=rot.x();y+=rot.y();z+=rot.z();}
  map.put(key,new BoneDelta(old==null?null:old.translation(),new Point(x,y,z),old==null?null:old.scale()));
 }
 static float explicitImpact(int action,int duration){
  for(var k:me.copimine.fabric.event.GuardianDirector.Skill.values()){
   if(k.id==action&&k.impact>0&&k.impact<duration)return k.impact;
  }
  float hit=switch(action){
   case 5,13,14,15->30f;
   case 6->45f;
   case 12->duration*.56f;
   case 28->duration>145?96f:duration*.54f;
   case 29->duration>=65&&duration<=145?64f:duration>145?92f:duration*.54f;
   case 30->duration>=120?58f:duration*.45f;
   default->duration*.54f;
  };
  return (hit>1f&&hit<duration)?hit:duration*.54f;
 }
 static GuardianPose guardian(GuardianPose source,int action,float t,int duration,float age,float gait){
  if(source==null||!Float.isFinite(t)||!Float.isFinite(age)||!Float.isFinite(gait))return source;
  var m=new HashMap<>(source.deltas());
  if(action==0||duration<3||t>=duration){
   float rest=1f-.35f*Math.clamp(Math.abs(gait),0f,1f);
   float breath=(float)Math.sin(age*.115f)*rest;
   float settle=(float)Math.sin(age*.115f-.45f)*rest;
   add(m,"body",-.62f*breath,0,0);
   add(m,"head",1.08f*breath,0,.32f*breath);
   add(m,"left_hand",.38f*breath,0,.64f*settle);
   add(m,"right_hand",.38f*breath,0,-.64f*settle);
   add(m,"left_hand_low",-.52f*settle,0,.66f*breath);
   add(m,"right_hand_low",-.52f*settle,0,-.66f*breath);
  }else if(action==16){
   // Smoothly bleed off idle wobble during death instead of driving a mid-death head swing.
   float fade=(1f-curve(t/10f))*.45f;
   if(fade>.001f)add(m,"head",fade*(float)Math.sin(age*.115f),0,0);
  }else{
   float hit=explicitImpact(action,duration);
   float fade=curve(t/5f)*curve((duration-t)/6f);
   float pull=bell(t,.68f*hit,.48f*hit)*fade;
   float snap=bell(t,hit+1f,Math.min(7f,duration*.18f))*fade;
   float settle=bell(t,hit+8f,10f)*fade;
   float delay=bell(t,hit+3f,7f)*fade;
   float thrust=4.8f*pull-3.7f*snap+1.15f*settle;
   float side=(action%2==0?1f:-1f),wind=side*(3.8f*pull-2.9f*delay);
   if(duration>145){
    float strain=fade*(float)Math.sin(t*.088f);
    if(action==28){
     float crest=bell(t,hit,14f)*fade;
     add(m,"body",-1.6f*crest,0,0);
     add(m,"head",2.6f*strain-1.8f*crest,1.4f*strain,0);
     add(m,"left_hand_low",strain*1.8f+1.5f*crest,0,-2.8f*strain);
     add(m,"right_hand_low",strain*1.8f+1.5f*crest,0,2.8f*strain);
    }else if(action==30){
     float heave=(bell(t,58f,14f)+bell(t,123f,14f))*fade;
     add(m,"body",1.8f*heave,.9f*strain,0);
     add(m,"head",2.6f*strain+1.6f*heave,1.5f*strain,0);
     add(m,"left_hand_low",strain*1.9f-1.8f*heave,0,-2.6f*strain);
     add(m,"right_hand_low",strain*1.9f-1.8f*heave,0,2.6f*strain);
    }else{
     add(m,"body",-.7f*strain,0,0);
     add(m,"head",3.1f*strain,1.7f*strain,0);
     add(m,"left_hand_low",strain*2f,0,-2.9f*strain);
     add(m,"right_hand_low",strain*2f,0,2.9f*strain);
    }
   }else{
    // Separate the foot plant, the shoulder lead and the trailing wrist.
    if(action>=1&&action<=15){
     boolean crush=action==10||action==13||action==14;
     float load=(crush?7.2f:3.9f)*pull;
     float recoil=(crush?5.4f:3.2f)*delay;
     String lead=side>0?"left_leg":"right_leg",trail=side>0?"right_leg":"left_leg";
     add(m,lead,-load-recoil,side*recoil,-side*load*.45f);
     add(m,lead+"_low",load*1.42f+recoil,0,0);
     add(m,trail,-load*.62f+recoil*.35f,-side*load,side*load*.42f);
     add(m,trail+"_low",load*.8f,0,0);
     add(m,"head",2.8f*settle,side*(-3.3f*pull+1.8f*delay),0);
     add(m,side>0?"left_hand_low":"right_hand_low",-4.7f*snap+3.1f*settle,0,side*3.2f*delay);
    }
    add(m,"body",2.1f*pull-2.5f*snap+.85f*settle,-wind*.42f,0);
    add(m,"head",-thrust*.60f,-wind*.70f,side*settle);
    add(m,"left_hand",thrust*(side>0?1f:.48f)-.8f*settle,wind*.40f,-2f*pull);
    add(m,"right_hand",thrust*(side<0?1f:.48f)-.8f*settle,-wind*.40f,2f*pull);
    add(m,"left_hand_low",2.9f*pull-3.8f*delay,0,-1.9f*settle);
    add(m,"right_hand_low",2.9f*pull-3.8f*delay,0,1.9f*settle);
   }
  }
  return new GuardianPose(m);
 }
 static void echo(HumanoidModel<?> h,NativeRenderers.EchoState s,float weight,float strike){
  if(s.cast==null){
   float breath=(float)Math.sin(s.ageInTicks*.09f);
   h.body.xRot+=.022f*breath;
   h.head.xRot-=.016f*breath;
   h.rightArm.zRot+=.028f*breath;
   h.leftArm.zRot-=.028f*breath;
   return;
  }
  float side=s.mainArm==HumanoidArm.LEFT?-1f:1f;
  float w=Math.clamp(weight,0,1),release=Math.clamp(strike,0,1);
  float load=w*(1-release),swing=side*(.142f*load-.117f*release);
  switch(s.cast.kind()){
   case 5,6->{h.body.yRot+=swing;h.head.yRot-=.76f*swing;h.body.xRot+=.079f*release;}
   case 7->{
    // Proper bow-draw torso twist & recoil with head countering onto target.
    h.body.yRot-=.30f*side*load-.08f*side*release;
    h.head.yRot+=.27f*side*load-.06f*side*release;
    h.body.xRot-=.04f*load;
    if(s.mainArm==HumanoidArm.LEFT){h.leftArm.xRot-=.12f*load;h.rightArm.xRot-=.05f*load;}
    else{h.rightArm.xRot-=.12f*load;h.leftArm.xRot-=.05f*load;}
   }
   case 8->{
    // Upright braced guard pose without downward eating head-tilt ambiguity.
    h.head.xRot-=.04f*load;
    h.body.xRot-=.045f*load;
    h.body.zRot-=.04f*side*load;
   }
   case 9->{
    // Lateral roll + hip-open stride instead of forward stumble lean.
    h.body.zRot+=.085f*side*load;
    h.head.zRot-=.05f*side*load;
    h.body.xRot-=.03f*load;
    h.leftLeg.zRot-=.06f*load;
    h.rightLeg.zRot+=.06f*load;
   }
   case 10->{h.body.yRot-=swing;h.head.yRot+=.68f*swing;}
   default->{h.head.xRot-=.046f*load;}
  }
  if(s.cast.kind()==8){
   h.leftLeg.xRot+=.06f*load;h.rightLeg.xRot-=.09f*load;
  }else{
   h.leftLeg.xRot+=.076f*side*load;h.rightLeg.xRot-=.076f*side*load;
  }
 }
 static void ram(ModelPart root,SiegeModel.Frame s){
  var neck=root.getChild("neck");var jaw=neck.getChild("head").getChild("mouth");
  var body=root.getChild("body");
  float t=Math.max(0,s.elapsed),g=Math.clamp(s.walkAnimationSpeed,0,1);
  // Single unified stride frequency locked to vanilla Ravager walkAnimationPos.
  float stride=(float)Math.sin(s.walkAnimationPos*.6662f)*g;
  switch(s.motion){
   case 1->{float tense=curve(t/23f);neck.xRot+=.104f*tense;body.zRot+=.035f*tense;jaw.xRot+=.065f*tense;}
   case 2->{float brace=bell(t,8f,8f);body.y+=.67f*brace;neck.xRot+=.091f*brace;jaw.xRot+=.04f*brace;}
   case 3->{
    body.zRot+=.052f*stride;
    body.y+=.36f*Math.abs(stride);
    neck.zRot-=.064f*stride;
    jaw.xRot+=.055f*Math.abs(stride);
   }
   case 4->{float rebound=(float)Math.exp(-.145*t)*(float)Math.sin(.54*t);neck.xRot-=.28f*rebound;body.y+=.95f*rebound;jaw.xRot+=.15f*rebound;}
   default->{neck.zRot+=.038f*stride;body.zRot-=.028f*stride;}
  }
 }
}

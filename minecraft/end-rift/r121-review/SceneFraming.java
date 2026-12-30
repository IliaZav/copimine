package me.copimine.client;
import me.copimine.fabric.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
/** Camera-only framing. Never moves the player, changes FOV/settings or alters arena blocks. */
public final class SceneFraming{
 private SceneFraming(){}
 static ClientLevel cutWorld,winWorld;static Vec3 eye,subject;static long seen,winTick,winExpires;
 static SealVictoryFrame win;static Vec3 direction;static long began;
 static Vec3 boundedLook(Vec3 desired,Vec3 cam,Vec3 anchor){
  var d=anchor.subtract(cam);double dist=d.length();if(dist<.01)return desired;
  var n=d.scale(1/dist);var proj=desired.subtract(cam);double forward=proj.dot(n);
  if(forward<=.01)return anchor;
  var r=proj.scale(dist/forward).subtract(d);double len=r.length();
  // Keep the subject inside the central 18 degree cone in the body shots.
  return anchor.add(r.scale(len<.001?1:Math.min(1,dist*.1584/len)));
 }
 static Vec3 track(Vec3 intended,Vec3 cam,SealSceneFrame f,double age){
  if(f==null||f.mode()!=SealSceneFrame.ACTIVE)return intended;
  var m=Minecraft.getInstance();var body=SealSceneTimeline.body(f,age).add(0,3.2,0);
  // MOV_...084646: an unmistakable upward cut at ~6 s, before the move back to the hands
  // at 16 s. This is the director's real rupture, not a second fake portal at roof center.
  var breach=new Vec3(f.startX(),f.ceilingY()-.6,f.startZ());
  var aim=referenceLook(intended,cam,body,breach,age);
  eye=cam;subject=aim;seen=System.nanoTime();cutWorld=m.level;
  return aim;
 }
 static Vec3 referenceLook(Vec3 original,Vec3 cam,Vec3 body,Vec3 breach,double age){
  double up=SealSceneTimeline.ease((age-37)/10.)*(1-SealSceneTimeline.ease((age-92)/22.));
  return boundedLook(original,cam,body).lerp(breach,up);
 }
 static double opacity(Vec3 center,double rad,Vec3 cam,Vec3 body){
  var axis=body.subtract(cam);double d=axis.length();if(d<.1)return 1;
  var n=axis.scale(1/d);var off=center.subtract(cam);double a=off.dot(n);
  if(a < -rad || a > d+rad)return 1;
  double separation=off.subtract(n.scale(Math.clamp(a,0,d))).length()-rad;
  return Math.clamp((separation-.45)/1.8,0,1);
 }
 static void fragment(SealArenaRevealMesh.Sink s,SealArenaRevealMesh.Fragment p,double tick,int q){
  double alpha=1;
  if(eye!=null&&subject!=null&&cutWorld==Minecraft.getInstance().level&&System.nanoTime()-seen<250_000_000L)
   alpha=opacity(SealArenaRevealMesh.fragmentAt(p,tick),p.half().length(),eye,subject);
  if(alpha<.025)return;if(alpha>=.998){SealArenaRevealMesh.fragment(s,p,tick,q);return;}
  final double fade=alpha;SealArenaRevealMesh.fragment((a,b,c,d,material,color,lit)->s.face(a,b,c,d,material,
    ((int)Math.round((color>>>24)*fade)<<24)|(color&0xffffff),lit),p,tick,q);
 }
 static void reset(){win=null;winWorld=null;direction=null;winExpires=0;}
 static void victory(SealVictoryFrame f){
  var mc=Minecraft.getInstance();if(mc.level==null||f==null||f.mode()!=SealVictoryFrame.ACTIVE){reset();return;}
  if(win==null||winWorld!=mc.level||win.generation()!=f.generation()||win.sceneId()!=f.sceneId()){direction=null;began=System.nanoTime();}
  win=f;winWorld=mc.level;winTick=mc.level.getGameTime();winExpires=System.nanoTime()+3_500_000_000L;
  if(ArenaSpectacle.current!=null&&ArenaSpectacle.current.frame().generation()==f.generation())ArenaSpectacle.current=null;
 }
 static boolean finishing(long generation,int entity){
  return win!=null&&win.generation()==generation&&win.bossId()==entity&&winWorld==Minecraft.getInstance().level
    &&System.nanoTime()<winExpires;
 }
 static ArenaSpectacle.Lease filtered(ArenaSpectacle.Lease lease){return lease!=null&&finishing(lease.frame().generation(),lease.frame().entity())?null:lease;}
 static long lastVictoryView;
 public static boolean tookVictoryView(){return win!=null&&System.nanoTime()-lastVictoryView<200_000_000L;}
 static SealSceneCamera.View victoryView(Vec3 vanilla,float yaw,float pitch,String preference){
  var f=win;var m=Minecraft.getInstance();var now=System.nanoTime();
  if(f==null||m.player==null||m.level==null||winWorld!=m.level||m.gui.screen()!=null||m.gui.overlay()!=null||m.isPaused()||!m.player.isAlive()||m.player.isSpectator()||"OFF".equals(preference)||now>winExpires)return null;
  var p=m.player;var world=m.level;var entity=world.getEntity(f.bossId());if(entity==null||!entity.isAlive())return null;
  double t=f.age()+Math.clamp((double)(world.getGameTime()-winTick),0,45);
  // Existing death clip (brace, fall, impact). Release before the ritual, rewards and gate.
  if(t>177)return null;
  var feet=SealVictoryTimeline.feet(f);var front=SealVictoryTimeline.forward(f);
  // The root rotates about X using rotationDegrees().
  double rot=Math.toRadians(-SealVictoryTimeline.pitch(t));
  var chest=feet.add(0,1+2.55*Math.cos(rot),0).add(front.scale(2.55*Math.sin(rot)));
  if(vanilla.distanceToSqr(feet)>f.radius()*f.radius()*2.5)return null;
  double k=SealSceneTimeline.ease(Math.min(t/16.,(now-began)/650_000_000.))*SealSceneTimeline.ease((176-t)/26.);
  if(k<.005)return null;boolean small="REDUCED".equals(preference);
  if(direction==null){var delta=vanilla.subtract(feet).multiply(1,0,1);direction=delta.lengthSqr()>1?delta.normalize():new Vec3(Math.cos(f.yaw()*Math.PI/180),0,Math.sin(f.yaw()*Math.PI/180));}
  var proposed=feet.add(direction.scale(12)).add(0,4.6,0);
  // Respect real collision, loaded geometry and a user's reduced-camera preference.
  var safe=small?vanilla:SealSceneCamera.shorten(world,p,vanilla,vanilla.lerp(proposed,k));
  if(safe==null||!SealSceneCamera.open(world,p,safe)||!SealSceneCamera.visible(world,p,safe,chest))safe=vanilla;
  if(!SealSceneCamera.visible(world,p,safe,chest))return null;
  var aim=SealSceneCameraPath.look(safe,chest,yaw);if(small)k*=.40;
  lastVictoryView=now;return new SealSceneCamera.View(safe,SealSceneCameraPath.lerpYaw(yaw,aim.yaw(),k),(float)(pitch+(aim.pitch()-pitch)*k));
 }
}

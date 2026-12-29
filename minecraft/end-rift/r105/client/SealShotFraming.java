package me.copimine.client;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.SealSceneTimeline;
import net.minecraft.world.phys.Vec3;
/** Retain native collision/shortening, accessibility and all easing. During grip and growth,
 * use the actor as a compositional anchor, not an empty part of the ceiling. */
final class SealShotFraming {
 private SealShotFraming(){}
 static double blend(double age) {
    return smooth((age-101.)/47.)*(1.-smooth((age-348.)/75.));
 }
 static double trackedAge(int newestPacket,double localAge){
    double n=Math.clamp(newestPacket,0,572); return Math.clamp(Double.isFinite(localAge)?localAge:n,Math.max(0.,n-1.),Math.min(572.,n+3.));
 }
 /** Used only in the clock's already-live path. Preserve normal high-FPS interpolation;
  * if a whole interval was not rendered, advance from the latest received host frame,
  * not one small 2.4-tick cap per frame indefinitely. The original presentationAge
  * checkpoint clamp runs afterwards. Stale, compact, short and unlocked views keep their old path. */
 static double clockCandidate(SealSceneFrame f,double original,double extrapolated){
    if(f==null||!f.locked()||f.compact()||f.radius()<23||!Double.isFinite(original+extrapolated))return original;
    double target=trackedAge(f.age(),extrapolated);
    return target-original>4 ? Math.max(original,target-1.) : original;
 }
 private static double smooth(double t){t=Math.clamp(t,0.,1.);return t*t*(3.-2.*t);}
 static SealSceneCameraPath.Shot compose(SealSceneFrame f,double age,SealSceneCameraPath.Shot prior){
    if(f==null||prior==null||f.compact()||!f.locked()||f.radius()<23)return prior;
    // Do not let a low-FPS render-clock drift tens of game ticks behind the actual upward pull.
    // Pictures interpolate locally, but the actor's current, received server beat remains the authority.
    double focalAge=trackedAge(f.age(),age);
    double k=blend(focalAge);
    // Reveal the outer deck as the eight sections part. Settle on the landing before input unlock.
    double reveal=smooth((focalAge-245)/150)*(1-smooth((focalAge-446)/92));
    double landing=smooth((focalAge-446)/74)*(1-smooth((focalAge-538)/34));
    if(k+reveal+landing<=0)return prior;
    var focal=SealSceneTimeline.body(f,focalAge).add(0,2.1,0);
    // Keep a little headroom for the rupture but do not sacrifice the actual silhouette.
    var gaze=prior.look().lerp(focal.add(0,.35,0),k*.985);
    // Small genuine dolly along the existing sight line; never move through a wall (afterVanilla still validates).
    var closer=prior.eye().lerp(focal,k*.16);
    var arm=closer.subtract(focal);
    var sweep=arm.yRot((float)(.31*reveal)).scale(1+.22*reveal);
    var eye=focal.add(sweep).add(0,2.8*reveal,0);
    eye=eye.lerp(focal,.085*landing);
    gaze=gaze.lerp(focal.add(0,1.3,0),reveal*.45).lerp(focal,landing*.72);
    return new SealSceneCameraPath.Shot(eye,gaze);
 }
}

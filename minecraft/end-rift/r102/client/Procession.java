package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.SealSceneTimeline;

/** The IV director supplies the clock. The original resolver owns collisions, input and cancellation. */
final class Procession {
    static double blend(double t,double drawing,boolean reduced){
        double enter=AstralVault.ease(Math.min(t/29,drawing/22));
        double end=AstralVault.ease((SealSceneTimeline.TICKS-t)/30);
        return enter*end*(reduced?.40:1);
    }
    static SealSceneCameraPath.Shot sample(SealSceneFrame f,double age,double sector){
        var old=SealSceneCameraPath.sample(f,age,sector);
        if(f.compact()||!f.locked()||f.radius()<23)return old;
        double t=Math.clamp(age,0.,572.);
        var body=SealSceneTimeline.body(f,t);
        double h=f.ceilingY()-f.arenaY();
        if(h<12||!Double.isFinite(h))return old;
        double grab=AstralVault.ease((t-24)/102),lift=AstralVault.ease((t-126)/100);
        double reveal=AstralVault.ease((t-240)/118),fall=AstralVault.ease((t-430)/110);
        double land=AstralVault.ease((t-532)/12)*(1-AstralVault.ease((t-544)/16));
        double pan=AstralVault.ease((t-145)/155)*(1-AstralVault.ease((t-323)/129));
        double dive=AstralVault.ease((t-389)/101)*(1-AstralVault.ease((t-511)/53));
        double arc=sector+.34*grab+.64*lift+.55*reveal-.31*fall+.29*pan;
        double spread=Math.min(41,f.radius()*.74);
        double distance=Math.min(13,spread)-3*grab+4.4*lift+(spread-14.4)*reveal-8*fall;
        var center=new Vec3(f.arenaX(),f.arenaY(),f.arenaZ());
        Vec3 orbit=body.lerp(center,.26+.36*reveal);
        double y=Math.clamp(body.y+3.1+3.6*grab-5.3*lift+8.6*reveal-6*fall-.32*land+3.1*pan-3.8*dive,
                           f.arenaY()+2.1,f.ceilingY()-3);
        var eye=new Vec3(orbit.x+Math.cos(arc)*distance,y,orbit.z+Math.sin(arc)*distance);
        double safe=Math.min(f.radius()*.84,42.);
        var offset=eye.subtract(center).multiply(1,0,1);
        if(offset.length()>safe)eye=center.add(offset.normalize().scale(safe)).add(0,y-center.y,0);
        // Briefly frame the opening before the lift. The body remains the visual anchor during descent.
        double rupture=AstralVault.ease((t-16)/46)*(1-AstralVault.ease((t-66)/50));
        var target=body.add(0,Math.min(3.2+1.6*lift,f.ceilingY()-body.y-1),0)
            .lerp(center.add(0,h*.86,0),.32*rupture)
            .lerp(center.subtract(AstralVault.spoke(arc).scale(f.radius()*.48)).add(0,h*.48,0),.26*pan);
        double mix=.78*AstralVault.ease(t/44)*(1-AstralVault.ease((t-538)/34));
        return new SealSceneCameraPath.Shot(old.eye().lerp(eye,mix),old.look().lerp(target,mix));
    }
}

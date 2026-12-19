package me.copimine.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import me.copimine.client.WaveSevenTrialMesh.Face;
import me.copimine.client.WaveSevenTrialMesh.P;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.fabric.WaveSevenCastFrame.Cast;
import me.copimine.fabric.WaveSevenCastFrame.Trace;

public final class WarningMeshContract {
    public static void main(String[] args) {
        var front = cast(WaveSevenCastFrame.WARDEN_FRONT,WaveSevenCastFrame.WINDUP,List.of(lane(-1,4),lane(0,10),lane(2,7)));
        var ring = cast(WaveSevenCastFrame.MAGE_RING,WaveSevenCastFrame.WINDUP,List.of(tooth(3),tooth(6)));
        var crown = cast(WaveSevenCastFrame.MAGE_CROWN,WaveSevenCastFrame.WINDUP,List.of(tooth(8)));
        var active = frame(WaveSevenCastFrame.ACTIVE,List.of(front,ring,crown));
        var initial = List.of();
        var camera = new P(5,66,0);
        var result = WaveSevenTrialLegibility0149.decorate(initial,active,0,true,camera);
        check(result.size()==13,"expected distinct strip borders and mage stamps, got "+result.size());
        for (Object face : result) {
            var f = (Face)face;
            check(f.finite() && f.normal().len2()>.8 && f.normal().y()>0,"degenerate or downward warning face");
            if (f.tile()==1) {
                for (P v : List.of(f.a(),f.b(),f.c(),f.d())) {
                    double center = v.z()<-.5 ? -1 : v.z()<1 ? 0 : 2;
                    check(Math.abs(v.z()-center)<=.4524 && v.x()>=0 && v.x()<=(center==-1?4:center==0?10:7),"warning geometry crosses a signed lane");
                }
            }
        }
        check(result.stream().map(Face.class::cast).filter(f->f.tile()==7).count()==2,"ring stamps not two");
        check(result.stream().map(Face.class::cast).filter(f->f.tile()==12).count()==2,"crown wedge not distinct");
        var inactive = frame(WaveSevenCastFrame.CLEAR,List.of());
        check(WaveSevenTrialLegibility0149.decorate(initial,inactive,0,true,camera)==initial,"cleared frame painted cues");
        check(WaveSevenTrialLegibility0149.decorate(initial,active,39,true,camera)==initial,"expired frame painted cues");
        check(WaveSevenTrialLegibility0149.decorate(initial,active,0,true,new P(99,66,0))==initial,"distant frame painted cues");
        var liveMage = cast(WaveSevenCastFrame.MAGE_CROWN,WaveSevenCastFrame.LIVE,List.of(tooth(8)));
        check(WaveSevenTrialLegibility0149.decorate(initial,frame(WaveSevenCastFrame.ACTIVE,List.of(liveMage)),0,true,camera)==initial,"fake fangs over actual mobs");
        var full = Collections.nCopies(949, (Face)result.getFirst());
        check(WaveSevenTrialLegibility0149.decorate(full,active,0,true,camera).size()==950,"low mode face budget violated");
        var busy = Collections.nCopies(1599, (Face)result.getFirst());
        check(WaveSevenTrialLegibility0149.decorate(busy,active,0,false,camera).size()==1600,"high mode face budget violated");
        var moved = new ArrayList<Trace>();
        for (Trace t:front.traces()) moved.add(new Trace(t.x()+1e6,t.y(),t.z()-1e6,t.tx()+1e6,t.ty(),t.tz()-1e6,t.halfWidth(),t.height()));
        check(WaveSevenTrialLegibility0149.decorate(initial,frame(WaveSevenCastFrame.ACTIVE,List.of(cast(front.kind(),front.phase(),moved))),
                0,true,new P(camera.x()+1e6,camera.y(),camera.z()-1e6)).size()==9,"mesh changes on distant world coordinates");
        System.out.println("W7_WARNING_MESH PASS exact signed edges + separate Ring/Crown, stale/distant/mode/950/1600/translation");
    }
    private static Trace lane(double side,double len) { return new Trace(0,64,side,len,64,side,.4523f,.14f); }
    private static Trace tooth(double x) { return new Trace(x,64,5,x,64,5,.45f,.82f); }
    private static Cast cast(byte kind,byte phase,List<Trace> traces) { return new Cast(kind,9,kind,phase,4,30,traces); }
    private static WaveSevenCastFrame frame(byte mode,List<Cast> casts) { return new WaveSevenCastFrame(1,1,1,(byte)3,mode,"minecraft:overworld",casts,List.of()); }
    private static void check(boolean passed,String reason) { if (!passed) throw new AssertionError(reason); }
}

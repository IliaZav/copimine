package me.copimine.client;

import me.copimine.fabric.SealVictoryFrame;
import me.copimine.fabric.SealVictoryTimeline;
import me.copimine.fabric.SealSceneFractureFrame;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;

public final class SealVictoryTest {
    private static final long START = 42_000_123L;
    private static void require(boolean passed,String what){if(!passed)throw new AssertionError(what);}
    private static SealVictoryFrame frame(boolean compact){
        return new SealVictoryFrame(12,5,2200,0,SealVictoryFrame.ACTIVE,39189804,14,9,65,-13,30,3,-7,84,26,compact);
    }
    public static void main(String[] args){
        continuity();
        fractureCoverage();
        fragmentSweep();
        fragmentMotion();
        var f=frame(false);
        require(SealVictoryTimeline.cue(91.99)==SealVictoryTimeline.Cue.FALL,"premature contact");
        require(SealVictoryTimeline.cue(92)==SealVictoryTimeline.Cue.IMPACT,"impact tick");
        require(SealVictoryTimeline.cue(329.99)==SealVictoryTimeline.Cue.CLOSE&&
                SealVictoryTimeline.cue(330)==SealVictoryTimeline.Cue.QUIET&&
                SealVictoryTimeline.cue(400)==SealVictoryTimeline.Cue.COMPLETE,"quiet before the official completion");
        require(SealVictoryTimeline.floorDecor(175)==1&&SealVictoryTimeline.floorDecor(310)==0,"receding decor");
        require(SealVictoryTimeline.aperture(240)==1&&SealVictoryTimeline.aperture(330)==0,"closing wounds, no orphaned roof");
        require(SealVictoryRenderer.accepts(f,0,0,0,false)&&!SealVictoryRenderer.accepts(f,5,12,2200,true),"receipt cannot reopen");
        require(!SealVictoryRenderer.accepts(f.current(2199,20,SealVictoryFrame.ACTIVE),5,12,2200,false),"late packets");
        require(SealVictoryRenderer.accepts(f.current(2201,400,SealVictoryFrame.CLEAR),5,12,2200,false),"explicit end");
        var geo=ChameleonGuardianGeometry.load();
        double maximum=0;int samples=0;double minContact=100;
        for(double age=0;age<400;age+=2){
            var p=SealVictoryRenderer.body(f,age,65);
            var baseline=GuardianMotion.stance(3,(float)age);
            var hip=GuardianMotion.HIP_SEAM;
            var a=geo.transformBodyAttachment(hip,baseline.deltaFor("body"));
            var b=geo.transformBodyAttachment(hip,p.pose().deltaFor("body"));
            double gap=new Vec3(a.x(),a.y(),a.z()).distanceTo(new Vec3(b.x(),b.y(),b.z()));
            maximum=Math.max(maximum,gap);
            require(gap<.00006,"hip seam factor: "+gap+" at "+age);
            var restFeet=geo.faces(baseline).stream().filter(x->x.boneName().startsWith("group")).toList();
            var posed=geo.faces(p.pose()).stream().filter(x->x.boneName().startsWith("group")).toList();
            require(restFeet.equals(posed),"legacy lower limbs translated");
            if(age>=92&&age<117){
                double rad=Math.toRadians(p.pitch());
                double minY=Double.POSITIVE_INFINITY;
                for(var face:geo.faces(p.pose(),-3))for(var v:face.vertices()){
                    double modelY=1.501-EndRiftBossWorldScalePolicy.modelOriginCorrectionY()-v.y()/16d;
                    minY=Math.min(minY,p.feet().y+modelY*Math.cos(rad)-v.z()/16d*Math.sin(rad));
                }
                minContact=Math.min(minContact,minY);
                require(minY>=64.984&&minY<=65.085,"model contact at actual floor: "+minY);
            }
            samples++;
        }
        int total=0,max=0;
        for(boolean compact:new boolean[]{false,true})for(int detail=0;detail<=2;detail++)
            for(int age:new int[]{0,91,92,102,120,150,159,165,190,239,254,283,310,329,330,399,400}){
                long[] faces={0};
                SealVictoryMesh.render((a,b,c,d,tile,tint,lit)->{
                    for(var p:new Vec3[]{a,b,c,d})require(Double.isFinite(p.x+p.y+p.z),"finite vertex");
                    require(tile>=0&&tile<8,"valid source atlas tile");
                    if(age>=92&&age<160)for(var p:new Vec3[]{a,b,c,d})require(p.y>=64.98,"projected plates stay above actual floor: "+p);
                    faces[0]++;
                },frame(compact),age,(x,z)->65,detail);
                if(age<92||age>=330)require(faces[0]==0,"no debris/scene litter outside cues");
                if(age==102||age==190||age==254)require(faces[0]>15,"readable real geometry at "+age);
                total+=faces[0];max=Math.max(max,(int)faces[0]);
            }
        long[] invalid={0};
        SealVictoryMesh.render((a,b,c,d,tile,tint,lit)->invalid[0]++,f,106,(x,z)->Double.NaN,2);
        require(invalid[0]==0,"no impact geometry over unloaded/void ground");
        var finalSeal=SealVictoryTimeline.imprint(f,291);
        require(finalSeal.distanceTo(new Vec3(f.fractureX(),f.ceilingY()-.52,f.fractureZ()))<1e-8,"seal returns to the real roof");
        require(max<250,"bounded unobstructed face budget");
        System.out.printf(java.util.Locale.ROOT,"SEAL_VICTORY_PASS %d connected poses, waist drift %.9f px, contact %.5f, %d mesh faces (peak %d); floor/no-void, roof and 70-tick quiet%n",
                samples,maximum,minContact,total,max);
    }
    private static void fragmentMotion() {
        Vec3 start = new Vec3(20.5, 85.5, 20.5);
        // An event-owned lintel leaves a real lip below it. A fragment cannot first
        // travel up into the original sealed ceiling when released under this lip.
        Vec3 end = new Vec3(23.5, 84.4, 20.5);
        var f = SealArenaRevealMesh.fragment(start, new Vec3(16, 85, 16), end, 2, 131L, true);
        Vec3 previous = start;
        for (double t = .25; t <= 34; t += .25) {
            Vec3 now = SealArenaRevealMesh.fragmentAt(f, t);
            if (now.y > previous.y + 1e-8 || now.y < end.y - 1e-8) {
                throw new AssertionError("Fragment left its downward corridor at age " + t
                        + ": " + previous.y + " -> " + now.y);
            }
            previous = now;
        }
        if (previous.distanceToSqr(end) > 1e-12) throw new AssertionError("Fragment did not settle");
        System.out.println("SEAL_FRAGMENT_DOWNWARD_PASS");
    }
    private static void fragmentSweep() {
        Vec3 start = new Vec3(20.5, 85.5, 20.5);
        Vec3 end = new Vec3(26.5, 72.6, 20.7);
        var f = SealArenaRevealMesh.fragment(start, new Vec3(16, 65, 16), end, new Vec3(.5,1.5,.5), 1, 773L, true);
        int[] queries = {0};
        if (!SealArenaRevealMesh.clearFlight(f, box -> { queries[0]++; return true; }))
            throw new AssertionError("dry open path rejected");
        if (queries[0] < 2 || queries[0] > 45)
            throw new AssertionError("unexpected path validation budget: "+queries[0]);
        var glassPane = new AABB(23.125, 70, 19.5, 23.139, 86.9, 21.5);
        if (SealArenaRevealMesh.clearFlight(f, box -> !box.intersects(glassPane)))
            throw new AssertionError("plate passed through narrow geometry between probe samples");
        var oneBlockAboveCenter = new AABB(22.5, 85.1, 20.0, 22.52, 86.8, 21.0);
        if (SealArenaRevealMesh.clearFlight(f, box -> !box.intersects(oneBlockAboveCenter)))
            throw new AssertionError("plate used point collision instead of actual dimensions");
        double above = SealArenaRevealMesh.restClearance(f);
        if (!(above > .35 && above < 2))
            throw new AssertionError("bad contact clearance: "+above);
        var set = SealArenaRevealMesh.fragment(start, new Vec3(16,65,16),
                new Vec3(end.x,72+above,end.z), new Vec3(.5,1.5,.5), 1,773L, true);
        var floor = new AABB(18,70,17,29,72,23);
        if (!SealArenaRevealMesh.clearFlight(set, box -> !box.intersects(floor)))
            throw new AssertionError("real resting masonry should settle above the floor");
        System.out.printf(java.util.Locale.ROOT,"SEAL_FRAGMENT_SWEEP_PASS %d probes, clearance %.3f b%n",queries[0],above);
    }
    private static void fractureCoverage() {
        var anchors = new ArrayList<SealSceneFractureFrame.Anchor>();
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            anchors.add(new SealSceneFractureFrame.Anchor(
                    (int)Math.round(20*Math.cos(a)), 74, (int)Math.round(20*Math.sin(a)), 1));
        }
        var actual = SealArenaRevealRenderer.representatives(anchors, new Vec3(.5, 65, .5));
        if (actual.size() != 8 || !anchors.containsAll(actual))
            throw new AssertionError("bounded coverage must select only real block anchors");
        double[] a = actual.stream().mapToDouble(p -> Math.atan2(p.z(), p.x())).sorted().toArray();
        for (int i = 0; i < a.length; i++) {
            double gap = ((i+1 == a.length) ? a[0]+2*Math.PI : a[i+1]) - a[i];
            if (gap > Math.PI/3)
                throw new AssertionError("Rift ignored a large occupied sector: "+gap+"; "+java.util.Arrays.toString(a));
        }
        System.out.println("SEAL_FRACTURE_ALL_SECTORS_PASS");
    }
    private static void continuity() {
        double clock=SealVictoryRenderer.localClock(START,.25f);
        require(clock-START==.25,"long-lived level lost quarter-tick precision");
        require(SealVictoryRenderer.localClock(START+1,.25f)-clock==1,
                "long-lived level lost whole tick precision");
        require(SealVictoryRenderer.predict(90,START,START+9.75)<92,
                "lagging presentation predicted the impact before its server cue");
        require(SealVictoryRenderer.predict(300,START,START+60)==310,
                "missing receipts allowed unbounded scene prediction");
        require(SealVictoryRenderer.predict(330,START,START+4.25)>=330,
                "quiet cut transition reversed");
        var f=new SealVictoryFrame(12,5,START,0,SealVictoryFrame.ACTIVE,39189804,14,9,65,-13,30,3,-7,84,26,false);
        var open=SealVictoryMesh.closureAperture(240);
        var half=SealVictoryMesh.closureAperture(274);
        var sealed=SealVictoryMesh.closureAperture(330);
        require(open.along()==1&&open.across()==1&&open.depth()==1,"closure started before the close cue");
        require(half.across()<half.along()*.8&&half.across()>0,"long seam didn't stitch from its edges");
        require(sealed.along()==0&&sealed.across()==0&&sealed.depth()==0,"roof failed to disappear by the quiet section");
        double lastScale=1;
        for(int age=240;age<331;age++){
            double scale=SealVictoryMesh.closureAperture(age).across();
            require(scale<=lastScale,"neck opened again while closing");
            lastScale=scale;
        }
        var joined=SealVictoryTimeline.imprint(f,291);
        require(joined.distanceTo(new Vec3(f.fractureX(),f.ceilingY()-.52,f.fractureZ()))<1e-8,"imprint doesn't reach its roof");
        System.out.println("SEAL_VICTORY_CONTINUITY_PASS");
    }
}

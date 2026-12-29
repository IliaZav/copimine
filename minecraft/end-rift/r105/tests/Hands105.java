package me.copimine.client;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.SealSpellShape;
import me.copimine.fabric.SealTentacleStrikePose.Joint;

/** Dedicated JVM, no Minecraft instance or renderer. */
public final class Hands105 {
    static void check(boolean b,String issue){if(!b)throw new AssertionError(issue);}
    public static void main(String[] args) {
        for(int size:new int[]{0,50,70})for(int idx=-1;idx<size+154;idx++){
            int got=me.copimine.fabric.event.ObserverScope.baseIndex(idx,Collections.nCopies(size,0));
            check(got==(idx<size?idx:-1),"legacy observer index");
        }
        int high=0;
        for(int i=0;i<560;i++){
            double tick=i*.25;
            int[] budget={0};
            SealSceneMesh.Sink collect=(a,b,c,d,mat,tint,glow)->{
                for(var pt:List.of(a,b,c,d))check(pt.lengthSqr()<10000,"invalid fracture vertex");
                budget[0]++;
            };
            if(tick<118)AbyssalSpecialRenderer.splitSky(collect,Vec3.ZERO,58,tick);
            high=Math.max(high,budget[0]);
            if(tick==45||tick==85)check(budget[0]>250,"missing spatial cross");
            budget[0]=0;
            AbyssalSpecialRenderer.gravityWell(collect,Vec3.ZERO,58,tick);
            high=Math.max(high,budget[0]);
            if(tick==55||tick==110)check(budget[0]>250,"missing gravity well");
        }
        check(high<6000,"unbounded fracture mesh");
        System.out.println("SPATIAL_PASS samples=560 maxExtraQuads="+high);
        double axis=-2.83;
        int maximum=0;
        for(int tick=0;tick<192;tick++){
            var rails=ArtistWave.rails(Vec3.ZERO,58,axis,tick);
            int age=tick>=64&&tick<128?127-tick:tick%64;
            var hit=SealSpellShape.ringBand(58,age);
            int count=2*ArtistWave.perArc((hit.inner()+hit.outer())*.5);
            check(rails.size()==count,"arc density");
            maximum=Math.max(count,maximum);
            for(var rail:rails){
                var root=rail.root();
                double radius=root.length();
                check(radius<=hit.outer()&&radius>=hit.inner(),"root outside hit band");
                check(!SealSpellShape.safeLane(Math.atan2(root.z,root.x),axis),"blocked safe lane");
                check(rail.end().y>=14,"lost vertical scale");
            }
        }
        check(maximum>=250&&ArtistWave.rails(Vec3.ZERO,58,axis,192).isEmpty(),"outer ring / expiry");
        for(int slot=0;slot<4;slot++){
            var chain=new ArrayList<Joint>();
            for(int i=0;i<32;i++)chain.add(new Joint(slot,4+i*.1,i*.2,.2));
            Vec3 target=new Vec3(12*Math.cos(slot),2,12*Math.sin(slot));
            for(int tick=0;tick<=40;tick++){
                var idle=LivingGrip.rest(chain,slot,tick);
                var hold=LivingGrip.reach(idle,slot,target,tick/20.,tick,tick>=20);
                check(hold.getFirst().equals(chain.getFirst()),"socket slipped");
                if(tick>=20)check(LivingGrip.point(hold.getLast()).distanceTo(target)<1e-6,"missed player");
                for(var j:hold)check(j.radius()==.2&&Double.isFinite(LivingGrip.point(j).length()),"bad rail");
            }
            for(int cast=8;cast<=11;cast++){
                var m=LivingGrip.meleeStrike(chain,slot,cast,0.45,0.7,40);
                check(m.getFirst().equals(chain.getFirst())&&m.size()==chain.size(),"melee socket");
                for(var j:m)check(Double.isFinite(LivingGrip.point(j).length()),"melee NaN");
            }
            for(int fam:new int[]{2,3,4,7,8}){
                var s=LivingGrip.spellStance(chain,slot,fam,0.5,40);
                check(s.getFirst().equals(chain.getFirst())&&s.size()==chain.size(),"spell socket "+fam);
                for(var j:s)check(Double.isFinite(LivingGrip.point(j).length()),"spell NaN "+fam);
            }
            var cin=new me.copimine.fabric.event.ArenaFrame(1,100,"minecraft:overworld",2,3,16,320,572,310,0,0,Vec3.ZERO,58,List.of(),-1,0);
            var tear=LivingGrip.cinematicTear(chain,slot,cin,310+slot*16,320);
            check(tear.getFirst().equals(chain.getFirst())&&tear.size()==chain.size(),"cinematic socket");
            for(var j:tear)check(Double.isFinite(LivingGrip.point(j).length()),"cinematic NaN");
            var idleSample=LivingGrip.rest(chain,slot,20);
            var holdSample=LivingGrip.reach(idleSample,slot,target,1.0,20,true);
            var mid=LivingGrip.smoothStep(idleSample,holdSample,0.5);
            check(mid.getFirst().equals(holdSample.getFirst())&&mid.size()==holdSample.size(),"smoothStep socket");
            for(int i=1;i<mid.size();i++){
                Vec3 p=LivingGrip.point(idleSample.get(i)).subtract(LivingGrip.point(idleSample.getFirst()));
                Vec3 t=LivingGrip.point(holdSample.get(i)).subtract(LivingGrip.point(holdSample.getFirst()));
                Vec3 m=LivingGrip.point(mid.get(i)).subtract(LivingGrip.point(holdSample.getFirst()));
                check(Double.isFinite(m.length())&&m.distanceTo(p.lerp(t,0.5))<1e-6,"smoothStep lerp "+i);
            }
        }
        // Verify tactical group AI ordering (no SWEEP360/BEAM, always 4 legal families)
        var allFams=List.of(me.copimine.fabric.event.LastSealController.Family.values());
        var clump=me.copimine.fabric.event.RaidHands.orderForMetrics(allFams,0,4,1,0,4,null);
        check(clump.size()==4&&clump.getFirst()==me.copimine.fabric.event.LastSealController.Family.ERUPTION,"clump picks ERUPTION");
        check(!clump.contains(me.copimine.fabric.event.LastSealController.Family.SWEEP360)&&!clump.contains(me.copimine.fabric.event.LastSealController.Family.BEAM),"no banned families");
        var clumpRepeat=me.copimine.fabric.event.RaidHands.orderForMetrics(allFams,0,4,1,0,4,me.copimine.fabric.event.LastSealController.Family.ERUPTION);
        check(clumpRepeat.getFirst()!=me.copimine.fabric.event.LastSealController.Family.ERUPTION,"avoid repeat");
        var kiters=me.copimine.fabric.event.RaidHands.orderForMetrics(allFams,0,0,1,4,1,null);
        check(kiters.size()==4&&kiters.getFirst()==me.copimine.fabric.event.LastSealController.Family.RING_WAVES,"kiters pick RING_WAVES");
        var balanced=me.copimine.fabric.event.RaidHands.orderForMetrics(allFams,2,1,2,1,1,null);
        check(balanced.size()==4&&!balanced.contains(me.copimine.fabric.event.LastSealController.Family.SWEEP360)&&!balanced.contains(me.copimine.fabric.event.LastSealController.Family.BEAM),"balanced 4 legal");
        // Verify Phase IV AbyssalSpecials geometry & pure CPU rail generators
        check(me.copimine.fabric.event.AbyssalSpecials.inCrossRay(new Vec3(20,0,0),58,0),"cross cardinal hit");
        check(!me.copimine.fabric.event.AbyssalSpecials.inCrossRay(new Vec3(1,0,0),58,0),"cross center safe");
        check(!me.copimine.fabric.event.AbyssalSpecials.inCrossRay(new Vec3(20,0,10),58,0),"cross diagonal safe wave1");
        check(me.copimine.fabric.event.AbyssalSpecials.inCrossRay(new Vec3(20,0,20),58,Math.PI/4),"cross diagonal hit wave2");
        check(!me.copimine.fabric.event.AbyssalSpecials.inCrossRay(new Vec3(20,0,0),58,Math.PI/4),"cross cardinal safe wave2");
        check(me.copimine.fabric.event.AbyssalSpecials.inOuterRing(new Vec3(40,0,0),58),"implosion outer hit");
        check(!me.copimine.fabric.event.AbyssalSpecials.inOuterRing(new Vec3(15,0,0),58),"implosion outer inner-safe");
        check(me.copimine.fabric.event.AbyssalSpecials.inInnerCore(new Vec3(15,0,0)),"implosion inner hit");
        check(!me.copimine.fabric.event.AbyssalSpecials.inInnerCore(new Vec3(40,0,0)),"implosion inner outer-safe");
        check(!AbyssalSpecialRenderer.crossRails(Vec3.ZERO,58,50).isEmpty(),"cross rails active");
        check(AbyssalSpecialRenderer.crossRails(Vec3.ZERO,58,me.copimine.fabric.event.AbyssalSpecials.CROSS_END).isEmpty(),"cross rails expired");
        check(!AbyssalSpecialRenderer.implosionRails(Vec3.ZERO,58,60).isEmpty(),"imp outer rails");
        check(!AbyssalSpecialRenderer.implosionRails(Vec3.ZERO,58,115).isEmpty(),"imp inner rails");
        check(AbyssalSpecialRenderer.implosionRails(Vec3.ZERO,58,me.copimine.fabric.event.AbyssalSpecials.IMP_END).isEmpty(),"imp rails expired");
        var crossFrame=new me.copimine.fabric.event.ArenaFrame(1,100,"minecraft:overworld",2,3,0,0,0,0,7,200,Vec3.ZERO,58,List.of(),-1,0);
        var impFrame=new me.copimine.fabric.event.ArenaFrame(1,100,"minecraft:overworld",2,3,0,0,0,0,8,400,Vec3.ZERO,58,List.of(),-1,0);
        check(AbyssalSpecialRenderer.active(crossFrame)&&AbyssalSpecialRenderer.active(impFrame),"special frames active");
        System.out.println("HANDS105 PASS slots=4 ticks=192 outer="+maximum+" specials=2 clientLaunched=false");
    }
}

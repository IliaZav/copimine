package me.copimine.client;
import java.util.*;
import me.copimine.fabric.SealBodySweepFrame;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import me.copimine.fabric.event.AbyssalSpecials;
import me.copimine.fabric.event.GuardianDirector;
import me.copimine.fabric.finalrift.GuardPose;
import net.minecraft.world.phys.Vec3;

/** Tests existing client pose math against exact production server ticks. No raster/visual claim. */
public final class PhaseFourCueContract {
    static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
    static boolean eq(double a,double b){return Math.abs(a-b)<1e-7;}
    static double distance(Joint a,Joint b){return LivingGrip.point(a).distanceTo(LivingGrip.point(b));}
    public static void main(String[] args) {
        double[] hits={AbyssalSpecials.CROSS_WARN1,AbyssalSpecials.CROSS_WARN2,AbyssalSpecials.IMP_INNER_WARN,
            AbyssalSpecials.STORM_W1_STRIKE,AbyssalSpecials.STORM_W2_STRIKE,AbyssalSpecials.STORM_W3_STRIKE};
        ok(eq(PhaseFourCueClock.crossTwist(64),0)&&eq(PhaseFourCueClock.crossTwist(hits[1]),1),"cross twist timing");
        ok(eq(PhaseFourCueClock.crossRecoil(hits[0]),1)&&eq(PhaseFourCueClock.crossRecoil(hits[1]),-1),"cross actual recoil ticks");
        ok(eq(PhaseFourCueClock.implosionPull(hits[2]-5),1)&&eq(PhaseFourCueClock.implosionBlast(hits[2]-5),0)&&eq(PhaseFourCueClock.implosionBlast(hits[2]),1),"implosion contact timing");
        ok(eq(PhaseFourCueClock.stormRecoil(hits[3]),1)&&eq(PhaseFourCueClock.stormRecoil(hits[4]),-1)&&eq(PhaseFourCueClock.stormRecoil(hits[5]),1),"storm actual recoil ticks");
        int melee=0;
        for(var skill:GuardianDirector.Skill.values())if(skill.physical()){
            ok(eq(PhaseFourCueClock.meleeProgress(skill.impact,skill.ticks,skill.impact),.60),"melee impact "+skill);
            ok(eq(PhaseFourCueClock.meleeProgress(0,skill.ticks,skill.impact),0)&&eq(PhaseFourCueClock.meleeProgress(skill.ticks,skill.ticks,skill.impact),1),"melee endpoints "+skill);
            melee++;
        }
        ok(melee==4,"physical count="+melee);
        int[][] clocks={{5,18,40,22},{7,45,53,20},{8,55,65,20},{9,44,100,14}};int frames=0,railFrames=0;
        double maxJointStep=0,maxRailStep=0;
        for(int[] c:clocks){int fam=c[0],total=c[1]+c[2]+c[3];float[] prev=null;
            for(int step=0;step<=total*4;step++){
                double age=step*.25;float[] pose=PhaseFourMotion.specialBodyAngles(fam,age,c[1],c[2],c[3],false,(float)age);
                for(int j=0;j<pose.length;j++){
                    ok(Float.isFinite(pose[j])&&Math.abs(pose[j])<180,"body finite rotation");
                    if(prev!=null)maxJointStep=Math.max(maxJointStep,Math.abs(pose[j]-prev[j]));
                }
                if(age==0||age==total)for(float x:pose)ok(eq(x,0),"body endpoints");
                prev=pose;frames++;
            }
            if(fam==5)continue;
            for(int slot=0;slot<4;slot++){
                var rail=new ArrayList<Joint>();for(int i=0;i<32;i++)rail.add(new Joint(slot,4+i*.1,i*.2,.2));
                List<Joint> last=null;
                for(int step=0;step<=total*4;step++){
                    double age=step*.25;var out=LivingGrip.spellStance(rail,slot,fam,age,total,age);
                    ok(out.getFirst().equals(rail.getFirst())&&out.size()==rail.size(),"pinned original socket");
                    if(age==0||age==total)ok(out.equals(rail),"rail endpoints");
                    for(int j=0;j<out.size();j++){
                        ok(Double.isFinite(LivingGrip.point(out.get(j)).lengthSqr()),"rail finite");
                        ok(eq(out.get(j).radius(),rail.get(j).radius()),"authored radius unchanged");
                        if(last!=null)maxRailStep=Math.max(maxRailStep,distance(out.get(j),last.get(j)));
                    }
                    last=out;railFrames++;
                }
            }
        }
        ok(maxJointStep<12,"body discontinuity "+maxJointStep);ok(maxRailStep<1.6,"rail discontinuity "+maxRailStep);
        // At impact a signed rail has to remain the exact existing authoritative native geometry,
        // not an exponentially lagged cosmetic derivative. The ASM adapter is pinned by Bind120.
        var identity=ChameleonGuardianGeometry.GuardianPose.identity();int signed=0;
        for(int slot=0;slot<4;slot++){
            var frame=new SealBodySweepFrame(11,17,100,15,SealBodySweepFrame.START,"minecraft:overworld",0,0,0,.7,SealAscensionLimbs.side(slot));
            ok(SealAscensionLimbs.signed(slot,frame)==(slot<2),"original signed upper rail layout");
            if(slot>=2)continue;
            var warm=SealAscensionLimbs.points(slot,Vec3.ZERO,0,identity,80,Double.NaN,null,Double.NaN,1);
            LivingGrip.smooth(slot,warm,80,.22);
            var rail=SealAscensionLimbs.points(slot,Vec3.ZERO,0,identity,80+18,Double.NaN,frame,18,1);
            var physical=GuardPose.scale(rail,Vec3.ZERO,GuardPose.MASS);
            var exact=LivingGrip.smooth(slot,physical,80+18,100);
            ok(exact==physical,"signed rail changed/lagged");
            var guard=GuardPose.bend(physical,Vec3.ZERO,.7,SealAscensionLimbs.side(slot),GuardPose.WIND,GuardPose.MASS);
            ok(LivingGrip.smooth(slot,guard,101,100)==guard,"defence geometry changed/lagged");
            signed++;
        }
        System.out.printf(Locale.ROOT,"PHASE4_CUE_120 PASS bodyFrames=%d railFrames=%d melee=%d signedRails=%d maxJointQuarterTickStep=%.4f maxRailQuarterTickStep=%.4f clientRendered=false%n",frames,railFrames,melee,signed,maxJointStep,maxRailStep);
    }
}

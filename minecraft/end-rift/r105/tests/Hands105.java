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
        }
        System.out.println("HANDS105 PASS slots=4 ticks=192 outer="+maximum+" clientLaunched=false");
    }
}

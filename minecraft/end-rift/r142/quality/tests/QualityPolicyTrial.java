package me.copimine.fabric.narcotics;
import java.util.*;
import net.minecraft.world.effect.MobEffectCategory;
import me.copimine.fabric.narcotics.NarcoticsModule.Narcotic;
import me.copimine.fabric.narcotics.NarcoticsModule.Trip;
/** Invoke only against a bootstrapped disposable native Minecraft runtime. */
public final class QualityPolicyTrial{
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void verify(){
        float prev=0;int prior=0;
        for(int q=0;q<=100;q++){
            float v=ElixirQuality.life(q);int regen=QualityBalance.regenCap(q);
            check(v>=prev&&v>=.649f&&v<=1.551f&&regen>=prior&&regen<=360);
            prev=v;prior=regen;
            Trip t=new Trip(0,600,null,Narcotic.ZHUZEVO,q,0,null,0,new HashSet<>(),new ArrayList<>());
            for(int idx=0;idx<7;idx++)for(var f:QualityBalance.badPhase(t,idx))
                check(f.getAmplifier()==0&&f.getDuration()>0&&f.getDuration()<=100&&f.getEffect().value().getCategory()==MobEffectCategory.HARMFUL);
        }
        check(Math.abs(ElixirQuality.life(50)-1f)<.00001);
    }
}

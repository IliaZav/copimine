package me.copimine.fabric.event;

import me.copimine.endevent.domain.BossPhase;

public final class GuardianPhaseHealthTest {
    public static void main(String[] args){
        for(float maxHealth:new float[]{1f, 997.25f, 1024f, 6000f, 20000f, Float.MAX_VALUE}){
            float previous=maxHealth;
            for(int form=0;form<3;form++){
                float floor=GuardianPhaseHealth.floor(form,maxHealth);
                if(floor<=0 || floor>=previous || BossPhase.forHealth(floor,maxHealth).rank()!=form+1)
                    throw new AssertionError("invalid floor: form="+form+" HP="+floor+"/"+maxHealth);
                if(BossPhase.forHealth(Math.nextUp(floor),maxHealth).rank()!=form)
                    throw new AssertionError("floor loses more than one float at the boundary");
                previous=floor;
            }
            if(GuardianPhaseHealth.floor(3,maxHealth)!=0)
                throw new AssertionError("Last Seal must be lethal");
        }
        if(GuardianPhaseHealth.floor(-1,1024)!=0 || GuardianPhaseHealth.floor(0,Float.NaN)!=0)
            throw new AssertionError("invalid form or health creates a floor");
        System.out.println("GuardianPhaseHealthTest OK");
    }
}

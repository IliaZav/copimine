package me.copimine.fabric.event;

import me.copimine.endevent.domain.BossPhase;

/** Stop combat at the next live form, never at zero, before the final form. */
public final class GuardianPhaseHealth {
    private GuardianPhaseHealth(){}

    /** Zero means there is no phase floor. Round down so the normal phase policy sees the transition. */
    public static float floor(int form,float maxHealth){
        if(form<0 || form>=BossPhase.LAST_SEAL.rank() || !Float.isFinite(maxHealth) || maxHealth<=0)return 0;
        double boundary=maxHealth*BossPhase.values()[form].lowerInclusive();
        float exactOrRounded=(float)boundary;
        float below=exactOrRounded>boundary?Math.nextDown(exactOrRounded):exactOrRounded;
        return Math.max(Float.MIN_VALUE,below);
    }
}

package me.copimine.client;

import me.copimine.fabric.event.AbyssalSpecials;

/** Visual-only interpolation of already existing poses against the authoritative Phase IV server clocks. */
final class PhaseFourCueClock {
    private PhaseFourCueClock() {}
    static double ease(double x) { x=Math.clamp(x,0,1); return x*x*(3-2*x); }
    static double ramp(double age,double first,double last) {
        return ease((age-first)/Math.max(1,last-first));
    }
    static double pulse(double age,double tick,double lead,double tail) {
        return age<=tick?ramp(age,tick-lead,tick):1-ramp(age,tick,tick+tail);
    }
    static int activeEnd(int family, int duration) {
        return switch(family) {
            case AbyssalSpecials.FAMILY_CROSS -> AbyssalSpecials.CROSS_STRIKE2;
            case AbyssalSpecials.FAMILY_IMPLOSION -> AbyssalSpecials.IMP_INNER_END;
            case AbyssalSpecials.FAMILY_STORM -> AbyssalSpecials.STORM_W3_END;
            default -> duration;
        };
    }
    static double envelope(double age,double charge,double activeEnd,double total) {
        return ramp(age,0,Math.max(1,charge))*(1-ramp(age,activeEnd,Math.max(activeEnd+1,total)));
    }
    static double crossTwist(double age) {
        return ramp(age,AbyssalSpecials.CROSS_WARN2-20,AbyssalSpecials.CROSS_WARN2);
    }
    static double crossRecoil(double age) {
        return pulse(age,AbyssalSpecials.CROSS_WARN1,5,8)-pulse(age,AbyssalSpecials.CROSS_WARN2,5,8);
    }
    static double implosionPull(double age) {
        return ramp(age,AbyssalSpecials.IMP_OUTER_WARN,AbyssalSpecials.IMP_INNER_WARN-5);
    }
    static double implosionBlast(double age) {
        return ramp(age,AbyssalSpecials.IMP_INNER_WARN-5,AbyssalSpecials.IMP_INNER_WARN);
    }
    static double stormRecoil(double age) {
        return pulse(age,AbyssalSpecials.STORM_W1_STRIKE,5,8)-pulse(age,AbyssalSpecials.STORM_W2_STRIKE,5,8)
            +pulse(age,AbyssalSpecials.STORM_W3_STRIKE,5,8);
    }
    static double meleeProgress(double age,double duration,double impact) {
        if(duration<=0)return 0;
        if(impact<=0||impact>=duration)return Math.clamp(age/duration,0,1);
        // Existing melee rail's slash completes at 0.60. Remap only the clock; geometry/clip unchanged.
        return Math.clamp(age<=impact?0.60*age/impact:0.60+0.40*(age-impact)/(duration-impact),0,1);
    }
}

package me.copimine.client;

/** The shared wire ages and combat release are unmodified. Keep the artist's original pixels
 * on every Wave I carrier; only a brief hit uses the companion scream atlas. */
final class WaveOneVisualPolicy {
    static final int IMPACT=81, SUPPORT=157, INTRO=220, SCREAM_TICKS=8, RECOVER_TICKS=18;
    enum Skin { LEGACY, ARTIST_NORMAL, ARTIST_SCREAM }
    static Skin skin(int cycle, boolean support, float age) {
        if(cycle<1 || cycle>3)return Skin.LEGACY;
        return !support&&age>=IMPACT&&age<IMPACT+SCREAM_TICKS?Skin.ARTIST_SCREAM:Skin.ARTIST_NORMAL;
    }
    static float ease(float x){x=Math.clamp(x,0f,1f);return x*x*(3f-2f*x);}
    static float pulse(float t,float from,float peak,float until){
        return ease((t-from)/(peak-from))*(1f-ease((t-peak)/(until-peak)));
    }
    static float recoil(float age){return pulse(age,IMPACT-1,IMPACT+2,IMPACT+RECOVER_TICKS);}
    static float settle(float age){return pulse(age,IMPACT+5,IMPACT+9,IMPACT+RECOVER_TICKS);}
    static float supportNod(float age){return pulse(age,SUPPORT,SUPPORT+3,SUPPORT+10);}
}

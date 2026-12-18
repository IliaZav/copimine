package me.copimine.fabric;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import me.copimine.endevent.domain.RiftRamPolicy;

/** A visual receipt for one real Wave 6 gameplay frame. No hit or target data comes from the client. */
public final class SiegeVisualFrame {
    public static final String CHARGE="siege_charge_warn",CLEAR_CHARGE="siege_clear_charge",CLEAR_ALL="siege_clear_all";
    public static final String HORN_PREP="siege_horn_wind", HORN_HIT="siege_horn_contact";
    public static final String WALL="siege_ram_wall", RAM_CONTACT="siege_ram_contact", PLATE="siege_plate_break";
    public static final String FORT_BREAK="siege_bastion_break", REINFORCE="siege_reinforce", RISE="siege_tower_rise";
    public static final String TREMOR="siege_tremor_ready", ARCHER_DRAW="siege_archer_draw", ARCHER_RELEASE="siege_archer_release";
    public static final String HOOF="siege_hoof_crack", SPIDER="siege_spider_launch";
    public static final String ORDNANCE_IMPACT="siege_ordnance_impact";
    public static final double RAM_BODY_WIDTH=1.95, CHARGE_CENTER_HALF=(RAM_BODY_WIDTH+.60)/2;
    public static final double HORN_RADIUS=3.45,HORN_HALF_ANGLE=.94,HORN_MAX_HEIGHT=1.45;
    public static final int HORN_WARN_TICKS=14;
    public static final double MAX_CHARGE_PATH=unobstructedCharge(7);
    private static final int BRONZE=0xE2A36A;
    private SiegeVisualFrame(){}

    public static double unobstructedCharge(int platesLost){
        double path=0;
        for(int tick=0;tick<SiegeDrive.RUN;tick++)path+=SiegeDrive.speedAt(tick);
        return path*RiftRamPolicy.chargeSpeed(Math.clamp(platesLost,0,7))/.94;
    }
    /** Projection of the Minkowski sum of the two standing axis-aligned hitboxes. */
    public static double chargeHalfWidth(Vec3 unitSide){
        return CHARGE_CENTER_HALF*(Math.abs(unitSide.x)+Math.abs(unitSide.z));
    }
    public static Protocol.Fx charge(Vec3 from,Vec3 end,int ticks){
        return new Protocol.Fx(Protocol.Fx.BEAM,from.x,from.y,from.z,end.x,end.y,end.z,BRONZE,ticks,CHARGE);
    }
    public static Protocol.Fx horn(Vec3 source,double angle,boolean hit){
        return point(Protocol.Fx.ARC,source.add(0,.14,0),HORN_RADIUS,angle,HORN_HALF_ANGLE,
                hit?0xF5C78D:0xD5A16B,hit?12:HORN_WARN_TICKS,hit?HORN_HIT:HORN_PREP);
    }
    public static Protocol.Fx muzzle(Vec3 at,Vec3 direction,boolean tower,boolean warning,int ticks){
        var d=direction.normalize();
        return point(Protocol.Fx.ARC,at,d.x,d.y,d.z,tower?0xD7AC79:0xA997DC,ticks,warning?ARCHER_DRAW:ARCHER_RELEASE);
    }
    public static Protocol.Fx ordnance(Vec3 point,Direction surface,boolean cannon){
        return SiegeVisualFrame.point(Protocol.Fx.DEBRIS,point,cannon?1.18:1.55,
                surface.ordinal(),cannon?1:0,cannon?0xF09A59:0xDA986F,cannon?17:23,ORDNANCE_IMPACT);
    }
    public static Protocol.Fx point(byte kind,Vec3 p,double a,double b,double c,int color,int ticks,String label){
        return new Protocol.Fx(kind,p.x,p.y,p.z,a,b,c,color,ticks,label);
    }
    public static Protocol.Fx clear(String reason){return new Protocol.Fx(Protocol.Fx.ARC,0,0,0,0,0,0,0,0,reason);}
}

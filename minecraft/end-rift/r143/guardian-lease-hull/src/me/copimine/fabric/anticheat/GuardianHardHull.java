package me.copimine.fabric.anticheat;

import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import java.util.List;

/** A genuine hard entity collider, not a check exemption or an inferred proximity flag. */
public final class GuardianHardHull {
    private GuardianHardHull(){}
    public static GuardianLeaseState lease(GrimPlayer p){return ((GuardianLeaseAccess)(Object)p).copimine$guardianLease();}
    public static boolean eligible(GrimPlayer p){
        return p.gamemode!=GameMode.SPECTATOR && !p.compensatedEntities.self.isDead;
    }
    /** Guaranteed intersection of native-size boxes across transaction-compensated possible positions.
     * A pending snap cannot create a fictitious solid swept box through empty world space. */
    public static SimpleCollisionBox definite(SimpleCollisionBox pos,double w,double h,double d){
        double x0=pos.maxX-w*.5,x1=pos.minX+w*.5;
        double y0=pos.maxY,y1=pos.minY+h;
        double z0=pos.maxZ-d*.5,z1=pos.minZ+d*.5;
        if(!Double.isFinite(x0)||!Double.isFinite(x1)||!Double.isFinite(y0)||!Double.isFinite(y1)||!Double.isFinite(z0)||!Double.isFinite(z1)
                ||x0>=x1||y0>=y1||z0>=z1)return null;
        return new SimpleCollisionBox(x0,y0,z0,x1,y1,z1);
    }
    public static SimpleCollisionBox collider(GrimPlayer p){
        if(p.inVehicle()) return null;
        GuardianLeaseState l=lease(p);
        int id=l.activeId(p.worldName,eligible(p));
        if(id<0)return null;
        PacketEntity e=p.compensatedEntities.getEntity(id);
        if(e==null||e.isDead||!GuardianPacketState.isGuardian(e))return null;
        GuardianPacketState.State state=GuardianPacketState.read(e);
        if(state==null||!state.valid()||state.role()!=8||!l.binds(p.worldName,eligible(p),id,state.generation(),e.getUuid(),state.cast()))return null;
        double[] dims=GetBoundingBox.getEntityDimensions(p,e);
        return definite(e.getPossibleLocationBoxes(),dims[0],dims[1],dims[2]);
    }
    public static boolean add(GrimPlayer p,SimpleCollisionBox query,List<SimpleCollisionBox> boxes,boolean queryOnly){
        SimpleCollisionBox hull=collider(p);
        if(hull==null)return false;
        if(queryOnly)return hull.isIntersected(query);
        if(hull.isCollided(query))boxes.add(hull);
        return false;
    }
}

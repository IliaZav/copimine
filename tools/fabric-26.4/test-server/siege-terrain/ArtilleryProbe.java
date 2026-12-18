package me.copimine.fabric;

import java.util.List;
import me.copimine.fabric.event.ArenaConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;

/** Drive a real raised mortar on a cold fixture platform; actual collisions call player hurtServer. */
public final class ArtilleryProbe {
    private final RiftMobs.Tower tower;
    private final SiegeBattery battery;
    private final ServerPlayer player;
    private final Vec3 station;
    private int clock,armedAt,firstDamageAt,cancelledAt;

    public ArtilleryProbe(ServerLevel level,ServerPlayer player,double x,double y,double z){
        this.player=player;
        tower=RiftMobs.TOWER.create(level,EntitySpawnReason.EVENT);
        if(tower==null)throw new AssertionError("mortar creation");
        tower.snapTo(x,y,z,0,0);
        tower.setup(417,4);tower.animate(false);
        if(!level.addFreshEntity(tower) || tower.form()!=3)throw new AssertionError("mortar station");
        station=new Vec3(x+14,y,z);
        var arena=new ArenaConfig(level.dimension().identifier().toString(),x,y,z,36,x+8,y,z);
        battery=new SiegeBattery(level,arena);
    }

    /** Returns true only after a real hit through normal physics and a later cancelled volley expires. */
    public boolean advance(){
        clock++;
        player.snapTo(station.x,station.y,station.z,0,0);
        player.setDeltaMovement(Vec3.ZERO);
        float before=player.getHealth();
        if(cancelledAt!=0){
            battery.tick(tower,List.of(player),false);
            if(battery.busy()||player.getHealth()!=before)throw new AssertionError("cancelled mortar still active");
            if(clock-cancelledAt==84){
                tower.discard();
                System.out.println("COPIMINE_SIEGE_ARTILLERY PASS noArmingDuringBusyAction=true firstHitAfterTicks="
                    +(firstDamageAt-armedAt)+" cancelledBeforeLaunch=true actualHealthLoss=true");
                return true;
            }
            return false;
        }
        battery.tick(tower,List.of(player),clock>100);
        if(clock<=100 && battery.busy())throw new AssertionError("mortar armed during another large action");
        if(battery.busy() && armedAt==0)armedAt=clock;
        if(player.getHealth()<before){
            if(firstDamageAt!=0)throw new AssertionError("same volley hit the player twice");
            firstDamageAt=clock;
            int age=clock-armedAt;
            if(age<70 || age>73)throw new AssertionError("wrong windup/flight: "+age);
        }
        if(firstDamageAt!=0 && clock-firstDamageAt>72 && battery.busy()){
            battery.cancel(List.of(player));
            cancelledAt=clock;
        }
        if(clock>480)throw new AssertionError("no complete mortar and cancel");
        return false;
    }
}

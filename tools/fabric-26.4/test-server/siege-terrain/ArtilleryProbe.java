package me.copimine.fabric;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.copimine.fabric.event.ArenaConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Drive a real raised mortar on a cold fixture platform; actual collisions call player hurtServer. */
public final class ArtilleryProbe {
    private final RiftMobs.Tower tower;
    private final SiegeBattery battery;
    private final ServerPlayer player;
    private final ServerLevel level;
    private final List<Protocol.Fx> packets=new ArrayList<>();
    private final Map<BlockPos,BlockState> wall=new LinkedHashMap<>();
    private final Vec3 station;
    private int clock,armedAt,firstDamageAt,wallArmedAt,cancelledAt;
    private boolean checkedSameTarget, checkedWallPreview, checkedWallOutcome, wallCompleted;

    public ArtilleryProbe(ServerLevel level,ServerPlayer player,double x,double y,double z){
        this.level=level;this.player=player;
        tower=RiftMobs.TOWER.create(level,EntitySpawnReason.EVENT);
        if(tower==null)throw new AssertionError("mortar creation");
        tower.snapTo(x,y,z,0,0);
        tower.setup(417,4);tower.animate(false);
        if(!level.addFreshEntity(tower) || tower.form()!=3)throw new AssertionError("mortar station");
        station=new Vec3(x+14,y,z);
        var arena=new ArenaConfig(level.dimension().identifier().toString(),x,y,z,36,x+8,y,z);
        battery=new SiegeBattery(level,arena,packets::add);
    }

    private void buildWall(){
        var base=tower.blockPosition();
        for(int y=3;y<=17;y++)for(int z=-3;z<=3;z++){
            var pos=base.offset(7,y,z);
            wall.put(pos,level.getBlockState(pos));
            level.setBlock(pos,Blocks.OBSIDIAN.defaultBlockState(),2);
        }
    }

    /** Test two shell IDs at one target, a terrain correction, and cancellation on a real server. */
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
                if(!checkedSameTarget||!checkedWallPreview||!checkedWallOutcome)throw new AssertionError("missing projectile proof");
                System.out.println("COPIMINE_SIEGE_ARTILLERY PASS noArmingDuringBusyAction=true firstHitAfterTicks="
                    +(firstDamageAt-armedAt)+" cancelledBeforeLaunch=true actualHealthLoss=true"
                    +" sameTargetDistinctKeys=true wallForecastRevised=true physicalWallImpact=true");
                return true;
            }
            return false;
        }
        packets.clear();
        // Repeating the synthetic avatar forces two aimed shells at exactly one
        // location. Production can reach the same geometry with overlapping players.
        battery.tick(tower,List.of(player,player),clock>100);
        if(clock<=100 && battery.busy())throw new AssertionError("mortar armed during another large action");
        if(battery.busy() && armedAt==0)armedAt=clock;
        if(!checkedSameTarget){
            var launch=packets.stream().filter(p->p.label().startsWith("stone:")).toList();
            if(launch.size()>=2){
                var a=launch.get(0);var b=launch.get(1);
                if(a.a()!=b.a()||a.b()!=b.b()||a.c()!=b.c()||a.label().equals(b.label())||
                        !a.label().startsWith("stone:"+tower.getId()+":"))
                    throw new AssertionError("coincident targets did not receive independently scoped IDs");
                checkedSameTarget=true;
            }
        }
        if(player.getHealth()<before){
            if(firstDamageAt!=0)throw new AssertionError("overlapping or obstructed shells damaged the same player again");
            firstDamageAt=clock;
            int age=clock-armedAt;
            if(age<70 || age>73)throw new AssertionError("wrong windup/flight: "+age);
        }
        if(firstDamageAt!=0 && clock-firstDamageAt>72 && battery.busy() && wallArmedAt==0){
            // Insert a real wall AFTER the open-floor warning but before launch.
            wallArmedAt=clock;buildWall();
        }
        if(wallArmedAt!=0 && !wallCompleted){
            for(var packet:packets){
                if(packet.label().startsWith("siege_warning:") && packet.b()==Direction.WEST.ordinal()
                        && packet.x()<station.x-4 && packet.y()>station.y+3
                        && packet.ticks()==(int)packet.c())checkedWallPreview=true;
                if(packet.label().startsWith("impact:") && packet.x()<station.x-4 && packet.y()>station.y+3)
                    checkedWallOutcome=true;
            }
            if(!battery.busy()){
                if(!checkedWallPreview||!checkedWallOutcome)throw new AssertionError("wall wasn't used by preview and physical impact");
                for(var entry:wall.entrySet())level.setBlock(entry.getKey(),entry.getValue(),2);
                wallCompleted=true;
            }
        }else if(wallCompleted && battery.busy()){
            battery.cancel(List.of(player));
            if(packets.stream().noneMatch(p->p.label().equals("cancel:"+tower.getId())))
                throw new AssertionError("missing tower-scoped cancellation");
            cancelledAt=clock;
        }
        if(clock>640)throw new AssertionError("no complete mortar, wall and cancel");
        return false;
    }
}

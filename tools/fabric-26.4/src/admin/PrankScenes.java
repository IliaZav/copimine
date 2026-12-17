package me.copimine.fabric.admin;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.sounds.SoundEvents.*;
import static net.minecraft.core.particles.ParticleTypes.*;

/** Private, finite illusions. No entities, world mutations, status effects or titles. */
final class PrankScenes {
    private static final Map<UUID,PrankScenes> running=new HashMap<>();
    private final ServerPlayer p;
    private final int id;
    private final Vec3 origin,forward,right;
    private int age;
    private final ArrayDeque<Vec3> trail=new ArrayDeque<>();
    private PrankScenes(ServerPlayer p,int id){
        this.p=p;this.id=id;origin=p.position();
        double a=Math.toRadians(p.getYRot());
        forward=new Vec3(-Math.sin(a),0,Math.cos(a));right=new Vec3(forward.z,0,-forward.x);
    }
    static void register(){
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->running.remove(h.player.getUUID()));
        ServerTickEvents.END_SERVER_TICK.register(s->running.values().removeIf(scene->scene.step()));
    }
    static int start(ServerPlayer admin,ServerPlayer target,int id){
        if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(target))return 0;
        running.remove(target.getUUID());
        if(id!=0)running.put(target.getUUID(),new PrankScenes(target,id));
        System.out.println("CM_SCENE actor="+admin.getUUID()+" target="+target.getUUID()+" scene="+id);
        return 1;
    }
    private void sound(SoundEvent event,Vec3 pos,double pitch){
        p.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(event),
            SoundSource.PLAYERS,pos.x,pos.y,pos.z,.68f,(float)pitch,p.getRandom().nextLong()));
    }
    private void puff(ParticleOptions type,Vec3 pos,int count,double spread){
        p.level().sendParticles(p,type,false,false,pos.x,pos.y,pos.z,count,spread,spread,spread,.014);
    }
    private boolean step(){
        int t=age++;
        if(t>=160 || !p.isAlive() || p.hasDisconnected() || p.position().distanceToSqr(origin)>1024)return true;
        if(t%2!=0)return false;
        double u=t/160.,a=t*.105;
        var here=p.position();
        var front=origin.add(forward.scale(4));
        var back=here.subtract(forward.scale(2+5*(1-u)));
        var orbit=here.add(Math.cos(a)*3,1+Math.sin(2*a)*.55,Math.sin(a)*3);
        trail.add(here);if(trail.size()>14)trail.remove();
        switch(id){
            case 1->{
                var foot=back.add(right.scale(t%16==0?.23:-.23));
                if(t%8==0 && t<120){sound(RAVAGER_STEP,foot,.7+u);puff(ASH,foot,4,.1);}
                if(t==142)sound(WARDEN_HEARTBEAT,here,.65);
            }
            case 2->{
                if(t<100 && t%20==0)sound(WOODEN_DOOR_OPEN,front.add(right.scale(t%40==0?2:-2)),.55);
                if(t==118)sound(WOODEN_DOOR_CLOSE,back,.56);
                if(t>=118)puff(SMOKE,front.add(0,1.8-4*(u-.74),0),3,.14);
            }
            case 3->{
                if(t==0)sound(ENDERMAN_STARE,front,.7);
                if(t<100)for(int side:new int[]{-1,1})puff(SOUL_FIRE_FLAME,front.add(right.scale(.24*side)).add(0,1.8,0),1,0);
                if(t==100){sound(ENDERMAN_TELEPORT,back,.65);puff(PORTAL,front,26,.55);}
            }
            case 4->{
                if(t%32==0)sound(WARDEN_HEARTBEAT,orbit,.7+u);
                puff(SCULK_SOUL,here.add(Math.cos(a)*(6-5*u),.3,Math.sin(a)*(6-5*u)),2,.1);
                if(t==144)sound(WARDEN_ROAR,back,.75);
            }
            case 5->{
                var point=here.add(right.scale(Math.sin(a)*3)).add(forward.scale(2));
                if(t%48==0)sound(CREEPER_PRIMED,point,1.2);
                if(t%48>32)puff(HEART,point.add(0,1,0),4,.3);
                if(t%48==40)sound(CHICKEN_EGG,point,1.5);
            }
            case 6->{
                var coin=front.lerp(here,u).add(0,Math.abs(Math.sin(a))*2,0);
                puff(WAX_ON,coin,3,.08);
                if(t%30==0)sound(EXPERIENCE_ORB_PICKUP,coin,.6+u);
                if(t==152)puff(POOF,here,16,.3);
            }
            case 7->{
                var fin=orbit.add(0,-.8,0);
                puff(SPLASH,fin,5,.24);
                if(t%24==0)sound(DOLPHIN_PLAY,fin,.8+u);
                if(t>112)puff(BUBBLE_POP,here.add(0,1,0),8,.8);
            }
            case 8->{
                var echo=trail.getFirst();
                puff(REVERSE_PORTAL,echo.add(0,1,0),5,.35);
                if(t%16==0)sound(AMETHYST_BLOCK_CHIME,echo,.5+u);
                if(t==140)puff(END_ROD,echo,14,.5);
            }
            case 9->{
                var comet=front.add(right.scale(8-16*u)).add(0,8*(1-u),0);
                puff(FLAME,comet,4,.13);puff(SMOKE,comet,2,.22);
                if(t==70)sound(FIREWORK_ROCKET_LAUNCH,comet,.6);
                if(t==154){puff(EXPLOSION,comet,1,0);sound(FIREWORK_ROCKET_BLAST,comet,.7);}
            }
            case 10->{
                var note=orbit.add(0,Math.sin(a)*.5,0);
                if(t%10==0){sound(NOTE_BLOCK_PLING.value(),note,Math.pow(2,((t/10*7)%12-6)/12.));puff(NOTE,note,1,0);}
            }
            case 11->{
                var tunnel=here.add(forward.scale(7-12*u)).add(0,-1,0);
                if(t%12==0)sound(ANVIL_LAND,tunnel,.55+u);
                puff(CAMPFIRE_COSY_SMOKE,tunnel,1,.1);
                if(t==110)sound(ANVIL_LAND,here,.6);
            }
            case 12->{
                for(int sign:new int[]{-1,1})puff(SNOWFLAKE,here.add(sign*Math.cos(a)*1.7,4*u,sign*Math.sin(a)*1.7),3,.08);
                if(t%40==0)sound(AMETHYST_BLOCK_CHIME,orbit,.7+u);
                if(t>130)puff(CLOUD,here,6,.5);
            }
            case 13->{
                var bat=orbit.add(0,Math.sin(3*a)+1,0);
                puff(SQUID_INK,bat,2,.12);
                if(t%14==0)sound(BAT_TAKEOFF,bat,.7+u);
                if(t==148)sound(BAT_AMBIENT,back,1.4);
            }
            case 14->{
                var gate=front.add(right.scale(Math.sin(a)*1.2)).add(0,1.8+1.6*Math.cos(a),0);
                puff(PORTAL,gate,6,.14);
                if(t==0)sound(PORTAL_TRIGGER,front,1.4);
                if(t==120){puff(REVERSE_PORTAL,front,22,.55);sound(ENDERMAN_TELEPORT,here,1.3);}
            }
            case 15->{
                var train=front.add(right.scale(14-28*u));
                if(t%10==0)sound(IRON_TRAPDOOR_CLOSE,train,.6+u);
                puff(LARGE_SMOKE,train.add(0,2,0),4,.22);
                if(t==68 || t==82)sound(GOAT_SCREAMING_AMBIENT,train,.8);
            }
        }
        return false;
    }
}

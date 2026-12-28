package me.copimine.fabric.narcotics;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.Mth;

/** Fictional game mechanic, independent of food/use animation, player rendering and PvP damage.
 * No global timeline or client-supplied values. Keep a single persisted receipt on the player,
 * copied to the respawned player and aged against the overworld game clock across sessions. */
public final class ElixirTolerance {
    private ElixirTolerance(){}
    public record Residue(int points,long clock,String flavour,long last) {
        static final Codec<Residue> CODEC=RecordCodecBuilder.create(i->i.group(
          Codec.intRange(0,20).fieldOf("resonance").forGetter(Residue::points),
          Codec.LONG.fieldOf("clock").forGetter(Residue::clock),
          Codec.STRING.fieldOf("flavour").forGetter(Residue::flavour),
          Codec.LONG.fieldOf("recent").forGetter(Residue::last)).apply(i,Residue::new));
    }
    private static final Residue ZERO=new Residue(0,0,"",Long.MIN_VALUE);
    private static final AttachmentType<Residue> DATA=AttachmentRegistry.create(Identifier.fromNamespaceAndPath("copimine","elixir_resonance"),b->b.persistent(Residue.CODEC).copyOnDeath());
    private static final int DECAY=210, LOCK=48, MEMORY=720;
    record Pollen(int sourceEntity,int till,int tint){}
    record Marker(int entityId,int stage){}
    static final Map<UUID,Pollen> pollen=new HashMap<>();
    static final Map<UUID,Marker> stages=new HashMap<>();
    record Weakness(MobEffectInstance effect,int given){}
    static final Map<UUID,List<Weakness>> owned=new HashMap<>();
    static void initialize(){ /* force attachment registration once at mod item initialization */ }
    static long now(ServerPlayer p){return p.level().getServer().overworld().getGameTime();}
    static Residue stored(ServerPlayer p){return ((AttachmentTarget)p).getAttachedOrElse(DATA,ZERO);}
    static int intensity(Residue r,long now){long steps=now<=r.clock?0:Math.min(20,(now-r.clock)/DECAY);return Math.max(0,r.points-(int)steps);}
    public static int load(ServerPlayer p){return intensity(stored(p),now(p));}
    public static int stage(int points){return points>=13?3:points>=9?2:points>=5?1:0;}
    static boolean locked(ServerPlayer p){var r=stored(p);return r.points>0&&now(p)>=r.last&&now(p)-r.last<LOCK;}
    static int dose(ServerPlayer p,String id,boolean packet,int tint){
        long t=now(p);var old=stored(p);int before=intensity(old,t);boolean mixed=before>0&&!old.flavour.equals(id)&&t>=old.last&&t-old.last<MEMORY;
        int next=Math.min(20,before+3+(mixed?2:0));((AttachmentTarget)p).setAttached(DATA,new Residue(next,t,id,t));
        if(packet)pollen.put(p.getUUID(),new Pollen(p.getId(),p.level().getServer().getTickCount()+64,tint));
        return stage(next);
    }
    static void mark(ServerPlayer p,int n){
        if(n==0){p.sendSystemMessage(Component.literal("Шум затих. Мир снова в равновесии."),true);return;}
        p.sendSystemMessage(Component.literal(switch(n){case 1->"Резонанс растёт. Дай эффекту утихнуть.";case 2->"Перегрузка: действия тяжелее, эффект короче.";default->"Сильная перегрузка. Остановись, пока шум не утихнет."; }),true);
    }
    static void apply(ServerPlayer p,net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> what,int tick){
        if(p.hasEffect(what))return;var fx=new MobEffectInstance(what,33,0,true,false,true);if(p.addEffect(fx))owned.computeIfAbsent(p.getUUID(),k->new ArrayList<>()).add(new Weakness(p.getEffect(what),tick));
    }
    static void prune(ServerPlayer p,int tick,boolean remove){
        var list=owned.get(p.getUUID());if(list==null)return;
        list.removeIf(o->{var effect=o.effect();var cur=effect==null?null:p.getEffect(effect.getEffect());
            if(cur!=effect||cur==null||cur.isInfiniteDuration()||cur.getAmplifier()!=0||cur.getDuration()>Math.max(0,33-(tick-o.given()))+2)return true;
            if(remove){p.removeEffect(effect.getEffect());return true;}return false;});
        if(list.isEmpty())owned.remove(p.getUUID());
    }
    static void clear(ServerPlayer p){prune(p,p.level().getServer().getTickCount(),true);pollen.remove(p.getUUID());stages.remove(p.getUUID());}
    static void shutdown(MinecraftServer srv){for(var p:srv.getPlayerList().getPlayers())clear(p);owned.clear();pollen.clear();stages.clear();}
    static void tick(MinecraftServer srv){
        int tick=srv.getTickCount();for(var p:srv.getPlayerList().getPlayers()){
            if(!p.isAlive()||p.isSpectator()){clear(p);continue;}
            if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))continue;
            var z=pollen.get(p.getUUID());if(z!=null){if(z.sourceEntity!=p.getId()||tick>z.till)pollen.remove(p.getUUID());else if((z.till-tick)%5==0){
                double a=(z.till-tick)*.19,rad=.24+.055*Math.sin(a*.51);for(int j=0;j<3;j++){double q=a+j*2.0944;
                    p.level().sendParticles(new DustParticleOptions(z.tint,.53f),p.getX()+rad*Math.cos(q),p.getEyeY()+.05+.095*Math.sin(q*2+a),p.getZ()+rad*Math.sin(q),1,.018,.02,.018,.004);}}}
            if(tick%8!=0)continue;var r=stored(p);if(r.points==0)continue;int points=intensity(r,now(p)),n=stage(points);var m=stages.get(p.getUUID());
            if(m==null||m.entityId!=p.getId()||m.stage!=n){if(n>0||m!=null&&m.stage>0)mark(p,n);stages.put(p.getUUID(),new Marker(p.getId(),n));}
            prune(p,tick,n<2);
            if(n>=2)apply(p,MobEffects.MINING_FATIGUE,tick);
            if(n>=3)apply(p,MobEffects.SLOWNESS,tick);
            if(points==0){((AttachmentTarget)p).removeAttached(DATA);stages.remove(p.getUUID());}
        }
    }
}

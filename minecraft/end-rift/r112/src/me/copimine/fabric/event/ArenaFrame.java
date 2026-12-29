package me.copimine.fabric.event;

import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** One encounter clock. Positive ages are server ticks. The old three pickup wire fields are retained for ABI only; the server always sends [], -1, 0.
 *  R112: supports family 0..9 (including Phase IV grand specials 7=ABYSSAL_CROSS, 8=VOID_IMPLOSION, 9=CELESTIAL_STORM). */
public record ArenaFrame(long generation,long tick,String dimension,int entity,int phase,int cast,
                         int age,int duration,int impact,int family,int engaged,Vec3 center,double radius,
                         List<Vec3> seals,int claimed,int returnAge,SealClock clock,List<Grip> grips) implements CustomPacketPayload {
    public record Grip(int slot,int carrier,int target,Vec3 anchor,int stage,int elapsed){
        public Grip{if(slot<0||slot>=4||!finite(anchor)||stage<0||stage>5||elapsed<0)throw new IllegalArgumentException("Invalid grip");}
    }
    public ArenaFrame(long generation,long tick,String dimension,int entity,int phase,int cast,
                      int age,int duration,int impact,int family,int engaged,Vec3 center,double radius,
                      List<Vec3> seals,int claimed,int returnAge,SealClock clock){
        this(generation,tick,dimension,entity,phase,cast,age,duration,impact,family,engaged,center,radius,seals,claimed,returnAge,clock,List.of());
    }
    public ArenaFrame(long generation,long tick,String dimension,int entity,int phase,int cast,
                      int age,int duration,int impact,int family,int engaged,Vec3 center,double radius,
                      List<Vec3> seals,int claimed,int returnAge){
        this(generation,tick,dimension,entity,phase,cast,age,duration,impact,family,engaged,center,radius,seals,claimed,returnAge,SealClock.IDLE);
    }
    public static final Type<ArenaFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","guardian_vault_105"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ArenaFrame> CODEC=StreamCodec.of(ArenaFrame::encode,ArenaFrame::decode);
    public static final class Init implements ModInitializer {
        public void onInitialize(){PayloadTypeRegistry.clientboundPlay().register(ID,CODEC);}
    }
    public Type<ArenaFrame> type(){return ID;}
    public ArenaFrame {
        seals=List.copyOf(seals);grips=List.copyOf(grips);
        if(grips.size()>4||(!grips.isEmpty()&&(phase!=3||family!=5)))throw new IllegalArgumentException("Invalid grip count");
        if(clock==null||!finite(clock.heading())||family<0||family>9||phase<0||phase>3||radius<4||radius>256||!Double.isFinite(radius)||seals.size()>3||
           !finite(center)||seals.stream().anyMatch(p->!finite(p)||p.distanceTo(center)>radius+3))
            throw new IllegalArgumentException("Invalid vault geometry");
    }
    static boolean finite(Vec3 p){return Double.isFinite(p.x+p.y+p.z);}
    static void put(RegistryFriendlyByteBuf b,Vec3 p){b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z);}
    static Vec3 get(RegistryFriendlyByteBuf b){return new Vec3(b.readDouble(),b.readDouble(),b.readDouble());}
    static void encode(RegistryFriendlyByteBuf b,ArenaFrame f){
        b.writeLong(f.generation);b.writeLong(f.tick);b.writeUtf(f.dimension,128);b.writeVarInt(f.entity);
        b.writeByte(f.phase);b.writeVarInt(f.cast);b.writeVarInt(f.age);b.writeVarInt(f.duration);
        b.writeVarInt(f.impact);b.writeByte(f.family);b.writeVarInt(f.engaged);
        put(b,f.center);b.writeDouble(f.radius);b.writeByte(f.seals.size());
        for(var p:f.seals)put(b,p);
        b.writeByte(f.claimed);b.writeVarInt(f.returnAge);
        var q=f.clock;
        b.writeVarInt(q.age());b.writeVarInt(q.wind());b.writeVarInt(q.active());b.writeVarInt(q.recover());put(b,q.heading());
        b.writeByte(f.grips.size());
        for(var g:f.grips){b.writeByte(g.slot);b.writeVarInt(g.carrier);b.writeVarInt(g.target);put(b,g.anchor);b.writeByte(g.stage);b.writeVarInt(g.elapsed);}
    }
    static ArenaFrame decode(RegistryFriendlyByteBuf b){
        long gen=b.readLong(),t=b.readLong();String dim=b.readUtf(128);
        int entity=b.readVarInt(),phase=b.readUnsignedByte(),cast=b.readVarInt(),age=b.readVarInt(),
            duration=b.readVarInt(),impact=b.readVarInt(),family=b.readUnsignedByte(),engaged=b.readVarInt();
        var c=get(b);double r=b.readDouble();int n=b.readUnsignedByte();
        if(n>3)throw new IllegalArgumentException("Seal count");
        var seals=new ArrayList<Vec3>(n);
        for(int i=0;i<n;i++)seals.add(get(b));
        int claimed=b.readByte(),elapsed=b.readVarInt();
        var clock=new SealClock(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),get(b));
        int size=b.readUnsignedByte();if(size>4)throw new IllegalArgumentException("Grip count");
        var grips=new ArrayList<Grip>(size);
        for(int i=0;i<size;i++)grips.add(new Grip(b.readUnsignedByte(),b.readVarInt(),b.readVarInt(),get(b),b.readUnsignedByte(),b.readVarInt()));
        return new ArenaFrame(gen,t,dim,entity,phase,cast,age,duration,impact,family,engaged,c,r,seals,claimed,elapsed,clock,grips);
    }
}

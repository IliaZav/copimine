package me.copimine.fabric.anticheat;

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Recipient-local, transaction-confirmed copy of GuardianHullView's server-authored lease. */
public final class GuardianLeaseState {
    public record Wire(int id,long generation,long tick,int life) {
        public static Wire decode(byte[] payload) {
            if(payload==null || payload.length<18 || payload.length>22) return null;
            ByteBuffer in=ByteBuffer.wrap(payload);
            int id=0;
            boolean ended=false;
            for(int index=0;index<5;index++) {
                if(!in.hasRemaining()) return null;
                int next=in.get()&255;
                if(index==4 && (next&0xf8)!=0) return null;
                id|=(next&127)<<(index*7);
                if((next&128)==0){ended=true;break;}
            }
            if(!ended || id<0 || in.remaining()!=17) return null;
            long generation=in.getLong(), tick=in.getLong();
            int life=in.get()&255;
            return generation>0 && tick>=0 && life<=36 ? new Wire(id,generation,tick,life) : null;
        }
    }
    private static final long NANOS_PER_TICK=50_000_000L;
    private final LongSupplier monotonic;
    private long clock;
    private long wallExpiry;
    public GuardianLeaseState(){this(System::nanoTime);}
    public GuardianLeaseState(LongSupplier monotonic){this.monotonic=Objects.requireNonNull(monotonic);}
    private int id=-1;
    private long generation=-1, sentTick=-1, expires=-1;
    private String world;
    private UUID identity;
    public void endClientTick(){clock++;}
    public void clear(){id=-1;generation=sentTick=expires=-1;world=null;identity=null;wallExpiry=0;}
    public boolean accept(Wire wire,String dimension,boolean eligible){return accept(wire,dimension,eligible,monotonic.getAsLong());}
    public boolean accept(Wire wire,String dimension,boolean eligible,long outboundNanos){
        if(wire==null || wire.id()<0 || wire.generation()<=0 || wire.tick()<0 || wire.life()<0 || wire.life()>36) return false;
        long now=monotonic.getAsLong(), duration=(wire.life()+1L)*NANOS_PER_TICK;
        // Client tick-end packets alone cannot extend a grant. A delayed ACK must still be fresh.
        long transit=now-outboundNanos;
        if(transit<0 || transit>duration)return false;
        if(!eligible || dimension==null){clear();return false;}
        if(Objects.equals(world,dimension) &&
            (wire.generation()<generation || (wire.generation()==generation && wire.tick()<sentTick)))return false;
        if(id!=wire.id() || generation!=wire.generation() || !Objects.equals(world,dimension))identity=null;
        id=wire.id();generation=wire.generation();sentTick=wire.tick();expires=clock+wire.life();wallExpiry=now+duration;world=dimension;
        return true;
    }
    public int activeId(String dimension,boolean eligible){
        return eligible && id>=0 && clock<=expires && monotonic.getAsLong()-wallExpiry<=0 && Objects.equals(world,dimension) ? id : -1;
    }
    public boolean binds(String dimension,boolean eligible,int actorId,long actorGeneration,UUID actorIdentity,int actorCast){
        if(actorIdentity==null || actorId<0 || activeId(dimension,eligible)!=actorId || actorGeneration!=generation || actorCast==16)return false;
        if(identity==null)identity=actorIdentity;
        return identity.equals(actorIdentity);
    }
}

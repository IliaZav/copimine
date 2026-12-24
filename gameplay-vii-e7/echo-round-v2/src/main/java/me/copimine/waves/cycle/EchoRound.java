package me.copimine.waves.cycle;

import java.io.*;
import java.util.*;

/** One server-owned attempt. A client cannot declare death, a win, a new actor or the end of VII. */
public final class EchoRound {
    public static final int CAP=64, INTRO=200; // Ten seconds at the server's 20-TPS clock.
    public enum Phase { PERSONAL, AID, WON, LOST }
    public enum State { INTRO, DUEL, WON, LOST, RESCUED }
    public record View(UUID owner,UUID actor,State state,int introLeft,UUID victor) {}
    private static final class Slot {
        final UUID owner;UUID actor,victor; State state=State.INTRO; int left=INTRO;
        Slot(UUID owner){this.owner=owner;}
        View view(){return new View(owner,actor,state,left,victor);}
    }
    private final long generation;private final LinkedHashMap<UUID,Slot> slots=new LinkedHashMap<>();
    private Phase phase=Phase.PERSONAL;
    public EchoRound(long gen,Collection<UUID> owners){
        if(gen<=0||owners==null||owners.isEmpty()||owners.size()>CAP)throw new IllegalArgumentException("Invalid VII generation/roster");
        generation=gen;
        for(UUID u:owners)if(u==null||slots.put(u,new Slot(u))!=null)throw new IllegalArgumentException("Duplicate/missing owner");
    }
    public long generation(){return generation;}public Phase phase(){return phase;}
    public Set<UUID> owners(){return Collections.unmodifiableSet(slots.keySet());}
    public View view(UUID owner){var s=slots.get(owner);return s==null?null:s.view();}
    public boolean bind(long gen,UUID owner,UUID actualEntity) {
        Slot s=slots.get(owner);
        if(gen!=generation||s==null||s.state!=State.INTRO||actualEntity==null||s.actor!=null||slots.containsKey(actualEntity)
            ||slots.values().stream().anyMatch(x->actualEntity.equals(x.actor)))return false;
        s.actor=actualEntity;return true;
    }
    /** Server-only re-arm after a verified unload, never after a recorded kill. The host checks that
     * the old UUID no longer references a live actor in any level before reaching this operation. */
    public boolean rebind(long gen,UUID owner,UUID retired,UUID replacement) {
        Slot s=slots.get(owner);
        if(gen!=generation||s==null||retired==null||replacement==null||!retired.equals(s.actor)||slots.containsKey(replacement)
                ||phase==Phase.WON||phase==Phase.LOST||s.state==State.WON||s.state==State.RESCUED
                ||slots.values().stream().anyMatch(x->replacement.equals(x.actor)))return false;
        s.actor=replacement;return true;
    }
    /** Called once per tick by the server, only when this owner and actor are in the same live scene.
     * The opening pauses while disconnected, and does not replay a fresh seven seconds on every login. */
    public boolean presentTick(long gen,UUID owner,UUID actor){
        Slot s=slots.get(owner);
        if(gen!=generation||phase!=Phase.PERSONAL||s==null||s.state!=State.INTRO||actor==null||!actor.equals(s.actor))return false;
        if(--s.left==0)s.state=State.DUEL;return true;
    }
    public boolean mayFight(long gen,UUID owner,UUID actor,UUID fighter) {
        Slot s=slots.get(owner);
        if(gen!=generation||s==null||actor==null||!actor.equals(s.actor)||!slots.containsKey(fighter))return false;
        return phase==Phase.PERSONAL&&s.state==State.DUEL&&s.owner.equals(fighter)
            ||phase==Phase.AID&&s.state==State.LOST;
    }
    /** Call exclusively from a real accepted server entity-death event, never from despawn/removal.
     * 'fighter' is the responsible living participant, or the owner of their server-confirmed projectile. */
    public boolean acceptedKill(long gen,UUID owner,UUID actor,UUID fighter){
        if(!mayFight(gen,owner,actor,fighter))return false;
        Slot s=slots.get(owner);s.victor=fighter;s.state=phase==Phase.PERSONAL?State.WON:State.RESCUED;
        settle();return true;
    }
    /** Not called for a network disconnect; unresolved returns remain unresolved. */
    public boolean participantDefeated(long gen,UUID owner){
        Slot s=slots.get(owner);
        if(gen!=generation||phase!=Phase.PERSONAL||s==null||s.state!=State.DUEL||s.actor==null)return false;
        s.state=State.LOST;settle();return true;
    }
    public void actualPartyWipe(long gen){if(gen==generation&&(phase==Phase.PERSONAL||phase==Phase.AID))phase=Phase.LOST;}
    public boolean spectatorCanSee(long gen,UUID owner,UUID observer){
        Slot s=slots.get(owner);if(gen!=generation||s==null||!slots.containsKey(observer))return false;
        return phase==Phase.PERSONAL&&owner.equals(observer)&&(s.state==State.INTRO||s.state==State.DUEL)
                ||phase==Phase.AID&&s.state==State.LOST;
    }
    private void settle(){
        if(slots.values().stream().anyMatch(s->s.state==State.INTRO||s.state==State.DUEL))return;
        if(slots.values().stream().noneMatch(s->s.state==State.WON)){phase=Phase.LOST;return;}
        phase=slots.values().stream().anyMatch(s->s.state==State.LOST)?Phase.AID:Phase.WON;
    }
    public boolean certified(long gen,Collection<UUID> roster){
        return gen==generation&&roster!=null&&roster.size()==slots.size()&&slots.keySet().equals(new HashSet<>(roster))
            &&phase==Phase.WON&&slots.values().stream().allMatch(s->s.victor!=null&&(s.state==State.WON||s.state==State.RESCUED));
    }
    // Explicit, bounded protocol. Version 1 of this NEW proof is not the old four-miniboss v1 receipt.
    private static final int MAGIC=0x45524432;
    public byte[] save(){
        try(var raw=new ByteArrayOutputStream();var out=new DataOutputStream(raw)){
            out.writeInt(MAGIC);out.writeByte(2);out.writeLong(generation);out.writeByte(phase.ordinal());out.writeByte(slots.size());
            for(Slot s:slots.values()){uuid(out,s.owner);optional(out,s.actor);out.writeByte(s.state.ordinal());out.writeShort(s.left);optional(out,s.victor);}
            return raw.toByteArray();
        }catch(IOException impossible){throw new AssertionError(impossible);}
    }
    public static EchoRound load(byte[] bytes,long expected,Collection<UUID> expectedRoster)throws IOException{
        if(bytes==null||bytes.length>4096)throw new IOException("Oversize/missing VII proof");
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=MAGIC)throw new IOException("Wrong VII proof");int version=in.readUnsignedByte();if((version!=1&&version!=2)||in.readLong()!=expected)throw new IOException("Wrong VII version/generation");
            Phase stage=entry(Phase.values(),in.readUnsignedByte());int count=in.readUnsignedByte();
            if(count<1||count>CAP||expectedRoster==null||count!=expectedRoster.size())throw new IOException("Wrong roster");
            var out=new EchoRound(expected,expectedRoster);Set<UUID> actors=new HashSet<>(),owners=new HashSet<>();
            for(int i=0;i<count;i++){
                UUID owner=uuid(in);Slot s=out.slots.get(owner);if(s==null||!owners.add(owner))throw new IOException("Duplicate/foreign owner");
                s.actor=optional(in);s.state=entry(State.values(),in.readUnsignedByte());s.left=in.readUnsignedShort();s.victor=optional(in);
                // E6 saved a 140-tick opening. Preserve already elapsed time and extend only an unfinished intro.
                if(version==1&&s.state==State.INTRO){if(s.left<1||s.left>140)throw new IOException("Invalid legacy opening");s.left+=INTRO-140;}
                if(s.actor!=null&&(out.slots.containsKey(s.actor)||!actors.add(s.actor)))throw new IOException("Invalid actor identity");
                if(s.state==State.INTRO?s.left<1||s.left>INTRO:s.left!=0||s.actor==null)throw new IOException("Invalid opening");
                if(s.actor==null&&s.left!=INTRO)throw new IOException("Unbound advanced opening");
                boolean win=s.state==State.WON||s.state==State.RESCUED;
                if(win!=(s.victor!=null)||s.victor!=null&&!out.slots.containsKey(s.victor)||s.state==State.WON&&!owner.equals(s.victor))throw new IOException("Invalid witness");
            }
            if(in.read()!=-1)throw new IOException("Trailing VII proof bytes");
            out.settle();
            if(stage==Phase.LOST){if(out.phase==Phase.WON)throw new IOException("Conflicting wipe");out.phase=stage;}
            else if(out.phase!=stage)throw new IOException("Inconsistent phase");
            return out;
        }catch(IllegalArgumentException ex){throw new IOException("Invalid VII roster",ex);}
    }
    private static <T>T entry(T[] values,int code)throws IOException{if(code>=values.length)throw new IOException("Bad enum");return values[code];}
    private static void uuid(DataOutput out,UUID v)throws IOException{out.writeLong(v.getMostSignificantBits());out.writeLong(v.getLeastSignificantBits());}
    private static UUID uuid(DataInput in)throws IOException{return new UUID(in.readLong(),in.readLong());}
    private static void optional(DataOutput out,UUID v)throws IOException{out.writeByte(v==null?0:1);if(v!=null)uuid(out,v);}
    private static UUID optional(DataInput in)throws IOException{int b=in.readUnsignedByte();if(b>1)throw new IOException("Bad flag");return b==0?null:uuid(in);}
}

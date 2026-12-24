package me.copimine.fabric.event;

import java.io.*;import java.util.*;import java.lang.invoke.*;
import me.copimine.waves.cycle.EchoRound;

/** The hard gate continues to read the same R1 receipt field. New attempts use a new envelope,
 * never invented victories for inactive minibosses. Old 'v1:' remains readable by original code. */
public final class EchoEnvelope{
 public static final String PREFIX="echo2:";
 private static final Map<WaveSevenReceipt,EchoEnvelope> LIVE=Collections.synchronizedMap(new WeakHashMap<>());
 private static final MethodHandle FACTORY;
 static{try{FACTORY=MethodHandles.privateLookupIn(WaveSevenReceipt.class,MethodHandles.lookup()).findConstructor(WaveSevenReceipt.class,
        MethodType.methodType(void.class,long.class,int.class,List.class));}catch(ReflectiveOperationException e){throw new ExceptionInInitializerError(e);}}
 final EchoRound round;final Map<UUID,byte[]> kits=new LinkedHashMap<>();
 final Map<UUID,EchoPouch> pouches=new HashMap<>();final Map<UUID,Integer> used=new HashMap<>();final Map<UUID,Float> hp=new HashMap<>();final Map<UUID,String> nativeProfiles=new HashMap<>();final Map<UUID,Long> absent=new HashMap<>();
 private EchoEnvelope(EchoRound q){round=q;}
 private static WaveSevenReceipt marker(EchoEnvelope e){
   try{WaveSevenReceipt r=(WaveSevenReceipt)FACTORY.invokeExact(e.round.generation(), e.round.phase()==EchoRound.Phase.WON?4:1,(List)List.of());
       LIVE.put(r,e);return r;}catch(Throwable err){throw new IllegalStateException("R1 receipt ABI mismatch",err);}
 }
 static WaveSevenReceipt fresh(long gen,Collection<UUID> roster){return marker(new EchoEnvelope(new EchoRound(gen,roster)));}
 public static EchoEnvelope get(WaveSevenReceipt r){return r==null?null:LIVE.get(r);}
 public static boolean owns(WaveSevenReceipt r){return get(r)!=null;}
 public static boolean owns(RunState s){return s!=null&&owns(s.waveSeven);}
 public static boolean confirmed(WaveSevenReceipt r,long gen,Collection<UUID> roster,int wave,int target,int progress){
   var t=get(r);if(t==null||r.generation!=gen||t.round.generation()!=gen||roster==null||roster.size()!=t.round.owners().size()
        ||!t.round.owners().equals(new HashSet<>(roster)))return false;
   boolean won=t.round.certified(gen,roster);
   if(wave==8)return won&&r.stage==4;
   // 4 is R1's terminal progress ABI (not four simulated miniboss kills). Nothing unlocks it early.
   return wave==7&&target==4&&(won?r.stage==4&&progress==4:r.stage==1&&progress==0);
 }
 public static boolean recognizes(String text){return text!=null&&text.startsWith(PREFIX);}
 public static String store(WaveSevenReceipt r){
   var e=get(r);if(e==null)throw new IllegalArgumentException("Not a new VII receipt");
   try(var raw=new ByteArrayOutputStream();var out=new DataOutputStream(raw)){
    out.writeByte(2);out.writeLong(e.round.generation());out.writeByte(e.round.owners().size());
    for(UUID u:e.round.owners()){out.writeLong(u.getMostSignificantBits());out.writeLong(u.getLeastSignificantBits());}
    byte[] proof=e.round.save();out.writeShort(proof.length);out.write(proof);
    for(UUID u:e.round.owners()){
       byte[] kit=e.kits.getOrDefault(u,new byte[0]);out.writeInt(kit.length);out.write(kit);
       out.writeInt(e.used.getOrDefault(u,0));out.writeFloat(e.hp.getOrDefault(u,0f));out.writeLong(e.absent.getOrDefault(u,0L));
       byte[] p=e.nativeProfiles.getOrDefault(u,"").getBytes(java.nio.charset.StandardCharsets.UTF_8);if(p.length>8192)throw new IOException("Oversized echo profile");out.writeShort(p.length);out.write(p);e.pouches.getOrDefault(u,new EchoPouch()).write(out);
    }
    if(raw.size()>MAX)throw new IllegalArgumentException("Oversized echo checkpoint");
    return PREFIX+Base64.getEncoder().encodeToString(raw.toByteArray());
   }catch(IOException ex){throw new IllegalStateException(ex);}
 }
 private static final int MAX=4820000;
 public static WaveSevenReceipt read(String value){
  if(value==null||!value.startsWith(PREFIX)||value.length()>PREFIX.length()+4*((MAX+2)/3))throw new IllegalArgumentException("Wrong echo envelope");
  try(var in=new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(value.substring(PREFIX.length()))))){
   int format=in.readUnsignedByte();if(format!=1&&format!=2)throw new IOException("Wrong echo format");
   long gen=in.readLong();int n=in.readUnsignedByte();if(n<1||n>EchoRound.CAP)throw new IOException("Wrong group size");
   List<UUID> roster=new ArrayList<>(n);for(int i=0;i<n;i++)roster.add(new UUID(in.readLong(),in.readLong()));
   int pl=in.readUnsignedShort();if(pl>4096)throw new IOException("Oversize echo proof");byte[] p=new byte[pl];in.readFully(p);
   var e=new EchoEnvelope(EchoRound.load(p,gen,roster));for(UUID who:roster){int len=in.readInt();if(len<0||len>ShadowOutfit.CAP)throw new IOException("Oversize item kit");
    if(len>0){byte[] b=new byte[len];in.readFully(b);e.kits.put(who,b);}
    int used=in.readInt();if(used<0||used>100000)throw new IOException("Invalid spent projectiles");e.used.put(who,used);float hp=in.readFloat();long absent=in.readLong();int nativeLen=in.readUnsignedShort();if(nativeLen>8192||!Float.isFinite(hp)||hp<0||hp>10000||absent<0)throw new IOException("Invalid snapshot");
    byte[] raw=new byte[nativeLen];in.readFully(raw);String original=new String(raw,java.nio.charset.StandardCharsets.UTF_8);
    if(!Arrays.equals(raw,original.getBytes(java.nio.charset.StandardCharsets.UTF_8)))throw new IOException("Invalid profile encoding");
    if(len>0)e.hp.put(who,hp);if(!original.isEmpty())e.nativeProfiles.put(who,original);if(absent>0)e.absent.put(who,absent);
    if(format==2)e.pouches.put(who,EchoPouch.read(in));
    if(e.round.view(who).actor()!=null&&(len==0||original.isEmpty()))throw new IOException("Lost shadow kit/profile");
   }if(in.read()!=-1)throw new IOException("Trailing checkpoint");return marker(e);
  }catch(IOException|RuntimeException ex){throw new IllegalArgumentException("Invalid echo-only checkpoint",ex);}
 }
}

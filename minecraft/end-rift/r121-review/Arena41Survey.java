package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;import java.security.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.arguments.blocks.BlockStateParser;import net.minecraft.core.BlockPos;import net.minecraft.core.registries.Registries;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;
/** LAB ONLY; installs the exact reversible block plan in a disposable copy. No commands. */
public final class Arena41Survey implements DedicatedServerModInitializer{
 record Row(BlockPos p,BlockState start,BlockState end){}
 static final Map<String,BlockState> STATES=new HashMap<>();
 static void require(boolean b,String m){if(!b)throw new IllegalStateException(m);}
 static BlockState state(ServerLevel w,String key)throws Exception{var bs=STATES.get(key);if(bs==null){bs=BlockStateParser.parseForBlock(w.registryAccess().lookupOrThrow(Registries.BLOCK),key,false).blockState();STATES.put(key,bs);}return bs;}
 static byte[] checked(String path,String sha)throws Exception{var data=Files.readAllBytes(Path.of(path));require(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).equals(sha),"digest "+path);return data;}
 static BlockPos p(String[] row){return new BlockPos(Integer.parseInt(row[0]),Integer.parseInt(row[1]),Integer.parseInt(row[2]));}
 static void verify(ServerLevel w,Map<BlockPos,Row> rows,boolean after){for(var r:rows.values())require(w.getBlockEntity(r.p)==null&&w.getBlockState(r.p).equals(after?r.end:r.start),"state mismatch "+r.p+" actual="+w.getBlockState(r.p));}
 public void onInitializeServer(){ServerLifecycleEvents.SERVER_STARTED.register(s->{try{
   require(Files.readString(Path.of("arena-41-lab.marker")).equals("isolated-copy\n")&&s.getPlayerCount()==0,"isolated empty copy required");
   var w=s.overworld();boolean reverse=Boolean.getBoolean("qa.arena41.reverse");var map=new LinkedHashMap<BlockPos,Row>();for(int x=124;x<=132;x++)for(int z=124;z<=132;z++)w.getChunk(x,z);
   var data=Files.readAllBytes(Path.of("arena-cells.tsv"));
   String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
   boolean centerClear=digest.equals("684e35d4a38e7affc2d99d8ed18db88dada3c4abb6735351c49d037032919840");
   require(centerClear||digest.equals("16d34df43d53144b4c28f856b97882fec2f512b39875b2807decdc255d1fc8f2"),"unrecognized signed CAS plan");
   for(String l:new String(data,java.nio.charset.StandardCharsets.US_ASCII).lines().toList()){
    var a=l.split("\t");var p=p(a);require(p.getY()>=70&&p.getY()<=127&&Math.max(Math.abs(p.getX()-2048),Math.abs(p.getZ()-2048))<=41,"unsigned extent");
    require(map.put(p,new Row(p,state(w,a[3]),state(w,a[4])))==null,"duplicate source cell");
   }require(map.size()==(centerClear?45919:45918),"exact cell count");if(centerClear){var r=map.get(new BlockPos(2048,72,2048));require(r!=null&&r.start.equals(state(w,"minecraft:deepslate_tiles"))&&r.end.isAir(),"owner-approved center cell");require(w.getBlockState(new BlockPos(2048,71,2048)).equals(state(w,"minecraft:deepslate_tiles")),"unchanged real floor");}verify(w,map,reverse);
   for(var r:map.values())require(w.setBlock(r.p,reverse?r.start:r.end,2|16),"native setBlock rejected "+r.p);
   verify(w,map,!reverse);
   if(!reverse){
    int roof=0,wall=0;for(String l:new String(checked("arena-shell.tsv","31f63c0779b7220385fc0d97788392e08c5d7c86b192d10d8b3519ce5aec3a36"),java.nio.charset.StandardCharsets.US_ASCII).lines().toList()){
     var a=l.split("\t");var p=p(a);require(w.getBlockEntity(p)==null&&w.getBlockState(p).equals(state(w,a[3])),"new shell mismatch "+p);if(p.getY()==127)roof++;else wall++;
    }require(roof==6889&&wall==17986,"new shell coverage "+roof+"/"+wall);
    var a=new ArenaConfig("minecraft:overworld",2048.5,72,2048.5,41,2048.5,72,2048.5);
    var oldKeep=new HashSet<BlockPos>();for(var l:Files.readAllLines(Path.of("old-furnace-keep.tsv"))){var row=l.split("\t");if(row[4].equals("protected")&&p(row).getY()==71)oldKeep.add(p(row));}
    var seats=new HashMap<BlockPos,CalderaSurvey.Seat>();
    for(var e:CalderaSurvey.required(a).entrySet()){var pos=e.getKey();var prev=w.getBlockState(pos);
      boolean keep=oldKeep.contains(pos)||prev.hasBlockEntity()||!prev.getFluidState().isEmpty()||!CalderaBlueprint.priorAllowed(prev)||(pos.getY()==71&&prev.isAir())||
          pos.getX()==2007&&Math.abs(pos.getZ()-2048)<=5&&pos.getY()<=77||pos.getX()==2089&&Math.abs(pos.getZ()-2048)<=2&&pos.getY()<=78;
      seats.put(pos,new CalderaSurvey.Seat(prev,!keep));
    }
    CalderaSurvey.export(Path.of("draft-lower"),a,seats);
    System.out.println("ARENA41_SURVEY lowerRequired="+seats.size()+" roof="+roof+" wall="+wall+" portalPathPreserved=true");
   }
   s.saveEverything(true,true,false);
   String mark="ARENA41_CAS_PASS cells="+map.size()+" reverse="+reverse;Files.writeString(Path.of(reverse?"reverse.ok":"forward.ok"),mark);System.out.println(mark);
 }catch(Exception e){System.err.println("ARENA41_CAS_FAIL "+e.getMessage());}finally{s.halt(false);}});}
}

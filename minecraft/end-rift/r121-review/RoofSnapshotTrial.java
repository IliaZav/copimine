package qa.copimine.roof;
import java.nio.file.*;import java.util.*;import java.security.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;import net.minecraft.core.registries.Registries;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;
/** Disposable, test-only offline map migration; NOT a release mod and does not register commands. */
public final class RoofSnapshotTrial implements DedicatedServerModInitializer{
 record Row(BlockPos p,BlockState start,BlockState end){}
 static void require(boolean b,String m){if(!b)throw new IllegalStateException(m);}
 static final Map<String,BlockState> STATES=new HashMap<>();
 static BlockState state(ServerLevel w,String key)throws Exception{
   var val=STATES.get(key);if(val==null){val=BlockStateParser.parseForBlock(w.registryAccess().lookupOrThrow(Registries.BLOCK),key,false).blockState();STATES.put(key,val);}return val;
 }
 static void verify(ServerLevel w,Map<BlockPos,Row> rows,boolean after){for(var r:rows.values()){
  require(w.getBlockEntity(r.p)==null && w.getBlockState(r.p).equals(after?r.end:r.start),"state mismatch at "+r.p.toShortString());
 }}
 static byte[] checked(String path,String hash)throws Exception{var data=Files.readAllBytes(Path.of(path));require(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).equals(hash),"plan checksum");return data;}
 public void onInitializeServer(){ServerLifecycleEvents.SERVER_STARTED.register(s->{try{
   require(Files.readString(Path.of("roof-lab.marker")).equals("isolated-copy\n")&&s.getPlayerCount()==0,"isolated empty copy required");
   var w=s.overworld();var world=w.registryAccess().lookupOrThrow(Registries.BLOCK);boolean reverse="reverse".equals(System.getProperty("qa.roof.direction"));
   var refs=new LinkedHashMap<BlockPos,Row>();var protectedRows=new LinkedHashMap<BlockPos,Row>();
   for(boolean keep:List.of(false,true)){
    var lines=new String(checked(keep?"preserve.tsv":"roof-cas.tsv",keep?"5d096c3d8319d759d572ef6f2d7b9485f16674a45bc327235fffb7d7bbc87ddd":"5cfae3cfc61a00745557e3b8525ce5f01917264a6f9df0573d5a48c1fd035006"),java.nio.charset.StandardCharsets.US_ASCII).lines().toList();
    for(String line:lines){var v=line.split("\t");var p=new BlockPos(Integer.parseInt(v[0]),Integer.parseInt(v[1]),Integer.parseInt(v[2]));require(p.distSqr(new BlockPos(2048,p.getY(),2048))<=62*62&&p.getY()>=114&&p.getY()<=132,"outside named roof");
     var a=state(w,v[3]);var b=keep?a:state(w,v[4]);var dest=keep?protectedRows:refs;require(dest.put(p,new Row(p,a,b))==null,"duplicate");}
   }
   require(refs.size()==26420&&protectedRows.size()==1328&&Collections.disjoint(refs.keySet(),protectedRows.keySet()),"slice size/overlap");
   for(int x=124;x<=131;x++)for(int z=124;z<=131;z++)w.getChunk(x,z);
   verify(w,refs,reverse);verify(w,protectedRows,false);
   for(var row:refs.values())require(w.setBlock(row.p,reverse?row.start:row.end,2|16),"native setBlock failed at "+row.p.toShortString());
   verify(w,refs,!reverse);verify(w,protectedRows,false);
   s.saveEverything(true,true,false);
   String marker="R121_ROOF_SNAPSHOT_PASS reverse="+reverse+" cells="+refs.size()+" protected="+protectedRows.size();
   Files.writeString(Path.of("roof-"+(reverse?"reversed":"forward")+".ok"),marker);System.out.println(marker);
  }catch(Exception e){System.err.println("R121_ROOF_SNAPSHOT_FAIL "+e.getMessage());}finally{s.halt(false);}
 });}
}

package me.copimine.fabric.test;
import java.io.*;import java.util.*;import java.util.zip.*;import java.security.*;
import net.minecraft.commands.arguments.blocks.BlockStateParser;import net.minecraft.core.BlockPos;import net.minecraft.core.registries.Registries;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.phys.Vec3;
/** Disposable LAB preimage only: lock SHA, world name, explicit local marker, empty player list. */
final class ArenaR7{
 static Vec3 install(ServerLevel world)throws Exception{
  if(!Boolean.getBoolean("copimine.echo.test")||!java.nio.file.Files.isRegularFile(java.nio.file.Path.of("E2-LAB-ONLY"))||!world.getServer().getPlayerList().getPlayers().isEmpty()
       ||!world.getServer().getWorldData().getLevelName().equals("echo-cycle-disposable"))throw new IllegalStateException("R7 must only be authored on the empty disposable LAB world");
  byte[] bytes;try(var gzip=new GZIPInputStream(ArenaR7.class.getResourceAsStream("/r7-blocks.tsv.gz"))){bytes=gzip.readAllBytes();}
  String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));if(!sha.equals("33f4d21006212b069d7dc5a73dac5f3fb4b72e2208a28dd47dc18f7c67646fa3"))throw new IllegalStateException("R7 signature mismatch");
  Map<String,BlockState> known=new HashMap<>();record Cell(BlockPos pos,BlockState block){}
  var cells=new ArrayList<Cell>(96000);
  try(var rd=new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes),java.nio.charset.StandardCharsets.UTF_8))){
   if(!"x y z role expected_registry_state".equals(rd.readLine()))throw new IOException("R7 format");
   for(String line;(line=rd.readLine())!=null;){String[] s=line.split(" ");BlockPos p=new BlockPos(Integer.parseInt(s[0]),Integer.parseInt(s[1]),Integer.parseInt(s[2]));
    BlockState b=known.get(s[4]);if(b==null){b=BlockStateParser.parseForBlock(world.registryAccess().lookupOrThrow(Registries.BLOCK),s[4],false).blockState();known.put(s[4],b);}
    cells.add(new Cell(p,b));}
  }
  if(cells.size()!=95064)throw new IOException("R7 count");for(Cell c:cells){world.getChunkAt(c.pos);world.setBlock(c.pos,c.block,Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS);}
  int verified=0;for(Cell c:cells){if(!world.getBlockState(c.pos).equals(c.block))throw new IOException("R7 mismatch "+c.pos);verified++;}
  // Reference layout contains no lamps before phase III. Eight removable *fixture-only* lanterns
  // make the camera neutral; no authored block or participant collision volume is replaced.
  for(int x:new int[]{-21,-7,7,21})for(int z:new int[]{-26,26}){var p=new BlockPos(x,77,z);if(world.getBlockState(p).isAir())world.setBlock(p,Blocks.SHROOMLIGHT.defaultBlockState(),Block.UPDATE_CLIENTS);}
  System.out.println("E2_R7 confirmed="+verified+" side=56 outer=112 floor=72 ceiling=106 SHA256="+sha+" disposableLighting=8");
  return new Vec3(.5,72,.5);
 }
}

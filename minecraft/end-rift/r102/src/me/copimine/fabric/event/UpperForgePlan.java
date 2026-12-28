package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Optional, strictly surveyed physical lining for the upper story of the existing author square.
 * No drawing, synthetic block entities, floor, generation, world writes, or second recovery protocol.
 * The combined plan is applied, compared and restored by the unchanged native FurnaceLease/WAL.
 */
public final class UpperForgePlan {
 private UpperForgePlan() {}
 static final String LOWER="7921645d64ade37759f791ec320fb44cf94034f3bc416b960b36d028dc1b538c", UPPER="6885693f5db5b26ce706f8d8db2d2a77fe85ec618390e79314eba46f50f02ac5", BRIDGE="e7a538683830bd6dd25580f7bc0c535521c25bf0625320da0b00d6202e3a7cba", KEEP="8cf2c09dd70012d6ae2c9286257d34959ef424a0a9da271152f750cc5754c6c5";
 static final int C=2048, R=34, N=9113;
 static final String SETTINGS="upper-forge-v1.properties", DATA="upper-forge-v1.tsv";
 static final Set<String> STONE=Set.of("minecraft:deepslate_bricks","minecraft:deepslate_tiles"), HOT=Set.of("minecraft:nether_bricks","minecraft:cracked_nether_bricks","minecraft:polished_blackstone_bricks","minecraft:cracked_polished_blackstone_bricks","minecraft:polished_basalt","minecraft:smooth_basalt","minecraft:chiseled_nether_bricks","minecraft:red_nether_bricks");
 static boolean inUpper(BlockPos p){int d=Math.max(Math.abs(p.getX()-C),Math.abs(p.getZ()-C));return p.getY()>=96 && p.getY()<=112 && (d==R || p.getY()==112 && d<R);}
 static void require(boolean valid,String detail)throws IOException{if(!valid)throw new IOException("Upper forge: "+detail);}
 static byte[] checked(Path p,String sha,int max)throws IOException{require(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS),"missing regular "+p.getFileName());var b=ArenaPhaseBridge.read(p,max);require(sha.equals(ArenaPhaseBridge.sha(b)),"unexpected contents of "+p.getFileName());return b;}
 static String[] lines(byte[] raw){return new String(raw,StandardCharsets.UTF_8).split("\\R");}
 static BlockPos pos(String[] a,int i)throws IOException{try{return new BlockPos(Integer.parseInt(a[i]),Integer.parseInt(a[i+1]),Integer.parseInt(a[i+2]));}catch(RuntimeException e){throw new IOException("Upper forge: invalid coordinate",e);}}
 static int beat(BlockPos p){int dx=p.getX()-C,dz=p.getZ()-C,r=Math.max(Math.abs(dx),Math.abs(dz));if(p.getY()==112&&r<R)return 424+2*(33-r)+Math.floorMod(Math.abs(dx)+Math.abs(dz),8);int u=Math.abs(dx)==R?dz:dx;return 239+4*(p.getY()-96)+2*Math.floorMod(u+34,8)+(u+34)/8;}
 static FurnaceLease.Plan extend(FurnaceLease.Plan base)throws IOException{
  if(base==null)return null;Path dir=base.dir(),cfg=dir.resolve(SETTINGS);
  if(!Files.exists(cfg,LinkOption.NOFOLLOW_LINKS))return base;
  require(Files.isRegularFile(cfg,LinkOption.NOFOLLOW_LINKS),"nonregular settings");var opts=ArenaPhaseBridge.props(cfg);if("false".equals(opts.getProperty("enabled")))return base;
  require("true".equals(opts.getProperty("enabled"))&&"1".equals(opts.getProperty("schema"))&&"caldera-a-upper-square".equals(opts.getProperty("template")),"wrong profile");
  require(LOWER.equals(base.hash())&&LOWER.equals(opts.getProperty("lowerSha256"))&&UPPER.equals(opts.getProperty("upperSha256"))&&BRIDGE.equals(opts.getProperty("collapseSha256"))&&KEEP.equals(opts.getProperty("preserveSha256")),"unrecognized signed masks");
  var a=base.arena();require(a.x()==2048.5&&a.y()==72&&a.z()==2048.5&&a.world().equals("minecraft:overworld")&&a.radius()==R&&base.rows().size()==16626,"wrong arena/lower plan");
  // New binaries must finish an *existing* lower-only WAL under its original exact identity.
  // Native reconcile still validates all 8 fields/owner/generation. Never adopt a foreign journal.
  Path wal=dir.resolve(FurnaceLease.WAL);if(Files.exists(wal,LinkOption.NOFOLLOW_LINKS)){
   require(Files.isRegularFile(wal,LinkOption.NOFOLLOW_LINKS),"nonregular journal");String[] f=new String(ArenaPhaseBridge.read(wal,4096),StandardCharsets.UTF_8).strip().split("\\t",-1);
   String original="1\t"+(f.length==8?f[1]:"")+"\t"+a.world()+"\t"+a.x()+"\t"+a.y()+"\t"+a.z()+"\t"+a.radius()+"\t"+LOWER;
   if(f.length==8&&String.join("\t",f).equals(original))return base;
  }
  var bridgeDir=dir.resolveSibling("arena-phase-bridge");var bridgeCfg=ArenaPhaseBridge.props(bridgeDir.resolve("phase-bridge.properties"));require("true".equals(bridgeCfg.getProperty("enabled"))&&BRIDGE.equals(bridgeCfg.getProperty("maskSha256")),"collapse ownership inactive");
  var eligible=new HashMap<BlockPos,String>();for(String line:lines(checked(bridgeDir.resolve("phase-bridge-mask.tsv"),BRIDGE,4<<20))){var t=line.split("\\t",-1);require(t.length==6,"malformed collapse row");var p=pos(t,1);if(inUpper(p))require(eligible.put(p,t[5])==null,"ambiguous collapse owner at "+p);}
  require(eligible.size()==N,"incomplete collapse survey");var blocked=new HashSet<BlockPos>();for(String line:lines(checked(dir.resolve("furnace-preserve.tsv"),KEEP,64<<10))){var t=line.split("\\t",-1);require(t.length==5,"bad preserve row");blocked.add(pos(t,0));}require(blocked.size()==33,"wrong protected set");
  var rows=new ArrayList<>(base.rows());var index=new HashMap<>(base.index());var states=new HashMap<String,BlockState>();int lamps=0,count=0;
  for(String line:lines(checked(dir.resolve(DATA),UPPER,1<<20))){var t=line.split("\\t",-1);require(t.length==5,"bad upper row");var p=pos(t,0);String prior=t[3],hot=t[4];boolean lamp=prior.equals("minecraft:sea_lantern");require(inUpper(p)&&!blocked.contains(p)&&prior.equals(eligible.remove(p))&&!index.containsKey(p),"outside/duplicate/protected position "+p);require(lamp?hot.equals("minecraft:shroomlight"):STONE.contains(prior)&&HOT.contains(hot),"unexpected surface or light");
   if(lamp)lamps++;if(!states.containsKey(prior))states.put(prior,ArenaPhaseBridge.parse(prior));if(!states.containsKey(hot))states.put(hot,ArenaPhaseBridge.parse(hot));var c=new FurnaceLease.Cell(p,states.get(prior),states.get(hot),beat(p));rows.add(c);index.put(p,c);count++;
  }
  require(eligible.isEmpty()&&count==N&&lamps==449&&rows.size()==25739&&index.size()==rows.size(),"not an exact, complete covering");rows.sort(Comparator.comparingInt(FurnaceLease.Cell::at).thenComparingInt(c->c.pos().getY()).thenComparingInt(c->c.pos().getX()).thenComparingInt(c->c.pos().getZ()));
  String identity=ArenaPhaseBridge.sha(("caldera-a-upper-v1\n"+LOWER+"\n"+UPPER+"\n"+BRIDGE+"\n"+KEEP+"\n").getBytes(StandardCharsets.UTF_8));return new FurnaceLease.Plan(a,identity,List.copyOf(rows),Map.copyOf(index),dir);
 }
}

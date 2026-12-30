package me.copimine.fabric.event;
import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.util.*;import java.io.*;
import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;
/** Exact fully surveyed enlarged Caldera A. Uses the same approved palette and recovery mechanism. */
final class UpperForge41 {
 static final String LOWER="b16da93f7c1a79e944e8d270bca114fb3486a1797f0bc695f40a664786008644",
 KEEP="fc4d722ba8453318dfab643b37f4d79857fdee15383505273531365b07dc0e73",
 UPPER="305c07ecfb3e6f477d030295e75c10ec78c8f34ba9841db5975f559b33a5f88f";
 static int beat(BlockPos p){int x=(int)Math.round((p.getX()-2048)*34./41),z=(int)Math.round((p.getZ()-2048)*34./41),r=Math.max(Math.abs(x),Math.abs(z));
  if(p.getY()==127&&r<34)return 424+2*(33-r)+Math.floorMod(Math.abs(x)+Math.abs(z),8);
  int u=Math.abs(x)>=Math.abs(z)?z:x, y=Math.min(15,Math.round((p.getY()-96)*15f/30));return 239+4*y+2*Math.floorMod(u+34,8)+(u+34)/8;
 }
 static FurnaceLease.Plan extend(FurnaceLease.Plan plan)throws IOException{
  var a=plan.arena();var dir=plan.dir();var base=CompactArena41.checked(dir.getParent(),a);
  UpperForgePlan.require(LOWER.equals(plan.hash())&&plan.rows().size()==22625,"exact compact lower plan");
  var p=ArenaPhaseBridge.props(dir.resolve("upper-forge-41.properties"));
  UpperForgePlan.require("1".equals(p.getProperty("schema"))&&"true".equals(p.getProperty("enabled"))&&"caldera-a-upper-41".equals(p.getProperty("template"))&&
   LOWER.equals(p.getProperty("lowerSha256"))&&KEEP.equals(p.getProperty("preserveSha256"))&&UPPER.equals(p.getProperty("upperSha256"))&&CompactArena41.SHELL.equals(p.getProperty("shellSha256")),"unrecognized exact compact upper profile");
  byte[] preserved=UpperForgePlan.checked(dir.resolve("furnace-preserve.tsv"),KEEP,65536);
  var keep=new HashSet<BlockPos>();for(var line:UpperForgePlan.lines(preserved)){var q=line.split("\t");UpperForgePlan.require(q.length==5&&keep.add(UpperForgePlan.pos(q,0)),"preserve row");}UpperForgePlan.require(keep.size()==84,"preserve count");
  var expected=new HashMap<BlockPos,String>();for(var line:UpperForgePlan.lines(UpperForgePlan.checked(base.resolve("shell.tsv"),CompactArena41.SHELL,2000000))){
    var q=line.split("\t");UpperForgePlan.require(q.length==4,"shell row");var pos=UpperForgePlan.pos(q,0);if(pos.getY()<96)continue;
    int r=Math.max(Math.abs(pos.getX()-2048),Math.abs(pos.getZ()-2048));
    UpperForgePlan.require(pos.getY()<=127&&r<=41&&(r==41||pos.getY()==127)&&expected.put(pos,q[3])==null,"unsigned upper shell geometry");
  }UpperForgePlan.require(expected.size()==17057,"incomplete compact shell");
  var rows=new ArrayList<>(plan.rows());var index=new HashMap<>(plan.index());var states=new HashMap<String,BlockState>();int lamps=0;
  for(var line:UpperForgePlan.lines(UpperForgePlan.checked(dir.resolve("upper-forge-41.tsv"),UPPER,2000000))){
   var q=line.split("\t");UpperForgePlan.require(q.length==5,"upper row");var pos=UpperForgePlan.pos(q,0);String prev=q[3],hot=q[4];boolean light=prev.equals("minecraft:sea_lantern");
   UpperForgePlan.require(prev.equals(expected.remove(pos))&&!keep.contains(pos)&&!index.containsKey(pos),"outside/overlap compact upper");
   UpperForgePlan.require(light?hot.equals("minecraft:shroomlight"):UpperForgePlan.STONE.contains(prev)&&UpperForgePlan.HOT.contains(hot),"unsafe upper material");
   if(light)lamps++;if(!states.containsKey(prev))states.put(prev,ArenaPhaseBridge.parse(prev));if(!states.containsKey(hot))states.put(hot,ArenaPhaseBridge.parse(hot));
   var cell=new FurnaceLease.Cell(pos,states.get(prev),states.get(hot),beat(pos));rows.add(cell);index.put(pos,cell);
  }
  UpperForgePlan.require(expected.isEmpty()&&rows.size()==39682&&index.size()==39682&&lamps==998,"incomplete enlarged upper geometry");
  rows.sort(Comparator.comparingInt(FurnaceLease.Cell::at).thenComparingInt(c->c.pos().getY()).thenComparingInt(c->c.pos().getX()).thenComparingInt(c->c.pos().getZ()));
  String id=ArenaPhaseBridge.sha(("caldera-a-upper-41\n"+LOWER+"\n"+UPPER+"\n"+CompactArena41.SHELL+"\n"+KEEP+"\n").getBytes(StandardCharsets.UTF_8));
  return new FurnaceLease.Plan(a,id,List.copyOf(rows),Map.copyOf(index),dir);
 }
}

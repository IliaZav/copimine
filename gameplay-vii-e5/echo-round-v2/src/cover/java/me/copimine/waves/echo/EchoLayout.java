package me.copimine.waves.echo;
import java.nio.file.*;import java.util.*;import java.io.*;import java.security.*;
import me.copimine.fabric.event.*;
/** Narrow, read-only VII boundary, intentionally does not install WaveFlow or alter I–VI.
 * An operator must already have bound this exact layout and world. Never guesses or creates config. */
final class EchoLayout{
 final double half,bottom,top;
 EchoLayout(double h,double b,double t){half=h;bottom=b;top=t;}
 private static ArenaConfig cachedArena;private static EchoLayout cached;private static long checked=-100;
 static EchoLayout read(RiftService service){
  var arena=service.arena();long tm=service.bossTick();if(arena!=null&&cachedArena==arena&&tm>=checked&&tm-checked<40)return cached;cachedArena=arena;checked=tm;cached=null;
  try{if(arena==null)return null;Path dir=service.dir();Path conf=dir.resolve("arena.properties"),layout=dir.resolve("wave-flow.properties");
   if(!Files.isRegularFile(conf,LinkOption.NOFOLLOW_LINKS)||!Files.isRegularFile(layout,LinkOption.NOFOLLOW_LINKS)||Files.size(conf)>32768||Files.size(layout)>16384||!arena.equals(ArenaConfig.load(conf)))return null;
   Properties actual=new Properties(),profile=new Properties();byte[] raw=Files.readAllBytes(layout);try(var c=Files.newInputStream(conf);var p=new ByteArrayInputStream(raw)){actual.load(c);profile.load(p);}
   String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
   if(!sha.equals(actual.getProperty("waveFlowSha256"))||!UUID.fromString(actual.getProperty("waveFlowLayout")).equals(UUID.fromString(profile.getProperty("layout")))||!"1".equals(profile.getProperty("format")))return null;
   double h=Double.parseDouble(profile.getProperty("smallHalf")),b=Double.parseDouble(profile.getProperty("smallMinY")),t=Double.parseDouble(profile.getProperty("smallMaxY"));
   if(!Double.isFinite(h)||!Double.isFinite(b)||!Double.isFinite(t)||h<2||h>arena.radius()||b< -128||t>256||t<=b+2)return null;cached=new EchoLayout(h,b,t);
  }catch(Exception invalid){return null;}return cached;
 }
 boolean inside(boolean round,double x,double y,double z){return !round&&y>=bottom&&y<top&&Math.abs(x)<half&&Math.abs(z)<half;}
}

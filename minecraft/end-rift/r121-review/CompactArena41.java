package me.copimine.fabric.event;
import java.io.*;import java.nio.file.*;import java.util.*;
/** Exact owner-approved compact 83x83 authored fixture. Old outer plans remain legacy-only. */
final class CompactArena41{
 static final String SHELL="31f63c0779b7220385fc0d97788392e08c5d7c86b192d10d8b3519ce5aec3a36",GATE="4a0e45241877eed482743b4db737f26bf2258d34d54182dc22c362d26bf21d39";
 static boolean exact(ArenaConfig a){return a!=null&&a.radius()==41&&a.world().equals("minecraft:overworld")&&a.x()==2048.5&&a.y()==72&&a.z()==2048.5;}
 static Path checked(Path dir,ArenaConfig a)throws IOException{
  if(!exact(a))throw new IOException("wrong compact arena identity");
  Path p=dir.resolve("compact-arena");Properties q=ArenaPhaseBridge.props(p.resolve("compact.properties"));
  ArenaPhaseBridge.ok(q.getProperty("schema","").equals("1")&&q.getProperty("enabled","").equals("true")&&a.world().equals(q.getProperty("dimension"))&&a.x()==ArenaPhaseBridge.num(q,"centerX")&&a.y()==ArenaPhaseBridge.num(q,"centerY")&&a.z()==ArenaPhaseBridge.num(q,"centerZ")&&ArenaPhaseBridge.integer(q,"radius")==41&&ArenaPhaseBridge.integer(q,"roofY")==127,"compact geometry identity");
  ArenaPhaseBridge.ok(SHELL.equals(ArenaPhaseBridge.digest(q,"shellSha256"))&&SHELL.equals(ArenaPhaseBridge.sha(ArenaPhaseBridge.read(p.resolve("shell.tsv"),2000000))),"compact shell drift");
  ArenaPhaseBridge.ok(GATE.equals(ArenaPhaseBridge.digest(q,"gateSha256"))&&GATE.equals(ArenaPhaseBridge.sha(ArenaPhaseBridge.read(dir.resolve("iv-abyss/iv-victory-gate.tsv"),16000))),"compact victory gate drift");
  return p;
 }
 static ArenaConfig exit(Path dir,ArenaConfig a)throws IOException{
  checked(dir,a);var q=ArenaPhaseBridge.props(dir.resolve("iv-abyss").resolve("iv-victory-gate.properties"));
  ArenaPhaseBridge.ok("true".equals(q.getProperty("enabled"))&&GATE.equals(ArenaPhaseBridge.digest(q,"maskSha256"))&&ArenaPhaseBridge.integer(q,"arenaRadius")==58,"legacy exit identity");
  // Only for the existing verified OUTER EXIT gate's match(). No combat ever uses this object.
  return new ArenaConfig(a.world(),a.x(),a.y(),a.z(),58,a.coreX(),a.coreY(),a.coreZ());
 }
 static boolean pledge(ArenaPhaseBridge.Plan legacy,RiftService r)throws IOException{
  if(!exact(r.arena()))return legacy!=null;
  checked(r.dir(),r.arena());return legacy==null&&ArenaPhaseBridge.canNewAttempt(r);
 }
 static int lowerLimit(int old,ArenaConfig a){return exact(a)&&old==21000?23000:old;}
 static double roofRay(double old,ArenaConfig a){return exact(a)?60.5:old;}
 static double height(ArenaConfig a){return exact(a)?55:40;}
}

package me.copimine.fabric.anticheat;
import java.nio.file.*;
import java.util.UUID;
import com.google.gson.JsonObject;
public final class WatchlistStoreTest {
 static void check(boolean b,String text){if(!b)throw new AssertionError(text);}
 public static void main(String[] args)throws Exception{
  Path file=Path.of(args[0]);long now=System.currentTimeMillis();UUID a=UUID.randomUUID(),b=UUID.randomUUID();
  try(var w=new WatchlistStore(file)){
   check(!w.active(a),"initial");
   check(!w.flag(a,"Fixture","CLIENT_REPORT","",null,now),"client attribution rejected");
   check(w.flag(a,"Fixture","COMBAT_REACH","reach=6 aura=2","dist=5.1 max=3.0 pos=(100,64,200) password=SECRET",now),"opened");
   check(!w.flag(a,"Fixture","MOVE_TIMER","speed=2","moveRate=58.0/20t ping=47",now+1),"duplicate not new");
   for(int i=0;i<130;i++) w.sample(a,now+i*5000,3.8,.2,6,47,2,true,"survival");
   w.sample(b,now,999,999,999,999,999,false,"invalid");
   JsonObject x=w.dossier(a,now+130*5000).getAsJsonObject("watch");
   check(x.getAsJsonArray("samples").size()<=120,"sample limit");
   check(x.getAsJsonArray("flags").size()==2,"flags");
   check(!x.toString().contains("SECRET")&&!x.toString().contains("\"pos\""),"privacy");
   check(!w.clear(a,1,now),"stale clear");
   check(w.clear(a,2,now),"clear");
   check(!w.active(a),"cleared");
   check(w.flag(a,"Fixture","COMBAT_REACH","reach=1","dist=3.8 max=3.1",now+2),"reopened");
   check(w.dossier(b,now).get("watch").isJsonNull(),"unwatched not tracked");
  }
  try(var w=new WatchlistStore(file)){
   check(w.active(a),"persistent reopen");
   var x=w.dossier(a,now).getAsJsonObject("watch");
   check(x.get("revision").getAsLong()==4&&x.getAsJsonArray("flags").size()==3,"persistent revision/evidence");
   check(w.clear(a,4,now),"persistent clear");
  }
  try(var w=new WatchlistStore(file)){check(!w.active(a),"persistent inactive");}
  Files.writeString(file,"broken test evidence");
  try(var w=new WatchlistStore(file)){check(!w.available(),"malformed state unavailable");check(!w.flag(a,"Fixture","MOVE_SPEED","speed=1","h=.2",now),"do not overwrite corrupted evidence");}
  check(Files.readString(file).equals("broken test evidence"),"corrupt evidence preserved");
  System.out.println("WATCHLIST_STORE PASS bounded privacy, unknown client ignored, clears/reopens, restart preserved, malformed file preserved");
 }
}


package me.copimine.fabric.anticheat;
import com.google.gson.*;
import java.util.List;
/** Typed projection only. Unknown fields never leave the game server, including for old incidents. */
public final class AppealView {
  private AppealView(){}
  static void scalars(JsonObject dst, JsonObject src, String... names){
    for(String k:names){JsonElement e=src.get(k); if(e!=null && e.isJsonPrimitive()) dst.add(k,e.deepCopy());}
  }
  public static JsonObject project(JsonObject src,boolean opt){
    JsonObject out=new JsonObject();scalars(out,src,"appealCode","createdAt","playerUuid","playerName","dimension","posX","posY","posZ","ruleCode","reason","banDurationDays");
    if(!opt)return out;
    scalars(out,src,"launcherVersion");JsonArray mods=new JsonArray();
    if(src.has("reportedMods")&&src.get("reportedMods").isJsonArray())for(var e:src.getAsJsonArray("reportedMods")){
      if(mods.size()>=256)break;
      if(e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString()&&e.getAsString().matches("[A-Za-z0-9_.+@:=/-]{1,100}")&&!e.getAsString().contains("/"))mods.add(e.getAsString());
    }
    out.add("reportedMods",mods);JsonArray samples=new JsonArray();
    if(src.has("behaviorTimeline60s")&&src.get("behaviorTimeline60s").isJsonArray())for(var e:src.getAsJsonArray("behaviorTimeline60s")){
      if(samples.size()>=120)break;if(!e.isJsonObject())continue;
      JsonObject rec=new JsonObject();scalars(rec,e.getAsJsonObject(),"tick","dim","x","y","z","speedBps","onGround","attacks20t","pingMs");samples.add(rec);
    }
    out.add("behaviorTimeline60s",samples);return out;
  }
}

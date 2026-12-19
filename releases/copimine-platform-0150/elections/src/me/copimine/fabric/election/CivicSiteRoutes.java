package me.copimine.fabric.election;

import com.google.gson.JsonObject;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/** Fixed native bridge adapter. POST dispatch occurs on the authoritative server thread. */
public final class CivicSiteRoutes {
    private static final String BASE="/api/v1/site/election";
    private CivicSiteRoutes(){}
    public static boolean ownsRead(String path){return BASE.equals(path);}
    public static boolean ownsWrite(String path){return (BASE+"/admin").equals(path)||(BASE+"/action").equals(path);}
    public static ElectionModule.BridgeReply read(){return ElectionModule.publicBridge();}
    public static ElectionModule.BridgeReply write(MinecraftServer server,String path,JsonObject body){
        try {
            var actor=server.getPlayerList().getPlayer(uuid(body,"actorUuid"));
            if(!ElectionMenus.operator(actor))return fail(403,"election_actor_forbidden");
            if((BASE+"/admin").equals(path)){
                if(!Set.of("actorUuid","beforeRevision").containsAll(body.keySet()))
                    return fail(400,"election_invalid_action");
                return ElectionModule.adminBridge(actor,body.has("beforeRevision")?number(body,"beforeRevision"):0);
            }
            if(!(BASE+"/action").equals(path)||!Set.of("actorUuid","operationId","expectedRevision","action","reason","subject").containsAll(body.keySet()))
                return fail(400,"election_invalid_action");
            return ElectionModule.actionBridge(actor,uuid(body,"operationId"),number(body,"expectedRevision"),
                    text(body,"action",32),body.has("subject")?uuid(body,"subject"):null,text(body,"reason",200));
        } catch(IllegalArgumentException e){return fail(400,"election_invalid_action");}
    }
    private static String text(JsonObject body,String key,int length){
        var v=body.get(key);
        if(v==null||!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isString())throw new IllegalArgumentException();
        var value=v.getAsString();
        if(value.length()==0||value.length()>length||value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException();
        return value;
    }
    private static UUID uuid(JsonObject body,String key){
        var value=text(body,key,36);var id=UUID.fromString(value);
        if(!id.toString().equals(value))throw new IllegalArgumentException();
        return id;
    }
    private static long number(JsonObject body,String key){
        var v=body.get(key);
        if(v==null||!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException();
        var value=v.getAsString();
        if(!value.matches("0|[1-9][0-9]{0,15}"))throw new IllegalArgumentException();
        long exact=Long.parseLong(value);
        if(exact>9_007_199_254_740_991L)throw new IllegalArgumentException();
        return exact;
    }
    private static ElectionModule.BridgeReply fail(int status,String code){
        return new ElectionModule.BridgeReply(status,java.util.Map.of(),code);
    }
}

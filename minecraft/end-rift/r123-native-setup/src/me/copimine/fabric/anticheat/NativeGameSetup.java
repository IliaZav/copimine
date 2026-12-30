package me.copimine.fabric.anticheat;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.auth.GameSetupWire;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/** Server-side authenticated connection owns the setup challenge. Client supplies only salted hash and length. */
public final class NativeGameSetup implements DedicatedServerModInitializer {
 private static final Gson JSON=new Gson();
 private static final SecureRandom RNG=new SecureRandom();
 private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
 private static final Map<UUID,State> states=new HashMap<>();
 private static int ticks;
 private static final String TOKEN=System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
 private static final String PORT=System.getenv().getOrDefault("COPIMINE_GAME_SETUP_SITE_PORT","8001");
 private static final boolean CONFIGURED=TOKEN!=null&&TOKEN.matches("[A-Za-z0-9._~+/-]{32,160}")&&PORT.matches("[0-9]{2,5}");
 private static final class State {final ServerPlayer player;final String ticket,challenge;String salt="";boolean pending=true,done=false,busy=false;long next=0;State(ServerPlayer p,String t){player=p;ticket=t;byte[] rnd=new byte[32];RNG.nextBytes(rnd);challenge=HexFormat.of().formatHex(rnd);}}
 private static boolean admitted(ServerPlayer p){return p!=null&&!p.hasDisconnected()&&p.level().getServer().getPlayerList().getPlayer(p.getUUID())==p&&AuthModule.required()&&AuthModule.isAuthenticated(p)&&!ServerAntiCheat.isSyntheticPeer(p)&&ServerAntiCheat.admitted(true,p)&&LaunchAccess.acceptedTicket(p.getUUID())!=null;}
 private static boolean current(State s){return states.get(s.player.getUUID())==s&&admitted(s.player)&&s.ticket.equals(LaunchAccess.acceptedTicket(s.player.getUUID()));}
 @Override public void onInitializeServer(){
  ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{UUID id=handler.player.getUUID();states.remove(id);LaunchAccess.clearAcceptedTicket(id);});
  ServerTickEvents.END_SERVER_TICK.register(server->{if(!CONFIGURED||(++ticks%20)!=0)return;for(ServerPlayer p:server.getPlayerList().getPlayers()){
    if(!admitted(p))continue;State s=states.get(p.getUUID());if(s==null||s.player!=p){s=new State(p,LaunchAccess.acceptedTicket(p.getUUID()));states.put(p.getUUID(),s);request(server,s,"start","",0);}else if(!s.done&&s.pending&&!s.busy&&s.salt.isEmpty()&&System.currentTimeMillis()>=s.next)request(server,s,"start","",0);
  }});
  ServerPlayNetworking.registerGlobalReceiver(GameSetupWire.Submit.ID,(payload,ctx)->ctx.server().execute(()->{State s=states.get(ctx.player().getUUID());if(s==null||s.player!=ctx.player()||!current(s)||s.done||s.busy||s.salt.isEmpty())return;String hash=payload.passwordHash();if(!hash.matches("\\$SHA\\$"+s.salt+"\\$[0-9a-f]{64}")||payload.length()<10||payload.length()>64){prompt(s,"Пароль должен содержать от 10 до 64 символов.");return;}request(ctx.server(),s,"complete",hash,payload.length());}));
 }
 private static void prompt(State s,String message){if(current(s)&&ServerPlayNetworking.canSend(s.player,GameSetupWire.Prompt.ID))ServerPlayNetworking.send(s.player,new GameSetupWire.Prompt(true,s.salt,message));}
 private static void request(MinecraftServer server,State s,String phase,String hash,int length){
  if(!current(s)||s.busy)return;s.busy=true;JsonObject data=new JsonObject();data.addProperty("phase",phase);data.addProperty("ticketHash",s.ticket);data.addProperty("challenge",s.challenge);data.addProperty("mcName",s.player.getGameProfile().name());data.addProperty("mcUuid",s.player.getUUID().toString());if(!hash.isEmpty()){data.addProperty("passwordHash",hash);data.addProperty("length",length);}
  HttpRequest req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+PORT+"/api/internal/native-game-setup/v1")).header("Authorization","Bearer "+TOKEN).header("Content-Type","application/json").timeout(Duration.ofSeconds(25)).POST(HttpRequest.BodyPublishers.ofString(JSON.toJson(data))).build();
  HTTP.sendAsync(req,HttpResponse.BodyHandlers.ofString()).whenComplete((res,error)->server.execute(()->{if(!current(s))return;s.busy=false;if(error!=null||res==null||res.statusCode()>=500){s.next=System.currentTimeMillis()+5000;if(phase.equals("complete"))prompt(s,"Не удалось завершить. Повторите или переподключитесь через лаунчер.");return;}
   if(res.statusCode()!=200){if(phase.equals("start")){s.done=true;return;}prompt(s,"Допуск или пароль не принят. Переподключитесь через лаунчер.");return;}
   try{JsonObject result=JSON.fromJson(res.body(),JsonObject.class);if(!result.get("ok").getAsBoolean())throw new IllegalStateException();if(result.get("complete").getAsBoolean()){s.done=true;s.pending=false;if(ServerPlayNetworking.canSend(s.player,GameSetupWire.Prompt.ID))ServerPlayNetworking.send(s.player,new GameSetupWire.Prompt(false,"",""));s.player.sendSystemMessage(Component.literal("Игровой профиль подтверждён. Пароль сохранён."));return;}String salt=result.get("salt").getAsString();if(!salt.matches("[0-9a-f]{16}"))throw new IllegalStateException();s.salt=salt;prompt(s,"");}catch(Exception ignored){s.next=System.currentTimeMillis()+5000;}
  }));
 }
}


package me.copimine.fabric.admin;
import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import me.copimine.fabric.anticheat.AppealDossier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.*;
public final class GuardTrial107 implements DedicatedServerModInitializer {
 static final String CODE="CM-AC-D12345",USER="4bac25cc-c7b2-45c8-be4b-c426db6d19fd";
 int tick; CompletableFuture<Void> trial; static int port; static String token;
 static final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
 static void ck(boolean ok,String label){if(!ok)throw new AssertionError(label);}
 static HttpResponse<String> send(String path,JsonObject data,boolean auth)throws Exception{
    var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(6));
    if(auth)b.header("Authorization","Bearer "+token);
    if(data==null)b.GET();else b.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(data.toString()));
    return http.send(b.build(),HttpResponse.BodyHandlers.ofString());
 }
 static JsonObject obj(String... args){JsonObject x=new JsonObject();for(int i=0;i<args.length;i+=2)x.addProperty(args[i],args[i+1]);return x;}
 static void checks()throws Exception{
    var t="/internal/admin/telemetry"; ck(send(t,null,false).statusCode()==401,"telemetry needs authority");
    var tel=send(t,null,true);ck(tel.statusCode()==200 && JsonParser.parseString(tel.body()).getAsJsonObject().get("playersOnline").getAsInt()==0,"no-OP telemetry");
    var op="/internal/admin/command";ck(send(op,obj("command","list"),true).statusCode()==200,"typed list works");
    ck(send(op,obj("command","say unchanged"),true).statusCode()==403,"unapproved writes stay disabled");
    var a="/internal/admin/actions";
    final String O="00000000-0000-4000-8000-000000000101", M="00000000-0000-4000-8000-000000000201";
    var cat=obj("siteId","fixture_owner","actorUuid",O,"role","owner","phase","catalog");
    var catalog=send(a,cat,true);ck(catalog.statusCode()==200,"owner catalog");
    ck(JsonParser.parseString(catalog.body()).getAsJsonObject().getAsJsonArray("operations").size()>=40,"approved operations");
    var moderator=obj("siteId","fixture_mod","actorUuid",M,"role","moderator","phase","catalog");
    var lower=JsonParser.parseString(send(a,moderator,true).body()).getAsJsonObject().getAsJsonArray("operations");
    ck(lower.size()>0&&lower.size()<10,"moderator catalog restricted");
    var effect=cat.deepCopy();effect.addProperty("phase","prepare");effect.addProperty("operation","difficulty");effect.addProperty("value","hard");
    var plan=send(a,effect,true);ck(plan.statusCode()==200,"offline native action prepared");
    String confirmation=JsonParser.parseString(plan.body()).getAsJsonObject().get("confirmation").getAsString();
    var apply=effect.deepCopy();apply.addProperty("phase","apply");apply.addProperty("confirmation",confirmation);
    ck(send(a,apply,true).statusCode()==200,"offline native action applied");ck(send(a,apply,true).statusCode()==409,"single-use plan");
    var low=moderator.deepCopy();low.addProperty("operation","difficulty");low.addProperty("value","easy");low.addProperty("phase","prepare");ck(send(a,low,true).statusCode()==403,"moderator rank restrictions");
    var personal=cat.deepCopy();personal.addProperty("operation","brew_kit");personal.addProperty("phase","prepare");ck(send(a,personal,true).statusCode()==409,"self actions never create synthetic character");
    var bad=cat.deepCopy();bad.addProperty("siteId","fixture_unknown");ck(send(a,bad,true).statusCode()==403,"unprovisioned binding rejected");
    var fp="/api/v1/ac/appeal/fetch-scoped";var q=obj("playerUuid",USER,"appealCode",CODE);
    ck(send(fp,q,false).statusCode()==401,"bridge auth required");
    var baseline=send(fp,q,true);var base=JsonParser.parseString(baseline.body()).getAsJsonObject();var minimal=base.getAsJsonObject("dossier");
    ck(baseline.statusCode()==200&&"incident".equals(base.get("scope").getAsString())&&minimal.has("createdAt")&&minimal.has("posX")&&!minimal.has("reportedMods")&&!minimal.has("behaviorTimeline60s")&&!minimal.has("unexpected"),"no opt-in: incident only");
    q.addProperty("consentTransferData",true);var dx=JsonParser.parseString(send(fp,q,true).body()).getAsJsonObject().getAsJsonObject("dossier");
    ck(dx.getAsJsonArray("reportedMods").size()==1&&dx.getAsJsonArray("behaviorTimeline60s").size()==1&&!dx.has("unexpected")&&!dx.getAsJsonArray("behaviorTimeline60s").get(0).getAsJsonObject().has("unexpected"),"opt-in: scoped, bounded fields only");
    q.addProperty("playerUuid",UUID.randomUUID().toString());ck(send(fp,q,true).statusCode()==404,"account scoped");
    q=obj("playerUuid",USER,"appealCode",CODE,"playerName","TestReviewer");
    var result=send("/api/v1/ac/appeal/pardon",q,true);ck(result.statusCode()==200&&JsonParser.parseString(result.body()).getAsJsonObject().get("wasBanned").getAsBoolean(),"approved incident only");
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{try{
    if(++tick==8){
      if(!"127.0.0.1".equals(s.getLocalIp()))throw new IllegalStateException("loopback fixture only");
      port=Integer.parseInt(System.getenv("COPIMINE_AC_APPEAL_PORT"));token=System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
      var dir=AppealDossier.appealsDir(s);Files.createDirectories(dir);var q=obj("playerUuid",USER,"playerName","TestReviewer","appealCode",CODE,"createdAt","2026-12-29T08:00Z","reason","fixture","unexpected","not for transfer");q.addProperty("posX",10);
      var mods=new JsonArray();mods.add("example_mod");mods.add("/private/path");q.add("reportedMods",mods);
      var samples=new JsonArray();samples.add(obj("dim","overworld","unexpected","not for transfer"));q.add("behaviorTimeline60s",samples);
      Files.writeString(dir.resolve(CODE+".json"),q.toString());
      s.getPlayerList().getBans().add(new UserBanListEntry(new NameAndId(UUID.fromString(USER),"TestReviewer"),new java.util.Date(),"CopiMine-AntiCheat",null,"test ["+CODE+"]"));
      trial=CompletableFuture.runAsync(()->{try{checks();}catch(Exception e){throw new CompletionException(e);}});return;
    }
    if(trial!=null&&trial.isDone()){trial.join();ck(s.getWorldData().getDifficulty()==net.minecraft.world.Difficulty.HARD,"independent world effect");System.out.println("GUARD_TRIAL_107 PASS direct=0players typed=allowed-offline/confirm/ranks readonly=verified scoped=minimal/optional/foreign decision=exact-incident client=false");s.halt(false);}
 }catch(Throwable e){System.out.println("GUARD_TRIAL_107 FAIL "+e);e.printStackTrace(System.out);s.halt(false);}});}
}

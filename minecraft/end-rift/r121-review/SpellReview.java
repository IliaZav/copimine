package me.copimine.fabric.event;
import com.mojang.brigadier.arguments.StringArgumentType;
import me.copimine.fabric.RiftMobs;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import java.util.function.Predicate;
/** Disposable QA companion. Off without JVM property + explicitly loopback-bound dedicated server + authenticated OP participant. */
public final class SpellReview implements DedicatedServerModInitializer{
 public static final List<String> KEYS=List.of("swipe","cleave","crush","shove","slam","fan","chest","beam-heart","geyser-normal","geyser-line","geyser-super","chains","meteors","hand-grab","ring-waves","grab","tentacle-strike");
 record Pending(String id,UUID who,UUID boss,long generation,long ends){}
 private static Pending pending;static MinecraftServer srv;
 public static boolean local(MinecraftServer s){return s!=null&&s.isDedicatedServer()&&Boolean.getBoolean("copimine.qa.spellReview")&&Set.of("127.0.0.1","::1","0:0:0:0:0:0:0:1").contains(Objects.toString(s.getLocalIp(),""));}
 static boolean source(CommandSourceStack s){return local(s.getServer())&&s.getEntity() instanceof ServerPlayer p&&CmEndCommands.permission().test(s)&&CmEndCommands.permission().test(p.createCommandSourceStack())&&CmEndCommands.authenticated(p.createCommandSourceStack());}
 public static void sent(String s){System.out.println("LAB_SPELL_REVIEW "+s);}
 public static void done(String k){if(pending!=null&&pending.id.equals(k)){sent("STARTED "+k+" tick="+RiftService.get().bossTick());pending=null;}}
 static boolean phase(String k,int p){return switch(k){case "swipe","cleave","crush","shove"->p<2;case "chains","meteors"->p==2;case "slam","beam-heart"->p==0;case "fan"->p<2;case "chest","geyser-normal","geyser-line","geyser-super"->p==1; default->p==3;};}
 public static String armed(){if(pending==null)return "";var r=RiftService.get();var g=r.bossMob();if(!local(srv)||g==null||!g.getUUID().equals(pending.boss)||r.bossGeneration()!=pending.generation||r.bossTick()>pending.ends||!r.bossVulnerable(g)){sent("CANCELLED "+pending.id);pending=null;return "";}var p=srv.getPlayerList().getPlayer(pending.who);if(p==null||!source(p.createCommandSourceStack())||!r.bossParticipant(p)||!p.isAlive()||p.isSpectator()){pending=null;return "";}return pending.id;}
 static int fail(CommandSourceStack s,String m){s.sendFailure(Component.literal(m));return 0;}
 static int arm(CommandSourceStack s,String k){if(!source(s)||!KEYS.contains(k))return fail(s,"Только лаборатория, подтверждённый оператор и известная атака.");var r=RiftService.get();var g=r.bossMob();var p=s.getPlayer();if(g==null||!r.bossVulnerable(g)||!p.isAlive()||p.isSpectator()||p.level()!=r.bossWorld()||!r.bossParticipant(p)||!phase(k,g.phase()))return fail(s,"Нужны активная фаза, живой участник в арене и совместимая атака.");if(!armed().isEmpty())return fail(s,"Предыдущая атака ещё ждёт безопасного окна. /cmreview cancel");pending=new Pending(k,p.getUUID(),g.getUUID(),r.bossGeneration(),r.bossTick()+420L);sent("QUEUED "+k);s.sendSuccess(()->Component.literal("В очереди: "+k+" (до 21 с). STARTED в журнале = штатное начало."),false);return 1;}
 public static boolean basic(String k){return switch(k){case "swipe","cleave","crush","shove","slam","fan","chest"->true;default->false;};}
 public static boolean permitBasic(String k,double d){return switch(k){case "swipe","cleave","crush","shove"->d<=5.2;case "slam"->d<=10;case "fan","chest"->d<=48; default->false;};}
 static void tick(MinecraftServer s){srv=s;String k=armed();if(k.isEmpty())return;var r=RiftService.get();var g=r.bossMob();var p=s.getPlayerList().getPlayer(pending.who);var l=r.bossWorld();
  if(k.equals("hand-grab")){if(CompactHands.grip!=null){if(CompactHands.boss==g&&CompactHands.start>=r.bossTick()-2){done(k);}return;}var lc=RaidHands.controller();if(lc!=null&&!lc.active()&&g.cast()==0&&CompactHands.valid(r,l,p)&&g.distanceToSqr(p)<=5.2*5.2&&g.hasLineOfSight(p)){CompactHands.ready=Math.min(CompactHands.ready,r.bossTick());}return;}
  if(k.equals("meteors")||k.equals("chains")){if(CalderaDuel.active==CalderaDuel.Special.NONE&&g.cast()==0&&CalderaDuel.forceSpecial(r,k))done(k);return;}
  if(k.equals("beam-heart")){if(FirstSealBeam.boss==null||!FirstSealBeam.boss.equals(g.getUUID()))return;if(FirstSealBeam.start>=0){if(FirstSealBeam.start>=r.bossTick()-2)done(k);return;}FirstSealBeam.next=FirstSealBeam.clock;return;}
  if(k.equals("sector")){var st=SectorRift.state;if(st!=null&&st.guardian.equals(g.getUUID())){if(st.age<0)st.next=st.clock;else if(st.age<=2)done(k);}return;}
  if(k.equals("kagune-guard")){var st=GuardRuntime.cur;if(st!=null&&st.guardian.equals(g.getUUID())){if(st.start!=Long.MIN_VALUE&&Math.abs(st.start-r.bossTick())<=2){done(k);return;}st.next=Math.min(st.next,r.bossTick());}return;}
  var fam=switch(k){case "eruption"->LastSealController.Family.ERUPTION;case "scatter"->LastSealController.Family.SCATTER;case "ring-waves"->LastSealController.Family.RING_WAVES;case "grab"->LastSealController.Family.GRAB_THROW;default->(LastSealController.Family)null;};
  if(fam!=null&&g.cast()==0&&g.hasLineOfSight(p)){var lc=RaidHands.controller();if(lc!=null&&!lc.active()&&lc.eligible(fam,p,g)&&RaidHands.start(lc,l,g,p,fam)){r.checkpointSeal();done(k);}}
 }
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.qa.spellReview"))return;CommandRegistrationCallback.EVENT.register((d,a,b)->{var cast=Commands.literal("cast");for(var k:KEYS)cast.then(Commands.literal(k).executes(c->arm(c.getSource(),k)));d.register(Commands.literal("cmreview").requires(CmEndCommands.permission()).then(cast)
  .then(Commands.literal("cancel").executes(c->{if(!source(c.getSource()))return 0;pending=null;return 1;})).then(Commands.literal("status").executes(c->{if(!source(c.getSource()))return 0;String k=armed();c.getSource().sendSuccess(()->Component.literal(k.isEmpty()?"Нет ожидающей атаки":k),false);return 1;})));});
 ServerTickEvents.START_SERVER_TICK.register(SpellReview::tick);net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s->{pending=null;srv=null;});}
}

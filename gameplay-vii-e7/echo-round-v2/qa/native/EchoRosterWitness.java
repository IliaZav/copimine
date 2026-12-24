package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;import java.nio.file.*;import java.util.*;import me.copimine.fabric.event.*;import me.copimine.fabric.RiftMobs;import me.copimine.waves.cycle.EchoRound;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.item.*;import net.minecraft.world.level.gamerules.GameRules;import net.minecraft.world.phys.*;
public final class EchoRosterWitness implements DedicatedServerModInitializer{
 RiftService h=RiftService.get();Peer guardGuest;int ghostGates,helperGates;Peer[] people;int size,frame,clock,checks;String mode;boolean finished,absent,returned,actualRespawn,actualRally,protectedPvp;int respawnTick;UUID oldActor; long gen;int paused,rejoinAt,won,down,maxSeen;Set<UUID> retired=new HashSet<>();Set<UUID> fallen=new HashSet<>(); final EchoFieldWitness positions=new EchoFieldWitness(); EchoRound last;
 void ok(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 public void onInitializeServer(){mode=System.getProperty("copimine.e2.mode","solo");if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY"))||!Set.of("solo","ten","wipe","reconnect","seed","restore").contains(mode))throw new IllegalStateException();size=mode.equals("ten")||mode.equals("wipe")?10:1;ServerTickEvents.START_SERVER_TICK.register(s->{if(people!=null)for(var p:people)turn(p);});ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void finish(MinecraftServer s){if(finished)return;finished=true;s.halt(false);}
 String name(int i){return "E2Real"+i;}
 Vec3 slot(int i){return positions.at.add((i%5-2)*7.0,0,(i/5==0?-1:1)*8.0);}
 Peer prepare(MinecraftServer s,int i){Peer p=join(s,positions.w,name(i),slot(i));p.player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);p.player().setHealth(20);p.player().setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));return p;}
 void setup(MinecraftServer s)throws Exception{positions.w=s.overworld();positions.at=ArenaR7.install(positions.w);s.getGameRules().set(GameRules.SPAWN_MONSTERS,false,s);people=new Peer[size];for(int i=0;i<size;i++)people[i]=prepare(s,i);
   if(mode.equals("restore")){var stored=Files.readString(Path.of("prior.txt")).trim().split(" ");gen=Long.parseLong(stored[0]);oldActor=UUID.fromString(stored[1]);paused=Integer.parseInt(stored[2]);
    ok(h.state().generation==gen,"lost generation before recovery");var round=FrozenProof.round(h);ok(round!=null&&round.view(people[0].id()).introLeft()<=paused&&round.view(people[0].id()).introLeft()>0,"lost intro save");int result=h.resume(people[0].player());System.out.println("E2_ROSTER native_resume="+result+" phase="+h.phase());}
   else{ok(h.setArenaAt(s,positions.at.x,positions.at.y,positions.at.z,56)==1&&h.wave(people[0].player(),7)==1,"start");gen=h.state().generation;}
   s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 105");
 }
 void tick(MinecraftServer s){if(finished)return;try{
  if(people==null){if(s.getTickCount()<12)return;setup(s);return;}for(Peer p:people)if(p!=null)drain(p);
  for(Peer pe:people)if(pe!=null&&!pe.player().isAlive())fallen.add(pe.id());clock++;ok(clock<3800,"timeout "+mode+" age="+frame+" "+h.statusLine());var q=FrozenProof.round(h);
  if(last!=null&&(h.wave()!=7)){
    boolean wipe=mode.equals("wipe"); ok((wipe&&last.phase()==EchoRound.Phase.LOST&&!last.certified(gen,last.owners()))||(!wipe&&last.certified(gen,last.owners())&&h.phase().name().equals("BOSS_ACTIVE")),"unexpected terminal outcome "+h.statusLine()+" "+last.phase());
    int expectedLoss=wipe?size:mode.equals("ten")?2:0;ok(fallen.size()==expectedLoss,"wrong losses "+fallen+" expected "+expectedLoss);
    ok(maxSeen==size,"not all actual actors");if(!wipe)ok(retired.size()==size,"not all native kills "+retired.size());if(mode.equals("reconnect"))ok(returned,"missing reconnection");
    if(mode.equals("ten")){ok(actualRally&&protectedPvp,"missing native regroup or friendly-hit protection");ok(ghostGates>=10&&helperGates>=1,"guest and helper gates did not run");System.out.println("E5_OWNER_AID_PASS tenActors=10 foreignInboundDenied="+ghostGates+" actualOutgoingAndArrowDeniedForHelpers="+helperGates+" helpersStillDefeatEcho=true");}
    System.out.printf("E2_ROSTER_PASS mode=%s actors=%d personal-deaths=%d native-kills=%d reached=%s elapsed=%d checks=%d respawn-rally=%b friendly-hit-denied=%b%n",mode,maxSeen,fallen.size(),retired.size(),h.phase(),frame,checks,actualRally,protectedPvp);finish(s);return;
  }
  if(q==null)return;last=q;frame++;if(mode.equals("ten")&&guardGuest==null){guardGuest=join(s,positions.w,"ObserverVII",positions.at.add(0,0,-13));ok(!q.owners().contains(guardGuest.id()),"did not freeze visitor");}if(guardGuest!=null)drain(guardGuest);
  if(mode.equals("ten")&&frame==24){var a=people[0];var b=people[1];place(a,b.player().position().add(1.4,0,0));float hp=b.player().getHealth();playerAttack(a,b.player());ok(b.player().getHealth()==hp,"friendly native hit accepted");protectedPvp=true;}
  if(mode.equals("ten")&&!actualRespawn){var old=people[9];if(!old.player().isAlive()&&q.view(old.id()).state()==EchoRound.State.LOST){
    new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN).handle(old.player().connection);
    var live=s.getPlayerList().getPlayer(old.id());ok(live!=null&&live!=old.player()&&live.isAlive(),"normal respawn did not replace actor");
    people[9]=new Peer(live,old.connection(),old.channel(),old.frames(),old.tracked(),old.atAppend());
    live.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());drain(people[9]);actualRespawn=true;respawnTick=frame;
  }}
  if(actualRespawn&&!actualRally&&frame-respawnTick>=2){var returned=people[9].player();double nearest=Double.POSITIVE_INFINITY;
   for(int i=0;i<8;i++)if(people[i].player().isAlive())nearest=Math.min(nearest,returned.distanceTo(people[i].player()));
   if(nearest<5.2&&Math.abs(returned.getY()-positions.at.y)<4){actualRally=true;System.out.println("E2_GROUP_RALLY native-respawn=true distance="+nearest+" after="+(frame-respawnTick));}
  }ok(q.generation()==gen&&q.owners().size()==size,"roster drift");
  List<RiftMobs.Echo> list=positions.w.getEntitiesOfClass(RiftMobs.Echo.class,new AABB(positions.at,positions.at).inflate(65),Entity::isAlive);maxSeen=Math.max(maxSeen,list.size());var lookup=new HashMap<UUID,RiftMobs.Echo>();for(var e:list)if(e.duel!=null)ok(lookup.put(e.duel.owner(),e)==null,"duplicate actor");
  if(mode.equals("seed")&&frame==63){var v=q.view(people[0].id());ok(v.actor()!=null&&v.introLeft()>0&&v.introLeft()<EchoRound.INTRO,"seed actual intro");Files.writeString(Path.of("prior.txt"),gen+" "+v.actor()+" "+v.introLeft());System.out.println("E2_ROSTER_SEED nativeAge="+frame+" introLeft="+v.introLeft()+" gen="+gen+" actor="+v.actor());finish(s);return;}
  if(mode.equals("reconnect")){if(!absent&&frame==55){var p=people[0];oldActor=q.view(p.id()).actor();paused=q.view(p.id()).introLeft();leave(p);people[0]=null;absent=true;rejoinAt=frame+45;return;}
   if(absent&&!returned){ok(q.view(q.owners().iterator().next()).introLeft()==paused,"intro ran while absent");if(frame==rejoinAt){people[0]=prepare(s,0);returned=true;ok(q.view(people[0].id()).actor().equals(oldActor),"duplicate on normal join");}return;}}
  for(int i=0;i<size;i++){Peer p=people[i];if(p==null)continue;var v=q.view(p.id());var e=lookup.get(p.id());if(v==null||e==null)continue;ok(Math.abs(e.getMaxHealth()-30)<.01,"native owner 20 now expected Echo 30");
   if(q.phase()==EchoRound.Phase.PERSONAL&&size>1){Peer outsider=people[(i+1)%size];if(outsider!=null)ok(!e.broadcastToPlayer(outsider.player()),"foreign visibility");}
   if(v.state()==EchoRound.State.INTRO){ok(e.armour()>=32&&e.armour()<=32+EchoRound.INTRO-1&&Math.abs(e.armour()-32-(EchoRound.INTRO-v.introLeft()))<=1,"synced intro marker drift");ok(!q.mayFight(gen,p.id(),e.getUUID(),p.id()),"intro hurt");
     if(frame%29==0){var own=p.player();float ownHP=own.getHealth(),echoHP=e.getHealth();
      ok(!h.waveSevenHit(e,own,2,1,e.position())&&!h.waveSevenArrowScope(e,own),"intro attempted outbound action");
      ok(!own.hurtServer(positions.w,positions.w.damageSources().mobAttack(e),2)&&own.getHealth()==ownHP,"intro actual native hit on owner");
      own.attack(e);ok(e.getHealth()==echoHP,"intro actual owner attack damaged actor");
      if(i==0)System.out.println("E7_NATIVE_PRECOMBAT blocked native owner/actor attacks at age="+(EchoRound.INTRO-v.introLeft()));
     }continue;}
   if(q.phase()==EchoRound.Phase.PERSONAL){
     if(guardGuest!=null&&ghostGates<30){var outside=guardGuest.player();float hp=outside.getHealth();ok(!h.waveSevenHit(e,outside,3,1,e.position())&&!h.waveSevenArrowScope(e,outside)&&!EchoNative.victim(h,e,outside),"foreign action allowed");ok(!outside.hurtServer(positions.w,positions.w.damageSources().mobAttack(e),3)&&outside.getHealth()==hp,"native foreign damage escaped");ghostGates++;}
     boolean sacrifice=mode.equals("wipe")||mode.equals("ten")&&i>7;
     if(v.state()==EchoRound.State.DUEL&&sacrifice&&p.player().isAlive()){if(p.player().getHealth()>1)p.player().setHealth(1);positions.face(p,e,1.8);}
     else if(v.state()==EchoRound.State.DUEL&&frame%21==0){positions.face(p,e,1.75);playerAttack(p,e);if(!e.isAlive())retired.add(e.getUUID());}
   }else if(q.phase()==EchoRound.Phase.AID){Peer winner=people[0];if(helperGates<60&&!winner.id().equals(p.id())){
    float hp=winner.player().getHealth();ok(EchoNative.canReceivePlayerHit(h,e,winner.player())&&!EchoNative.victim(h,e,winner.player()),"in/out rescue rights differ");ok(!h.waveSevenHit(e,winner.player(),3,1,e.position())&&!h.waveSevenArrowScope(e,winner.player()),"helper attacked in aid");ok(!winner.player().hurtServer(positions.w,positions.w.damageSources().mobAttack(e),3)&&winner.player().getHealth()==hp,"native helper damage escaped");helperGates++;}
    if(frame%22==0){positions.face(winner,e,1.7);playerAttack(winner,e);if(!e.isAlive())retired.add(e.getUUID());break;}}
  }
  for(int i=0;i<size;i++){var p=people[i];if(p==null)continue;if(!p.player().isAlive())fallen.add(p.id());else if(!mode.equals("wipe")&&!(mode.equals("ten")&&i>7)&&p.player().getHealth()<13)p.player().setHealth(20);}
 }catch(Throwable failure){System.err.println("E2_ROSTER_FAIL "+mode+" clock="+clock+" age="+frame+" "+h.statusLine());failure.printStackTrace();finish(s);}}
}

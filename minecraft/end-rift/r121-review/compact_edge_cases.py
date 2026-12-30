"""Separate full native loopback fixture: genuine death/respawn, rescue and event-owned loot.
Doesn't alter or relax the baseline acceptance program. Call from compact_trial via opt-in flag."""
from pathlib import Path
src=Path(__file__).parent
def apply(text,runner):
 def edit(a,b):
  nonlocal text
  assert text.count(a)==1,(a,text.count(a));text=text.replace(a,b)
 edit('boolean qaEchoMixed;', '''boolean seenCopy,fallen,aidObserved,aftermath,edgeDone;int gearDrops,resetTick=-1;java.util.UUID fallenId;net.minecraft.world.entity.Mob named,ambient,remote;boolean displaced,ambientTest,restoreCheck;int ambientTick;
 String proofName="ECHO-LAB-COPY-NOT-LOOT";
 boolean heldProof(net.minecraft.world.item.ItemStack stack){return stack.getHoverName().getString().equals(proofName);}
 boolean qaEchoMixed;''')
 a='ServerTickEvents.END_SERVER_TICK.register(this::tick);'
 edit(a,'''net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((e,w)->{if(e instanceof net.minecraft.world.entity.item.ItemEntity item&&heldProof(item.getItem()))gearDrops++;});'''+a)
 a='var p=all.get(i).p;check(p.isAlive(),"wave casualty");'
 edit(a,'''var p=all.get(i).p;check(p.isAlive(),"unexpected wave casualty");if(r.wave()==5&&i==0&&!heldProof(p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD))){
 var it=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET);it.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal(proofName));p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,it);}
 ''')
 a='var other=all.get((i+1)%all.size()).p;'
 edit(a,'''var other=all.get((i+1)%all.size()).p;
 var rr=EchoEnvelope.get(r.state().waveSeven).round;
 if(i==0 && echo instanceof me.copimine.fabric.RiftMobs.Echo && heldProof(echo.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD))){check(echo.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)!=p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD),"not a virtual copy");seenCopy=true;}
 if(rr.phase()==me.copimine.waves.cycle.EchoRound.Phase.AID){if(i!=all.size()-1)continue;var helper=all.getFirst().p;var body=EchoNative.armed(r,p.getUUID());if(body==null||!body.isAlive())continue;check(!EchoNative.victim(r,body,helper),"AID enemy targeted helper");if(EchoNative.canReceivePlayerHit(r,body,helper)&&t%7==0){
 helper.connection.teleport(body.getX()+1.3,body.getY(),body.getZ(),0,0);if(EchoAftermath.tagged(body))aftermath=true;aidObserved=true;body.hurtServer(w,w.damageSources().playerAttack(helper),45f);}continue;}
 if(i==all.size()-1 && rr.view(p.getUUID()).state()==me.copimine.waves.cycle.EchoRound.State.LOST)continue;
 if(i==all.size()-1&&!fallen&&rr.view(p.getUUID()).state()==me.copimine.waves.cycle.EchoRound.State.DUEL&&t%7==0){
 fallenId=p.getUUID();boolean ok=p.hurtServer(w,w.damageSources().mobAttack(echo),100000f);if(!ok||p.isAlive())continue;fallen=true;
 check(rr.view(p.getUUID()).state()==me.copimine.waves.cycle.EchoRound.State.LOST,"actual death did not mark loss");var old=all.get(i);
 p.connection.handleClientCommand(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
 var actual=w.getServer().getPlayerList().getPlayer(fallenId);check(actual!=null&&actual!=p&&actual.isAlive(),"no real respawn");var np=new PersonalWaveReviewServer.Peer(actual,old.c);
 group.set(i-1,np);if(f.peers.remove(old))f.peers.add(np);System.out.println("EDGE_NATIVE_OWNER_DEATH_RESPAWN authorized="+ok);continue;}
 ''')
 # A downed player typically cannot hit; the ally can. Enter AID even if the owner isn't ready.
 a='if(echo!=null&&echo.isAlive()&&r.waveSevenReady(p)){'
 edit(a,'if(echo!=null&&echo.isAlive()&&(r.waveSevenReady(p)||EchoEnvelope.get(r.state().waveSeven).round.phase()==me.copimine.waves.cycle.EchoRound.Phase.AID)){')
 a='var w=s.overworld();var r=RiftService.get();int t=s.getTickCount();'
 edit(a,a+'''
 if(fallen&&r.phase()==EventPhase.PRE_BOSS_COOLDOWN){check(aidObserved&&aftermath&&seenCopy&&gearDrops==0&&heldProof(q.p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)),"no proof rescue/copy "+aidObserved+" "+aftermath+" "+seenCopy+" "+gearDrops);System.out.println("EDGE_NATIVE_CHAIN_PASS actualOwnerDeath=true actualRespawn=true aidRescued=true noEnemyDamageToHelper=true nativeAftermath=true nativeFinalGroup=true virtualCopyObserved=true trackedEquipmentDrops=0");done=true;s.halt(false);return;}
 ''')
 a='assert rc == 0, f"Server exited with {rc}"'
 assert runner.count(a)==1
 runner=runner.replace(a,'assert rc == 0 and "EDGE_NATIVE_CHAIN_PASS" in log and "MAP_NATIVE FAIL" not in log, log[-5000:]\nprint("NATIVE_EDGE_PASS",trial);sys.exit(0)\n'+a)
 return text,runner


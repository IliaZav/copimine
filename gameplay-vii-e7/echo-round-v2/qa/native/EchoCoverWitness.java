package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;import java.nio.file.*;import java.util.*;
import me.copimine.fabric.event.*;import me.copimine.fabric.RiftMobs;import me.copimine.waves.cycle.EchoRound;import net.fabricmc.loader.api.FabricLoader;
import me.copimine.waves.echo.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.item.*;import net.minecraft.world.InteractionHand;import net.minecraft.world.phys.*;
public final class EchoCoverWitness implements DedicatedServerModInitializer{
 RiftService h=RiftService.get();Peer p;int time,checks;boolean done,shot,cleared;UUID id;BlockPos found;Claim claim;EchoFieldWitness loc=new EchoFieldWitness();long born;final HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState> baseline=new HashMap<>();
 void ok(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))throw new IllegalStateException();ServerTickEvents.START_SERVER_TICK.register(s->turn(p));ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void finish(MinecraftServer s){done=true;s.halt(false);}
 void tick(MinecraftServer s){if(done)return;try{
  if(p==null){if(s.getTickCount()<12)return;loc.w=s.overworld();loc.at=ArenaR7.install(loc.w);ok(!FabricLoader.getInstance().isModLoaded("copimine_wave_flow"),"should not need unrelated WaveFlow");ok(LayoutWitness.signed(h),"no matching read-only signed R7 layout");ok(Math.abs(h.arena().x()-.5)<.01,"misplaced test profile");p=join(s,loc.w,"E2GuardReader",loc.at.add(-8,0,-8));p.player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);p.player().setHealth(20);p.player().setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));p.player().setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
   for(int x=-26;x<=26;x++)for(int z=-26;z<=26;z++)for(int y=70;y<=75;y++){var bp=new BlockPos(x,y,z);baseline.put(bp,loc.w.getBlockState(bp));}
   KitReadback.verify(p.player());ok(h.wave(p.player(),7)==1,"start signed W7");s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 85");return;}
  time++;drain(p);if(p.player().isAlive()&&p.player().getHealth()<16)p.player().setHealth(p.player().getMaxHealth());ok(time<1050,"no natural owned block/retirement "+time+" found="+found+" "+h.statusLine());var q=FrozenProof.round(h);if(q==null)return;var v=q.view(p.id());if(v==null||v.actor()==null)return;
  var current=loc.w.getEntity(v.actor());if(!(current instanceof RiftMobs.Echo e))return;
  if(v.state()==EchoRound.State.DUEL){
   if(found==null){loc.face(p,e,7);p.player().startUsingItem(InteractionHand.OFF_HAND);}else{p.player().stopUsingItem();if(time%6==0)loc.face(p,e,2.4);}
   // Look ONLY for the previously unseen real block entity near its physical owner.
   if(found==null){var b=e.blockPosition();for(var bp:BlockPos.betweenClosed(b.offset(-4,-2,-4),b.offset(4,2,4))){if(!(loc.w.getBlockEntity(bp) instanceof EchoCurtain.Mark mark))continue;
    var c=mark.claim();ok(c!=null&&c.generation()==q.generation()&&c.owner().equals(p.id())&&c.actor().equals(e.getUUID())&&c.position()==bp.asLong(),"bad actual native lease");
    ok(baseline.containsKey(bp)&&baseline.get(bp).isAir(),"changed authored solid");found=bp.immutable();claim=c;born=loc.w.getGameTime();System.out.println("E2_COVER_PLACE at="+found+" actor="+e.getUUID()+" planted="+c.planted()+" expiry="+c.expires());break;}}
   else if(!(loc.w.getBlockEntity(found) instanceof EchoCurtain.Mark)){
    long age=loc.w.getGameTime()-claim.planted();ok(age>=10&&age<=74,"invalid removal age");int same=0;for(var entry:baseline.entrySet())if(loc.w.getBlockState(entry.getKey()).equals(entry.getValue()))same++;
    ok(same==baseline.size(),"author floor/walls changed");ok(loc.w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(found).inflate(4),Entity::isAlive).isEmpty(),"cover item dropped");
    System.out.printf("E2_COVER_PASS age=%d before-expiry=%b sourceBlocksUnchanged=%d drops=0 checks=%d%n",age,loc.w.getGameTime()<claim.expires(),same,checks);finish(s);
   }
  }
 }catch(Throwable bad){System.err.println("E2_COVER_FAIL "+time+" "+bad);bad.printStackTrace();finish(s);}}
}

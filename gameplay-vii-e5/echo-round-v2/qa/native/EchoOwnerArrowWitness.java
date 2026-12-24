package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.event.*;import me.copimine.waves.cycle.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.*;import net.minecraft.server.level.*;import net.minecraft.world.item.*;import net.minecraft.world.effect.MobEffects;import net.minecraft.world.entity.*;import net.minecraft.world.entity.projectile.arrow.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.gamerules.GameRules;
/** A real spectral projectile passes through a guest physically placed on its trajectory before the actual owner. */
public final class EchoOwnerArrowWitness implements DedicatedServerModInitializer{
 final RiftService h=RiftService.get();final EchoFieldWitness loc=new EchoFieldWitness();Peer p,x;boolean done,seen,overlap;int t,checks,asserts;double best=99;float startHP;final Set<UUID> arrows=new HashSet<>();
 void ok(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))throw new IllegalStateException();net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((dest,src,base,real,blocked)->{if(x!=null&&dest==x.player())System.out.println("E5_FOREIGN_DAMAGE type="+src.getMsgId()+" sourceClass="+(src.getEntity()==null?"none":src.getEntity().getClass().getSimpleName())+" amount="+real+" at="+t);});ServerTickEvents.START_SERVER_TICK.register(s->{turn(p);turn(x);});ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){if(done)return;try{
  if(p==null){if(s.getTickCount()<12)return;loc.w=s.overworld();loc.at=ArenaR7.install(loc.w);s.getGameRules().set(GameRules.SPAWN_MONSTERS,false,s);s.getGameRules().set(GameRules.NATURAL_HEALTH_REGENERATION,false,s);p=join(s,loc.w,"OwnerArrowVII",loc.at.add(-8,0,-7));var own=p.player();own.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(20);own.setHealth(20);own.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));own.getInventory().setItem(1,new ItemStack(Items.SPECTRAL_ARROW,7));
   ok(h.setArenaAt(s,loc.at.x,loc.at.y,loc.at.z,56)==1&&h.wave(own,7)==1,"start");x=join(s,loc.w,"GuestArrowVII",loc.at.add(-4,0,-7));x.player().getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(20);x.player().setHealth(20);startHP=x.player().getHealth();s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 78");return;}
  t++;drain(p);drain(x);ok(t<650,"timeout arrows="+arrows.size()+" overlap="+overlap+" glow="+p.player().hasEffect(MobEffects.GLOWING));var q=FrozenProof.round(h);if(q==null)return;ok(!q.owners().contains(x.id()),"guest is not a participant");var v=q.view(p.id());if(v==null||v.actor()==null||!(loc.w.getEntity(v.actor()) instanceof RiftMobs.Echo e))return;
  if(v.state()==EchoRound.State.INTRO&&v.introLeft()>4)return;
  var own=p.player();var guest=x.player();if(own.distanceTo(e)<6.9||own.distanceTo(e)>9)loc.face(p,e,7.7);var mid=e.position().lerp(own.position(),.49);double gy=FogFixtureTerrain.top(loc.w,new Vec3(mid.x,loc.at.y,mid.z));if(Double.isFinite(gy)&&FogFixtureTerrain.free(loc.w,new Vec3(mid.x,gy,mid.z)))place(x,new Vec3(mid.x,gy,mid.z));
  ok(guest.getHealth()==startHP&&!guest.hasEffect(MobEffects.GLOWING)&&!guest.isOnFire(),"foreign state hp="+guest.getHealth()+" initial="+startHP+" glow="+guest.hasEffect(MobEffects.GLOWING)+" fire="+guest.isOnFire()+" clock="+t);
  for(var shot:loc.w.getEntitiesOfClass(Arrow.class,new AABB(loc.at,loc.at).inflate(55),Entity::isAlive))if(shot.getOwner()==e){
    arrows.add(shot.getUUID());ok(!shot.shouldBeSaved()&&shot.pickup==AbstractArrow.Pickup.DISALLOWED,"unscoped saved/pickup projectile");
    var ray=shot.position();var end=ray.add(shot.getDeltaMovement());if(guest.getBoundingBox().inflate(.06).clip(ray,end).isPresent()||guest.getBoundingBox().contains(ray))overlap=true;
    best=Math.min(best,Math.sqrt(guest.getBoundingBox().distanceToSqr(ray))); }
  if(own.hasEffect(MobEffects.GLOWING)&&own.getHealth()<20&&overlap){
   ok(!arrows.isEmpty()&&own.getInventory().getItem(1).getCount()==7,"spent real arrows");System.out.printf("E5_OWNER_ARROW_PASS actualArrows=%d crossedForeignBox=true nearest=%.2f guestHP=%.1f guestGlow=false ownerHP=%.1f ownerGlow=true ownerAmmo=7 checks=%d%n",arrows.size(),best,guest.getHealth(),own.getHealth(),checks);done=true;s.halt(false);}
 }catch(Throwable bad){System.err.println("E5_OWNER_ARROW_FAIL "+bad);bad.printStackTrace();done=true;s.halt(false);}}
}

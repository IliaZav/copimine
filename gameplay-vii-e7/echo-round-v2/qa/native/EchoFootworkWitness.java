package me.copimine.fabric.test;
import static me.copimine.fabric.test.TrialPeers.*;import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;import me.copimine.fabric.event.*;import me.copimine.waves.cycle.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.*;import net.minecraft.world.item.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.phys.*;
/** The fixture only arranges a participant and observes normal attacks; never teleports or drops the Echo to fabricate a crit. */
public final class EchoFootworkWitness implements DedicatedServerModInitializer{
 RiftService h=RiftService.get();Peer p;final EchoFieldWitness loc=new EchoFieldWitness();boolean done,launched;int ticks,checks,ups,downs,crits,normals,sprints;double maxHeight,maxErr;float criticalAmount,groundAmount,maxYawOnHit;boolean rearStarted,rearDone,wrongContact;int gapTicks,rearAt,verifiedRays;
 void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 void end(MinecraftServer s){done=true;s.halt(false);}
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))throw new IllegalStateException();ServerTickEvents.START_SERVER_TICK.register(s->turn(p));
  ServerLivingEntityEvents.AFTER_DAMAGE.register((dest,src,raw,dealt,blocked)->{
   if(p==null||dest!=p.player()||!(src.getEntity() instanceof RiftMobs.Echo e)||blocked||dealt<=0)return;
   boolean fall=EchoTempo.critical(e.onGround(),e.fallDistance,e.getDeltaMovement().y,e.onClimbable(),e.isInWater()||e.isInLava(),false,e.isPassenger(),e.isSprinting());
   Vec3 eyes=e.getEyePosition(),ray=Vec3.directionFromRotation(e.getXRot(),e.yBodyRot);
   if(!dest.getBoundingBox().inflate(.075).contains(eyes)&&dest.getBoundingBox().inflate(.075).clip(eyes,eyes.add(ray.scale(3.1))).isEmpty())wrongContact=true;
   else verifiedRays++;
   Vec3 v=dest.position().subtract(e.position());float desired=(float)Math.toDegrees(Math.atan2(-v.x,v.z));maxYawOnHit=Math.max(maxYawOnHit,Math.abs(net.minecraft.util.Mth.wrapDegrees(e.yBodyRot-desired)));
   if(fall){crits++;criticalAmount=Math.max(criticalAmount,raw);}
   else if(e.onGround()){normals++;groundAmount=Math.max(groundAmount,raw);}
   System.out.printf("E3_NATIVE_HIT owner=true reach=%.3f dy=%.4f grounded=%b falling=%b sprint=%b fallDistance=%.3f raw=%.2f actual=%.2f%n",e.distanceTo(dest),e.getDeltaMovement().y,e.onGround(),fall,e.isSprinting(),e.fallDistance,raw,dealt);
  });
  ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){if(done)return;try{
  if(p==null){if(s.getTickCount()<12)return;loc.w=s.overworld();loc.at=ArenaR7.install(loc.w);p=join(s,loc.w,"E3PvP",loc.at.add(-8,0,-8));p.player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
   var chest=new ItemStack(Items.LEATHER_CHESTPLATE);chest.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY.withModifierAdded(Attributes.MAX_HEALTH,new net.minecraft.world.entity.ai.attributes.AttributeModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("e3_test","eight_real_hp"),8,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE),EquipmentSlotGroup.CHEST));p.player().setItemSlot(EquipmentSlot.CHEST,chest);p.player().setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));return;}
  if(!launched){if(p.player().getMaxHealth()<27.99)return;ok(p.player().getMaxHealth()==28,"native +8 gear");p.player().setHealth(28);launched=true;
   ok(h.setArenaAt(s,loc.at.x,loc.at.y,loc.at.z,56)==1&&h.wave(p.player(),7)==1,"start");s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 85");return;}
  ticks++;drain(p);ok(ticks<1600,"timeout crit="+crits+" ground="+normals+" march="+sprints+" ascent="+ups+" descent="+downs+" h="+maxHeight+" damage="+criticalAmount+"/"+groundAmount);var q=FrozenProof.round(h);if(q==null)return;var v=q.view(p.id());if(v==null||v.actor()==null)return;
  var current=loc.w.getEntity(v.actor());if(!(current instanceof RiftMobs.Echo e))return;var who=p.player();
  ok(Math.abs(e.getMaxHealth()-(who.getMaxHealth()+10))<.01,"echoHP="+e.getMaxHealth()+" owner="+who.getMaxHealth()+" at "+ticks+" initialActor="+e.getAttribute(Attributes.MAX_HEALTH).getBaseValue());
  if(v.state()==EchoRound.State.INTRO){if(v.introLeft()==12)loc.face(p,e,7.8);return;}
  if(e.isSprinting()&&e.onGround())sprints++;if(!e.onGround()){maxHeight=Math.max(maxHeight,e.getY()-loc.at.y);if(e.getDeltaMovement().y>.02)ups++;if(e.getDeltaMovement().y<-.02)downs++;}
  if(who.getHealth()<20&&who.isAlive())who.setHealth(28);
  if(!rearStarted&&crits>=1&&normals>=1){
   Vec3 behind=Vec3.directionFromRotation(0,e.yBodyRot).scale(-2.2);Vec3 there=new Vec3(e.getX()+behind.x,loc.at.y,e.getZ()+behind.z);
   if(FogFixtureTerrain.free(loc.w,there)){place(p,there);rearAt=ticks;rearStarted=true;}}
  if(rearStarted&&!rearDone){Vec3 rear=who.position().subtract(e.position());float yaw=(float)Math.toDegrees(Math.atan2(-rear.x,rear.z));
   if(Math.abs(net.minecraft.util.Mth.wrapDegrees(e.yBodyRot-yaw))>60)gapTicks++;
   if(ticks>rearAt+15)rearDone=true;
  }else if(sprints>0&&ticks%3==0)loc.face(p,e,2.1);
  if(rearDone&&crits>=1&&normals>=1&&ups>=2&&downs>=2&&sprints>0){ok(!wrongContact&&verifiedRays>=2&&gapTicks>=2&&maxYawOnHit<=16,"invalid ray/behind hit or instant turnaround");System.out.printf("E3_FACING_PASS nativeRays=%d behindFeintTicks=%d maximumYawError=%.2f invalidDirection=%b%n",verifiedRays,gapTicks,maxYawOnHit,wrongContact);
   ok(criticalAmount>groundAmount*1.35&&criticalAmount<groundAmount*1.65,"not normal vanilla crit multiplier");ok(maxHeight>.65&&maxHeight<1.6,"fabricated jump distance");
   System.out.printf("E3_PVP_PASS maxHP=%.0f original=%.0f owner-base20-armor+8=true ownerSkinMarker=%d sprints=%d ascending=%d descending=%d peakHeight=%.3f trueCrits=%d groundedHits=%d strongestCrit=%.2f normal=%.2f checks=%d%n",e.getMaxHealth(),who.getMaxHealth(),e.armour(),sprints,ups,downs,maxHeight,crits,normals,criticalAmount,groundAmount,checks);end(s);}
 }catch(Throwable bad){System.err.println("E3_PVP_FAIL "+bad);bad.printStackTrace();end(s);}}
}

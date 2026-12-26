package me.copimine.fabric.event;

import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import static me.copimine.fabric.event.DungeonRiftEntry.*;

/** Only for the existing western wing without published workshop encounters. */
final class HallRun {
 static final String TAG="copimine.r74.sentry";
 static final List<Mob> sentries=new ArrayList<>();
 static final Set<UUID> party=new HashSet<>(),kills=new HashSet<>();
 static boolean enabled;
 static int hall,clock,empty,cooldown;
 static int stage(ServerPlayer p){return stages.getOrDefault(p.getUUID(),0);}
 static void register(){
  ServerLivingEntityEvents.ALLOW_DAMAGE.register((life,d,amount)->{
   if(!(life instanceof ServerPlayer target)||!(d.getEntity() instanceof ServerPlayer attacker)||target==attacker)return true;
   var r=RiftService.get();
   if(r.active()&&r.participant(target))return false;
   return !(hall!=0&&party.contains(target.getUUID())&&party.contains(attacker.getUUID()));
  });
  ServerEntityEvents.ENTITY_LOAD.register((e,w)->{
   if(e instanceof Mob m&&m.entityTags().contains(TAG)&&!sentries.contains(m))m.discard();
  });
  ServerLivingEntityEvents.AFTER_DEATH.register((e,src)->{
   if(hall==0||!(e instanceof Mob m)||!sentries.contains(m)||party.isEmpty())return;
   if(src.getEntity() instanceof ServerPlayer p&&party.contains(p.getUUID())){kills.add(e.getUUID());return;}
   if(m.level() instanceof ServerLevel sl&&!sl.getPlayers(p->party.contains(p.getUUID())&&inside(p,hall)).isEmpty())
    kills.add(e.getUUID());
  });
 }
 static void resetRun(){
  for(var m:sentries)if(!m.isRemoved())m.discard();
  sentries.clear();party.clear();kills.clear();hall=clock=empty=0;cooldown=60;
 }
 static boolean inside(ServerPlayer p,int n){
  return eligible(p)&&Math.abs(p.getX()-1945.5)<11.5&&Math.abs(p.getZ()-(n==1?2023.5:2074.5))<10.5&&p.getY()>=71&&p.getY()<82;
 }
 static void note(ServerPlayer p,String t){p.sendOverlayMessage(Component.literal(t));}
 static boolean hasShard(ServerPlayer p){
  for(int i=0;i<p.getInventory().getContainerSize();i++)if(own(p,p.getInventory().getItem(i)))return true;
  return false;
 }
 static boolean own(ServerPlayer p,ItemStack item){
  return token(item)&&item.get(DataComponents.CUSTOM_DATA).copyTag().getStringOr("holder","").equals(p.getUUID().toString());
 }
 static void reward(ServerPlayer p){
  if(hasShard(p))return;
  var shard=new ItemStack(Items.ECHO_SHARD);
  CustomData.update(DataComponents.CUSTOM_DATA,shard,t->{t.putBoolean(TOKEN,true);t.putString("holder",p.getUUID().toString());});
  shard.set(DataComponents.CUSTOM_NAME,Component.literal("Осколок Крипты"));
  if(!p.getInventory().add(shard)){var drop=new net.minecraft.world.entity.item.ItemEntity(p.level(),p.getX(),p.getY(),p.getZ(),shard);drop.setTarget(p.getUUID());p.level().addFreshEntity(drop);}
  p.containerMenu.broadcastChanges();
 }
 static void spawn(ServerLevel w){
  int count=Math.min(12,1+hall+(party.size()+1)/2);
  for(int i=0;i<count;i++){
   double a=i*Math.PI*2/count;
   Mob m=(Mob)net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(i%3==1?"skeleton":"husk")).create(w,EntitySpawnReason.EVENT);
   if(m==null)continue;
   var pos=new Vec3(1945.5+Math.cos(a)*6,72,(hall==1?2023.5:2074.5)+Math.sin(a)*6);
   m.snapTo(pos);
   if(!w.noCollision(m))continue;
   m.addTag(TAG);m.setPersistenceRequired();m.setCanPickUpLoot(false);
   m.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(i%3==1?Items.BOW:hall==2?Items.IRON_SWORD:Items.STONE_SWORD));
   m.setDropChance(EquipmentSlot.MAINHAND,0);
   sentries.add(m);
   if(!w.addFreshEntity(m)){sentries.remove(m);continue;}
   w.sendParticles(ParticleTypes.REVERSE_PORTAL,pos.x,73,pos.z,23,.4,.7,.4,.08);
  }
  if(sentries.isEmpty())resetRun();
 }
 static void tick(ServerLevel w){
  if(!enabled)return;
  if(!before()){if(hall!=0)resetRun();return;}
  if(hall==0){
   if(cooldown>0){cooldown--;return;}
   if(w.getGameTime()%5!=0)return;
   for(var p:w.players()){
    if(!eligible(p)||Math.abs(p.getX()-1945.5)>13||Math.abs(p.getZ()-2048.5)>39)continue;
    int n=stage(p);
    if(w.getGameTime()%40==0)note(p,n==0||n==4?"Северный зал · по светлой дорожке на север":n==1?"Крипта · по золотой дорожке на юг":"Пройди на восток к ядру и восьми печатям");
    int next=n==0||n==4?1:n==1?2:0;
    if(n==2&&inside(p,2)&&!hasShard(p)&&w.getGameTime()%60==0)saveStage(p.getUUID(),1);
    if(next==0||!inside(p,next)||Math.abs(p.getZ()-(next==1?2023.5:2074.5))>6)continue;
    hall=next;clock=0;break;
   }
   if(hall==0)return;
  }
  clock++;
  var team=w.getPlayers(p->inside(p,hall)&&(hall==1?(stage(p)==0||stage(p)==4):stage(p)==1));
  if(team.isEmpty()){
   if(++empty>=100){
    for(var p:w.players())if(party.contains(p.getUUID())&&Math.abs(p.getX()-1945.5)<=24&&Math.abs(p.getZ()-2048.5)<=50){
     note(p,"Зал сброшен — все участники вышли.");
     w.playSound(null,p.blockPosition(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.45f,.55f);
    }
    resetRun();
   }
   return;
  }
  empty=0;
  if(clock<=60){
   for(var p:team){party.add(p.getUUID());if(clock%10==0)note(p,(hall==1?"Стража галереи":"Стража Крипты")+" · "+((69-clock)/20+1));}
   if(clock%3==0)for(int i=0;i<8;i++){
    double a=i*Math.PI/4+clock*.045;
    w.sendParticles(ParticleTypes.END_ROD,1945.5+6*Math.cos(a),72.1+clock*.017,(hall==1?2023.5:2074.5)+6*Math.sin(a),1,.02,.02,.02,0);
   }
   if(clock==60)spawn(w);
   return;
  }
  if(clock>3600||sentries.isEmpty()){resetRun();return;}
  double hallZ=hall==1?2023.5:2074.5;
  for(var m:sentries){
   if(!m.isAlive()&&!kills.contains(m.getUUID())){
    var reason=m.getRemovalReason();
    if(m.isDeadOrDying()||reason==Entity.RemovalReason.KILLED){kills.add(m.getUUID());continue;}
    resetRun();return;
   }
   if(m.isAlive()&&clock%10==0){
    var near=team.stream().filter(p->party.contains(p.getUUID())).min(Comparator.comparingDouble(p->m.distanceToSqr(p))).orElse(null);
    if(near==null){resetRun();return;}
    double dx=Math.abs(m.getX()-1945.5),dz=Math.abs(m.getZ()-hallZ);
    if(dx>40||dz>40||m.level()!=w){resetRun();return;}
    if(dx>15.5||dz>15.5){
     var back=new Vec3(1945.5,72,hallZ);
     m.setDeltaMovement(Vec3.ZERO);
     m.snapTo(back);
     w.sendParticles(ParticleTypes.REVERSE_PORTAL,back.x,73,back.z,18,.4,.7,.4,.06);
    }
    m.setTarget(near);
   }
  }
  if(kills.size()!=sentries.size())return;
  for(var p:team)if(party.contains(p.getUUID())&&saveStage(p.getUUID(),hall)){
   if(hall==2)reward(p);
   p.sendSystemMessage(Component.literal(hall==1?"Галерея очищена. Возвращайся через центр и иди на юг в Крипту.":"Крипта очищена. Неси осколок к ядру на востоке."));
   w.playSound(null,p.blockPosition(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.8f,1.25f);
  }
  LOG.info("R74_HALL_CLEAR hall={} deaths={} members={}",hall,kills.size(),party.size());
  resetRun();
 }
}

package me.copimine.fabric.artifacts;
import me.copimine.fabric.economy.ScytheBank;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
public final class ScytheCombat {
 static final ResourceKey<DamageType> DRAIN=ResourceKey.create(Registries.DAMAGE_TYPE,Identifier.fromNamespaceAndPath("copimine","scythe_drain"));
 private ScytheCombat(){}
 static void hit(ServerPlayer p,LivingEntity t,Artifacts.ArtifactItem item,ItemStack stack){
   // Keep the shipped monster behavior and every other item. PvP is handled only
   // by accepted damage events; using an item on an invulnerable target never pays.
   if(item.ability==Artifacts.Ability.SCYTHE && t instanceof ServerPlayer)return;
   ShopPowers.hit(p,t,item,stack);
 }
 public static boolean eligible(ServerPlayer a,ServerPlayer v){
   var r=RiftService.get();
   return a!=null&&v!=null&&a!=v&&r!=null&&a.isAlive()&&v.isAlive()&&!a.isCreative()&&!v.isCreative()&&!a.isSpectator()&&!v.isSpectator()
       &&a.level()==v.level()&&a.canHarmPlayer(v)&&AuthModule.isAuthenticated(a)&&AuthModule.isAuthenticated(v)
       &&!r.participant(a)&&!r.participant(v)
       &&a.getMainHandItem().is(Artifacts.ITEMS.get("kosa_nalogovoy_inspekcii"));
 }
 static void init(){
   me.copimine.fabric.economy.ScytheEscrow.init();
   ServerLivingEntityEvents.AFTER_DAMAGE.register((e,src,base,actual,blocked)->{
     if(blocked||actual<=0||!src.is(DamageTypes.PLAYER_ATTACK)||!(src.getEntity() instanceof ServerPlayer a)||
        src.getDirectEntity()!=a||!(e instanceof ServerPlayer v)||!eligible(a,v))return;
     boolean hp=a.getRandom().nextInt(100)<30; boolean ar=a.getRandom().nextInt(100)==0;
     if(ar)ScytheBank.request(a,v,1+a.getRandom().nextInt(3));
     if(hp)drain(a,v);
   });
 }
 static void drain(ServerPlayer a,ServerPlayer v){
   if(!eligible(a,v))return;
   var source=new DamageSource(v.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DRAIN),a);
   float before=v.getHealth();if(!v.hurtServer(v.level(),source,3f))return;
   float lost=Math.min(3f,Math.max(0f,before-v.getHealth()));
   if(lost>0){a.heal(lost);a.level().sendParticles(ParticleTypes.HEART,a.getX(),a.getY()+1.1,a.getZ(),2,.15,.15,.15,0);}
 }
}

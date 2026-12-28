package me.copimine.fabric.brew;
import java.util.*;import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.*;import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.network.codec.ByteBufCodecs;import net.minecraft.core.particles.ParticleTypes;import net.minecraft.server.level.*;import net.minecraft.sounds.*;import net.minecraft.world.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.animal.golem.*;import net.minecraft.world.entity.player.Player;import net.minecraft.world.item.*;import net.minecraft.world.level.block.WeatheringCopper;import net.minecraft.world.phys.*;
/** Soot is persistent factory wear. Only its harmless six-step appearance is networked. */
public final class BrewSoot{
 static void bootstrap(){}
 static final AttachmentType<Integer> SOOT=AttachmentRegistry.createPersistent(BrewContracts.key("golem_soot"),Codec.intRange(0,1000));
 static final AttachmentType<Integer> TIER=AttachmentRegistry.create(BrewContracts.key("golem_soot_band"),b->b.persistent(Codec.intRange(0,7)).syncWith(ByteBufCodecs.VAR_INT,AttachmentSyncPredicate.all()));
 private record Cleaning(UUID player,UUID worker,String dimension,InteractionHand hand,int ticks,int initial,int length){}
 private static final Map<UUID,Cleaning> sessions=new HashMap<>();
 private record Aim(int target,long expiry){} private static final Map<UUID,Aim> predicted=new HashMap<>();
 public static boolean axe(ItemStack i){return i.is(net.minecraft.tags.ItemTags.AXES);}
 static int length(int amount){return 20+Math.round(140f*Math.clamp(amount,0,1000)/1000f);}
 static void predict(Player p,CopperGolem g){predicted.put(p.getUUID(),new Aim(g.getId(),p.level().getGameTime()+180));}
 public static boolean usingServiceAxe(ItemStack i,LivingEntity e){if(!(e instanceof Player p)||!axe(i))return false;
   if(!p.level().isClientSide())return sessions.containsKey(p.getUUID());Aim a=predicted.get(p.getUUID());if(a==null)return false;if(p.level().getGameTime()>a.expiry||!(p.level().getEntity(a.target) instanceof CopperGolem g)||band(g)==0||!sight(p,g)){predicted.remove(p.getUUID());return false;}return true;}
 public static int band(CopperGolem g){return BrewContracts.target(g).getAttachedOrElse(TIER,0);}
 static int dirt(CopperGolem g){return BrewContracts.target(g).getAttachedOrElse(SOOT,0);}
 static int percent(CopperGolem g){return Math.round(dirt(g)/10f);}
 static void set(CopperGolem g,int x){int n=Math.clamp(x,0,1000);var t=BrewContracts.target(g);if(n!=dirt(g))t.setAttached(SOOT,n);int v=n==0?0:Math.min(7,(n+142)/143);if(v!=band(g))t.setAttached(TIER,v);}
 static boolean fouled(CopperGolem g){return dirt(g)>=1000;}
 static void exhaust(CopperGolem g,float stress){if(!cleaning(g))set(g,dirt(g)+Math.max(1,Math.round(stress*(g.isWaxed()?.27f:1.55f))));}
 static boolean cleaning(CopperGolem g){return sessions.values().stream().anyMatch(x->x.worker.equals(g.getUUID()));}
 static boolean sight(Player p,CopperGolem g){Vec3 eye=p.getEyePosition(),dir=p.getViewVector(1);return !g.isRemoved()&&p.distanceToSqr(g)<=25&&p.hasLineOfSight(g)&&g.getBoundingBox().inflate(.28).clip(eye,eye.add(dir.scale(5))).isPresent();}
 public static boolean replacingVanillaTick(net.minecraft.world.level.Level w,LivingEntity e){if(!(e instanceof Player p))return false;if(!w.isClientSide())return sessions.containsKey(p.getUUID());return !p.level().getEntitiesOfClass(CopperGolem.class,p.getBoundingBox().inflate(5),g->band(g)>0&&sight(p,g)).isEmpty();}
 static InteractionResult scrape(ServerPlayer p,CopperGolem g,InteractionHand h){if(!BrewContracts.owns(p,g)){BrewContracts.msg(p,"Почистить может хозяин или администратор.");return InteractionResult.FAIL;}
 if(!sight(p,g))return InteractionResult.FAIL;if(dirt(g)==0){BrewContracts.msg(p,"Копоти нет. Shift+ПКМ по чистой меди — обычная обработка топором.");return InteractionResult.SUCCESS;}
 if(cleaning(g)&&!sessions.containsKey(p.getUUID()))return InteractionResult.FAIL;if(sessions.containsKey(p.getUUID()))return InteractionResult.SUCCESS;
 sessions.put(p.getUUID(),new Cleaning(p.getUUID(),g.getUUID(),BrewContracts.dimension(p.level()),h,0,dirt(g),length(dirt(g))));p.startUsingItem(h);g.getNavigation().stop();BrewContracts.msg(p,"Удерживай топор: "+String.format(Locale.ROOT,"%.1f",length(dirt(g))/20.)+" с.");return InteractionResult.SUCCESS;}
 static void register(){ServerLifecycleEvents.SERVER_STOPPED.register(s->{sessions.clear();predicted.clear();});ServerTickEvents.END_SERVER_TICK.register(s->{for(var it=sessions.entrySet().iterator();it.hasNext();){var e=it.next();var c=e.getValue();var p=s.getPlayerList().getPlayer(c.player);
 if(p==null||!p.isAlive()||!BrewContracts.dimension(p.level()).equals(c.dimension)||!(p.level().getEntity(c.worker) instanceof CopperGolem g)||!BrewContracts.managed(g)||!p.isUsingItem()||p.getUsedItemHand()!=c.hand||!axe(p.getUseItem())||!sight(p,g)||!BrewContracts.owns(p,g)){
 it.remove();if(p!=null&&axe(p.getUseItem()))p.stopUsingItem();continue;}
 int n=c.ticks+1;if(n%8==0){p.level().playSound(null,g.blockPosition(),SoundEvents.AXE_SCRAPE.value(),SoundSource.PLAYERS,.34f,.78f+.13f*(n%3));p.swing(c.hand,net.minecraft.world.item.component.SwingAnimation.DEFAULT,true);Vec3 a=g.getBoundingBox().getCenter(),v=p.getEyePosition().subtract(a).normalize().scale(.3);p.level().sendParticles(ParticleTypes.ASH,a.x+v.x,a.y+v.y,a.z+v.z,3,.12,.1,.12,.014);
 set(g,Math.max(1,c.initial-(int)((long)c.initial*n/c.length)));if(n%24==0&&n<c.length)BrewContracts.msg(p,"Чистка: "+(n*100/c.length)+"%");}
 if(n>=c.length){set(g,0);p.getItemInHand(c.hand).hurtAndBreak(1,p,c.hand);p.stopUsingItem();BrewContracts.msg(p,"Налёт счищен. Голем может работать.");it.remove();}else e.setValue(new Cleaning(c.player,c.worker,c.dimension,c.hand,n,c.initial,c.length));}});}
}

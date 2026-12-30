package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs;import net.minecraft.world.phys.*;import net.minecraft.core.BlockPos;import me.copimine.endevent.domain.EventPhase;import net.minecraft.core.particles.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.item.*;import net.minecraft.core.component.DataComponents;import net.minecraft.resources.Identifier;import me.copimine.fabric.caldera.mixin.ItemRig;
final class VoidSpeed{
 static final String CHEST="copimine.ii.single_void_shard";static final double RADIUS=.64,POWER=16;
 static Vec3 launch(Vec3 v,RiftMobs.Fireball ball,GuardianDirector.Cast cast){if(cast.skill()==GuardianDirector.Skill.CHEST){ball.addTag(CHEST);return v.scale(3.0);}return v.scale(2.0);}
 static double entry(AABB b,Vec3 p,Vec3 q){if(b.contains(p))return 0;var hit=b.clip(p,q);return hit.isEmpty()?Double.POSITIVE_INFINITY:p.distanceToSqr(hit.get());}
 /** A larger & quicker shot must not clip players through walls. Resolve earliest swept solid/player contact first. */
 static boolean chestTick(RiftService r,RiftMobs.Fireball ball){if(!ball.entityTags().contains(CHEST))return false;
 var w=r.bossWorld();var g=r.bossMob();if(w==null||w!=ball.level()||r.phase()!=EventPhase.BOSS_ACTIVE||g==null||g.phase()!=1||ball.owner()!=g.getId()||!ball.straight||ball.tickCount>160){ball.discard();return true;}
 var p=ball.position();var q=p.add(ball.getDeltaMovement());if(r.arena().distanceSqr(q.x,q.z)>Math.pow(r.arena().radius()+2,2)){ball.discard();return true;}
 var search=new AABB(p,q).inflate(RADIUS);for(int x=((int)Math.floor(search.minX))>>4;x<=(((int)Math.floor(search.maxX))>>4);x++)for(int z=((int)Math.floor(search.minZ))>>4;z<=(((int)Math.floor(search.maxZ))>>4);z++)if(!w.hasChunk(x,z)){ball.discard();return true;}
 double wall=Double.POSITIVE_INFINITY,peer=Double.POSITIVE_INFINITY;net.minecraft.server.level.ServerPlayer victim=null;
 for(var shape:w.getBlockCollisions(ball,search))for(var bounds:shape.toAabbs())wall=Math.min(wall,entry(bounds.inflate(RADIUS),p,q));
 for(var player:r.bossPlayers()){if(!player.isAlive()||player.isSpectator()||player.level()!=w)continue;double d=entry(player.getBoundingBox().inflate(RADIUS),p,q);if(d<peer){peer=d;victim=player;}}
 if(victim!=null&&peer+1.e-9<wall){r.damage(victim,ball,POWER);ball.discard();return true;}if(wall!=Double.POSITIVE_INFINITY){ball.discard();return true;}ball.setPos(q);return true;}
 static int half(int ticks){return Math.max(1,(ticks+1)/2);}
 static void wallShard(KilnPlate plate){if(!plate.torn||plate.aborted)return;for(var chip:plate.chips){var d=chip.display();if(d==null||!d.isAlive())continue;var s=new ItemStack(Items.IRON_NUGGET);s.set(DataComponents.ITEM_MODEL,Identifier.fromNamespaceAndPath("copimine","kiln_void_shard"));((ItemRig)d).cm$model(s);}}
 static boolean cosmeticWhite(ServerLevel w,ParticleOptions fx){if(fx!=ParticleTypes.END_ROD)return false;var r=RiftService.get();if(r==null||r.bossWorld()!=w||r.bossMob()==null||r.bossMob().phase()!=3)return false;var ctl=RaidHands.controller();return ctl!=null&&ctl.activeFamily()==LastSealController.Family.GRAB_THROW;}
 static void whiteFiltered(ServerLevel w,ParticleOptions fx,net.minecraft.world.phys.Vec3 v){if(!cosmeticWhite(w,fx))RiftEffects.point(w,fx,v);}
}
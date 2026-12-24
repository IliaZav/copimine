package me.copimine.fabric.dungeon;
import java.util.*;
import me.copimine.dungeon.domain.Cuboid;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.illager.SpellcasterIllager;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import static me.copimine.fabric.dungeon.DungeonPlanStore.Wave;
/** Native dungeon equivalents, not calls into idle event VII. No unowned raid/vex/grief paths. */
public final class DungeonMobRules {
    public static final List<String> NAMES=List.of("zombie","skeleton","spider","marksman","archmage","warden");
    public static boolean valid(String name){return NAMES.contains(name);}
    public static boolean boss(String name){return Set.of("marksman","archmage","warden").contains(name);}
    public static EntityType<? extends Mob> type(String n){return switch(n){
        case "zombie"->EntityTypes.ZOMBIE;case "skeleton","marksman"->EntityTypes.SKELETON;
        case "spider"->EntityTypes.SPIDER;case "archmage"->EntityTypes.EVOKER;case "warden"->EntityTypes.WARDEN;
        default->throw new IllegalArgumentException("Unknown mob");};}
    static AABB box(String n,BlockPos p){var d=type(n).getDimensions();double r=d.width()/2.0;
        return new AABB(p.getX()+.5-r,p.getY(),p.getZ()+.5-r,p.getX()+.5+r,p.getY()+d.height(),p.getZ()+.5+r);}
    static boolean within(Cuboid r,AABB b){return b.minX>=r.minX()&&b.maxX<=r.maxX()+1&&b.minY>=r.minY()&&b.maxY<=r.maxY()+1&&b.minZ>=r.minZ()&&b.maxZ<=r.maxZ()+1;}
    static boolean fits(ServerLevel w,String n,BlockPos p){var b=box(n,p);return w.noBlockCollision(null,b)&&w.noBorderCollision(null,b);}
    private static void set(Mob m,net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> a,double v){if(v>0&&m.getAttribute(a)!=null)m.getAttribute(a).setBaseValue(v);}
    static Mob create(ServerLevel w,Wave spec){
        var m=type(spec.mob()).create(w,EntitySpawnReason.EVENT);if(m==null)return null;
        switch(spec.mob()){
            case "marksman"->{set(m,Attributes.MAX_HEALTH,90);set(m,Attributes.MOVEMENT_SPEED,.29);m.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));}
            case "skeleton"->m.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
            case "archmage"->{set(m,Attributes.MAX_HEALTH,105);set(m,Attributes.MOVEMENT_SPEED,.32);
                // Replace world-changing raid/vex spells with a signed, scoped line of native fangs.
                m.getGoalSelector().removeAllGoals(g->{String n=g.getClass().getName();return n.contains("SummonSpell")||n.contains("AttackSpell")||n.contains("Wololo")||n.contains("AvoidEntityGoal");});}
            case "warden"->{set(m,Attributes.MAX_HEALTH,160);set(m,Attributes.ATTACK_DAMAGE,14);set(m,Attributes.MOVEMENT_SPEED,.28);}
        }
        set(m,Attributes.MAX_HEALTH,spec.hp());set(m,Attributes.ATTACK_DAMAGE,spec.damage());set(m,Attributes.MOVEMENT_SPEED,spec.speed());m.setHealth(m.getMaxHealth());
        m.setCanPickUpLoot(false);m.skipDropExperience();for(var s:EquipmentSlot.values())m.setDropChance(s,0);
        if(boss(spec.mob()))m.addTag("copimine.dungeon.role."+spec.mob());
        return m;
    }
    private abstract static class SpellBridge extends Evoker{SpellBridge(EntityType<? extends Evoker> t,net.minecraft.world.level.Level l){super(t,l);}static void cast(Evoker e,boolean on){e.setIsCastingSpell(on?IllagerSpell.FANGS:IllagerSpell.NONE);}}
    private record Cast(int due,int next){}
    private static final Map<Mob,Cast> casts=new WeakHashMap<>();
    static void target(Mob mob,ServerPlayer p,Cuboid room,int now){
        if(mob instanceof Warden w){
            // Preserve a stable native attack target: assigning the target itself restarts the
            // vanilla SonicBoom cooldown. Refresh anger without resetting the attack clock.
            if(w.getTarget()!=p){w.increaseAngerAt(p,100,false);w.setAttackTarget(p);}
            else if(now%30==Math.floorMod(w.getId(),30)&&w.getAngerLevel()!=net.minecraft.world.entity.monster.warden.AngerLevel.ANGRY)w.increaseAngerAt(p,80,false);
            return;
        }
        if(mob.getTarget()!=p)mob.setTarget(p);
        if(!(mob instanceof Evoker e)||!mob.entityTags().contains("copimine.dungeon.role.archmage"))return;
        var state=casts.getOrDefault(mob,new Cast(0,now+20));var level=(ServerLevel)mob.level();
        if(state.due()>0&&now>=state.due()){
            SpellBridge.cast(e,false);
            var origin=mob.position();var toward=p.position().subtract(origin).multiply(1,0,1).normalize();
            if(mob.hasLineOfSight(p)&&!toward.equals(net.minecraft.world.phys.Vec3.ZERO)){
                for(int i=1;i<=7;i++){var pt=origin.add(toward.scale(i*1.35));var b=BlockPos.containing(pt);
                    if(!DungeonProgression.deck(level,room,b))continue;
                    level.addFreshEntity(new EvokerFangs(level,pt.x,b.getY(),pt.z,(float)Math.atan2(toward.z,toward.x),i*2,e));
                }
            }
            casts.put(mob,new Cast(0,now+76));return;
        }
        if(state.due()==0&&now>=state.next()&&mob.distanceToSqr(p)<196&&mob.hasLineOfSight(p)){
            SpellBridge.cast(e,true);e.getNavigation().stop();casts.put(mob,new Cast(now+20,now+96));return;
        }
        casts.putIfAbsent(mob,state);
    }
}

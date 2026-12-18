package me.copimine.fabric.event;

import me.copimine.endevent.domain.EchoScalingPolicy;
import me.copimine.fabric.RiftMobs.Echo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import java.util.UUID;

/** One target, one finite memory, vanilla navigation and line-of-sight checks. */
public final class EchoDuel {
    private final UUID owner;
    private final float damage;
    private int side, nextSwing, nextStep, nextGuard, guardEnd, nextJump;
    private int samples, pressure, criticals, guarded;
    private int lastApproach, retreatUntil, nextFeint;
    private final boolean ranged;
    private int arrows, nextShot, shootAt;
    private net.minecraft.world.phys.Vec3 drawnAt, meleeOrigin, meleeAim;
    private TrialTelegraph burst;
    private boolean lastStand;
    private int meleeDue;
    private double previousDistance;
    public EchoDuel(ServerPlayer p,Echo actor) {
        owner=p.getUUID();
        side=(actor.getId()&1)==0?1:-1;
        nextSwing=12+Math.floorMod(actor.getId(),9);
        damage=(float)EchoScalingPolicy.copyDamage(Math.clamp(p.getAttributeValue(Attributes.ATTACK_DAMAGE),2,8));
        actor.getAttribute(Attributes.MAX_HEALTH).setBaseValue(EchoScalingPolicy.copyMaxHealth(p.getMaxHealth()));
        actor.setHealth(actor.getMaxHealth());
        actor.owner(p.getId());
        boolean bow=false;
        for(var slot:new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,
                EquipmentSlot.FEET,EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND}){
            var original=p.getItemBySlot(slot);
            if(original.isEmpty())continue;
            // Do not copy containers, enchants, item identities, consumables or custom components.
            var type=original.getItem();
            if(!net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(type).getNamespace().equals("minecraft"))continue;
            boolean hand=slot==EquipmentSlot.MAINHAND || slot==EquipmentSlot.OFFHAND;
            boolean weapon=type==Items.SHIELD || original.is(ItemTags.SWORDS) || original.is(ItemTags.AXES)
                    || type instanceof BowItem || type instanceof CrossbowItem;
            if(hand && !weapon)continue;
            var replica=new ItemStack(type);
            if(!hand && actor.getEquipmentSlotForItem(replica)!=slot)continue;
            actor.setItemSlot(slot,replica);
            actor.setDropChance(slot,0);
            if(slot==EquipmentSlot.MAINHAND && (type instanceof BowItem || type instanceof CrossbowItem))bow=true;
        }
        ranged=bow;arrows=bow?24:0;nextShot=30;
    }
    public UUID owner(){return owner;}
    public boolean chargingLastStand(){return burst!=null;}
    public void received(ServerPlayer p){
        if(samples>=32){samples/=2;pressure/=2;criticals/=2;}
        samples++;
        if(p.isSprinting())pressure++;
        if(!p.onGround() && p.getDeltaMovement().y<0)criticals++;
    }
    public void tick(Echo e,ServerPlayer p){
        if(p==null || !owner.equals(p.getUUID()) || !p.isAlive() || p.isSpectator() || e.level()!=p.level()){
            e.getNavigation().stop();e.stopUsingItem();drawnAt=null;burst=null;meleeOrigin=null;return;
        }
        if(e.form()!=p.getId())e.owner(p.getId());
        int t=e.tickCount;
        var rift=RiftService.get();
        if(burst!=null){
            if(rift.echoBurstTick(e,p,burst)){burst=null;nextSwing=t+40;nextShot=t+40;}
            return;
        }
        if(meleeOrigin!=null){
            e.getNavigation().stop();e.getMoveControl().strafe(0,0);
            e.getLookControl().setLookAt(meleeAim.x,meleeAim.y,meleeAim.z);
            if(t<meleeDue)return;
            var weapon=e.getMainHandItem();
            e.swing(InteractionHand.MAIN_HAND,weapon.getAttackAnimation(),true);
            guarded=p.isBlocking()?Math.min(4,guarded+1):Math.max(0,guarded-1);
            rift.echoStrikeContact(e,p,meleeOrigin,meleeAim,damage);
            meleeOrigin=null;
            nextSwing=t+(weapon.is(ItemTags.AXES)?23:17)+Math.floorMod(e.getId()+t,4);
            return;
        }
        if(!lastStand && e.getHealth()<=e.getMaxHealth()*.26 && e.distanceToSqr(p)<=49
                && e.hasLineOfSight(p) && drawnAt==null && t>=nextSwing){
            lastStand=true; e.stopUsingItem();
            burst=rift.echoBurst(e,p);
            return;
        }
        var line=p.position().subtract(e.position()).multiply(1,0,1);
        double d=line.length();
        var dir=line.normalize();
        e.getLookControl().setLookAt(p,40,40);
        e.setYRot((float)Math.toDegrees(Math.atan2(-dir.x,dir.z)));
        if(t>=nextStep){
            side=-side;
            nextStep=t+11+Math.floorMod(t+e.getId(),10);
        }
        if(e.isUsingItem() && t>=guardEnd)e.stopUsingItem();
        boolean visible=e.hasLineOfSight(p);
        boolean rush=samples>=3 && pressure*2>=samples;
        boolean flank=p.isBlocking() || guarded>1;
        if(previousDistance-d>.19 && d<4)lastApproach=t;
        previousDistance=d;
        if(t>=nextFeint && t-lastApproach<5 && (rush || p.isSprinting()) && d<2.8 && nextSwing-t>5){
            retreatUntil=t+5;nextFeint=t+46;side=-side;
        }
        if(drawnAt!=null){
            e.getNavigation().stop();e.getMoveControl().strafe(0,0);
            e.getLookControl().setLookAt(drawnAt.x,drawnAt.y,drawnAt.z);
            if(t<shootAt)return;
            var aim=drawnAt;drawnAt=null;
            e.stopUsingItem();
            nextShot=t+(e.getMainHandItem().getItem() instanceof CrossbowItem?55:42);
            if(!visible || d>18)return; // Losing the duel target cancels this shot.
            var world=(ServerLevel)e.level();
            var arrow=new net.minecraft.world.entity.projectile.arrow.Arrow(world,e,
                    new ItemStack(Items.ARROW),new ItemStack(Items.BOW));
            arrow.setPos(e.getEyePosition());
            var delta=aim.subtract(arrow.position());
            double travel=Math.min(15,delta.length()/1.78);
            arrow.setDeltaMovement(delta.add(0,.026*travel*travel,0).normalize().scale(1.78));
            arrow.setOwner(e);
            arrow.addTag("copimine.event");
            arrow.addTag("copimine.gen."+e.generation());
            arrow.addTag("copimine.echo");
            if(rift.spawnTrialArrow(world,e,arrow)){
                arrows--;
                world.playSound(null,e.getX(),e.getY(),e.getZ(),SoundEvents.SKELETON_SHOOT,
                        net.minecraft.sounds.SoundSource.HOSTILE,.82f,1.08f);
            }
            return;
        }
        if(ranged && arrows>0 && visible && d>=4 && d<=17 && t>=nextShot && !e.isUsingItem()){
            drawnAt=p.position().add(0,1.05,0);
            shootAt=t+18;guardEnd=shootAt+1;
            e.getNavigation().stop(); e.getMoveControl().strafe(0,0);
            e.startUsingItem(InteractionHand.MAIN_HAND);
            ((ServerLevel)e.level()).playSound(null,e.getX(),e.getY(),e.getZ(),
                    SoundEvents.CROSSBOW_LOADING_START.value(),net.minecraft.sounds.SoundSource.HOSTILE,.67f,1.45f);
            return;
        }
        boolean closing=d>3.1 || !visible;
        e.setSprinting(closing && !e.isUsingItem());
        if(closing){
            if(t%6==0 || e.getNavigation().isDone() && t%3==0)
                e.getNavigation().moveTo(p,1.05);
            return;
        }
        e.getNavigation().stop();
        if(t>=nextGuard && d<2.8 && e.getOffhandItem().getItem()==Items.SHIELD &&
                nextSwing-t>6 && (rush || p.isSprinting())){
            e.startUsingItem(InteractionHand.OFF_HAND);
            guardEnd=t+9;nextGuard=t+82;
        }
        float advance=d>(rush?2.45:2.1)?.65f:d<1.6 || t<nextSwing-9?-.65f:0;
        if(t<retreatUntil)advance=-.95f;
        else if(t+3>=nextSwing && d>2.25)advance=.95f;
        // Don't commit a backwards dodge or flank across an unsupported edge.
        var test=e.getBoundingBox().move(dir.x*advance*.7+dir.z*side*.5,0,dir.z*advance*.7-dir.x*side*.5);
        if(e.onGround() && (e.level().noCollision(e,test.move(0,-.55,0)) || !e.level().noCollision(e,test))){
            side=-side;advance=0;retreatUntil=0;
            e.getMoveControl().strafe(0,0);
        }else e.getMoveControl().strafe(advance,side*(flank?.95f:.55f));
        if(e.isUsingItem())return;
        if(t>=nextJump && e.onGround() && d>1.8 && nextSwing-t>=4 && nextSwing-t<=7
                && (criticals>=2 || p.getHealth()<8)){
            e.getJumpControl().jump();nextJump=t+60;
        }
        if(t<nextSwing || d>2.65 || Math.abs(p.getY()-e.getY())>1.55)return;
        var weapon=e.getMainHandItem();
        int warning=weapon.is(ItemTags.AXES)?12:9;
        meleeOrigin=e.position();meleeAim=p.position().add(0,.9,0);
        meleeDue=t+warning;
        rift.echoStrikePrepare(e,p,meleeOrigin,meleeAim,warning);
    }
}

package me.copimine.r139lab.observe;
@org.spongepowered.asm.mixin.Mixin(value=net.minecraft.client.renderer.entity.EntityRenderDispatcher.class,priority=300)
abstract class NativeRenderObserve {
 @org.spongepowered.asm.mixin.injection.Inject(method="extractEntity",at=@org.spongepowered.asm.mixin.injection.At("RETURN"))
 private void qa$record(net.minecraft.world.entity.Entity actor,float partial,org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.client.renderer.entity.state.EntityRenderState> c){
   if(!(actor instanceof net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball) || !Boolean.getBoolean("copimine.test.r137"))return;
   var e=c.getReturnValue();var d=(net.minecraft.client.renderer.entity.EntityRenderDispatcher)(Object)this;
   var add=d.getRenderer(e).getRenderOffset(e);double age=(double)actor.tickCount+partial;
   System.out.println("R139_DRAW_ORB key="+actor.getId()+" phaseAge="+age+" time="+System.nanoTime()+" pos="+new net.minecraft.world.phys.Vec3(e.x+add.x,e.y+add.y,e.z+add.z)+" raw="+new net.minecraft.world.phys.Vec3(e.x,e.y,e.z)+" partial="+partial);
 }
}

@org.spongepowered.asm.mixin.Mixin(net.minecraft.client.multiplayer.ClientPacketListener.class)
abstract class NativeMotionObserve {
 @org.spongepowered.asm.mixin.injection.Inject(method="handleSetEntityMotion",at=@org.spongepowered.asm.mixin.injection.At("RETURN"))
 private void qa$motion(net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket pk,org.spongepowered.asm.mixin.injection.callback.CallbackInfo c){
  var m=net.minecraft.client.Minecraft.getInstance();if(m.player!=null&&pk.id()==m.player.getId())System.out.println("R139_NATIVE_VELOCITY epoch="+System.currentTimeMillis()+" packet="+pk.movement()+" client="+m.player.getDeltaMovement()+" use="+m.player.isUsingItem());
 }
}

@org.spongepowered.asm.mixin.Mixin(net.minecraft.world.entity.Entity.class)
abstract class NativePushObserve {
 @org.spongepowered.asm.mixin.Unique private net.minecraft.world.phys.Vec3 qa$before;
 @org.spongepowered.asm.mixin.Unique private int qa$pushCount;
 @org.spongepowered.asm.mixin.Unique private me.copimine.fabric.RiftMobs.Actor qa$source;
 @org.spongepowered.asm.mixin.injection.Inject(method="push(Lnet/minecraft/world/entity/Entity;)V",at=@org.spongepowered.asm.mixin.injection.At("HEAD"))
 private void qa$pre(net.minecraft.world.entity.Entity other,org.spongepowered.asm.mixin.injection.callback.CallbackInfo c){
  var p=net.minecraft.client.Minecraft.getInstance().player;var self=(net.minecraft.world.entity.Entity)(Object)this;qa$before=null;qa$source=null;if(p==null)return;
  if(self==p&&other instanceof me.copimine.fabric.RiftMobs.Actor actor){qa$source=actor;}else if(other==p&&self instanceof me.copimine.fabric.RiftMobs.Actor actor){qa$source=actor;}else return;
  qa$before=p.getDeltaMovement();
 }
 @org.spongepowered.asm.mixin.injection.Inject(method="push(Lnet/minecraft/world/entity/Entity;)V",at=@org.spongepowered.asm.mixin.injection.At("RETURN"))
 private void qa$post(net.minecraft.world.entity.Entity other,org.spongepowered.asm.mixin.injection.callback.CallbackInfo c){
  var p=net.minecraft.client.Minecraft.getInstance().player;if(p==null||qa$before==null||qa$source==null)return;var after=p.getDeltaMovement();var delta=after.subtract(qa$before);if(delta.lengthSqr()>1e-10){var role=qa$source.role();var stage=qa$source instanceof me.copimine.fabric.RiftMobs.Tentacle t?t.gripStage():-1;String path=qa$pushCount++<3?java.util.Arrays.stream(Thread.currentThread().getStackTrace()).map(f->f.getClassName()+"."+f.getMethodName()).filter(f->f.startsWith("net.minecraft.world.entity")).limit(6).toList().toString():"-";System.out.println("QA_PASSIVE_PUSH epoch="+System.currentTimeMillis()+" role="+role+" stage="+stage+" source="+net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(qa$source.getType())+" sourcePushable="+qa$source.isPushable()+" self="+(((Object)this)==p)+" before="+qa$before+" after="+after+" delta="+delta+" playerUse="+p.isUsingItem()+" overlap="+p.getBoundingBox().intersects(qa$source.getBoundingBox())+" path="+path);}
  qa$before=null;qa$source=null;
 }
 @org.spongepowered.asm.mixin.injection.Inject(method="collide",at=@org.spongepowered.asm.mixin.injection.At("RETURN"))
 private void qa$collision(net.minecraft.world.phys.Vec3 request,org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.world.phys.Vec3> ci){
  var p=net.minecraft.client.Minecraft.getInstance().player;if((Object)this!=p||p==null)return;var result=ci.getReturnValue();if(Math.abs(request.x-result.x)<.001&&Math.abs(request.z-result.z)<.001&&Math.abs(request.y-result.y)<.001)return;var area=p.getBoundingBox().expandTowards(request).inflate(.12);var actors=p.level().getEntitiesOfClass(me.copimine.fabric.RiftMobs.Actor.class,area,e->e.isAlive());if(!actors.isEmpty())System.out.println("QA_NATIVE_COLLISION epoch="+System.currentTimeMillis()+" requested="+request+" actual="+result+" use="+p.isUsingItem()+" actors="+actors.stream().map(a->a.role()+":"+(a instanceof me.copimine.fabric.RiftMobs.Tentacle t?t.gripStage():-1)+":canCollide="+p.canCollideWith(a)+":push="+a.isPushable()+":cast="+(a instanceof me.copimine.fabric.RiftMobs.Guardian g?g.cast():-1)+":box="+a.getBoundingBox()).toList());
 }
}

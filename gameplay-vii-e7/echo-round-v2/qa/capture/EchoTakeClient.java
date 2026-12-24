package me.copimine.e2take;
import java.nio.file.*;import java.util.*;import net.minecraft.client.Minecraft;import net.minecraft.client.Screenshot;import net.minecraft.client.renderer.GameRenderer;import net.minecraft.client.DeltaTracker;import net.minecraft.world.InteractionHand;import me.copimine.fabric.RiftMobs;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.At;import org.spongepowered.asm.mixin.injection.Inject;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(GameRenderer.class)
public abstract class EchoTakeClient{
 @Inject(method="render()V",at=@At("TAIL"),require=1)private void e2$frame(CallbackInfo ci){Take.frame((GameRenderer)(Object)this);}
 public static final class Take{
  static net.minecraft.client.multiplayer.ClientPacketListener joined;
  static net.minecraft.world.phys.Vec3 offset,trackingCenter;
  static void sideCamera(Minecraft m,RiftMobs.Echo e){
   if(!Files.isRegularFile(Path.of("SIDE-VIEW")))return;
   var p=m.player;var c=p.position().lerp(e.position(),.5);
   if(offset==null){var v=e.position().subtract(p.position()).normalize();offset=new net.minecraft.world.phys.Vec3(v.z*5.2,2.50,-v.x*5.2);trackingCenter=c;m.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);}
   trackingCenter=trackingCenter.lerp(c,.08);me.copimine.echoqa.ShotPose.origin=trackingCenter.add(offset);me.copimine.echoqa.ShotPose.target=c.add(0,1.08,0);
  }
  static long start,stamp,firstGame,lastGame,authTick,frames,lastHit;static boolean renderProof,wasSwing;
 @SuppressWarnings({"unchecked","rawtypes"})
 static void verifyLook(Minecraft minecraft,RiftMobs.Echo mob)throws ReflectiveOperationException{
  var dispatcher=minecraft.getEntityRenderDispatcher();net.minecraft.client.renderer.entity.EntityRenderer renderer=dispatcher.getRenderer(mob);
  var state=(net.minecraft.client.renderer.entity.state.LivingEntityRenderState)renderer.createRenderState(mob,1f);
  Class<?> c=renderer.getClass();Class<?> st=net.minecraft.client.renderer.entity.state.LivingEntityRenderState.class;
  var tint=c.getDeclaredMethod("getModelTint",st);tint.setAccessible(true);var layer=c.getDeclaredMethod("getRenderType",st,boolean.class,boolean.class,boolean.class);layer.setAccessible(true);var loc=c.getDeclaredMethod("getTextureLocation",st);loc.setAccessible(true);
  int rgba=(Integer)tint.invoke(renderer,state);var material=(net.minecraft.client.renderer.rendertype.RenderType)layer.invoke(renderer,state,true,false,false);
  boolean own=loc.invoke(renderer,state).equals(minecraft.player.getSkin().body().texturePath());
  System.out.printf("E3_RENDER ownerTexture=%b alpha=%d rgb=%06x transparentBlending=%b role=%d marker=%d%n",own,rgba>>>24,rgba&0xffffff,material.hasBlending(),mob.role(),mob.armour());
  if(!own||rgba!=0xFFDEDAE3||material.hasBlending())throw new IllegalStateException("R1 graphical pipeline failed personal opaque skin contract");
  renderProof=true;
 }
  static final class Vec3Probe{
   @SuppressWarnings({"rawtypes","unchecked"}) static void sample(Minecraft mc,RiftMobs.Echo mob){
    var r=(net.minecraft.client.renderer.entity.EntityRenderer)mc.getEntityRenderDispatcher().getRenderer(mob);
    var st=(net.minecraft.client.renderer.entity.state.LivingEntityRenderState)r.createRenderState(mob,1f);
    var v=mc.player.position().subtract(mob.position());float desired=(float)Math.toDegrees(Math.atan2(-v.x,v.z));
    System.out.printf("E3_CLIENT_SWING bodyYaw=%.1f networkYaw=%.1f pitch=%.1f targetAngle=%.1f bodyError=%.1f reach=%.2f%n",st.bodyRot,mob.getYRot(),st.xRot,desired,Math.abs(net.minecraft.util.Mth.wrapDegrees(st.bodyRot-desired)),mob.distanceTo(mc.player));
   }}
  static int observedUse;static net.minecraft.world.item.ItemUseAnimation observedKind;
  @SuppressWarnings({"rawtypes","unchecked"}) static void recordActualHand(Minecraft m,RiftMobs.Echo echo){
   if(!echo.isUsingItem())return;var use=echo.getUseItem().getUseAnimation();if(observedKind==use&&Math.abs(observedUse-echo.getUseItemRemainingTicks())<4)return;observedUse=echo.getUseItemRemainingTicks();observedKind=use;
   if(use!=net.minecraft.world.item.ItemUseAnimation.EAT&&use!=net.minecraft.world.item.ItemUseAnimation.DRINK)return;
   var rr=(net.minecraft.client.renderer.entity.LivingEntityRenderer)m.getEntityRenderDispatcher().getRenderer(echo);
   var frame=(net.minecraft.client.renderer.entity.state.HumanoidRenderState)rr.createRenderState(echo,1);var model=(net.minecraft.client.model.HumanoidModel)rr.getModel();model.setupAnim(frame);
   var part=frame.mainArm==net.minecraft.world.entity.HumanoidArm.RIGHT?model.rightArm:model.leftArm;
   System.out.printf("E5_ACTUAL_CLIENT_USE action=%s handPitch=%.2f handYaw=%.2f activeTicks=%.1f remaining=%d%n",use,part.xRot,part.yRot,frame.ticksUsingItem,echo.getUseItemRemainingTicks());
  }
  static void frame(GameRenderer renderer){
   if(!Boolean.getBoolean("copimine.echo.test")||!Files.isRegularFile(Path.of("E2-LAB-ONLY")))return;
   var m=Minecraft.getInstance();var srv=m.getCurrentServer();
   if(srv==null||!srv.ip.matches("127[.]0[.]0[.]1:[0-9]{1,5}")||m.level==null||m.player==null||!m.player.getGameProfile().name().equals("EchoReview")||m.getConnection()==null)return;
   if(joined!=m.getConnection()&&m.level.getGameTime()>=5){joined=m.getConnection();String nonce=UUID.randomUUID().toString().replace("-","").substring(0,24);joined.sendCommand("register "+nonce+" "+nonce);System.out.println("E2_TAKE_CLIENT local synthetic registration");}
   if(m.gui.screen()!=null)return;m.gui.toastManager().clear();
   RiftMobs.Echo e=null;for(var ent:m.level.entitiesForRendering())if(ent instanceof RiftMobs.Echo target){if(e!=null)return;e=target;}
   if(e==null)return;if(!e.isInvisible()&&e.armour()==7&&!renderProof){try{verifyLook(m,e);}catch(ReflectiveOperationException bad){throw new IllegalStateException(bad);}}var p=m.player;var gaze=e.position().add(0,1.05,0);
   recordActualHand(m,e);sideCamera(m,e);p.lookAt(Anchor.EYES,gaze); // No server camera packet; a recording-only local operator follows the actual actor.
   final long now=System.nanoTime();long gt=m.level.getGameTime();
   if(start==0){start=now;firstGame=gt;System.out.println("E2_TAKE_CLIENT tracked id="+e.getId()+" gameTime="+gt);}
   long t=gt-firstGame;m.options.keyRight.setDown(t>=208&&t<221||t>=292&&t<302);m.options.keyLeft.setDown(t>=249&&t<263);m.options.keyDown.setDown(t>=200&&t<207||t>=271&&t<280&&p.distanceTo(e)<2.4);
   if(t>206&&e.isSwinging()&&!wasSwing){Vec3Probe.sample(m,e);}wasSwing=e.isSwinging();
   if((!Files.isRegularFile(Path.of("MEALS-REVIEW"))||t>450)&&t>210&&p.distanceTo(e)<3.05&&t-lastHit>27&&m.gameMode!=null){m.gameMode.attack(p,e);p.swing(InteractionHand.MAIN_HAND,p.getMainHandItem().getAttackAnimation(),true);lastHit=t;}
   if(now-stamp<50_000_000L||frames>=330||t>545)return;
   stamp=now;int index=(int)frames++;long delta=(now-start)/1000000;final long tick=gt;final boolean hidden=e.isInvisible();final int id=e.getId();final float hp=e.getHealth();
   System.out.printf("E7_FRAME index=%d sceneAge=%d%n",index,e.armour()==7?-1:e.armour()-32);
   Path out=Path.of("frames",String.format(java.util.Locale.ROOT,"%04d.png",index));
   Screenshot.takeScreenshot(renderer.mainRenderTarget(),pixels->{try(pixels){pixels.writeToFile(out);System.out.printf("E2_CAPTURE %d %d %d %b %d %.1f %d %d%n",index,delta,tick,hidden,id,hp,pixels.getWidth(),pixels.getHeight());}catch(Exception bad){throw new IllegalStateException(bad);}});
  }
 }
}

// View-only spectator angle without changing the player entity, controls or packet flow.
@Mixin(net.minecraft.client.Camera.class)
abstract class EchoSideCamera{
 @org.spongepowered.asm.mixin.Shadow protected abstract void setRotation(float yaw,float pitch);
 @org.spongepowered.asm.mixin.Shadow protected abstract void setPosition(net.minecraft.world.phys.Vec3 p);
 @Inject(method="alignWithEntity",at=@At("TAIL"),require=1)private void e3$sidePose(float partial,CallbackInfo ci){
  var o=me.copimine.echoqa.ShotPose.origin;var g=me.copimine.echoqa.ShotPose.target;if(o==null||g==null)return;
  var d=g.subtract(o);setPosition(o);setRotation((float)Math.toDegrees(Math.atan2(-d.x,d.z)),(float)-Math.toDegrees(Math.atan2(d.y,Math.sqrt(d.x*d.x+d.z*d.z))));
 }
}

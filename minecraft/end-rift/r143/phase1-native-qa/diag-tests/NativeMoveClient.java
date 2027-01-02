package me.copimine.r137lab;
import java.nio.file.*;import net.fabricmc.api.ClientModInitializer;import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;import net.minecraft.client.Minecraft;
public final class NativeMoveClient implements ClientModInitializer {
 int age;String prev="";Path action;public void onInitializeClient(){if(!Boolean.getBoolean("copimine.test.r137")||!Files.exists(Path.of("loopback-fixture.marker")))throw new AssertionError("lab only");action=Path.of(System.getProperty("copimine.r137.action"));ClientTickEvents.START_CLIENT_TICK.register(this::tick);ClientTickEvents.END_CLIENT_TICK.register(this::trace);}
 int ticks;void trace(Minecraft c){if(c.player==null||c.level==null)return;ticks++;if(ticks%6==0)traceLease(c);System.out.println("QA_CLIENT epoch="+System.currentTimeMillis()+" tick="+ticks+" move="+c.player.getDeltaMovement()+" pos="+c.player.position()+" use="+c.player.isUsingItem());for(var e:c.level.getEntitiesOfClass(net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball.class,c.player.getBoundingBox().inflate(75.0),a->a.isAlive()))System.out.println("R139_CLIENT_ORB key="+e.getId()+" age="+e.tickCount+" tick="+ticks+" pos="+e.position()+" vel="+e.getDeltaMovement());}
 void traceLease(Minecraft c){try{var cls=Class.forName("me.copimine.client.GuardianHullView");var names=java.util.List.of("id","gen","tick","expires");var a=new java.util.ArrayList<Object>();for(String n:names){var f=cls.getDeclaredField(n);f.setAccessible(true);a.add(f.get(null));}System.out.println("QA_NATIVE_LEASE epoch="+System.currentTimeMillis()+" worldTick="+c.level.getGameTime()+" lease="+a+" guardians="+c.level.getEntitiesOfClass(me.copimine.fabric.RiftMobs.Guardian.class,c.player.getBoundingBox().inflate(40),g->g.isAlive()).stream().map(g->g.getId()+":"+g.cast()+":"+c.player.canCollideWith(g)+":"+g.getBoundingBox()).toList());}catch(Exception e){throw new IllegalStateException(e);}}
 void tick(Minecraft c){if(c.player==null||c.gameMode==null)return;String cmd="wait";try{cmd=Files.readString(action).strip();}catch(Exception ignored){} if(!cmd.equals(prev)){prev=cmd;age=0;}age++;
 // All movement comes from ordinary vanilla controls, never written position/velocity packets.
 c.options.keyUp.setDown(cmd.endsWith("forward"));c.options.keyDown.setDown(cmd.endsWith("back"));c.options.keyLeft.setDown(cmd.endsWith("left"));c.options.keyRight.setDown(cmd.endsWith("right"));boolean use=cmd.startsWith("shield");
 if(use&&!c.player.getMainHandItem().is(net.minecraft.world.item.Items.SHIELD)){
    // Ordinary hotbar button: use the next carried survival shield after the current one breaks.
    for(int slot:new int[]{1,3,4,5})if(c.player.getInventory().getItem(slot).is(net.minecraft.world.item.Items.SHIELD)){
      net.minecraft.client.KeyMapping.click(c.options.keyHotbarSlots[slot].getDefaultKey());System.out.println("QA_P1_SPARE_SWITCH slot="+slot+" tick="+ticks);break;}
    use=false;
 }
 c.options.keyUse.setDown(use);c.options.keyAttack.setDown(false);c.options.keyJump.setDown(false);c.options.keySprint.setDown(false);
 }
}

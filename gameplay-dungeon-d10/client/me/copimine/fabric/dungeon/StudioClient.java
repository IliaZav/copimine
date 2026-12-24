package me.copimine.fabric.dungeon;
import java.util.*;
import me.copimine.fabric.dungeon.studio.BuilderOverlayInvoker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
/** Client-only view, never inserts a preview actor into a level. */
public final class StudioClient implements ClientModInitializer {
 private static boolean previewFault;
 static StudioFrame.Data data;static boolean overlay;static String areaKey="";static long until;
 private static final Map<String,Mob> previews=new HashMap<>();
 private static net.minecraft.client.multiplayer.ClientLevel world;
 public static void command(String cmd){var m=Minecraft.getInstance();if(m.getConnection()!=null)m.getConnection().sendCommand("dunencounter "+cmd);}
 static void nativeCommand(String cmd){var m=Minecraft.getInstance();if(m.getConnection()!=null)m.getConnection().sendCommand(cmd);}
 static void view(String key){areaKey=key;overlay=true;until=System.nanoTime()+60_000_000_000L;Minecraft.getInstance().gui.setScreen(null);}
 static Mob model(String role){
   var m=Minecraft.getInstance();if(m.level==null)return null;if(world!=m.level){previews.clear();world=m.level;}
   return previews.computeIfAbsent(role,n->{
      var e=DungeonMobRules.type(n).create(m.level,EntitySpawnReason.EVENT);
      if(e!=null)e.setId(-1000-DungeonMobRules.NAMES.indexOf(n)); // local render-only ID, never registered with ClientLevel
      if(e!=null&&(n.equals("marksman")||n.equals("skeleton")))e.setItemSlot(EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
      return e;
   });
 }
 public void onInitializeClient(){
   ClientPlayConnectionEvents.DISCONNECT.register((h,m)->{data=null;overlay=false;previews.clear();world=null;});
   ClientPlayNetworking.registerGlobalReceiver(StudioFrame.ID,(packet,ctx)->{
     ctx.client().execute(()->{try{
        var f=packet.decode();if(ctx.client().level==null||!f.dimension().equals(ctx.client().level.dimension().identifier().toString()))return;
        data=f;until=System.nanoTime()+60_000_000_000L;
        if(f.open())ctx.client().gui.setScreen(new StudioScreen());else if(ctx.client().gui.screen() instanceof StudioScreen screen)screen.update();
     }catch(RuntimeException ignored){data=null;overlay=false;}});
   });
   var render=RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath("copimine","textures/selection.png"));
   LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
     var d=data;var mc=Minecraft.getInstance();if(!overlay||d==null||mc.level==null||!d.dimension().equals(mc.level.dimension().identifier().toString())||System.nanoTime()>until){overlay=false;return;}
     var state=ctx.levelState().cameraRenderState;if(state==null||state.pos==null)return;var cam=state.pos;
     var list=new ArrayList<StudioFrame.Area>();
     if(!areaKey.isEmpty())d.areas().stream().filter(a->(a.kind()+"."+a.name()).equals(areaKey)).findFirst().ifPresent(list::add);
     else{var room=d.rooms().stream().filter(q->q.id().equals(d.selected())).findFirst().orElse(null);
       if(room!=null)d.areas().stream().filter(a->a.name().equals(room.room())||a.name().equals(room.trigger())||a.name().equals(room.exit())||a.name().equals(room.entrance())||a.name().equals(room.gate())||room.waves().stream().anyMatch(w->w.area().equals(a.name())||w.spawn().equals(a.name()))).limit(32).forEach(list::add);}
     list.addAll(d.cloneBoxes());
     ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(),render,(pose,v)->{
       for(var a:list){int c=d.cloneBoxes().contains(a)?0x72e7ae:color(a.kind(),a.arenaRole());BuilderOverlayInvoker.studioBox(pose,v,cam,new EditorFrame.Box(d.dimension(),a.x1(),a.y1(),a.z1(),a.x2(),a.y2(),a.z2(),c),.01);}
     });
     if(!areaKey.isEmpty())return;
     int shown=0;var renderer=mc.getEntityRenderDispatcher();
     for(var mark:d.spawns()){
       var point=new Vec3(mark.x()+.5,mark.y(),mark.z()+.5);if(point.distanceToSqr(cam)>48*48||shown++>=24)continue;
       var e=model(mark.mob());if(e==null)continue;e.snapTo(point.x,point.y,point.z,0,0);
       net.minecraft.client.renderer.entity.state.EntityRenderState s;try{s=renderer.extractEntity(e,0);}catch(RuntimeException ex){if(!previewFault){previewFault=true;org.slf4j.LoggerFactory.getLogger("CopiMine Dungeon Studio").warn("Detached preview skipped",ex);}continue;}s.x=point.x;s.y=point.y;s.z=point.z;s.isInvisible=true;s.outlineColor=0xffac99ff;s.lightCoords=15728880;s.nameTag=null;s.shadowPieces.clear();s.shadowRadius=0;
       if(s instanceof LivingEntityRenderState l)l.isInvisibleToPlayer=false;
       renderer.submit(s,state,point.x-cam.x,point.y-cam.y,point.z-cam.z,ctx.poseStack(),ctx.submitNodeCollector());
     }
   });
 }
 static int color(String kind,String role){if(role.equals("DESTROY_SECTION"))return 0xf18a66;if(role.contains("PROTECTED")||role.contains("VICTORY")||role.contains("SAFE"))return 0x85e2a5;return switch(kind){case "ROOM"->0x72a9e3;case "SPAWN","WAVE"->0xa88de9;case "GATE"->0xe5bb75;case "EXIT","TRIGGER"->0x80e0b0;default->0x95b5bd;};}
}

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
 private static net.minecraft.client.KeyMapping surveyKey;
 public static String surveyKeyName(){return surveyKey==null?"K":surveyKey.getTranslatedKeyMessage().getString();}
 private static boolean previewFault;
 public static boolean flagActive(){return data!=null&&data.flags()!=null&&!data.flags().active().isEmpty()&&data.flags().draft()!=null&&Minecraft.getInstance().level!=null&&data.dimension().equals(Minecraft.getInstance().level.dimension().identifier().toString())&&System.nanoTime()<until;}private static final GhostSelection ghost=new GhostSelection();
 public static boolean pendingActive(){return data!=null&&data.pending()!=null&&Minecraft.getInstance().level!=null&&data.dimension().equals(Minecraft.getInstance().level.dimension().identifier().toString())&&System.nanoTime()<until;}
 public static boolean studioOverlayActive(){return overlay&&data!=null&&Minecraft.getInstance().level!=null&&data.dimension().equals(Minecraft.getInstance().level.dimension().identifier().toString())&&System.nanoTime()<until;}
 public static String pendingName(){return pendingActive()?data.pending().role().equals("UNASSIGNED")?"Новая область":data.pending().name():"";}
 public static void selection(SelectionFrame f){if(pendingActive()&&f.dimension().equals(data.dimension())){
    ghost.set(f.a(),f.b());until=System.nanoTime()+300_000_000_000L;var p=Minecraft.getInstance().player;
    if(p!=null){String size=f.a()!=null&&f.b()!=null?" · "+(Math.abs(f.a().getX()-f.b().getX())+1)+"×"+(Math.abs(f.a().getY()-f.b().getY())+1)+"×"+(Math.abs(f.a().getZ()-f.b().getZ())+1):"";
    p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(pendingName()+"  A: "+coords(f.a())+"  B: "+coords(f.b())+size));}
 }}
 private static net.minecraft.core.BlockPos block(StudioFrame.Grid v){return v==null?null:new net.minecraft.core.BlockPos(v.x(),v.y(),v.z());}
 private static String coords(net.minecraft.core.BlockPos p){return p==null?"—":p.getX()+","+p.getY()+","+p.getZ();}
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
 public void onInitializeClient(){DoorPreviewAudio.initialize();
   surveyKey=net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(new net.minecraft.client.KeyMapping("key.copimine_dungeon_studio.survey",com.mojang.blaze3d.platform.InputConstants.KEY_K,net.minecraft.client.KeyMapping.Category.MISC),net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.IN_GAME);
   net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(m->{while(surveyKey.consumeClick()){if(m.player!=null&&m.gui.screen()==null&&(StudioWand.tagged(m.player.getMainHandItem())||StudioFlag.tagged(m.player.getMainHandItem())))command("studio");}});

   ClientPlayConnectionEvents.DISCONNECT.register((h,m)->{data=null;overlay=false;ghost.clear();previews.clear();world=null;});
   ClientPlayNetworking.registerGlobalReceiver(StudioFrame.ID,(packet,ctx)->{
     ctx.client().execute(()->{try{
        var f=packet.decode();if(ctx.client().level==null||!f.dimension().equals(ctx.client().level.dimension().identifier().toString()))return;
        boolean began=f.pending()!=null&&(data==null||data.pending()==null);
        boolean enteringWorld=f.survey()!=null&&f.survey().armed()&&(data==null||data.survey()==null||!data.survey().armed());
        boolean flagWorld=f.flags()!=null&&f.flags().armed()&&(data==null||data.flags()==null||!data.flags().armed());
        if(began||f.pending()==null)ghost.clear();data=f;until=System.nanoTime()+(f.pending()!=null||f.flags()!=null&&!f.flags().active().isEmpty()?300_000_000_000L:60_000_000_000L);
        if(f.survey()!=null)ghost.set(block(f.survey().a()),block(f.survey().b()));
        if(f.flags()!=null&&f.flags().armed()&&f.flags().draft()!=null&&ctx.client().player!=null){var g=f.flags();var l=g.draft().layers().get(g.layer());ctx.client().player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Флажки: "+g.active()+" · этаж "+(g.layer()+1)+" · "+l.flags().size()+"/20"));}
        if((began||enteringWorld||flagWorld)&&!f.open()){ctx.client().gui.setScreen(null);overlay=false;return;}
        if(f.open()){if(ctx.client().gui.screen() instanceof StudioScreen screen)screen.acceptOpenSnapshot();else ctx.client().gui.setScreen(new StudioScreen());}else if(ctx.client().gui.screen() instanceof StudioScreen screen)screen.update();
     }catch(RuntimeException ignored){data=null;overlay=false;}});
   });
   var render=RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath("copimine_dungeon_studio","textures/solid.png"));
   LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
     var d=data;var mc=Minecraft.getInstance();
     if(flagActive()){var camera=ctx.levelState().cameraRenderState;if(camera!=null&&camera.pos!=null)ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(),render,(pose,v)->FlagPreview.draw(pose,v,camera.pos,d.flags().draft(),d.flags().layer(),true));return;}
     if(pendingActive()){
        var cam=ctx.levelState().cameraRenderState;if(cam!=null&&cam.pos!=null){int c=color(d.pending().kind(),d.pending().role());
          ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(),render,(pose,v)->{
             if(d.pending().role().equals("REWARD_ANCHOR")){var at=d.survey()==null?null:block(d.survey().anchor());if(at!=null)GhostSelection.chest(pose,v,cam.pos,at.getX(),at.getY(),at.getZ());}
             else ghost.draw(pose,v,cam.pos,c);
          });}
        return;
     }
     if(!overlay||d==null||mc.level==null||!d.dimension().equals(mc.level.dimension().identifier().toString())||System.nanoTime()>until){overlay=false;return;}
     var state=ctx.levelState().cameraRenderState;if(state==null||state.pos==null)return;var cam=state.pos;
     var list=new ArrayList<StudioFrame.Area>();
     if(!areaKey.isEmpty()&&!areaKey.equals("reward"))d.areas().stream().filter(a->(a.kind()+"."+a.name()).equals(areaKey)).findFirst().ifPresent(list::add);
     else{var room=d.rooms().stream().filter(q->q.id().equals(d.selected())).findFirst().orElse(null);
       if(room!=null)d.areas().stream().filter(a->a.name().equals(room.room())||a.name().equals(room.trigger())||a.name().equals(room.exit())||a.name().equals(room.entrance())||a.name().equals(room.gate())||room.waves().stream().anyMatch(w->w.area().equals(a.name())||w.spawn().equals(a.name()))).limit(32).forEach(list::add);}
     list.addAll(d.cloneBoxes());
     ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(),render,(pose,v)->{
       for(var a:list){int c=d.cloneBoxes().contains(a)?0x72e7ae:color(a.kind(),a.arenaRole());var polygon=d.polygons()==null?null:d.polygons().stream().filter(p->p.key().equals(a.kind()+"."+a.name())).findFirst().orElse(null);if(polygon!=null){FlagPreview.draw(pose,v,cam,polygon.shape(),0,false);continue;}if(a.name().startsWith("poly_"))continue;GhostSelection.drawBounds(pose,v,cam,new double[]{a.x1(),a.y1(),a.z1(),a.x2()+1.,a.y2()+1.,a.z2()+1.},c,!areaKey.isEmpty()&&!areaKey.equals("reward")||d.cloneBoxes().contains(a));}
       if(areaKey.equals("reward")||areaKey.isEmpty()){var prize=d.prizes().stream().filter(q->q.plan().equals(d.selected())).findFirst().orElse(null);if(prize!=null)GhostSelection.chest(pose,v,cam,prize.x(),prize.y(),prize.z());}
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

package review;
import net.fabricmc.api.ClientModInitializer;import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;import net.minecraft.client.*;import net.minecraft.core.*;
import net.minecraft.world.*;import net.minecraft.world.phys.*;import net.minecraft.world.entity.animal.golem.CopperGolem;import java.io.*;import java.nio.file.*;
public class FactoryCamera implements ClientModInitializer{
 final BlockPos vat=new BlockPos(8,130,8);int t=0,snapshot=0;boolean tried=false, submitted=false;int loginWait=0;
 static void click(Minecraft c,BlockPos pos,int slot){c.player.getInventory().setSelectedSlot(slot);var hit=new BlockHitResult(Vec3.atCenterOf(pos).add(0,.49,0),Direction.UP,pos,false);var v=c.gameMode.useItemOn(c.player,InteractionHand.MAIN_HAND,hit);System.out.println("LAB_INPUT_BLOCK slot="+slot+" pos="+pos+" result="+v);}
 final ContractCamera contractCamera=new ContractCamera();
 final RawMovie film=new RawMovie();final boolean valveDemo="single-valve".equals(System.getenv("COPIMINE_REVIEW_KIND")),worker=valveDemo||"single-worker".equals(System.getenv("COPIMINE_REVIEW_KIND"));int bindTicks=0,prevGauge=-2,gaugeTicks=0;
 int trayAge,trayAfter,trayEnd;boolean trayClicked=false;
 void trayShot(Minecraft c,String label,float n){System.out.println("R97_CLIENT_TRAY "+label+" fill="+n+" clockMs="+film.since());Screenshot.takeScreenshot(c.gameRenderer.mainRenderTarget(),im->{try(im){im.writeToFile(Path.of("r97-tray-"+label+".png"));}catch(IOException e){throw new RuntimeException(e);}});}
 boolean optimized=false;final BuildCamera growthCamera=new BuildCamera();final EngineerCamera engineerCamera=new EngineerCamera();int menus=0;boolean demoClicked=false;
 final AirCamera airCamera=new AirCamera();public void onInitializeClient(){
  if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single")){
   // The unchanged singleplayer demo owns its local world. Load only the normal production game modules there;
   // do not touch online auth, account/session checks, network endpoints or the demo play-time rules.
   new me.copimine.fabric.narcotics.NarcoticsModule().onInitializeServer();
   new me.copimine.fabric.brew.BrewLabModule().onInitializeServer();
   if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single-air")){new me.copimine.fabric.brew.AirScene().onInitializeServer();}else if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single-contract")){new me.copimine.fabric.brew.ContractScene().onInitializeServer();}else if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single-engineer")){new me.copimine.fabric.admin.AdminModule().onInitializeServer();new me.copimine.fabric.brew.BrewBlueprintModule().onInitializeServer();new me.copimine.fabric.brew.EngineerScene().onInitializeServer();}else if("single-growth".equals(System.getenv("COPIMINE_REVIEW_KIND")))new me.copimine.fabric.brew.FactoryGrowth().onInitializeServer();else new me.copimine.fabric.brew.FactoryScene().onInitializeServer();
  }
  ClientTickEvents.END_CLIENT_TICK.register(c->{
  if(!optimized&&c.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen){optimized=true;c.options.applyGraphicsPreset(net.minecraft.client.GraphicsPreset.FAST);c.options.enableVsync().set(false);c.options.renderDistance().set(3);c.options.simulationDistance().set(5);c.options.entityShadows().set(false);c.options.ambientOcclusion().set(false);c.options.biomeBlendRadius().set(0);c.options.bobView().set(false);if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single-engineer")){c.options.chatOpacity().set(0.0);c.options.notificationDisplayTime().set(.5);}c.options.save();System.out.println("LAB_GRAPHICS native "+c.options.renderDistance().get()+"/"+c.options.simulationDistance().get());}
  var screen=c.gui.screen();
  if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single")&&screen!=null&&++menus%25==0){
   var names=new java.util.ArrayList<String>();for(var element:screen.children())if(element instanceof net.minecraft.client.gui.components.Button b&&b.isVisible()&&b.isActive())names.add(b.getMessage().getString());
   if(menus%250==25)System.out.println("LAB_UI "+screen.getClass().getSimpleName()+" "+names);
   for(var element:screen.children())if(element instanceof net.minecraft.client.gui.components.Button b&&b.isVisible()&&b.isActive()){
    String name=b.getMessage().getString();
    if((!demoClicked&&c.isDemo()&&screen instanceof net.minecraft.client.gui.screens.TitleScreen&&name.equalsIgnoreCase("Play Demo World"))
      ||(c.isDemo()&&screen.getClass().getSimpleName().equals("PopupScreen")&&name.equalsIgnoreCase("Continue Playing!"))
      ||(screen.getClass().getSimpleName().contains("DemoIntro")&&name.toLowerCase(java.util.Locale.ROOT).contains("play"))
      ||(screen.getClass().getSimpleName().contains("Accessibility")&&(name.equalsIgnoreCase("Continue")||name.equalsIgnoreCase("Done")||name.equalsIgnoreCase("Start playing")))){
        if(screen instanceof net.minecraft.client.gui.screens.TitleScreen)demoClicked=true;
        b.onPress(new net.minecraft.client.input.KeyEvent(257,0,0,false));break;
    }
   }
  }
  if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single-air")){airCamera.tick(c);return;}if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single-contract")){contractCamera.tick(c);return;}
  if(String.valueOf(System.getenv("COPIMINE_REVIEW_KIND")).startsWith("single-engineer")){engineerCamera.tick(c);return;}
  if("single-growth".equals(System.getenv("COPIMINE_REVIEW_KIND"))){growthCamera.tick(c);return;}
  if(c.level==null||c.player==null||c.gameMode==null||c.gui.screen()!=null||!c.level.hasChunkAt(vat)||!c.level.getBlockState(vat).is(net.minecraft.world.level.block.Blocks.WATER_CAULDRON)&&t==0)return;
  if(!submitted&&++loginWait>=15&&net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(me.copimine.fabric.auth.AuthWire.LoginSubmit.ID)){var pass=System.getenv("COPIMINE_LOCAL_FIXTURE_ACCOUNT");if(pass!=null){net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new me.copimine.fabric.auth.AuthWire.LoginSubmit(pass));submitted=true;}}
  if(c.player.distanceToSqr(8.5,130,8.5)>160)return;
  if(++t==2){c.gui.hud.toggle();c.options.keyShift.setDown(false);}
  if(t==55)c.options.keyShift.setDown(true);
  if(t==65)click(c,vat,0);if(t==71)c.options.keyShift.setDown(false);
  if(t==84)c.player.getInventory().setSelectedSlot(8);
  if("single-gauge".equals(System.getenv("COPIMINE_REVIEW_KIND"))){
   int stage=me.copimine.fabric.brew.FactoryScene.gaugeStage;if(stage<0)return; film.capture(c); if(stage!=prevGauge){prevGauge=stage;gaugeTicks=0;}gaugeTicks++;
   var sv=me.copimine.client.brew.BrewSteamState.STILLS.get(vat);if(stage==3&&(gaugeTicks==15||gaugeTicks==30)){var rack=me.copimine.fabric.brew.FactoryScene.gaugeRack;if(rack!=null)click(c,rack,8);}
   if(stage==3&&gaugeTicks==40)c.player.getInventory().setSelectedSlot(3);
   if(gaugeTicks==62&&sv!=null){String log="R97_CLIENT_GAUGE step="+stage+" p="+sv.smoothPressure+" frame="+Math.round(Math.clamp(sv.smoothPressure,0f,1f)*63)+" herbs="+sv.frame.rackCount()+" clockMs="+film.since();System.out.println(log);Path path=Path.of("r97-gauge-step-"+stage+".png");Screenshot.takeScreenshot(c.gameRenderer.mainRenderTarget(),im->{try(im){im.writeToFile(path);}catch(IOException e){throw new RuntimeException(e);}});}
   if(stage==5&&gaugeTicks>=78){film.end();System.out.println("R97_GAUGE_NATIVE_END");c.stop();}return;
  }
  if((!worker||valveDemo)&&t==97)click(c,vat,1);if((!worker||valveDemo)&&t==117)click(c,vat,4);if((!worker||valveDemo)&&t==137)click(c,vat,5);if((!worker||valveDemo)&&t==155)click(c,vat,6);if((!worker||valveDemo)&&t==174)click(c,vat,7);
  if("single-tray".equals(System.getenv("COPIMINE_REVIEW_KIND"))){
   var sv=me.copimine.client.brew.BrewSteamState.STILLS.get(vat);var tray=me.copimine.fabric.brew.FactoryScene.traySpot;
   if(sv==null||tray==null)return;if(t>=79)film.capture(c);float amt=-1;for(var q:sv.frame.receivers())if(q.pos().equals(tray))amt=q.fill();
   if(t==169&&amt==0)trayShot(c,"empty",amt);if(amt>=.45f&&++trayAge==48)trayShot(c,"filled",amt);
   if(amt>=.45f&&trayAge>=78&&trayAge%14==0){click(c,tray,3);trayClicked=true;}
   if(trayClicked&&amt>=0&&amt<.02f&&++trayAfter==35){trayShot(c,"collected",amt);int outputs=0;for(int i=0;i<c.player.getInventory().getContainerSize();i++){var it=c.player.getInventory().getItem(i);if(!it.isEmpty()&&net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it.getItem()).getNamespace().equals("copimine"))outputs+=it.getCount();}System.out.println("R97_TRAY_ITEM_COUNT "+outputs);}
   if(trayAfter>0&&++trayEnd>95||t>5000){film.end();System.out.println("R97_TRAY_END filledTicks="+trayAge+" remaining="+amt+" clicks="+trayClicked);c.stop();}return;
  }
  if(valveDemo&&t%4==0&&me.copimine.fabric.brew.FactoryScene.alreadyBound){try{var cls=Class.forName("me.copimine.client.brew.WorkerMotion");var probe=cls.getDeclaredMethod("wheel",net.minecraft.core.BlockPos.class,double.class,double.class);probe.setAccessible(true);var q=(double)probe.invoke(null,vat.east(2).south(),(double)c.level.getGameTime(),Double.NaN);if(Double.isFinite(q))System.out.println("R96_NATIVE_WHEEL t="+t+" rad="+q+" world="+c.level.getGameTime());}catch(ReflectiveOperationException err){throw new IllegalStateException(err);}}
  if(!valveDemo&&t==185)c.options.keyShift.setDown(true);
  if(valveDemo&&me.copimine.fabric.brew.FactoryScene.bindValveNow&&!tried){bindTicks++;c.options.keyShift.setDown(true);}
  if((!valveDemo&&t>=194&&t<250||valveDemo&&bindTicks>=10)&&!tried){
   var gs=c.level.getEntitiesOfClass(CopperGolem.class,c.player.getBoundingBox().inflate(4.0));
   if(!gs.isEmpty()){c.player.getInventory().setSelectedSlot(2);var res=c.gameMode.interact(c.player,gs.getFirst(),new EntityHitResult(gs.getFirst()),InteractionHand.MAIN_HAND);tried=true;me.copimine.fabric.brew.FactoryScene.alreadyBound=true;System.out.println("LAB_INPUT_GOLEM "+res);}}
  if(!valveDemo&&t==249||valveDemo&&tried){c.options.keyShift.setDown(false);c.player.getInventory().setSelectedSlot(8);}
  if(worker){if(t>=(valveDemo?84:271))film.capture(c);if(t>5100||film.since()>205_000||valveDemo&&me.copimine.fabric.brew.FactoryScene.finishedVent){film.end();c.stop();}return;}
  if(t%4==0&&t<1250){var dir=Path.of(System.getProperty("copimine.capture.dir","frames"));try{Files.createDirectories(dir);}catch(IOException e){throw new RuntimeException(e);}var out=dir.resolve(String.format("frame-%04d.png",snapshot++));
   Screenshot.takeScreenshot(c.gameRenderer.mainRenderTarget(),im->{try(im){im.writeToFile(out);}catch(IOException e){throw new RuntimeException(e);}});}
  if(t==1250){System.out.println("LAB_CAPTURE_COMPLETE "+snapshot);c.stop();}
 });}
}

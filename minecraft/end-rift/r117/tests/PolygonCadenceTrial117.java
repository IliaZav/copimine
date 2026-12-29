package me.copimine.fabric.test;
import java.nio.file.*;import java.util.*;import java.nio.charset.StandardCharsets;
import com.mojang.authlib.GameProfile;import io.netty.channel.embedded.EmbeddedChannel;import io.netty.util.ReferenceCountUtil;
import me.copimine.fabric.dungeon.*;import me.copimine.dungeon.domain.Cuboid;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.network.Connection;import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.*;import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;import net.minecraft.server.network.CommonListenerCookie;import net.minecraft.server.players.NameAndId;
import net.minecraft.world.InteractionHand;import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;import net.minecraft.world.level.block.*;import net.minecraft.world.phys.*;
import static me.copimine.fabric.dungeon.DungeonLayout.Kind.*;
public final class PolygonCadenceTrial117 implements DedicatedServerModInitializer{
 static final String MODE=System.getProperty("copimine.test.dungeonProgression.mode","authored-grate"),OWN="copimine.dungeon.progression.owned";
 static final Set<UUID> seenIds=new HashSet<>();
 static final boolean SINGLE=MODE.equals("wall-wave-clear"),WAVE=MODE.equals("wall-wave-clear")||MODE.equals("wall-seed"),SEED=MODE.equals("wall-seed"),SUCCESS_SEED=MODE.equals("wall-success-seed")||MODE.equals("audio-success-seed");
 static final boolean AUDIO=false,MUTED=false,GRATE=!MODE.equals("authored-block"),FOREIGN=MODE.equals("authored-foreign"),COLD=MODE.equals("authored-seed");
 record Heard(String id,double x,double y,double z,float vol,float pitch,net.minecraft.sounds.SoundSource source){}
 static class Peer{List<Heard> sounds=new ArrayList<>();ServerPlayer p;EmbeddedChannel wire;StudioFrame.Data studio;String msg="";Peer(ServerPlayer p,EmbeddedChannel w){this.p=p;this.wire=w;}}
 Peer admin,hero,guest,far;ServerLevel w;boolean done,closedSeen,appearSeen,triggered;int step,t,stageAt,seen,kills,firstKillAt,finalKillAt,appearedAt;UUID last;
 Map<BlockPos,net.minecraft.world.level.block.state.BlockState> baseline=new HashMap<>();
 List<DungeonProgression.ClearReceipt> clears=new ArrayList<>();
 static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
 static BlockPos p(int x,int y,int z){return new BlockPos(x,63+y,z);}
 static Cuboid b(int x,int y,int z,int xx,int yy,int zz){return new Cuboid(x,63+y,z,xx,63+yy,zz);}
 static int lastZ(){return SINGLE?-1:0;}
 static Block door(){return SINGLE?Blocks.IRON_DOOR:Blocks.SPRUCE_DOOR;}
 static net.minecraft.world.level.block.state.BlockState original(int y,int z){
   if(GRATE)return Blocks.IRON_BARS.defaultBlockState().setValue(net.minecraft.world.level.block.CrossCollisionBlock.NORTH,true).setValue(net.minecraft.world.level.block.CrossCollisionBlock.SOUTH,true).setValue(net.minecraft.world.level.block.CrossCollisionBlock.EAST,y==1).setValue(net.minecraft.world.level.block.CrossCollisionBlock.WEST,y==2);
   if(z==-1&&y==0)return Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
   if(z==-1)return Blocks.CHISELED_DEEPSLATE.defaultBlockState();
   if(y==0)return Blocks.PURPUR_PILLAR.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,Direction.Axis.X);
   return Blocks.SPRUCE_PLANKS.defaultBlockState();
 }
 public static void main(String[] args)throws Exception{
    var l=new DungeonLayout();String d="minecraft:overworld";
    
    l=l.put(new DungeonLayout.Area("entry",d,TRIGGER,b(-5,0,-1,-4,1,1),true));
    l=l.put(new DungeonLayout.Area("out",d,EXIT,b(6,0,-1,7,2,1),true));
    l=l.put(new DungeonLayout.Area("gin",d,GATE,b(-8,0,-1,-8,2,1),false));
    l=l.put(new DungeonLayout.Area("gout",d,GATE,b(8,0,-1,8,2,1),false));
    l=l.put(new DungeonLayout.Area("open_signal",d,TRIGGER,b(0,0,4,0,1,4),true));
    for(int i=0;i<2;i++){int z=i==0?-2:2;l=l.put(new DungeonLayout.Area("w"+i,d,DungeonLayout.Kind.WAVE,b(1,0,z-1,4,3,z+1),true));l=l.put(new DungeonLayout.Area("s"+i,d,SPAWN,b(2,0,z,3,0,z),true));}
    l.save(Path.of(args[0]));
 }
 public void onInitializeServer(){ok(Boolean.getBoolean("copimine.test.dungeonProgression"),"fixture disabled");
    ServerTickEvents.START_SERVER_TICK.register(s->{for(var q:new Peer[]{admin,hero,guest,far})if(q!=null)q.p.connection.tick();});DungeonProgression.onCompletion(clears::add);ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 Peer join(MinecraftServer s,String n,boolean op,GameType type,double x,double z){
   var prof=new GameProfile(UUID.nameUUIDFromBytes(n.getBytes(StandardCharsets.UTF_8)),n);var cookie=CommonListenerCookie.createInitial(prof,false);var player=new ServerPlayer(s,w,prof,cookie.clientInformation());var c=new Connection(PacketFlow.SERVERBOUND);var wire=new EmbeddedChannel(c);
   // Embedded synthetic join bypasses login's load step; emulate vanilla configuration join before placement.
   if(MODE.equals("authored-restore"))s.getPlayerList().loadPlayerData(new NameAndId(prof)).ifPresent(tag->player.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,w.registryAccess(),tag)));
   if(op)s.getPlayerList().op(new NameAndId(prof));s.getPlayerList().placeNewPlayer(c,player,cookie);player.setGameMode(type);player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);player.setHealth(100);
   player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(StudioFrame.ID.id()))));
   var r=new Peer(player,wire);player.connection.teleport(x,63,z,0,0);drain(r);return r;
 }
 void drain(Peer q){if(q==null)return;ClientboundPlayerPositionPacket teleport=null;for(Object o;(o=q.wire.readOutbound())!=null;){try{
    if(o instanceof ClientboundPlayerPositionPacket x)teleport=x;if(o instanceof ClientboundKeepAlivePacket k)q.p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
    if(o instanceof ClientboundCustomPayloadPacket c&&c.payload() instanceof StudioFrame f)q.studio=f.decode();if(o instanceof ClientboundSystemChatPacket c)q.msg=c.content().getString();if(o instanceof ClientboundSoundPacket a&&a.getSound().value().location().getNamespace().equals("copimine_dungeon_studio"))q.sounds.add(new Heard(a.getSound().value().location().getPath(),a.getX(),a.getY(),a.getZ(),a.getVolume(),a.getPitch(),a.getSource()));
 }finally{ReferenceCountUtil.release(o);}}if(teleport!=null&&teleport.relatives().isEmpty()){var c=teleport.change();var v=c.position();q.p.connection.resetPosition();q.p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(teleport.id(),v.x,v.y,v.z,c.yRot(),c.xRot()));}}
 void snap(Peer q,double x,double y,double z){q.p.snapTo(x,y,z,0,0);q.p.connection.resetPosition();q.p.setDeltaMovement(Vec3.ZERO);}
 boolean cmd(MinecraftServer s,Peer q,String c){q.msg="";int[] answer={0};s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack().withCallback((success,n)->answer[0]=success?n:0),c);drain(q);if(answer[0]<=0)System.out.println("D11_TEST_DENY "+c.split(" ")[1]+" "+q.msg);return answer[0]>0;}
 int count(Peer q,Item it){int n=0;for(int i=0;i<36;i++){var a=q.p.getInventory().getItem(i);if(a.is(it))n+=a.getCount();}return n;}
 int panels(int x,Block block){int n=0;for(int y=0;y<3;y++)for(int z=-1;z<=1;z++)if(w.getBlockState(p(x,y,z)).is(block))n++;return n;}
 int air(int x){return panels(x,Blocks.AIR);}

 List<Mob> live(){return w.getEntitiesOfClass(Mob.class,new AABB(-9,62,-6,9,71,6),m->m.isAlive()&&m.entityTags().contains(OWN));}
 void click(Peer q,BlockPos pos){var at=Vec3.atCenterOf(pos);var hit=new BlockHitResult(at,Direction.UP,pos,false);q.p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,hit,1));q.p.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);drain(q);}
 int wall(){int c=0;for(int y=0;y<3;y++)for(int z=-1;z<=1;z++)if(w.getBlockState(p(8,y,z)).equals(original(y,z)))c++;return c;}
 int hinges(boolean open){int c=0;for(int y=0;y<2;y++)for(int z=-1;z<=lastZ();z++){var st=w.getBlockState(p(8,y,z));if(st.is(door())&&st.getValue(DoorBlock.OPEN)==open)c++;}return c;}
 int size(){return 9;}
 void checkNative(){
    for(int y=0;y<2;y++)for(int z=-1;z<=lastZ();z++){var st=w.getBlockState(p(8,y,z));ok(st.is(door())&&st.getValue(DoorBlock.FACING)==Direction.EAST&&st.getValue(DoorBlock.HALF)==(y==0?net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER:net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER),"wrong generated state");
      ok(st.getValue(DoorBlock.HINGE)==(z==-1?net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT:net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT),"wrong outward hinge");}
 }
 void seed(MinecraftServer s,boolean afterClear){
    w.getChunkSource().save(true);if(afterClear)s.getPlayerList().saveAll();
    System.out.println("DUN_D12_WALL_SEED_PASS phase="+(afterClear?"victorious-open-retained":"closed-mid-fight")+" doorCells="+size()+" saved=true");
    System.out.flush();Runtime.getRuntime().halt(0);
 }


 void checkGrid(StudioFrame.Grid point,int x,int y,int z){ok(point!=null&&point.x()==x&&point.y()==y&&point.z()==z,"wrong authoritative point "+point+" expected "+x+","+y+","+z);}
 void airMenu(Peer p){p.p.setYRot(0);p.p.setXRot(-90);p.p.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND,7,0,-90));drain(p);}
 void must(MinecraftServer s,String c){ok(cmd(s,admin,"/dunencounter "+c),"command failed "+c+" "+admin.msg);}
 void lookDown(Peer p,int x,int z){snap(p,x+.5,70.3,z+.5);p.p.setXRot(90);p.p.setYRot(0);}
 void flag(MinecraftServer s,int x,int z,boolean click){lookDown(admin,x,z);var eye=admin.p.getEyePosition();var end=eye.add(0,-6,0);
   var hit=w.clip(new net.minecraft.world.level.ClipContext(eye,end,net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,admin.p));
   // Lower to the interior floor when the ceiling is not under this point.
   if(hit.getType()==HitResult.Type.MISS){snap(admin,x+.5,65.1,z+.5);admin.p.setXRot(90);eye=admin.p.getEyePosition();hit=w.clip(new net.minecraft.world.level.ClipContext(eye,eye.add(0,-6,0),net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,admin.p));}
   ok(hit.getType()==HitResult.Type.BLOCK,"surface missing "+x+","+z);
   if(click){must(s,"flag-world");int before=admin.studio.flags().draft().layers().get(admin.studio.flags().layer()).flags().size();
     admin.p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,hit,2));admin.p.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);drain(admin);
     ok(admin.studio.flags().draft().layers().get(admin.studio.flags().layer()).flags().size()==before+1,"native RMB flag not stored");must(s,"studio");
   }else must(s,"flag-mark ADD");
 }
 void faceBlock(Peer peer,double x,double y,double z,BlockPos block,Direction side){snap(peer,x,y,z);var eye=peer.p.getEyePosition();var target=Vec3.atCenterOf(block).add(side.getStepX()*.5,side.getStepY()*.5,side.getStepZ()*.5);var d=target.subtract(eye);
    peer.p.setYRot((float)(Math.toDegrees(Math.atan2(d.z,d.x))-90));peer.p.setXRot((float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));}
 void flagPacket(Peer p,boolean shift){var eye=p.p.getEyePosition();var end=eye.add(Vec3.directionFromRotation(p.p.getXRot(),p.p.getYRot()).scale(6));var hit=w.clip(new net.minecraft.world.level.ClipContext(eye,end,net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,p.p));ok(hit.getType()==HitResult.Type.BLOCK,"flag tool aim miss");if(shift)p.p.connection.handlePlayerInput(new ServerboundPlayerInputPacket(new net.minecraft.world.entity.player.Input(false,false,false,false,false,true,false)));p.p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,hit,8));p.p.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);if(shift)p.p.connection.handlePlayerInput(new ServerboundPlayerInputPacket(net.minecraft.world.entity.player.Input.EMPTY));drain(p);}
 void kill(Mob a){ok(a.hurtServer(w,w.damageSources().playerAttack(hero.p),500)&&!a.isAlive(),"actual native death denied");kills++;}
 int waves,firstBatchAt,lastSpawnAt=-1,oneKilledAt=-1;boolean earlyChest,emptyBetween,once;
 void tick(MinecraftServer s){if(done||s.getTickCount()<25)return;try{
   int n=s.getTickCount();drain(admin);drain(hero);drain(guest);
   if(step==0&&MODE.equals("polygon-restore")){
      w=s.overworld();var l=DungeonLayout.load(Path.of("config/copimine/dungeon.layout"));var a=l.find(ROOM,"poly_hall");
      ok(a!=null&&a.contains("minecraft:overworld",3,68,0)&&!a.contains("minecraft:overworld",-5,63,4)&&!a.contains("minecraft:overworld",3,67,0),"cold reload polygon membership");
      admin=join(s,"FlagBuilderRestart",true,GameType.CREATIVE,-3.5,-2.5);
      must(s,"studio");var q=admin.studio.rooms().stream().filter(r->r.id().equals("shape_route")).findFirst().orElseThrow();ok(q.published()&&!q.closeEntrance()&&q.waves().getFirst().interval()==40&&q.waves().get(1).batch()==2,"cold plan/cadence lost");
      must(s,"flag-open hallshape");ok(admin.studio.flags().draft().layers().size()==2,"persistent group lost");must(s,"flag-close");
      ok(Files.readString(s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/copimine-dungeon-progression/gate-journal.json")).strip().equals("[]"),"cold debt");
      System.out.println("DUN_D16_POLYGON_RESTORE_PASS layers=2 shapeActive=true published=true cadenceRetained=true noDebt=true");done=true;s.halt(false);return;
   }
   if(step==0){
      w=s.overworld();ok(s.getLocalIp().equals("127.0.0.1")&&Files.exists(Path.of("loopback-fixture.marker")),"isolated only");
      for(int x=-2;x<=3;x++)for(int z=-2;z<=2;z++)w.getChunk(x,z);
       for(int x=-14;x<=46;x++)for(int z=-10;z<=10;z++){w.setBlock(p(x,-1,z),Blocks.STONE.defaultBlockState(),3);for(int y=0;y<9;y++)w.setBlock(p(x,y,z),Blocks.AIR.defaultBlockState(),3);}
      for(int yy=0;yy<=6;yy++)for(int x=-8;x<=8;x++)for(int z=-5;z<=5;z++){if(Math.abs(x)==8&&Math.abs(z)<=1&&yy<3)continue;
        if(Math.abs(x)==8||Math.abs(z)==5||yy==6){var q=p(x,yy,z);w.setBlock(q,Blocks.DEEPSLATE_BRICKS.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);baseline.put(q,w.getBlockState(q));}}
      for(var e:new ArrayList<>(baseline.entrySet())){var p=e.getKey().offset(32,0,0);w.setBlock(p,e.getValue(),3);baseline.put(p,w.getBlockState(p));}
      var crossed=new PolygonZones.Layer(List.of(new PolygonZones.Flag(0,63,0,"UP"),new PolygonZones.Flag(4,63,4,"UP"),new PolygonZones.Flag(0,63,4,"UP"),new PolygonZones.Flag(4,63,0,"UP")),63,65);ok(!crossed.issue().isEmpty(),"self intersection accepted");
      try{new PolygonZones.Layer(java.util.stream.IntStream.range(0,21).mapToObj(i->new PolygonZones.Flag(i,63,0,"UP")).toList(),63,65);throw new AssertionError("21 flags accepted");}catch(IllegalArgumentException expected){}
      admin=join(s,"FlagBuilder",true,GameType.CREATIVE,-3.5,-2.5);
      hero=join(s,"CadencePlayer",false,GameType.SURVIVAL,-10.5,0.5);
      guest=join(s,"FlagGuest",false,GameType.SURVIVAL,10.5,4.5);
      must(s,"studio");must(s,"begin-survey");snap(admin,-3.25,65.0,-2.25);admin.p.setXRot(90);must(s,"survey-look A");
      checkGrid(admin.studio.survey().a(),-4,62,-3);admin.p.setXRot(-90); // overhead roof reachable; point at sky instead from above roof
      snap(admin,-3.25,71,-2.25);admin.p.setXRot(-90);
      ok(!cmd(s,admin,"/dunencounter survey-look B"),"miss accepted");ok(admin.studio.survey().b()==null,"miss changed point");
      must(s,"cancel-area");must(s,"flag-open mount");must(s,"give-flag");ok(StudioFlag.tagged(admin.p.getMainHandItem())&&StudioFlag.usable(admin.p,admin.p.getMainHandItem()),"owned flag tool missing");var mount=p(0,2,0);w.setBlock(mount,Blocks.STONE.defaultBlockState(),3);
      faceBlock(admin,.5,67.1,.5,mount,Direction.UP);flagPacket(admin,false);
      faceBlock(admin,.5,62.9,.5,mount,Direction.DOWN);flagPacket(admin,false);
      faceBlock(admin,-3.5,63.4,.5,mount,Direction.WEST);flagPacket(admin,false);
      var markers=admin.studio.flags().draft().layers().getFirst().flags();ok(markers.size()==3&&markers.stream().map(PolygonZones.Flag::face).distinct().count()==3,"same block multiple sides "+markers);
      flagPacket(admin,true);ok(admin.studio.flags().draft().layers().getFirst().flags().size()==2,"Shift RMB did not remove");
      must(s,"flag-undo");ok(admin.studio.flags().draft().layers().getFirst().flags().size()==3,"undo flags");
      var own=admin.p.getMainHandItem().copy();admin.p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.STICK));ok(!cmd(s,admin,"/dunencounter flag-mark ADD"),"ordinary stick placed flag");admin.p.setItemSlot(EquipmentSlot.MAINHAND,own);
      guest.p.setItemSlot(EquipmentSlot.MAINHAND,own.copy());ok(!StudioFlag.usable(guest.p,guest.p.getMainHandItem())&&!cmd(s,guest,"/dunencounter give-flag"),"guest got flag");
      must(s,"flag-close");flagPacket(admin,false);ok(admin.studio.flags().active().equals("mount"),"held tool could not resume group");
      must(s,"flag-new mount_twin JADE");must(s,"give-flag");faceBlock(admin,.5,67.1,.5,mount,Direction.UP);flagPacket(admin,false);faceBlock(admin,-3.5,63.4,.5,mount,Direction.WEST);flagPacket(admin,false);
      ok(admin.studio.flags().draft().color().equals("JADE")&&admin.studio.flags().draft().layers().getFirst().flags().size()==2,"second same-color group");
      must(s,"flag-open mount");must(s,"give-flag");faceBlock(admin,-3.5,63.4,.5,mount,Direction.WEST);flagPacket(admin,true);ok(admin.studio.flags().draft().layers().getFirst().flags().size()==2&&admin.studio.flags().draft().layers().getFirst().flags().stream().anyMatch(a->a.face().equals("DOWN")),"exact face removal");
      must(s,"flag-open mount_twin");ok(admin.studio.flags().draft().layers().getFirst().flags().size()==2&&admin.studio.flags().draft().layers().getFirst().flags().stream().anyMatch(a->a.face().equals("WEST")),"same-color group modified by another group");must(s,"flag-close");w.removeBlock(mount,false);
      must(s,"flag-new hallshape LILAC");must(s,"give-flag");int[][] corners={{-8,-5},{8,-5},{8,5},{0,5},{0,2},{-8,2}};
      for(int i=0;i<corners.length;i++)flag(s,corners[i][0],corners[i][1],i==0);
      must(s,"flag-range 63 66");must(s,"flag-add-layer");
      for(int[] q:new int[][]{{0,-4},{7,-4},{7,4},{0,4}})flag(s,q[0],q[1],false);
      must(s,"flag-range 68 69");
      ok(admin.studio.flags().draft().color().equals("LILAC")&&admin.studio.flags().issue().isEmpty(),"valid L and upper layer "+admin.studio.flags().issue());
      guest.p.setItemSlot(EquipmentSlot.MAINHAND,admin.p.getMainHandItem().copy());ok(!cmd(s,guest,"/dunencounter flag-open denied"),"guest flag permission");
      must(s,"flag-assign ROOM hall NONE");
      var l=DungeonLayout.load(Path.of("config/copimine/dungeon.layout"));var a=l.find(ROOM,"poly_hall");ok(a!=null,"missing saved contour");
      ok(a.contains("minecraft:overworld",-5,63,-1)&&!a.contains("minecraft:overworld",-5,63,4)&&!a.contains("minecraft:overworld",3,67,0)&&a.contains("minecraft:overworld",3,68,0)&&!a.contains("minecraft:overworld",-3,68,0),"actual area contains used bbox instead of polygon union");
      ok(admin.studio.polygons().stream().anyMatch(q->q.key().equals("ROOM.poly_hall")&&q.shape().layers().size()==2),"missing wire shape");
      for(var e:baseline.entrySet())ok(w.getBlockState(e.getKey()).equals(e.getValue()),"marker preview edited author cell "+e.getKey());
      must(s,"draft shape_route poly_hall entry gin out gout 2");must(s,"room-close shape_route OFF");
      must(s,"wave shape_route w0 s0 zombie 3 12 3 0.19 INTERVAL 40 1 20");
      must(s,"wave shape_route w1 s1 skeleton 4 12 3 0.19 KILLS 5 2 0");
      must(s,"reward-profile shape_route FIXED "+(MODE.equals("polygon-time")?"CHEST_ON_TIME 1 6 63 0 - 25 0 ASCEND":"CHEST_ON_KILLS 1 6 63 0 - 2 12 ASCEND"));must(s,"reward-entry shape_route minecraft:golden_apple 1 1 100");var deco=p(-2,0,-3);w.setBlock(deco,Blocks.CHEST.defaultBlockState(),3);baseline.put(deco,w.getBlockState(deco));var playerBefore=admin.p.position();must(s,"flag-inspect ROOM.poly_hall");ok(admin.p.position().equals(playerBefore)&&w.getBlockState(deco).is(Blocks.CHEST),"read-only inspection changed world/player");var inspect=admin.studio.inspect();ok(inspect!=null&&inspect.shape().color().equals("LILAC")&&inspect.blocks().size()>0&&inspect.marks().stream().anyMatch(m->m.kind().equals("CHEST")&&m.x()==-2&&m.z()==-3)&&inspect.marks().stream().anyMatch(m->m.kind().equals("REWARD"))&&inspect.marks().stream().anyMatch(m->m.kind().equals("GATE")),"real inspect snapshot missing");must(s,"flag-inspect-close");
      step=9;t=n;return;
   }
   if(step==9){if(n-t<60)return;
      // Exact, read-only geometry copy, commit and undo on an already built offset room.
      must(s,"clone-preview shape_route second 32 0 0");var nonce=admin.studio.nonce();ok(!nonce.isEmpty()&&admin.studio.polygons().stream().anyMatch(x->x.key().equals("ROOM.poly_second_hall")),"clone preview missing shape");
      var before=DungeonLayout.load(Path.of("config/copimine/dungeon.layout"));ok(before.find(ROOM,"poly_second_hall")==null,"preview wrote geometry");
      must(s,"clone-commit "+nonce);var copied=DungeonLayout.load(Path.of("config/copimine/dungeon.layout")).find(ROOM,"poly_second_hall");
      ok(copied!=null&&copied.contains("minecraft:overworld",35,68,0)&&!copied.contains("minecraft:overworld",27,63,4)&&!copied.contains("minecraft:overworld",35,67,0),"clone lost concave/layer geometry");
      must(s,"undo-clone");ok(DungeonLayout.load(Path.of("config/copimine/dungeon.layout")).find(ROOM,"poly_second_hall")==null,"undo left clone");
      must(s,"flag-edit ROOM.poly_hall");ok(admin.studio.flags().target().equals("ROOM.poly_hall")&&admin.studio.flags().draft().layers().size()==2,"direct saved shape edit");must(s,"flag-close");
      must(s,"validate shape_route");must(s,"publish shape_route");must(s,"flag-open hallshape");
      ok(!cmd(s,admin,"/dunencounter flag-assign ROOM hall NONE"),"published polygon mutable");must(s,"flag-close");
      snap(admin,12.5,64,5.5);snap(hero,-4.5,63,0);step=1;t=n;return;
   }
   ok(n-t<950,"D16 gameplay watchdog "+step);
   if(step==1){
      var mobs=live();ok(air(-8)==9,"open entrance was closed");ok(mobs.size()<=2,"live cap");
      for(var m:mobs)if(seenIds.add(m.getUUID())){
         if(waves<3){if(lastSpawnAt>=0)ok(n-lastSpawnAt>=40,"interval too early "+(n-lastSpawnAt));else ok(n-t>=20,"initial delay skipped");lastSpawnAt=n;waves++;}
         else {waves++;if(waves==4)firstBatchAt=n;if(waves==6)ok(oneKilledAt>0&&n-oneKilledAt>=30,"kill gate released early");}
      }
      if(waves<=3){if(!mobs.isEmpty()&&n-lastSpawnAt>=10)kill(mobs.getFirst());}
      else if(waves==5&&oneKilledAt<0){kill(mobs.getFirst());oneKilledAt=n;}
      else if(waves==5&&oneKilledAt>0&&n-oneKilledAt>=32){ok(mobs.size()==1,"second group spawned before required kills");kill(mobs.getFirst());emptyBetween=true;}
      else if(waves>=6&&!mobs.isEmpty())kill(mobs.getFirst());
      if(!earlyChest&&w.getBlockState(p(6,0,0)).is(Blocks.CHEST)){earlyChest=true;ok(clears.isEmpty(),"chest did not spawn early");if(MODE.equals("polygon-time"))ok(kills<2&&n-t>=25,"time reward was not independent of kills");else ok(kills>=2,"kill reward spawned early");snap(hero,5.5,63,.5);click(hero,p(6,0,0));ok(hero.p.containerMenu==hero.p.inventoryMenu,"locked reward opened before clear");snap(hero,-4.5,63,.5);}
      if(clears.isEmpty())return;
      ok(kills==7&&waves==7&&emptyBetween&&earlyChest,"cadence/early chest count "+kills+" "+waves);
      ok(air(8)==9&&air(-8)==9,"physical exit not open");
      ok(count(guest,Items.GOLDEN_APPLE)==0,"guest received reward");
      snap(hero,5.5,63,.5);click(hero,p(6,0,0));ok(hero.p.containerMenu.getClass().getSimpleName().equals("PersonalRewardMenu"),"native personal menu missing");var menu=hero.p.containerMenu;
      menu.clicked(53,0,net.minecraft.world.inventory.ContainerInput.PICKUP,hero.p);drain(hero);ok(count(hero,Items.GOLDEN_APPLE)==1,"claim");
      snap(hero,7.5,63,-.5);hero.p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(9.5,63,-.5,true,false));hero.p.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);ok(hero.p.getX()>8.9,"physical exit failed");
      step=2;stageAt=n;return;
   }
   if(step==2&&n-stageAt>45){for(var e:baseline.entrySet())ok(w.getBlockState(e.getKey()).equals(e.getValue()),"nonowned block changed "+e.getKey());ok(count(hero,Items.GOLDEN_APPLE)==1&&count(guest,Items.GOLDEN_APPLE)==0,"reward duplicated");
      System.out.println("DUN_D16_POLYGON_CADENCE_PASS actualKills=7 layers=2 concaveVoid=true verticalGap=true multiFace=true flagItem=true shiftRemove=true ordinaryStickDenied=true copiedFlagDenied=true palette=true sameColorIndependent=true exactFace=true inspect=true nativeRmb=true undo=true lookReach=true rayMissDenied=true guestDenied=true lockedDenied=true cadence40=true initial20=true batch2=true earlyChest="+(MODE.equals("polygon-time")?"TIME":"KILLS")+" cloneExact=true cloneUndo=true directEdit=true maxFlags=true selfCrossDenied=true entranceOpen=true exitPhysical=true personalReward=1 authorBlocks="+baseline.size());done=true;s.halt(false);}
 }catch(Throwable e){e.printStackTrace();done=true;s.halt(false);}}
}

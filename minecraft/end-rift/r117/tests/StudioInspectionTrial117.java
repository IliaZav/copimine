package me.copimine.fabric.test;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;import io.netty.util.ReferenceCountUtil;
import java.nio.file.*;import java.util.*;import java.nio.charset.StandardCharsets;
import me.copimine.fabric.dungeon.*;import me.copimine.dungeon.domain.Cuboid;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;import net.minecraft.network.Connection;import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.*;import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;import net.minecraft.server.network.CommonListenerCookie;import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.entity.projectile.*;import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.AABB;
import static me.copimine.fabric.dungeon.DungeonLayout.Kind.*;
public final class StudioInspectionTrial117 implements DedicatedServerModInitializer {
 static final String MODE=System.getProperty("copimine.test.dungeonProgression.mode","clone-seed"), OWN="copimine.dungeon.progression.owned";
 boolean restore=MODE.equals("clone-restore"),done;int step,begin,age,enemyKind,killCount;ServerLevel w;Peer builder,hero,guest;
 Map<BlockPos,net.minecraft.world.level.block.state.BlockState> baseline=new HashMap<>();
 Set<UUID> actors=new HashSet<>();List<DungeonProgression.ClearReceipt> clears=new ArrayList<>();float hp;boolean actualArrow,actualFang,actualWarden,scope;int oldDoorChecks,firstKills;
 static class Peer {ServerPlayer p;EmbeddedChannel wire;StudioFrame.Data studio;String chat="";Peer(ServerPlayer p,EmbeddedChannel wire){this.p=p;this.wire=wire;}}
 static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
 static BlockPos pos(int a,int y,int z){return new BlockPos(a,63+y,z);}
 static Cuboid box(int a,int y,int z,int b,int yy,int zz){return new Cuboid(a,63+y,z,b,63+yy,zz);}
 public static void main(String[] args)throws Exception{
    if(args.length>1&&args[1].equals("clone-restore"))return;
    var l=new DungeonLayout();String dim="minecraft:overworld";boolean graph=args.length>1&&args[1].equals("graph-d11");
    l=l.put(new DungeonLayout.Area("hall",dim,ROOM,box(-8,0,-6,8,6,6),true));
    l=l.put(new DungeonLayout.Area("entry",dim,TRIGGER,box(-5,0,0,-4,0,0),true));
    l=l.put(new DungeonLayout.Area("out",dim,EXIT,box(6,0,0,7,0,0),true));
    l=l.put(new DungeonLayout.Area("gin",dim,GATE,box(-8,0,graph?-1:0,-8,2,graph?1:0),false));
    l=l.put(new DungeonLayout.Area("gout",dim,GATE,box(8,0,graph?-1:0,8,2,graph?1:0),false));
    for(int i=0;i<3;i++){int z=-3+i*3;String a="w"+i;
      l=l.put(new DungeonLayout.Area(a,dim,WAVE,box(1,0,z-1,4,4,z+1),true));
      l=l.put(new DungeonLayout.Area("s"+i,dim,SPAWN,box(3,0,z,3,0,z),true));}
    l=l.put(new DungeonLayout.Area("arena_outer",dim,REGION,box(64,0,-12,96,10,12),true));
    l=l.put(new DungeonLayout.Area("arena_small",dim,REGION,box(67,0,-6,79,7,6),true));
    l=l.put(new DungeonLayout.Area("arena_corridor",dim,CORRIDOR,box(64,0,-2,66,5,2),true));
    l=l.put(new DungeonLayout.Area("arena_safe",dim,REGION,box(64,0,4,66,5,9),true));
    l=l.put(new DungeonLayout.Area("arena_victory",dim,CORRIDOR,box(90,0,-2,95,5,2),true));
    l=l.put(new DungeonLayout.Area("arena_section",dim,REGION,box(67,1,-3,67,5,3),true));
    l=l.put(new DungeonLayout.Area("arena_bad",dim,REGION,box(68,0,-3,70,1,3),true));
    if(graph){l=l.put(new DungeonLayout.Area("double_review",dim,GATE,box(0,0,-2,0,1,-1),false));l=l.put(new DungeonLayout.Area("generated_review",dim,GATE,box(5,0,-3,5,1,-2),false));l=l.put(new DungeonLayout.Area("wall_review",dim,GATE,box(6,0,3,6,1,4),false));}
    l.save(Path.of(args[0]));
 }
 @Override public void onInitializeServer(){ok(Boolean.getBoolean("copimine.test.dungeonProgression"),"fixture disabled");
    ServerTickEvents.START_SERVER_TICK.register(s->{for(var q:new Peer[]{builder,hero,guest})if(q!=null)q.p.connection.tick();});
    ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 Peer join(MinecraftServer s,String n,boolean op,GameType type,double x,double z){
    var profile=new GameProfile(UUID.nameUUIDFromBytes(n.getBytes(StandardCharsets.UTF_8)),n);var cookie=CommonListenerCookie.createInitial(profile,false);
    var p=new ServerPlayer(s,w,profile,cookie.clientInformation());var c=new Connection(PacketFlow.SERVERBOUND);var wire=new EmbeddedChannel(c);
    if(op)s.getPlayerList().op(new NameAndId(profile));s.getPlayerList().placeNewPlayer(c,p,cookie);
    p.setGameMode(type);p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);p.setHealth(200);
    p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(StudioFrame.ID.id()))));
    var q=new Peer(p,wire);drain(q);p.connection.teleport(x,63,z,0,0);drain(q);return q;
 }
 void drain(Peer p){if(p==null)return;ClientboundPlayerPositionPacket teleport=null;int budget=12000;
    for(Object o;(o=p.wire.readOutbound())!=null;){if(--budget<0)throw new AssertionError("packet budget");try{
      if(o instanceof ClientboundPlayerPositionPacket m)teleport=m;
      if(o instanceof ClientboundKeepAlivePacket k)p.p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
      if(o instanceof ClientboundCustomPayloadPacket f&&f.payload() instanceof StudioFrame q)p.studio=q.decode();
      if(o instanceof ClientboundSystemChatPacket c)p.chat=c.content().getString();
    }finally{ReferenceCountUtil.release(o);}}
    if(teleport!=null&&teleport.relatives().isEmpty()){var change=teleport.change();var v=change.position();p.p.connection.resetPosition();p.p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(teleport.id(),v.x,v.y,v.z,change.yRot(),change.xRot()));}
 }
 void snap(Peer p,double x,double z){snap(p,x,63,z);}void snap(Peer p,double x,double y,double z){p.p.snapTo(x,y,z,0,0);p.p.connection.resetPosition();p.p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);}
 void move(Peer p,double x,double z){p.p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(x,63,z,true,false));p.p.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);ok(Math.abs(p.p.getX()-x)<.2,"actual move rejected");}
 boolean cmd(MinecraftServer s,Peer p,String c){p.chat="";int[] answer={0};s.getCommands().performPrefixedCommand(p.p.createCommandSourceStack().withCallback((success,n)->answer[0]=success?n:0),c);drain(p);if(answer[0]<=0)System.out.println("D10_TEST_DENIAL "+c.split(" ")[1]+" "+p.chat);return answer[0]>0;}
 void initRoom(int dx){for(int y=0;y<=6;y++)for(int x=-8;x<=8;x++)for(int z=-6;z<=6;z++){
   if(Math.abs(x)==8&&z==0&&y<3||dx==32&&x==8&&z==2&&y<3)continue;
   if(Math.abs(x)==8||Math.abs(z)==6||y==6)w.setBlock(pos(dx+x,y,z),Blocks.DEEPSLATE_BRICKS.defaultBlockState(),3);
 }}
 void fence(){for(int dx:new int[]{0,32})for(int y=-1;y<=7;y++)for(int x=-10;x<=10;x++)for(int z=-8;z<=8;z++){
   if(Math.abs(x)==8&&z==0&&y>=0&&y<3||dx==32&&x==8&&z==2&&y>=0&&y<3)continue;var p=pos(dx+x,y,z);baseline.put(p,w.getBlockState(p));}}
 void exact(){for(var p:baseline.entrySet())ok(w.getBlockState(p.getKey()).equals(p.getValue()),"changed unowned block "+p.getKey()+" before="+p.getValue()+" after="+w.getBlockState(p.getKey()));}
 boolean doors(int dx,boolean close){for(int x:new int[]{-8,8})for(int y=0;y<3;y++){
    var s=w.getBlockState(pos(dx+x,y,0));if(close?s.getBlock()!=RuneGate.PANEL:!s.isAir())return false;}return true;}
 List<Mob> live(){return w.getEntitiesOfClass(Mob.class,step>=30?new AABB(-9,61,-7,10,71,7):new AABB(23,61,-7,42,71,7),e->e.isAlive()&&e.entityTags().contains(OWN));}
 boolean bDoors(boolean close){for(int y=0;y<3;y++)for(var p:new BlockPos[]{pos(24,y,0),pos(40,y,2)}){var g=w.getBlockState(p);if(close?g.getBlock()!=RuneGate.PANEL:!g.isAir())return false;}return true;}
 boolean oldBExitWall(){for(int y=0;y<3;y++)if(!w.getBlockState(pos(40,y,0)).is(Blocks.DEEPSLATE_BRICKS))return false;return true;}
 int count(Peer p){int n=0;for(int i=0;i<36;i++){var k=p.p.getInventory().getItem(i);if(k.is(Items.GOLDEN_APPLE))n+=k.getCount();}return n;}
 void tick(MinecraftServer s){if(done||s.getTickCount()<25)return;done=true;try{
   ok(s.getLocalIp().equals("127.0.0.1")&&Files.exists(Path.of("loopback-fixture.marker")),"isolated only");
   w=s.overworld();s.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.RANDOM_TICK_SPEED,0,s);for(int x=-2;x<=7;x++)for(int z=-2;z<=2;z++)w.getChunk(x,z);
   // Flat disposable world: original fixture expects floor Y=62.
   for(int x=-12;x<=44;x++)for(int z=-10;z<=10;z++){w.setBlock(pos(x,-1,z),Blocks.STONE.defaultBlockState(),3);for(int y=0;y<8;y++)w.setBlock(pos(x,y,z),Blocks.AIR.defaultBlockState(),3);}
   initRoom(0);initRoom(32);w.setBlock(pos(0,0,5),Blocks.CHEST.defaultBlockState(),3);((ChestBlockEntity)w.getBlockEntity(pos(0,0,5))).setItem(3,new ItemStack(Items.AMETHYST_SHARD,7));
   w.setBlock(pos(1,0,5),Blocks.BARREL.defaultBlockState(),3);((BarrelBlockEntity)w.getBlockEntity(pos(1,0,5))).setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,net.minecraft.resources.Identifier.parse("copimine_qa:reward")));
   fence();builder=join(s,"StudioAuthor",true,GameType.CREATIVE,.5,.5);guest=join(s,"StudioOutsider",false,GameType.SURVIVAL,1.5,-4.5);
   ok(!cmd(s,guest,"/dunencounter studio"),"nonadmin opened studio");ok(guest.studio==null,"private studio packet to guest");
   ok(cmd(s,builder,"/dunencounter studio")&&builder.studio!=null,"native studio snapshot");
   ok(cmd(s,builder,"/dunencounter draft original hall entry gin out gout 1"),"create route");
   for(int i=0;i<3;i++){String mob=List.of("marksman","archmage","warden").get(i);ok(cmd(s,builder,"/dunencounter wave original w"+i+" s"+i+" "+mob+" 1 0 0 .30"),"configured mob");}
   ok(!cmd(s,guest,"/dunencounter flag-inspect ROOM.hall")&&guest.studio==null,"non-admin inspection denied");
   ok(cmd(s,builder,"/dunencounter flag-inspect ROOM.hall"),"rectangular inspect");
   var snapshot=builder.studio.inspect();ok(snapshot!=null&&snapshot.key().equals("ROOM.hall"),"incorrect inspect key");
   ok(snapshot.shape().name().equals("preview_rect")&&snapshot.shape().layers().size()==1,"temporary rectangle");
   var points=snapshot.shape().layers().getFirst().points();ok(points.size()==4&&points.get(0).x()==-8&&points.get(1).x()==9,"rectangular extent");
   ok(snapshot.marks().stream().anyMatch(m->m.kind().equals("CHEST")&&m.x()==0&&m.z()==5),"chest marker");
   ok(snapshot.marks().stream().anyMatch(m->m.kind().equals("CHEST")&&m.x()==1&&m.z()==5),"barrel marker");
   ok(snapshot.marks().stream().filter(m->m.kind().equals("MOB")).count()==3,"native configured mob positions");
   ok(snapshot.blocks().size()<=1024&&snapshot.marks().size()<=128,"snapshot bounded");
   ok(cmd(s,builder,"/dunencounter flag-inspect SPAWN.s0"),"single block inspect");
   var thin=builder.studio.inspect();ok(thin.shape().layers().getFirst().points().size()==4,"single-block shape");
   ok(cmd(s,builder,"/dunencounter flag-inspect GATE.gin"),"thin door inspect");
   var door=builder.studio.inspect();ok(door.shape().layers().getFirst().points().size()==4,"thin door shape");
   ok(((ChestBlockEntity)w.getBlockEntity(pos(0,0,5))).getItem(3).getCount()==7,"read-only chest");
   ok(((BarrelBlockEntity)w.getBlockEntity(pos(1,0,5))).getLootTable()!=null,"loot table untouched");
   ok(cmd(s,builder,"/dunencounter flag-inspect-close")&&builder.studio.inspect()==null,"close preview");
   exact();
   System.out.println("R117_STUDIO_NATIVE PASS regular+single-block+gate previews, real block/chest/mob markers, outsider denied, no world write or inventory roll");
 }catch(Throwable failure){failure.printStackTrace();System.out.println("R117_STUDIO_NATIVE FAIL");}finally{s.halt(false);}}
}

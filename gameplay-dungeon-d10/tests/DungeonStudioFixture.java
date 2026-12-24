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
public final class DungeonStudioFixture implements DedicatedServerModInitializer {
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
    var l=new DungeonLayout();String dim="minecraft:overworld";
    l=l.put(new DungeonLayout.Area("hall",dim,ROOM,box(-8,0,-6,8,6,6),true));
    l=l.put(new DungeonLayout.Area("entry",dim,TRIGGER,box(-5,0,0,-4,0,0),true));
    l=l.put(new DungeonLayout.Area("out",dim,EXIT,box(6,0,0,7,0,0),true));
    l=l.put(new DungeonLayout.Area("gin",dim,GATE,box(-8,0,0,-8,2,0),false));
    l=l.put(new DungeonLayout.Area("gout",dim,GATE,box(8,0,0,8,2,0),false));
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
 void tick(MinecraftServer s){if(done||s.getTickCount()<25)return;int n=s.getTickCount();try{
   drain(builder);drain(hero);drain(guest);
   if(step==0){ok(s.getLocalIp().equals("127.0.0.1")&&Files.exists(Path.of("loopback-fixture.marker")),"isolated only");
      w=s.overworld();s.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.RANDOM_TICK_SPEED,0,s);for(int x=-2;x<=7;x++)for(int z=-2;z<=2;z++)w.getChunk(x,z);
      if(!restore){initRoom(0);initRoom(32);w.setBlock(pos(0,0,5),Blocks.CHEST.defaultBlockState(),3);((ChestBlockEntity)w.getBlockEntity(pos(0,0,5))).setItem(3,new ItemStack(Items.AMETHYST_SHARD,7));
        w.setBlock(pos(1,0,5),Blocks.BARREL.defaultBlockState(),3);((BarrelBlockEntity)w.getBlockEntity(pos(1,0,5))).setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,net.minecraft.resources.Identifier.parse("copimine_qa:reward")));
      }
      fence();builder=join(s,"StudioAuthor",true,GameType.CREATIVE,.5,.5);guest=join(s,"StudioOutsider",false,GameType.SURVIVAL,1.5,-4.5);hero=join(s,"StudioHero",false,GameType.SURVIVAL,22.5,.5);
      DungeonProgression.onCompletion(clears::add);
      ok(!cmd(s,guest,"/dunencounter studio"),"nonadmin opened studio");ok(guest.studio==null,"private studio packet to guest");
      ok(cmd(s,builder,"/dunencounter studio")&&builder.studio!=null,"native studio snapshot");
      if(!restore){
        ok(cmd(s,builder,"/dunencounter draft original hall entry gin out gout 1"),"create route");
        for(int i=0;i<3;i++){String mob=List.of("marksman","archmage","warden").get(i);ok(cmd(s,builder,"/dunencounter wave original w"+i+" s"+i+" "+mob+" 1 "+(i==2?140:70)+" 0 .30"),"template "+mob);}
        snap(builder,6.5,.5);ok(cmd(s,builder,"/dunencounter reward original copimine_qa:reward"),"set reward");
        // Native signed arena preview under real administrator scope; no event stage mutation.
        for(var role:List.of("REGION arena_outer OUTER","REGION arena_small SMALL","CORRIDOR arena_corridor ENTRY_CORRIDOR",
            "REGION arena_safe SAFE_APPROACH","CORRIDOR arena_victory VICTORY_ROUTE","REGION arena_section DESTROY_SECTION"))
          ok(cmd(s,builder,"/dunencounter arena-role "+role),"role "+role);
        ok(cmd(s,builder,"/dunencounter arena-role REGION arena_bad DESTROY_SECTION")&&!cmd(s,builder,"/dunencounter arena-review"),"non-destructive lower floor guard");
        ok(cmd(s,builder,"/dunencounter arena-role REGION arena_bad NONE"),"remove invalid draft role");
        ok(cmd(s,builder,"/dunencounter arena-review"),"signed arena review");
        var sample=pos(67,1,0);var before=w.getBlockState(sample);w.setBlock(sample,Blocks.DEEPSLATE.defaultBlockState(),3);
        ok(!cmd(s,builder,"/dunencounter arena-sign confirm"),"stale blockstate certificate was accepted");
        w.setBlock(sample,before,3);
        ok(cmd(s,builder,"/dunencounter arena-review")&&cmd(s,builder,"/dunencounter arena-sign confirm"),"sign reviewed masks");
        ok(w.getBlockState(sample).equals(before),"role signing changed world");
        System.out.println("DUN_STUDIO_ARENA_MASK_PASS floorDenied=true staleShaDenied=true signed=true destructiveWrites=0");
        ok(cmd(s,builder,"/dunencounter studio-select original")&&builder.studio.spawns().size()==3,"real spawn preview");
        ok(cmd(s,builder,"/dunencounter chest-preview 0 63 5")&&builder.studio.items().size()==1&&builder.studio.items().getFirst().count()==7,"read-only contents");
        ok(cmd(s,builder,"/dunencounter chest-preview 1 63 5")&&builder.studio.items().isEmpty()&&builder.studio.chest().startsWith("Таблица: ")&&((BarrelBlockEntity)w.getBlockEntity(pos(1,0,5))).getLootTable()!=null,"unopened table generated or confused with fixed loot");
        ok(cmd(s,builder,"/dunencounter chest-clear")&&builder.studio.items().isEmpty()&&builder.studio.chest().isEmpty(),"cancel preview");
        ok(cmd(s,builder,"/dunencounter chest-preview 0 63 5")&&builder.studio.items().getFirst().count()==7,"repeat fixed preview changed item");
        ok(!cmd(s,builder,"/dunencounter clone-preview original overlap 1 0 0"),"foreign area collision allowed");
        ok(cmd(s,builder,"/dunencounter clone-preview original copy 32 0 0")&&builder.studio.cloneBoxes().size()==11&&!builder.studio.nonce().isEmpty(),"clone preview exact");
        ok(!cmd(s,builder,"/dunencounter clone-commit "+UUID.randomUUID()),"wrong nonce accepted");
        ok(cmd(s,builder,"/dunencounter clone-commit "+builder.studio.nonce()),"clone actual commit");
        ok(builder.studio.rooms().size()==2&&builder.studio.selected().equals("copy"),"new inert draft not returned");
        ok(cmd(s,builder,"/dunencounter undo-clone"),"undo last unmodified clone");ok(builder.studio.rooms().size()==1,"undo did not remove only clone");
        ok(cmd(s,builder,"/dunencounter clone-preview original copy 32 0 0")&&cmd(s,builder,"/dunencounter clone-commit "+builder.studio.nonce()),"repeat clone");
        ok(!cmd(s,guest,"/dunencounter clone-commit "+UUID.randomUUID()),"guest mutation");
        ok(doors(0,false)&&doors(32,false)&&live().isEmpty(),"draft altered blocks or spawned");
        exact();ok(((ChestBlockEntity)w.getBlockEntity(pos(0,0,5))).getItem(3).getCount()==7,"chest changed");
        System.out.println("DUN_STUDIO_CLONE_SEED_PASS preview=true nonceRejected=true unauthorizedRejected=true overlapRejected=true undo=true nativeSpawnMarks=3 chestReadOnly=true untouchedWorld="+baseline.size());done=true;s.halt(false);return;
      }
      ok(builder.studio.rooms().stream().anyMatch(q->q.id().equals("copy")&&!q.published()),"clone draft after restart missing");
      ok(cmd(s,builder,"/dunencounter studio-select copy")&&builder.studio.spawns().size()==3,"restored native positions");
      begin=n;step=20;return;
   }
   if(step==20){
      if(n-begin<45)return;
      // The author places a different signed exit/gate in the already built target room.
      snap(builder,40.5,63,2.5);ok(cmd(s,builder,"/cmdungeon pos1"),"new gate A");
      snap(builder,40.5,65,2.5);ok(cmd(s,builder,"/cmdungeon pos2")&&cmd(s,builder,"/cmdungeon gate set alt_gate"),"register alternative gate");
      snap(builder,38.5,63,2.5);ok(cmd(s,builder,"/cmdungeon pos1"),"new exit A");
      snap(builder,39.5,63,2.5);ok(cmd(s,builder,"/cmdungeon pos2")&&cmd(s,builder,"/cmdungeon exit set alt_exit"),"register alternative exit");
      ok(cmd(s,builder,"/dunencounter reward copy -"),"clear former anchor before rebind");
      ok(cmd(s,builder,"/dunencounter rebind copy copy_hall copy_entry copy_gin alt_exit alt_gate 1"),"rebind actual B route");
      ok(!cmd(s,builder,"/dunencounter reward-at copy copimine_qa:reward 35 63 -3"),"mob spawn accepted as reward anchor");
      ok(cmd(s,builder,"/dunencounter reward-at copy copimine_qa:reward 38 63 2"),"new B reward EXIT anchor");
      ok(builder.studio.rooms().stream().anyMatch(q->q.id().equals("copy")&&q.gate().equals("alt_gate")&&q.exit().equals("alt_exit")&&q.rewardX()==38&&q.rewardZ()==2),"B link snapshot stale");
      ok(builder.studio.rooms().stream().anyMatch(q->q.id().equals("original")&&q.gate().equals("gout")&&q.rewardX()==6&&q.rewardZ()==0),"A links changed");
      // The builder, not the mod, seals the old physical opening. The new signed route must
      // not remove that wall; only the newly registered B gate may move.
      for(int y=0;y<3;y++){var p=pos(40,y,0);w.setBlock(p,Blocks.DEEPSLATE_BRICKS.defaultBlockState(),3);baseline.put(p,w.getBlockState(p));}
      begin=n;step=21;return;
   }
   if(step==21){
      if(n-begin<45)return;  // Existing native editor completes its bounded restored open-door reconciliation first.
      ok(cmd(s,builder,"/dunencounter validate copy")&&cmd(s,builder,"/dunencounter publish copy"),"validated cloned route after legacy reconciliation");
      snap(hero,25.5,.5);snap(guest,34.5,-4.5);move(hero,27.5,.5);begin=n;hp=hero.p.getHealth();step=1;return;
   }
   if((n-begin)%100==0)System.out.printf("D10_TEST_PROGRESS step=%d age=%d actors=%d enemy=%d kills=%d arrow=%b fang=%b warden=%b live=%d hp=%.1f%n",step,n-begin,actors.size(),enemyKind,killCount,actualArrow,actualFang,actualWarden,live().size(),hero.p.getHealth());
   ok(n-begin<1800,"native dungeon timeout step="+step+" actors="+actors.size()+" kills="+killCount);
   if(step==1&&!live().isEmpty()){
      var m=live().getFirst();if(actors.add(m.getUUID())){age=n;enemyKind++;hp=hero.p.getHealth();ok(bDoors(true)&&doors(0,false)&&oldBExitWall(),"wrong door ownership");
       ok(!m.hurtServer(w,w.damageSources().playerAttack(guest.p),10),"guest could damage owned mob");
       var guestHP=guest.p.getHealth();guest.p.hurtServer(w,w.damageSources().mobAttack(m),8);ok(guest.p.getHealth()==guestHP,"guest damage escaped");scope=true;
       if(enemyKind==1){ok(m.getType()==EntityTypes.SKELETON,"marksman template");snap(hero,28.5,-3.5);}
       if(enemyKind==2){ok(m.getType()==EntityTypes.EVOKER,"archmage template");snap(hero,28.5,.5);}
       if(enemyKind==3){ok(m.getType()==EntityTypes.WARDEN,"warden template");snap(hero,28.5,3.5);}
      }
      for(var e:w.getEntities((Entity)null,new AABB(23,62,-7,42,71,7),a->a.entityTags().contains("copimine.dungeon.progression.hazard"))){
        if(enemyKind==1&&e.getType()==EntityTypes.ARROW)actualArrow=true;if(enemyKind==2&&e instanceof EvokerFangs)actualFang=true;
      }
      if(enemyKind==3&&hero.p.getHealth()<hp)actualWarden=true;
      if(enemyKind==3)ok(m.getTarget()==null||m.getTarget()==hero.p,"Warden tried to target guest");
      if(enemyKind==3&&(n-age)%100==0&&m instanceof net.minecraft.world.entity.monster.warden.Warden a)System.out.printf("D10_WARDEN actor=%s target=%s anger=%s pose=%s brain=%s dist=%.2f hp=%.1f%n",a.position(),a.getTarget()==null?"none":a.getTarget().getName().getString(),a.getAngerLevel(),a.getPose(),a.getBrain().getActiveNonCoreActivity(),a.distanceTo(hero.p),hero.p.getHealth());
      if(n-age>=110&&(enemyKind==1&&actualArrow||enemyKind==2&&actualFang||enemyKind==3&&actualWarden)){
         snap(hero,m.getX()-1.6,m.getZ());hero.p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(250);hero.p.attack(m);
         if(!m.isAlive())killCount++;else if(n-age>240)throw new AssertionError("real melee failed");
      }
      return;
   }
   if(step==1&&clears.size()==1){ok(killCount==3&&actors.size()==3&&actualArrow&&actualFang&&actualWarden&&scope,"not all actual enemy combat confirmed");ok(bDoors(false)&&doors(0,false)&&oldBExitWall(),"native bound B gates did not open");
      ok(count(hero)==1&&count(guest)==0&&count(builder)==0&&clears.getFirst().roomId().equals("copy"),"B personal native reward mismatch");
      snap(hero,38.5,2.5);move(hero,41.5,2.5);ok(hero.p.getX()>40,"physical B exit blocked");
      exact();firstKills=killCount;
      ok(cmd(s,builder,"/dunencounter publish original"),"publish independent source A");
      snap(guest,4.5,-4.5);snap(hero,-6.5,.5);move(hero,-4.5,.5);begin=n;step=30;return;
   }
   if(step==30&&!live().isEmpty()){
      var m=live().getFirst();if(actors.add(m.getUUID()))age=n;
      ok(doors(0,true)&&bDoors(false)&&oldBExitWall(),"A touched B gate");
      if(n-age>=12){snap(hero,m.getX()-1.6,m.getZ());hero.p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(250);hero.p.attack(m);if(!m.isAlive())killCount++;}
      return;
   }
   if(step==30&&clears.size()==2){ok(killCount==6&&firstKills==3&&actors.size()==6&&clears.get(1).roomId().equals("original"),"A/B receipts");
      ok(doors(0,false)&&bDoors(false)&&oldBExitWall()&&count(hero)==2&&count(guest)==0&&count(builder)==0,"A/B gates or rewards not independent");
      snap(hero,6.5,.5);move(hero,9.5,.5);ok(hero.p.getX()>8,"physical A exit blocked");
      exact();System.out.printf("DUN_STUDIO_CLONE_NATIVE_PASS coldReload=true distinctGates=true distinctRewardAnchors=true realKills=%d arrow=%b fangs=%b wardenDamage=%b scoped=true personalRewards=2 nonMembers=0 bothPhysicalExits=true untouchedBlocks=%d%n",killCount,actualArrow,actualFang,actualWarden,baseline.size());done=true;s.halt(false);}

   }catch(Throwable e){e.printStackTrace();done=true;s.halt(false);}
 }
}

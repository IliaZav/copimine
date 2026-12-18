package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.Panel;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.platform.PlatformBlocks;
import me.copimine.fabric.economy.EconomyModule;
import me.copimine.fabric.items.EventItems;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Runs only on the synthetic database + dedicated world created by run_shop.py. */
public final class ShopFixture implements DedicatedServerModInitializer {
    final List<EmbeddedChannel> channels=new ArrayList<>();
    ServerLevel level;
    Mock owner,other;
    int stage,start,action;
    boolean realTerminal=true;
    final boolean modern=Boolean.getBoolean("fixture.modernMenu");
    String delivery,purchase,serial,noteSerial,transferToken;
    ItemEntity noteEntity;
    BlockPos minePosition;

    static final class Mock extends ServerPlayer {
        final List<String> messages=new ArrayList<>();
        final List<Panel> panels=new ArrayList<>();
        Mock(MinecraftServer server,ServerLevel world,GameProfile profile,CommonListenerCookie cookie){
            super(server,world,profile,cookie.clientInformation());
        }
        @Override public void sendSystemMessage(Component text,boolean overlay){
            messages.add(text.getString());
            super.sendSystemMessage(text,overlay);
        }
        boolean heard(String prefix){return messages.stream().anyMatch(s->s.startsWith(prefix));}
        boolean contains(String text){return messages.stream().anyMatch(s->s.contains(text));}
        Panel panel(String page){return panels.stream().filter(p->p.page().equals(page)).reduce((a,b)->b).orElse(null);}
        boolean bank(String balance){var panel=panel("bank");return panel!=null&&!panel.lines().isEmpty()&&panel.lines().getFirst().equals(balance);}
        long repeats(String text){return messages.stream().filter(m->m.startsWith(text)).count();}
    }
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.shop"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        delivery=prop("delivery");purchase=prop("purchase");serial=prop("serial");
        ServerEntityEvents.ENTITY_LOAD.register((entity,world)->{
            if(minePosition!=null&&world==level&&entity instanceof ItemEntity drop&&drop.getItem().is(EventItems.NOTE)
                    &&drop.distanceToSqr(Vec3.atCenterOf(minePosition))<16){
                noteEntity=drop;
                readSerial(drop.getItem());
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    private static String prop(String key){
        String value=System.getProperty("fixture."+key,"");
        require(value.matches("[a-zA-Z0-9-]{1,100}"),"invalid fixture property "+key);
        return value;
    }
    private static void require(boolean passed,String detail){if(!passed)throw new AssertionError(detail);}
    private Mock addPlayer(MinecraftServer server,String name,String key,double dx){
        var profile=new GameProfile(UUID.fromString(prop(key)),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new Mock(server,level,profile,cookie);
        var connection=new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        var pivot=level.getRespawnData().pos();
        level.getChunkAt(pivot);
        int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,pivot.getX(),pivot.getZ());
        player.snapTo(pivot.getX()+.5+dx,y,pivot.getZ()+.5,0,0);
        player.setGameMode(GameType.SURVIVAL);
        var registration=new RegistrationPayload(RegistrationPayload.REGISTER,modern
                ?List.of(Panel.ID.id(),Panel.Menu.ID.id()):List.of(Panel.ID.id()));
        player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(registration));
        return player;
    }
    private void command(MinecraftServer s,Mock p,String cmd){
        s.getCommands().performPrefixedCommand(p.createCommandSourceStack(),cmd);
    }
    private static void press(Mock player,String vanillaCommand){
        // ServiceScreen sends exactly these ordinary player chat-command packets.
        player.connection.handleChatCommand(new ServerboundChatCommandPacket(vanillaCommand));
    }
    private void terminal(Mock player){
        player.panels.removeIf(p->p.page().equals("bank"));
        var pivot=level.getRespawnData().pos();
        level.getChunkAt(pivot);
        int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,pivot.getX(),pivot.getZ());
        var pos=new BlockPos(pivot.getX()+16,y,pivot.getZ());
        level.getChunkAt(pos);
        level.setBlockAndUpdate(pos,PlatformBlocks.BANK.defaultBlockState());
        require(level.getBlockState(pos).is(PlatformBlocks.BANK),"fixture could not place the real bank terminal at "+pos+
                " (found "+level.getBlockState(pos)+")");
        player.snapTo(pos.getX()+.5,y,pos.getZ()-1.5,0,0);
        player.setShiftKeyDown(false);
        var hit=new BlockHitResult(Vec3.atCenterOf(pos).add(0,0,-.5),Direction.NORTH,pos,false);
        var action=player.gameMode.useItemOn(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
        if(!action.consumesAction()){
            realTerminal=false;
            require(Boolean.getBoolean("fixture.expectTerminalBlocked"),
                    "physical bank terminal refused use: "+action+" for "+player.getGameProfile().name()+
                    " mode="+player.gameMode()+" held="+player.getMainHandItem());
            System.out.println("COPIMINE_SHOP_FIXTURE TERMINAL_BLOCKED result="+action+"; testing command-opened bank panel");
            press(player,"cmeco");
        }else require(!Boolean.getBoolean("fixture.expectTerminalBlocked"),"negative terminal control unexpectedly opened");


    }
    private void blockControls(Mock player){
        player.setShiftKeyDown(false);
        var vanilla=new BlockPos(120,-60,0);
        level.getChunkAt(vanilla);
        level.setBlockAndUpdate(vanilla.below(),Blocks.STONE.defaultBlockState());
        var lever=Blocks.LEVER.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE,
                net.minecraft.world.level.block.state.properties.AttachFace.FLOOR);
        level.setBlockAndUpdate(vanilla,lever);
        player.snapTo(vanilla.getX()+.5,vanilla.getY(),vanilla.getZ()-1.5,0,0);
        var toggled=player.gameMode.useItemOn(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(vanilla),Direction.NORTH,vanilla,false));
        require((toggled.consumesAction()&&level.getBlockState(vanilla).getValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED))
                !=Boolean.getBoolean("fixture.expectTerminalBlocked"),"ordinary vanilla lever control disagrees with terminal path");

        var freeSupport=new BlockPos(124,-60,0);
        var protectedSupport=new BlockPos(128,-60,0);
        var outsideEdge=new BlockPos(127,-59,0);
        var intoProtected=outsideEdge.east();
        require(!player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN),
                "placement control must use a non-operator");
        require(!me.copimine.fabric.dungeon.DungeonModule.protectedBlock(level,freeSupport.above())
                && !me.copimine.fabric.dungeon.DungeonModule.protectedBlock(level,outsideEdge)
                && me.copimine.fabric.dungeon.DungeonModule.protectedBlock(level,protectedSupport)
                && me.copimine.fabric.dungeon.DungeonModule.protectedBlock(level,protectedSupport.above())
                && me.copimine.fabric.dungeon.DungeonModule.protectedBlock(level,intoProtected),
                "fixture region does not distinguish free, contained and cross-boundary targets");
        var free=place(player,freeSupport,Direction.UP);
        var freeAfter=level.getBlockState(freeSupport.above());
        var denied=place(player,protectedSupport,Direction.UP);
        var protectedAfter=level.getBlockState(protectedSupport.above());
        var edge=place(player,outsideEdge,Direction.EAST);
        var edgeAfter=level.getBlockState(intoProtected);
        System.out.println("COPIMINE_SHOP_FIXTURE BLOCK_CONTROLS vanilla="+toggled+
                " free="+free+" "+freeAfter+" protected="+denied+" "+protectedAfter+
                " edge="+edge+" "+edgeAfter+" guardMessage="+player.heard("Эта территория защищена данжем."));
        require(free.consumesAction()&&freeAfter.is(Blocks.COBBLESTONE),
                "ordinary player placement outside the protected area no longer works");
        require(denied==net.minecraft.world.InteractionResult.FAIL&&protectedAfter.isAir(),
                "dungeon guard no longer rejects ordinary player placement");
        require(edge==net.minecraft.world.InteractionResult.FAIL&&edgeAfter.isAir(),
                "dungeon guard does not protect the actual destination at the outer edge");
    }
    private net.minecraft.world.InteractionResult place(Mock player,BlockPos support,Direction face){
        var target=support.relative(face);
        level.getChunkAt(support);
        level.getChunkAt(target);
        level.setBlockAndUpdate(support,Blocks.OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(target,Blocks.AIR.defaultBlockState());
        require(level.getBlockState(support).is(Blocks.OBSIDIAN)&&level.getBlockState(target).isAir(),
                "fixture support/target verification failed");
        var previous=player.getMainHandItem();
        player.getInventory().setSelectedItem(new ItemStack(Items.COBBLESTONE));
        player.snapTo(support.getX()+.5,support.getY(),support.getZ()-1.5,0,0);
        var hitPosition=Vec3.atCenterOf(support).add(face.getStepX()*.5,face.getStepY()*.5,face.getStepZ()*.5);
        var action=player.gameMode.useItemOn(player,level,player.getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(hitPosition,face,support,false));
        player.getInventory().setSelectedItem(previous);
        return action;
    }
    private List<ItemStack> inventory(Mock p){
        var all=new ArrayList<ItemStack>();
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize();i++)all.add(inv.getItem(i));
        return all;
    }
    private List<ItemStack> pickaxes(Mock p){return inventory(p).stream().filter(i->i.is(Artifacts.ITEMS.get("miner_pickaxe"))).toList();}
    private long noteCount(Mock p){return inventory(p).stream().filter(i->i.is(EventItems.NOTE)).mapToInt(ItemStack::getCount).sum();}
    private void persist(MinecraftServer s)throws Exception{
        var item=pickaxes(owner).getFirst();
        require(item.getCount()==1,"unexpected physical item count");
        var custom=item.get(DataComponents.CUSTOM_DATA);
        require(custom!=null&&serial.equals(custom.copyTag().getStringOr("unique_item_id",""))
                &&purchase.equals(custom.copyTag().getStringOr("purchase_id","")),"inventory item identity mismatch");
        var file=s.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(owner.getUUID()+".dat");
        require(Files.isRegularFile(file),"vanilla playerdata not written");
        var data=NbtIo.readCompressed(file,NbtAccounter.create(33_554_432L));
        long count=data.getListOrEmpty("Inventory").compoundStream()
             .filter(t->t.getStringOr("id","").equals("copimine:artifact_miner_pickaxe"))
             .map(t->t.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:custom_data"))
             .filter(t->serial.equals(t.getStringOr("unique_item_id",""))&&purchase.equals(t.getStringOr("purchase_id","")))
             .count();
        require(count==1,"exact item and receipt not found in genuine playerdata");
    }
    private void mine(){
        var pos=owner.blockPosition().east(2);
        level.setBlockAndUpdate(pos,Blocks.DIAMOND_ORE.defaultBlockState());
        var silk=new ItemStack(Items.DIAMOND_PICKAXE);
        silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH),1);
        owner.getInventory().setSelectedSlot(8);
        owner.getInventory().setSelectedItem(silk);
        var state=level.getBlockState(pos);
        require(owner.hasCorrectToolForDrops(state),"fixture did not equip a proper diamond pickaxe");
        var ordinary=Block.getDrops(state,level,pos,null,owner,owner.getMainHandItem());
        require(ordinary.size()==1&&ordinary.getFirst().is(Blocks.DIAMOND_ORE.asItem()),
                "vanilla ore control without sneak was "+ordinary);
        owner.setShiftKeyDown(true);
        var mint=Block.getDrops(state,level,pos,null,owner,owner.getMainHandItem());
        System.out.println("COPIMINE_SHOP_FIXTURE DROP_PATH shift="+owner.isShiftKeyDown()+" correctTool="+
                owner.hasCorrectToolForDrops(state)+" contextual="+mint+" at="+pos);
        minePosition=pos;
        require(owner.gameMode.destroyBlock(pos) && level.getBlockState(pos).isAir(),
                "survival game mode did not actually remove placed ore");
        owner.setShiftKeyDown(false);
    }
    private boolean locateNote(){
        var drops=level.getEntitiesOfClass(ItemEntity.class,new AABB(minePosition).inflate(3),e->true);
        var notes=drops.stream().filter(e->e.getItem().is(EventItems.NOTE)).toList();
        if(notes.isEmpty())return false;
        require(notes.size()==1,"vanilla silk ore path produced multiple physical AR notes");
        noteEntity=notes.getFirst();
        readSerial(noteEntity.getItem());
        return true;
    }
    private void readSerial(ItemStack stack){
        var data=stack.get(DataComponents.CUSTOM_DATA).copyTag();
        noteSerial=UUID.fromString(data.getStringOr("serial","")).toString();
        require(data.getLongOr("amount",0)==1,"minted unit was not 1 AR");
    }
    private void tick(MinecraftServer server){
        if(stage==9 || server.getTickCount()<25)return;
        try{
            for(int i=0;i<channels.size();i++){
                var mock=i==0?owner:other;
                Object out;
                while((out=channels.get(i).readOutbound())!=null){
                    if(mock!=null&&out instanceof ClientboundCustomPayloadPacket payload){
                        if(payload.payload() instanceof Panel page)mock.panels.add(page);
                        if(payload.payload() instanceof Panel.Menu menu)mock.panels.add(menu.panel());
                    }
                    ReferenceCountUtil.release(out);
                }
            }
            if(stage==0){
                if(!EconomyModule.ready()){
                    require(server.getTickCount()<300,"bank not ready");return;
                }
                level=server.overworld();
                owner=addPlayer(server,"FixtureShopBuy","owner",0);
                other=addPlayer(server,"FixtureShopOther","other",6);
                start=server.getTickCount();
                if(Boolean.getBoolean("fixture.guardOnly")){
                    blockControls(owner);
                    System.out.println("COPIMINE_SHOP_FIXTURE GUARD_PASS");
                    stage=9;server.halt(false);
                    return;
                }
                command(server,owner,"cmshop list");
                command(server,other,"cmshop claim "+delivery);
                stage=1;
                return;
            }
            require(server.getTickCount()-start<700,"timeout stage="+stage+" owner="+owner.messages+" other="+other.messages+" panels="+owner.panels+" / "+other.panels);
            if(stage==1 && other.heard("Нет готовых посылок") && owner.panel(modern?"orders":"shop")!=null){
                if(modern){
                    var data=owner.panel("orders").lines().stream().map(me.copimine.fabric.ServiceUi.Order::decode).toList();
                    require(data.size()==3&&data.stream().anyMatch(o->o.id().equals(delivery)&&o.available()),"new menu lacks real receipt");
                    require(data.stream().anyMatch(o->o.id().equals(prop("firstNote"))&&o.available()),"first ready note missing");
                    require(data.stream().anyMatch(o->o.id().equals(prop("secondNote"))&&o.available()),"second ready note missing");
                    require(other.panel("orders")==null && other.panel("serviceNotice")!=null,"wrong owner got a queue instead of an explanation");
                }
                require(pickaxes(other).isEmpty()&&pickaxes(owner).isEmpty(),"list or wrong owner issued a physical item");
                command(server,owner,"cmshop claim "+delivery);stage=2;
            }else if(stage==2 && owner.heard("Получено •")){
                require(pickaxes(owner).size()==1,"claim did not issue exactly one miner_pickaxe");
                persist(server);
                command(server,owner,"cmshop claim "+delivery);
                command(server,other,"cmshop claim "+delivery);
                stage=3;
            }else if(stage==3 && owner.heard("Покупка уже получена")){
                require(pickaxes(owner).size()==1&&pickaxes(other).isEmpty(),"repeat or foreign claim duplicated item");
                persist(server);
                System.out.println("COPIMINE_SHOP_FIXTURE PICKUP savedNbt=true ownerOnly=true replaySafe=true serial="+serial);
                mine();
                action=server.getTickCount();
                stage=4;
            }else if(stage==4 && server.getTickCount()-action>=14){
                if(noteCount(owner)==0){
                    if(noteEntity==null&&!locateNote())return;
                    require(noteEntity.isAlive(),"physical note was removed before the owner collected it");
                    if(noteSerial==null)readSerial(noteEntity.getItem());
                    owner.snapTo(noteEntity.getX(),noteEntity.getY(),noteEntity.getZ(),0,0);
                    noteEntity.playerTouch(owner);
                    // Pickup delay advances only on the ItemEntity's own ticks.
                    if(noteCount(owner)==0)return;
                }
                require(noteCount(owner)==1,"more than one physical note was collected");
                if(noteSerial==null)readSerial(inventory(owner).stream().filter(i->i.is(EventItems.NOTE)).findFirst().orElseThrow());
                var inv=owner.getInventory();
                for(int i=0;i<inv.getContainerSize();i++)if(inv.getItem(i).is(EventItems.NOTE)){
                    var old=inv.getSelectedItem();
                    var note=inv.getItem(i);inv.setItem(i,old);inv.setSelectedItem(note);break;
                }
                if(Boolean.getBoolean("fixture.expectTerminalBlocked"))
                    require(EconomyModule.depositHand(owner),"deposited item is not a valid signed note in hand");
                else terminal(owner); // Holding the actual signed note uses the bank-block deposit path.
                stage=5;
            }else if(stage==5 && owner.heard("Зачислено 1 AR.")){
                require(noteCount(owner)==0,"deposit left a reusable physical note");
                require(ServerPlayNetworking.canSend(owner,Panel.ID)&&ServerPlayNetworking.canSend(other,Panel.ID),
                        "embedded clients did not negotiate the panel channel");
                terminal(owner);terminal(other);
                stage=6;
            }else if(stage==6 && owner.bank("461 AR") && other.bank("0 AR")){
                press(owner,"cmeco payname "+other.getGameProfile().name()+" 1");
                stage=7;
            }else if(stage==7 && owner.panel("confirm")!=null){
                var data=owner.panel("confirm").lines();
                require(data.size()==3&&data.get(0).equals(other.getGameProfile().name())&&data.get(1).equals("1"),
                        "unexpected real transfer confirmation payload");
                transferToken=UUID.fromString(data.get(2)).toString();
                require(other.panel("confirm")==null,"confirmation draft leaked to the recipient");
                press(other,"cmeco confirm "+transferToken);
                press(owner,"cmeco confirm "+transferToken);
                press(owner,"cmeco confirm "+transferToken);
                stage=8;
            }else if(stage==8 && owner.panel("receipt")!=null){
                var receipt=owner.panel("receipt").lines();
                require(receipt.size()==3&&receipt.get(0).equals("transfer:"+transferToken)
                        &&receipt.get(1).equals(other.getGameProfile().name())&&receipt.get(2).equals("1"),
                        "server receipt differs from confirmed draft");
                press(owner,"cmeco history");press(other,"cmeco history");
                terminal(owner);terminal(other);
                stage=10;
            }else if(stage==10 && owner.bank("460 AR") && other.bank("1 AR")
                    && (modern?history(owner,"Исходящий  −1   →   460 AR")&&history(other,"Входящий  +1   →   1 AR"):
                        owner.contains("TRANSFER_OUT 1 → 460") && other.contains("TRANSFER_IN 1 → 1"))){
                require(owner.repeats("Переведено 1 AR игроку ")==1,"repeat confirmation sent another success");
                require(owner.heard("Запрос устарел или уже обработан") && other.heard("Запрос устарел или уже обработан"),
                        "duplicate or foreign confirmation was not explicitly rejected");
                System.out.println("COPIMINE_SHOP_FIXTURE UI_BANK_READY physicalTerminal="+realTerminal+
                        " confirmPacket=true repeatRejected=true twoHistories=true");
                if(!modern){done(server);return;}
                owner.panels.removeIf(p->p.page().equals("orders")||p.page().equals("pickupReceipt"));
                press(owner,"cmshop");
                stage=11;
            }else if(stage==11 && owner.panel("orders")!=null){
                var data=owner.panel("orders").lines().stream().map(me.copimine.fabric.ServiceUi.Order::decode).toList();
                require(data.size()==2&&data.getFirst().id().equals(prop("firstNote")),"fixture must select a non-first row");
                press(owner,"cmshop claim "+data.getLast().id());
                stage=12;
            }else if(stage==12 && owner.panel("pickupReceipt")!=null){
                require(owner.panel("pickupReceipt").lines().get(1).equals(prop("secondNote")),"not the selected receipt");
                var notes=inventory(owner).stream().filter(i->i.is(EventItems.NOTE)).toList();
                require(notes.size()==1,"selected row did not produce exactly one note");
                var tag=notes.getFirst().get(DataComponents.CUSTOM_DATA).copyTag();
                require(tag.getLongOr("amount",0)==8&&tag.getStringOr("serial","").equals(prop("secondNote")),"wrong physical note");
                press(other,"cmshop");
                stage=13;
            }else if(stage==13&&other.panel("orders")!=null){
                require(other.panel("orders").lines().isEmpty(),"empty queue not represented as an empty list");
                System.out.println("COPIMINE_SHOP_FIXTURE MODERN_PASS exactNonFirst=true empty=true unsupportedOwnerNotice=true histories=true");
                done(server);
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_SHOP_FIXTURE FAIL stage="+stage);
            failure.printStackTrace();
            stage=9;server.halt(false);
        }
    }
    private static boolean history(Mock player,String row){
        var history=player.panel("bankHistory");
        return history!=null&&history.lines().contains(row);
    }
    private void done(MinecraftServer server){
        blockControls(owner);
        System.out.println("COPIMINE_SHOP_FIXTURE PASS commandPickup=true realSavedNbt=true oreMint=true depositHand=true " +
                "physicalTerminal="+realTerminal+" confirmPacket=true repeatRejected=true twoHistories=true noteSerial="+noteSerial+
                " transferToken="+transferToken);
        stage=9;server.halt(false);
    }
}

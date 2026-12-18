package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.economy.EconomyModule;
import me.copimine.fabric.items.EventItems;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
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

/** Runs only on the synthetic database + dedicated world created by run_shop.py. */
public final class ShopFixture implements DedicatedServerModInitializer {
    final List<EmbeddedChannel> channels=new ArrayList<>();
    ServerLevel level;
    Mock owner,other;
    int stage,start,action,writtenWait;
    String delivery,purchase,serial,noteSerial;
    ItemEntity noteEntity;
    BlockPos minePosition;

    static final class Mock extends ServerPlayer {
        final List<String> messages=new ArrayList<>();
        Mock(MinecraftServer server,ServerLevel world,GameProfile profile,CommonListenerCookie cookie){
            super(server,world,profile,cookie.clientInformation());
        }
        @Override public void sendSystemMessage(Component text,boolean overlay){
            messages.add(text.getString());
            super.sendSystemMessage(text,overlay);
        }
        boolean heard(String prefix){return messages.stream().anyMatch(s->s.startsWith(prefix));}
    }
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.shop"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        delivery=prop("delivery");purchase=prop("purchase");serial=prop("serial");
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
        return player;
    }
    private void command(MinecraftServer s,Mock p,String cmd){
        s.getCommands().performPrefixedCommand(p.createCommandSourceStack(),cmd);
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
        require(owner.gameMode.destroyBlock(pos) && level.getBlockState(pos).isAir(),
                "survival game mode did not actually remove placed ore");
        owner.setShiftKeyDown(false);
        minePosition=pos;
    }
    private void locateNote(){
        var drops=level.getEntitiesOfClass(ItemEntity.class,new AABB(minePosition).inflate(3),e->true);
        var notes=drops.stream().filter(e->e.getItem().is(EventItems.NOTE)).toList();
        require(notes.size()==1,"vanilla silk ore path did not generate exactly one physical AR note: "+
                drops.stream().map(ItemEntity::getItem).toList());
        noteEntity=notes.getFirst();
        var data=noteEntity.getItem().get(DataComponents.CUSTOM_DATA).copyTag();
        noteSerial=UUID.fromString(data.getStringOr("serial","")).toString();
        require(data.getLongOr("amount",0)==1,"minted unit was not 1 AR");
    }
    private void tick(MinecraftServer server){
        if(stage==9 || server.getTickCount()<25)return;
        try{
            for(var c:channels){Object out;while((out=c.readOutbound())!=null)ReferenceCountUtil.release(out);}
            if(stage==0){
                if(!EconomyModule.ready()){
                    require(server.getTickCount()<300,"bank not ready");return;
                }
                level=server.overworld();
                owner=addPlayer(server,"FixtureShopBuy","owner",0);
                other=addPlayer(server,"FixtureShopOther","other",6);
                start=server.getTickCount();
                command(server,owner,"cmshop list");
                command(server,other,"cmshop claim "+delivery);
                stage=1;
                return;
            }
            require(server.getTickCount()-start<500,"timeout stage="+stage+" owner="+owner.messages+" other="+other.messages);
            if(stage==1 && other.heard("Нет готовых посылок")){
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
                locateNote();
                owner.snapTo(noteEntity.getX(),noteEntity.getY(),noteEntity.getZ(),0,0);
                noteEntity.playerTouch(owner);
                require(noteCount(owner)==1,"physical note could not be collected");
                var inv=owner.getInventory();
                for(int i=0;i<inv.getContainerSize();i++)if(inv.getItem(i).is(EventItems.NOTE)){
                    var old=inv.getSelectedItem();
                    var note=inv.getItem(i);inv.setItem(i,old);inv.setSelectedItem(note);break;
                }
                require(EconomyModule.depositHand(owner),"deposited item is not a valid signed note in hand");
                stage=5;
            }else if(stage==5 && owner.heard("Зачислено 1 AR.")){
                require(noteCount(owner)==0,"deposit left a reusable physical note");
                System.out.println("COPIMINE_SHOP_FIXTURE PASS commandPickup=true realSavedNbt=true oreMint=true depositHand=true noteSerial="+noteSerial);
                stage=9;server.halt(false);
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_SHOP_FIXTURE FAIL stage="+stage);
            failure.printStackTrace();
            stage=9;server.halt(false);
        }
    }
}

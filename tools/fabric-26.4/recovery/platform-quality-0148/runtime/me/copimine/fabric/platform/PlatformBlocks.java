package me.copimine.fabric.platform;

import java.util.*;
import me.copimine.fabric.economy.EconomyModule;
import me.copimine.fabric.PlayerMenu;
import me.copimine.fabric.election.ElectionModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Physical service blocks for the self-written systems. A block is a real
 * registry entry and a real BlockItem; its interaction only opens a server
 * authorized panel. It never performs a transfer, vote or alchemy action on
 * the client.
 */
public final class PlatformBlocks {
    public enum Service { BANK, ELECTION, SHOP }

    public static Block RIFT_NS,RIFT_EW;
    public static Block BANK;
    public static Block ELECTION;
    public static Block SHOP;
    private static final Map<String,Item> ITEMS=new LinkedHashMap<>();
    private static boolean registered;

    public static void register(){
        if(registered)return;
        registered=true;
        RIFT_NS=field("rift_ns");RIFT_EW=field("rift_ew");
        BANK=create("bank_terminal",Service.BANK,0xffd9a441);
        ELECTION=create("election_tribune",Service.ELECTION,0xffbda1ff);
        SHOP=create("artifact_shop_counter",Service.SHOP,0xffba9564);
    }

    private static Block field(String name){
        var key=ResourceKey.create(Registries.BLOCK,Identifier.fromNamespaceAndPath("copimine",name));
        return Registry.register(BuiltInRegistries.BLOCK,key,new Block(BlockBehaviour.Properties.of().setId(key)
            .strength(-1,3600000).noCollision().noOcclusion().lightLevel(s->11)
            .pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE)));
    }
    private static Block create(String name,Service service,int color){
        var blockKey=ResourceKey.create(Registries.BLOCK,Identifier.fromNamespaceAndPath("copimine",name));
        var itemKey=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("copimine",name));
        var block=new ServiceBlock(service,BlockBehaviour.Properties.of().setId(blockKey)
                .strength(3.5f,1200f).pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE).requiresCorrectToolForDrops().lightLevel(state->7));
        Registry.register(BuiltInRegistries.BLOCK,blockKey,block);
        var item=new BlockItem(block,new Item.Properties().setId(itemKey).rarity(Rarity.UNCOMMON));
        Registry.register(BuiltInRegistries.ITEM,itemKey,item);
        ITEMS.put(name,item);
        return block;
    }

    public static Map<String,Item> items(){return Map.copyOf(ITEMS);}
    public static Item item(String name){return ITEMS.get(name);}

    private static final class ServiceBlock extends Block {
        private final Service service;
        ServiceBlock(Service service,BlockBehaviour.Properties properties){super(properties);this.service=service;}

        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                                                            Player player,BlockHitResult hit){
            if(level.isClientSide())return InteractionResult.SUCCESS;
            if(player instanceof ServerPlayer p)open(p,pos);
            return InteractionResult.CONSUME;
        }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,
                                                        BlockPos pos,Player player,InteractionHand hand,
                                                        BlockHitResult hit){
            // The held note is not an implicit payment. Only the bank menu may initiate a deposit.
            return useWithoutItem(state,level,pos,player,hit);
        }
        private void open(ServerPlayer player,BlockPos pos){
            var kind=switch(service){
                case BANK->PlayerMenu.Service.BANK;
                case ELECTION->PlayerMenu.Service.ELECTION;
                case SHOP->PlayerMenu.Service.SHOP;
            };
            if(!PlayerMenu.open(player,kind,pos,state->state.is(this)))return;
            switch(service){
                case BANK -> EconomyModule.openBank(player);
                case ELECTION -> ElectionModule.openTribune(player);
                case SHOP -> EconomyModule.openShop(player);
            }
            ServiceLayoutModule.visit(player,service,pos);
        }
    }
}

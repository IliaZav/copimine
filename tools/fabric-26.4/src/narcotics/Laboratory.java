package me.copimine.fabric.narcotics;

import java.util.*;
import me.copimine.fabric.Panel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.sounds.SoundEvents;
import static net.minecraft.commands.Commands.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

final class Laboratory {
    private record Batch(ServerLevel level,BlockPos pos,String id,UUID key,long until,boolean nether,AlchemySession puzzle,int cap){}
    private final Map<UUID,Batch> batches=new HashMap<>();
    private RecipeBook book;
    private static final Map<String,Item> MATERIALS=Map.ofEntries(
        Map.entry("wheat",Items.WHEAT),Map.entry("sugar",Items.SUGAR),Map.entry("kelp",Items.KELP),
        Map.entry("honeycomb",Items.HONEYCOMB),Map.entry("cactus",Items.CACTUS),Map.entry("cocoa_beans",Items.COCOA_BEANS),
        Map.entry("redstone",Items.REDSTONE),Map.entry("glowstone_dust",Items.GLOWSTONE_DUST),Map.entry("glow_berries",Items.GLOW_BERRIES),
        Map.entry("charcoal",Items.CHARCOAL),Map.entry("blaze_powder",Items.BLAZE_POWDER),Map.entry("ender_pearl",Items.ENDER_PEARL));
    private static Map<String,RecipeBook.Recipe> defaults(){
        String[] names={"wheat","sugar","kelp","honeycomb","cactus","cocoa_beans","redstone","glowstone_dust","glow_berries","charcoal","blaze_powder","ender_pearl"};
        var recipes=new TreeMap<String,RecipeBook.Recipe>();
        for(var item:NarcoticsModule.Narcotic.values()){
            String id=item.name().toLowerCase(Locale.ROOT);
            recipes.put(id,new RecipeBook.Recipe(names[item.ordinal()],isNetherOnly(id)?1:2,isNetherOnly(id)?2:1,60,3,isNetherOnly(id),true));
        }
        return recipes;
    }
    void register(){
        var file=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("copimine/alchemy.json");
        try{book=new RecipeBook(file,defaults());}
        catch(Exception bad){System.err.println("Invalid alchemy catalog, laboratory disabled");return;}
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server->{
            String key=System.getenv("COPIMINE_ALCHEMY_TOKEN");
            if(key==null || key.length()<32)return;
            try{
                book.start(Integer.parseInt(System.getenv().getOrDefault("COPIMINE_ALCHEMY_PORT","25842")),key,
                    catalog->server.execute(()->{
                        for(var p:server.getPlayerList().getPlayers())catalog(p,"recipesChanged");
                    }));
                System.out.println("COPIMINE_ALCHEMY_READY revision="+book.snapshot().revision());
            }catch(Exception e){System.err.println("Alchemy API unavailable: "+e.getClass().getSimpleName());}
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server->book.close());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%40==0)batches.values().removeIf(b->b.until<b.level.getGameTime());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->batches.remove(handler.player.getUUID()));
        UseBlockCallback.EVENT.register((player,level,hand,hit)->{
            if(level.isClientSide())return InteractionResult.PASS;
            if(!(player instanceof ServerPlayer p))return InteractionResult.PASS;
            if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return InteractionResult.PASS;
            var pos=hit.getBlockPos();
            var state=level.getBlockState(pos);
            if(!isCauldron(state))return InteractionResult.PASS;
            if(hand!=net.minecraft.world.InteractionHand.MAIN_HAND||!p.getItemInHand(hand).is(Items.AMETHYST_SHARD))return InteractionResult.PASS;
            if(!hasHeat(level,pos)){
                p.sendSystemMessage(Component.literal("Котлу нужен огонь или магма под днищем"));
                return InteractionResult.FAIL;
            }
            openRecipes(p);
            return InteractionResult.SUCCESS;
        });
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(literal("cmlab").executes(c->{
            var p=c.getSource().getPlayerOrException();
            var b=batches.get(p.getUUID());
            if(b!=null && valid(p,b))display(p,b);
            else openRecipes(p);
            return 1;
        }).then(literal("start").then(argument("id",net.minecraft.commands.arguments.StringArgument.word()).then(argument("revision",net.minecraft.commands.arguments.LongArgument.longArg(1)).executes(c->start(c.getSource().getPlayerOrException(),net.minecraft.commands.arguments.StringArgument.getString(c,"id"),net.minecraft.commands.arguments.LongArgument.getLong(c,"revision"))))))
          .then(literal("step").then(argument("key",net.minecraft.commands.arguments.StringArgument.word()).then(argument("keypad",net.minecraft.commands.arguments.IntegerArgument.integer(0,3))
          .executes(c->step(c.getSource().getPlayerOrException(),net.minecraft.commands.arguments.StringArgument.getString(c,"key"),net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"keypad"))))))));
    }
    private boolean valid(ServerPlayer p,Batch b){
        return p.isAlive() && !p.isSpectator() && p.level()==b.level && b.level.getGameTime()<=b.until
            && p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(b.pos))<=25
            && isCauldron(b.level.getBlockState(b.pos))
            && hasHeat(b.level,b.pos)
            && b.nether==isNetherMode(b.level,b.pos);
    }
    private static boolean isCauldron(BlockState state){
        return state.is(Blocks.CAULDRON) || state.is(Blocks.WATER_CAULDRON);
    }
    private static boolean hasHeat(net.minecraft.world.level.Level level,BlockPos pos){
        var below=level.getBlockState(pos.below());
        return below.is(Blocks.FIRE) || below.is(Blocks.SOUL_FIRE)
            || ((below.is(Blocks.CAMPFIRE) || below.is(Blocks.SOUL_CAMPFIRE)) && below.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT))
            || below.is(Blocks.LAVA) || below.is(Blocks.MAGMA_BLOCK)
            || isSoulBed(level,pos);
    }
    private static boolean isSoulBed(net.minecraft.world.level.Level level,BlockPos pos){
        var below=level.getBlockState(pos.below());
        var under=level.getBlockState(pos.below(2));
        return (below.is(Blocks.SOUL_SAND)&&under.is(Blocks.SOUL_FIRE))
            || (below.is(Blocks.SOUL_FIRE)&&under.is(Blocks.SOUL_SAND));
    }
    private static boolean isNetherMode(net.minecraft.world.level.Level level,BlockPos pos){
        return level.dimension().equals(net.minecraft.world.level.Level.NETHER) && isSoulBed(level,pos);
    }
    private static boolean isNetherOnly(String id){
        return id.equals("ashveil") || id.equals("soulfire") || id.equals("voidtear");
    }
    void openRecipes(ServerPlayer p){
        var batch=batches.get(p.getUUID());
        if(batch!=null && valid(p,batch)){display(p,batch);return;}
        catalog(p,"recipes");
    }
    private void catalog(ServerPlayer p,String page){
        var c=book.snapshot();
        var rows=new ArrayList<String>();rows.add(Long.toString(c.revision()));
        c.recipes().forEach((id,r)->{
            if(r.enabled())rows.add(id+" "+r.material()+" "+r.cost()+" "+r.shards()+" "+r.seconds()+" "+r.yieldLimit()+" "+r.nether());
        });
        Panel.show(p,page,rows.toArray(String[]::new));
    }
    private int start(ServerPlayer p,String id,long revision){
        var c=book.snapshot();
        var recipe=c.recipes().get(id);
        if(c.revision()!=revision || recipe==null || !recipe.enabled()){openRecipes(p);return 0;}
        if(!NarcoticsModule.ITEMS.containsKey(id) || p.isSpectator() || !p.isAlive())return 0;
        var old=batches.get(p.getUUID());
        if(old!=null && valid(p,old)){display(p,old);return 0;}
        var hand=p.getMainHandItem();
        if(!(p.pick(5,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
            || !isCauldron(p.level().getBlockState(hit.getBlockPos()))
            || !hasHeat(p.level(),hit.getBlockPos())
            || !hand.is(Items.AMETHYST_SHARD)){
            p.sendSystemMessage(Component.literal("Наведитесь на котёл над огнём с осколком аметиста в руке"));return 0;
        }
        boolean nether=isNetherMode(p.level(),hit.getBlockPos());
        if(recipe.nether()&&!nether){
            p.sendSystemMessage(Component.literal("Этот рецепт требует адский котёл на песке душ с огнём душ"));return 0;
        }
        if(!p.getAbilities().instabuild){
            var stacks=new ArrayList<ItemStack>();
            int found=0;
            for(int i=0;i<36;i++){
                var stack=p.getInventory().getItem(i);
                if(stack.is(MATERIALS.get(recipe.material())) && !stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)){
                    found+=stack.getCount();stacks.add(stack);
                }
            }
            if(hand.getCount()<recipe.shards() || found<recipe.cost()){
                p.sendSystemMessage(Component.literal("Не хватает ингредиентов. Осколки держите одной стопкой в руке."));openRecipes(p);return 0;
            }
            int left=recipe.cost();
            for(var stack:stacks){int take=Math.min(left,stack.getCount());stack.shrink(take);left-=take;if(left==0)break;}
            hand.shrink(recipe.shards());
        }
        var b=new Batch(p.level(),hit.getBlockPos(),id,UUID.randomUUID(),p.level().getGameTime()+recipe.seconds()*20L,nether,
                AlchemySession.begin(p.getRandom().nextInt(997)),recipe.yieldLimit());
        batches.put(p.getUUID(),b);display(p,b);return 1;
    }
    private void display(ServerPlayer p,Batch b){
        var r=b.puzzle;
        Panel.show(p,"lab",b.id,
            "Энергия "+r.energy()+"%    Стабильность "+r.stability()+"%    Качество "+r.quality()+"%",
            "Печать "+(r.stage()+1)+" / "+AlchemySession.STAGES+"    •    запас "+r.focus(),
            "Совместите метки 0..6: сейчас "+r.dial()+"   →   цель "+r.target(),
            "Руна +4°   Пульс +12°   Сброс −24°   Стаб. −9°",
            "Осталось "+Math.max(0,(b.until-b.level.getGameTime()+19)/20)+" с",b.key.toString());
    }
    private int step(ServerPlayer p,String key,int button){
        var b=batches.get(p.getUUID());
        if(b==null || !b.key.toString().equals(key))return 0;
        batches.remove(p.getUUID());
        if(!valid(p,b)){p.sendSystemMessage(Component.literal("Связь со стойкой потеряна"));return 0;}
        var r=b.puzzle.act(switch(button){case 0->AlchemySession.Action.RUNE;
            case 1->AlchemySession.Action.PULSE;case 2->AlchemySession.Action.VENT;
            case 3->AlchemySession.Action.STABILIZE;default->throw new IllegalArgumentException();});
        boolean tuned=r.stage()>b.puzzle.stage();
        p.playSound(tuned?SoundEvents.AMETHYST_BLOCK_CHIME:SoundEvents.ANVIL_LAND,1,tuned?1.4f:.7f);
        if(r.finished()){
            int quality=r.finalQuality();
            int count=Math.min(b.cap,quality>=90?3:quality>=70?2:1);
            var out=new ItemStack(NarcoticsModule.ITEMS.get(b.id),count);
            out.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.literal(b.id));
            if(!p.getInventory().add(out) && !out.isEmpty()){
                var drop=new net.minecraft.world.entity.item.ItemEntity(p.level(),p.getX(),p.getY(),p.getZ(),out);
                drop.setTarget(p.getUUID());p.level().addFreshEntity(drop);
            }
            Panel.show(p,"lab",b.id,"Печати собраны • качество "+quality+"%","Получено "+count+" предмет(а)","");
        }else if(r.failed())Panel.show(p,"lab",b.id,"Резонанс потерян","Основа стабилизировалась впустую","");
        else{
            var next=new Batch(b.level,b.pos,b.id,UUID.randomUUID(),b.until,b.nether,r,b.cap);
            batches.put(p.getUUID(),next);display(p,next);
        }
        return 1;
    }
}

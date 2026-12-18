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
    private record Batch(ServerLevel level,BlockPos pos,String id,UUID key,long until,boolean nether,AlchemySession puzzle,int cap,int errors){}
    private final Map<UUID,Batch> batches=new HashMap<>();
    private RecipeBook book;
    private static final Set<String> MATERIALS=new HashSet<>();
    private static String ingredient(ItemStack stack){
        if(stack.isEmpty()||stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME))return "";
        if(stack.is(Items.POTION)){
            var content=stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
            if(content==null)return "";
            var potion=content.potion().orElse(null);
            if(potion==net.minecraft.world.item.alchemy.Potions.SWIFTNESS)return "potion_speed";
            if(potion==net.minecraft.world.item.alchemy.Potions.WEAKNESS)return "potion_weakness";
            return "";
        }
        var key=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key.getNamespace().equals("minecraft") && MATERIALS.contains(key.getPath())?key.getPath():"";
    }
    private record View(long revision,List<String> items){}
    private final Map<UUID,View> menus=new HashMap<>();
    static String hint(String id){
        var lab=NarcoticsModule.laboratory();
        if(lab==null || lab.book==null)return "Архив закрыт";
        var r=lab.book.snapshot().recipes().get(id);
        if(r==null||!r.enabled())return "Чернила выцвели";
        var k=r.ingredients().getFirst();
        return "В записи "+r.ingredients().size()+" компонентов. Видна строка «"+k+"».";
    }
    void register(){
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server->{
            MATERIALS.clear();
            var file=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("copimine/alchemy.json");
            var outputs=new HashSet<>(NarcoticsModule.ITEMS.keySet());outputs.remove("zhuzevo");
            for(var item:net.minecraft.core.registries.BuiltInRegistries.ITEM){
                var key=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
                if(key.getNamespace().equals("minecraft") && item!=Items.AIR && item.getDefaultMaxStackSize()>1
                    && !key.getPath().endsWith("bundle") && !key.getPath().contains("shulker_box"))MATERIALS.add(key.getPath());
            }
            MATERIALS.addAll(List.of("potion_speed","potion_weakness"));
            try{book=new RecipeBook(file,outputs,MATERIALS);System.out.println("COPIMINE_FORMULAS "+outputs.size());}
            catch(Exception bad){System.err.println("Invalid alchemy catalog, laboratory disabled");return;}
            String key=System.getenv("COPIMINE_ALCHEMY_TOKEN");
            if(key==null || key.length()<32)return;
            try{
                book.start(Integer.parseInt(System.getenv().getOrDefault("COPIMINE_ALCHEMY_PORT","25842")),key,
                    catalog->server.execute(()->{
                        menus.clear();
                        for(var p:server.getPlayerList().getPlayers())catalog(p,"recipesChanged");
                    }));
                System.out.println("COPIMINE_ALCHEMY_READY revision="+book.snapshot().revision());
            }catch(Exception e){System.err.println("Alchemy API unavailable: "+e.getClass().getSimpleName());}
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server->{
            batches.clear();menus.clear();
            if(book!=null){book.close();book=null;}
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%20==0)batches.entrySet().removeIf(entry->{
                var b=entry.getValue();
                var p=server.getPlayerList().getPlayer(entry.getKey());
                if(p==null||!p.isAlive()||p.isSpectator()||p.level()!=b.level
                        ||!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return true;
                if(b.until>=b.level.getGameTime())return false;
                p.sendSystemMessage(Component.literal("Время варки истекло"));
                return true;
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{batches.remove(handler.player.getUUID());menus.remove(handler.player.getUUID());});
        UseBlockCallback.EVENT.register((player,level,hand,hit)->{
            if(level.isClientSide())return InteractionResult.PASS;
            if(!(player instanceof ServerPlayer p))return InteractionResult.PASS;
            if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return InteractionResult.PASS;
            var pos=hit.getBlockPos();
            var state=level.getBlockState(pos);
            if(!isCauldron(state))return InteractionResult.PASS;
            if(hand!=net.minecraft.world.InteractionHand.MAIN_HAND || (!p.getItemInHand(hand).isEmpty() && !p.getItemInHand(hand).is(Items.AMETHYST_SHARD)))return InteractionResult.PASS;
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
        }).then(literal("start").then(argument("id",net.minecraft.commands.arguments.StringArgument.string()).then(argument("revision",net.minecraft.commands.arguments.LongArgument.longArg(1)).executes(c->start(c.getSource().getPlayerOrException(),net.minecraft.commands.arguments.StringArgument.getString(c,"id"),net.minecraft.commands.arguments.LongArgument.getLong(c,"revision"))))))
          .then(literal("step").then(argument("key",net.minecraft.commands.arguments.StringArgument.word()).then(argument("keypad",net.minecraft.commands.arguments.IntegerArgument.integer(0,3))
          .executes(c->step(c.getSource().getPlayerOrException(),net.minecraft.commands.arguments.StringArgument.getString(c,"key"),net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"keypad"))))))));
    }
    private boolean valid(ServerPlayer p,Batch b){
        return p.isAlive() && !p.isSpectator() && me.copimine.fabric.auth.AuthModule.isAuthenticated(p)
            && p.level()==b.level && b.level.getGameTime()<=b.until
            && p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(b.pos))<=25
            && isCauldron(b.level.getBlockState(b.pos))
            && hasHeat(b.level,b.pos)
            && b.nether==isNetherMode(b.level,b.pos);
    }
    private static boolean isCauldron(BlockState state){
        return state.is(Blocks.WATER_CAULDRON) && state.getValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL)==3;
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
    void openRecipes(ServerPlayer p){
        if(book==null){p.sendSystemMessage(Component.literal("Каталог лаборатории недоступен"));return;}
        var batch=batches.get(p.getUUID());
        if(batch!=null && valid(p,batch)){display(p,batch);return;}
        catalog(p,"recipes");
    }
    private void catalog(ServerPlayer p,String page){
        if(book==null)return;
        var c=book.snapshot();
        var items=new ArrayList<String>(36);
        for(int i=0;i<36;i++)items.add(ingredient(p.getInventory().getItem(i)));
        menus.put(p.getUUID(),new View(c.revision(),items));
        Panel.show(p,page,Long.toString(c.revision()));
    }
    private int start(ServerPlayer p,String selection,long revision){
        if(book==null)return 0;
        var c=book.snapshot();
        if(p.isSpectator()||!p.isAlive()||!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return 0;
        var old=batches.get(p.getUUID());
        if(old!=null && valid(p,old)){display(p,old);return 0;}
        if(old!=null)batches.remove(p.getUUID());
        var view=menus.remove(p.getUUID());
        if(view==null||c.revision()!=revision||view.revision!=revision){openRecipes(p);return 0;}
        if(!(p.pick(5,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
            || !isCauldron(p.level().getBlockState(hit.getBlockPos())) || !hasHeat(p.level(),hit.getBlockPos())){
            p.sendSystemMessage(Component.literal("Нужен полный котёл воды над огнём. Смотрите на котёл."));return 0;
        }
        if(!selection.matches("[0-9]{1,2}(_[0-9]{1,2}){2,5}"))return 0;
        var parts=new TreeMap<String,ItemStack>();
        for(var slot:selection.split("_")){
            int n=Integer.parseInt(slot);
            if(n>=36)return 0;
            var stack=p.getInventory().getItem(n);
            var key=ingredient(stack);
            if(!key.equals(view.items.get(n))){openRecipes(p);return 0;}
            if(key.isEmpty()||parts.putIfAbsent(key,stack)!=null){
                p.sendSystemMessage(Component.literal("Нужны разные обычные материалы или базовые зелья."));return 0;
            }
        }
        var pos=hit.getBlockPos();
        boolean nether=isNetherMode(p.level(),pos);
        var mix=RecipeBook.match(c,parts.keySet(),nether);
        var recipe=c.recipes().get(mix.id());
        if(batches.values().stream().anyMatch(b->b.level==p.level() && b.pos.equals(pos)&&b.until>=p.level().getGameTime())){
            p.sendSystemMessage(Component.literal("В этом котле уже идёт варка"));return 0;
        }
        if(mix.wrongHeat()){
            p.sendSystemMessage(Component.literal(recipe.nether()
                ?"В котле гаснет искра. Нужен огонь душ в Незере."
                :"Эта смесь требует обычного котла, без огня душ в Незере."));
            return 0;
        }
        if(!p.getAbilities().instabuild){
            int bottles=0;
            for(var stack:parts.values()){
                if(stack.is(Items.POTION))bottles++;
                stack.shrink(1);
            }
            if(bottles>0){var glass=new ItemStack(Items.GLASS_BOTTLE,bottles);
                p.getInventory().add(glass);
                if(!glass.isEmpty()){
                    var drop=new net.minecraft.world.entity.item.ItemEntity(p.level(),p.getX(),p.getY(),p.getZ(),glass);
                    drop.setTarget(p.getUUID());p.level().addFreshEntity(drop);
                }}
        }
        int seconds=recipe==null?60:recipe.seconds();
        var b=new Batch(p.level(),pos,mix.id(),UUID.randomUUID(),p.level().getGameTime()+seconds*20L,nether,
            AlchemySession.begin(p.getRandom().nextInt(997)),recipe==null?1:recipe.yieldLimit(),mix.errors());
        batches.put(p.getUUID(),b);display(p,b);return 1;
    }
    private void display(ServerPlayer p,Batch b){
        var r=b.puzzle;
        Panel.show(p,"labPlay",""+r.stage(),""+r.dial(),""+r.target(),""+r.energy(),""+r.stability(),
            ""+r.quality(),""+r.focus(),""+Math.max(0,b.until-b.level.getGameTime()),""+r.ideal(),b.key.toString());
    }
    /** Preflight the complete reward before closing the batch. Main inventory only. */
    private static boolean canReceive(ServerPlayer player,ItemStack out){
        var inv=player.getInventory();
        int remaining=out.getCount();
        for(int i=0;i<36;i++){
            var stack=inv.getItem(i);
            if(stack.isEmpty())remaining-=out.getMaxStackSize();
            else if(ItemStack.isSameItemSameComponents(stack,out))remaining-=Math.max(0,stack.getMaxStackSize()-stack.getCount());
            if(remaining<=0)return true;
        }
        return false;
    }
    private int step(ServerPlayer p,String key,int button){
        var b=batches.get(p.getUUID());
        if(b==null || !b.key.toString().equals(key))return 0;
        if(!valid(p,b)){
            batches.remove(p.getUUID());
            Panel.show(p,"lab","Срыв","Связь с котлом потеряна","Проверьте воду, огонь и расстояние.","");
            return 0;
        }
        var r=b.puzzle.act(switch(button){case 0->AlchemySession.Action.RUNE;
            case 1->AlchemySession.Action.PULSE;case 2->AlchemySession.Action.VENT;
            case 3->AlchemySession.Action.STABILIZE;default->throw new IllegalArgumentException();});
        int quality=r.finalQuality();
        int count=Math.min(b.cap,quality>=94?3:quality>=75?2:1);
        if(r.finished()&&!b.id.isEmpty()){
            var out=new ItemStack(NarcoticsModule.ITEMS.get(b.id),count);
            if(!canReceive(p,out)){
                p.sendSystemMessage(Component.literal("Освободите место в инвентаре и повторите последний шаг"));
                return 0;
            }
            p.getInventory().add(out);
        }
        batches.remove(p.getUUID());
        boolean tuned=r.stage()>b.puzzle.stage();
        p.playSound(tuned?SoundEvents.AMETHYST_BLOCK_CHIME:SoundEvents.ANVIL_LAND,1,tuned?1.4f:.7f);
        if((r.finished()||r.failed())&&!p.getAbilities().instabuild)
            b.level.setBlock(b.pos,Blocks.CAULDRON.defaultBlockState(),3);
        if(r.finished()){
            if(b.id.isEmpty()){
                Panel.show(p,"lab","Осадок","Смесь не связалась",switch(b.errors){
                    case 0->"Все компоненты подходят, но чего-то не хватает.";
                    case 1->"Один компонент лишний или неверный.";default->"Два компонента не подходят.";},"");
                return 1;
            }
            Panel.show(p,"lab",NarcoticsModule.nameOf(b.id),"Печати собраны • качество "+quality+"%","Получено "+count+" предмет(а)","");
        }else if(r.failed())Panel.show(p,"lab","Срыв","Резонанс потерян","Основа стабилизировалась впустую","");
        else{
            var next=new Batch(b.level,b.pos,b.id,UUID.randomUUID(),b.until,b.nether,r,b.cap,b.errors);
            batches.put(p.getUUID(),next);display(p,next);
        }
        return 1;
    }
}

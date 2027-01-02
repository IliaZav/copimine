package me.copimine.fabric.brew;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.dungeon.DungeonModule;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.narcotics.BrewRecipeBridge;
import me.copimine.fabric.narcotics.BrewCatalogLookup;
import me.copimine.fabric.packmixin.EscrowStoreAccess;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import me.copimine.fabric.brew.SimpleBrewState.Group;
import static me.copimine.fabric.brew.SimpleBrewState.*;

/** Direct, survival-only virtual inventory for real adjacent vanilla cauldrons. */
public final class SimpleBrewModule {
    static Store store;
    static BrewLabModule lab;
    static final Map<UUID,Long> lastStir=new HashMap<>();
    static final Map<UUID,Preview> previews=new HashMap<>();
    static final Map<UUID,Long> notice=new HashMap<>();
    static final Set<UUID> rolledBack=new HashSet<>();
    record Preview(Display.ItemDisplay actor,long born){}
    private SimpleBrewModule(){}
    public static boolean paused(){return true;}
    public static void factoryPaused(ServerPlayer p){if(p!=null)hint(p,"Старые заводы на паузе. Новая варка: нагрейте котёл, активируйте железным слитком. /cmbrew help");}
    static final String GUIDE="Поставьте котёл над активным источником тепла и налейте воду. ПКМ железным слитком — сделать варочный котёл. Второй ПКМ слитком по общей стенке — объединить с соседним нагретым котлом. Ингредиенты — ПКМ или Q на котёл. Помешайте палкой в начале и дважды по подсказке; своевременное перемешивание и стабильный нагрев повышают чистоту. Готовое выпрыгнет; подойдите к котлу или нажмите пустой рукой. Shift+ПКМ пустой рукой — возврат или разъединение. Shift+палка по голему рядом — помощник. Рецепты: /cmbrew recipes.";
    public static void guide(ServerPlayer p){if(p!=null&&AuthModule.isAuthenticated(p))p.sendSystemMessage(Component.literal(GUIDE));}
    public static int adminCount(){return ready()?store.groups.size():0;}
    public static void adminKit(ServerPlayer p){
        if(p==null)return;
        for(var item:List.of(new ItemStack(Items.CAULDRON,4),new ItemStack(Items.CAMPFIRE,4),new ItemStack(Items.WATER_BUCKET),new ItemStack(Items.IRON_INGOT,8),new ItemStack(Items.STICK,2))){
            if(!p.getInventory().add(item)&&!item.isEmpty())p.drop(item,false,net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }
    public static me.copimine.fabric.admin.AdminHubServer.Result blockedLegacyAdmin(){return new me.copimine.fabric.admin.AdminHubServer.Result(false,"Старые действия завода временно отключены. Используйте /cmbrew help.");}
    static void recipes(ServerPlayer p){
       if(!AuthModule.isAuthenticated(p))return;
       for(boolean soul:new boolean[]{false,true})for(var keys:BrewCatalogLookup.enabledRecipes(soul)){
           var match=BrewRecipeBridge.match(keys,soul);if(!match.known()||match.errors()!=0||match.wrongHeat()||BrewPalette.isRuinedId(match.id()))continue;
           var names=new ArrayList<String>();for(String key:keys){
              try{var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(key));names.add(item==Items.AIR?"Игровой ингредиент "+key:new ItemStack(item).getHoverName().getString());}catch(RuntimeException x){names.add("Игровой ингредиент "+key);}
           }
           p.sendSystemMessage(Component.literal(BrewPalette.displayName(match.id())+" • "+(soul?"огонь душ":"обычный нагрев")+" • "+String.join(", ",names)));
       }
    }
    static void start(BrewLabModule existing){
        lab=existing;BrewAir.register();BrewSoot.register();
        ServerLifecycleEvents.SERVER_STARTED.register(s->{
            store=new Store(s);try{store.load();}catch(Exception e){store.invalid=true;System.getLogger("CopiMine/SimpleBrew").log(System.Logger.Level.ERROR,"Simple brewing paused: invalid ledger",e);}
            previews.clear();lastStir.clear();notice.clear();rolledBack.clear();System.out.println("COPIMINE_SIMPLE_BREW_READY groups="+store.groups.size()+" frozenCells="+store.legacy.size());
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{if(ready()){for(var v:previews.values())v.actor.discard();store.write(store.groups,store.pending);}previews.clear();});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{store=null;previews.clear();lastStir.clear();notice.clear();rolledBack.clear();});
        ServerLifecycleEvents.AFTER_SAVE.register((s,flush,force)->{if(ready())store.write(store.groups,store.pending);});
        ServerTickEvents.END_SERVER_TICK.register(SimpleBrewModule::tick);
        UseBlockCallback.EVENT.register(SimpleBrewModule::use);
        UseEntityCallback.EVENT.register(SimpleBrewModule::useGolem);
        PlayerBlockBreakEvents.BEFORE.register((w,p,pos,state,be)->{
            if(!(w instanceof ServerLevel l)||!(p instanceof ServerPlayer sp)||!ready())return true;var g=store.at(l,pos);
            if(g==null)return true;
            if(g.occupied()||store.locked(g)||!g.owns(sp.getUUID())){hint(sp,"Котёл занят. Сначала заберите готовое или верните ингредиенты.");return false;}
            return true;
        });
        CommandRegistrationCallback.EVENT.register((d,ctx,selection)->{
            d.register(Commands.literal("cmlab").executes(c->{guide(c.getSource().getPlayerOrException());return 1;}));
            d.register(Commands.literal("cmbrew").executes(c->{c.getSource().sendSuccess(()->Component.literal(GUIDE),false);return 1;})
                .then(Commands.literal("help").executes(c->{c.getSource().sendSuccess(()->Component.literal(GUIDE),false);return 1;}))
                .then(Commands.literal("recipes").executes(c->{recipes(c.getSource().getPlayerOrException());return 1;}))
                .then(Commands.literal("salvage").executes(c->{var p=c.getSource().getPlayerOrException();if(!eligible(p)||!ready())return 0;
                    var candidates=store.groups.values().stream().filter(g->g.owns(p.getUUID())&&g.world.equals(dimension(p.level()))&&g.occupied()&&!store.locked(g)&&g.cells.stream().allMatch(pos->p.level().hasChunkAt(pos)&&!pot(p.level().getBlockState(pos)))&&p.distanceToSqr(Vec3.atCenterOf(g.anchor()))<36).toList();
                    if(candidates.size()!=1){hint(p,"Подойдите к одному разрушенному котлу на расстояние до 6 блоков.");return 0;}var g=candidates.getFirst();return refund(p,g,true)?1:0;
                }))
                .then(Commands.literal("status").requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).executes(c->{c.getSource().sendSuccess(()->Component.literal("Простая варка: "+(ready()?store.groups.size()+" котлов, "+store.pending.size()+" ожидающих транзакций":"недоступна")+". Старые заводы на паузе: данные не изменены."),false);return 1;})));
        });
    }
    static boolean ready(){return store!=null&&!store.invalid;}
    static boolean eligible(ServerPlayer p){return p!=null&&p.isAlive()&&!p.isSpectator()&&!p.isCreative()&&!p.hasDisconnected()&&AuthModule.isAuthenticated(p);}
    static boolean pot(BlockState s){return s.is(Blocks.CAULDRON)||s.is(Blocks.WATER_CAULDRON);}
    public static boolean station(Level w,BlockPos p){return w.hasChunkAt(p)&&pot(w.getBlockState(p));}
    static boolean allowed(ServerPlayer p,ServerLevel w,BlockPos pos,Direction face){
        var r=RiftService.get();return w.hasChunkAt(pos)&&w.mayInteract(p,pos)&&p.mayUseItemAt(pos,face,p.getMainHandItem())&&hardwareAllowed(w,pos);
    }
    static boolean ownsAll(ServerPlayer p,Group g){
        if(!g.owns(p.getUUID())||!g.world.equals(dimension(p.level())))return false;
        for(var pos:g.cells)if(!allowed(p,p.level(),pos,Direction.UP)||store.frozen(p.level(),pos))return false;
        return true;
    }
    static boolean hardwareAllowed(ServerLevel w,BlockPos pos){var r=RiftService.get();return !DungeonModule.protectedBlock(w,pos)&&(r==null||!r.eventBlock(w,pos));}
    static void hint(ServerPlayer p,String text){p.sendOverlayMessage(Component.literal(text));}
    static void occasionally(ServerPlayer p,String text,long now){long old=notice.getOrDefault(p.getUUID(),-100L);if(now-old>=45){notice.put(p.getUUID(),now);hint(p,text);}}
    static boolean readable(Group g,ServerLevel w){for(var p:g.cells)if(!w.hasChunkAt(p)||!w.hasChunkAt(p.below()))return false;return true;}
    static boolean intact(Group g,ServerLevel w){return readable(g,w)&&g.cells.stream().allMatch(p->pot(w.getBlockState(p))&&!store.frozen(w,p)&&!store.frozen(w,p.below())&&hardwareAllowed(w,p)&&hardwareAllowed(w,p.below()));}
    static int water(ServerLevel w,Group g){return g.cells.stream().mapToInt(p->pot(w.getBlockState(p))?BrewGraph.waterLevel(w.getBlockState(p)):0).sum();}
    static boolean activeHeat(BlockState h){
        if(h.is(Blocks.FIRE)||h.is(Blocks.SOUL_FIRE)||h.is(Blocks.MAGMA_BLOCK)||h.is(Blocks.LAVA))return true;
        return (h.is(Blocks.CAMPFIRE)||h.is(Blocks.SOUL_CAMPFIRE)||BrewGraph.isFurnaceBlock(h))&&h.hasProperty(BlockStateProperties.LIT)&&h.getValue(BlockStateProperties.LIT);
    }
    record Heat(int sources,boolean soul,boolean mixed,byte kind){}
    static Heat heat(ServerLevel w,Group g){
        int n=0,souls=0;byte kind=0;
        for(var p:g.cells)if(w.hasChunkAt(p.below())){var h=w.getBlockState(p.below());if(activeHeat(h)){n++;if(BrewGraph.isSoulHeat(h))souls++;if(kind==0)kind=BrewPalette.heatSourceKind(h);}}
        return new Heat(n,souls>0,souls>0&&souls<n,kind);
    }
    static boolean validIngredient(ItemStack stack){
        if(stack.isEmpty()||!BrewLabModule.recipeInput(stack))return false;
        String key=BrewRecipeBridge.ingredientKey(stack);if(key.isEmpty())return false;
        return BrewCatalogLookup.enabledRecipes(false).stream().anyMatch(x->x.contains(key))||BrewCatalogLookup.enabledRecipes(true).stream().anyMatch(x->x.contains(key));
    }
    static InteractionResult use(Player who,Level level,InteractionHand hand,BlockHitResult hit){
        if(level.isClientSide()||!(who instanceof ServerPlayer p)||!(level instanceof ServerLevel w)||hand!=InteractionHand.MAIN_HAND||!p.isAlive()||p.isSpectator()||!AuthModule.isAuthenticated(p))return InteractionResult.PASS;
        if(BrewAir.clean(p,w,hit,hand))return InteractionResult.SUCCESS;
        BlockPos at=hit.getBlockPos();if(!station(w,at))return InteractionResult.PASS;
        Group g=ready()?store.at(w,at):null;ItemStack held=p.getMainHandItem();
        boolean iron=held.is(Items.IRON_INGOT)&&held.getComponentsPatch().isEmpty(),stick=held.is(Items.STICK)&&held.getComponentsPatch().isEmpty(),ingredient=validIngredient(held);
        boolean wanted=iron||g!=null;
        if(!wanted)return InteractionResult.PASS;
        if(!eligible(p)||!ready()||!allowed(p,w,at,hit.getDirection())||!p.isWithinBlockInteractionRange(at,.5)){hint(p,"Варка доступна в выживании и только на разрешённых местах.");return InteractionResult.FAIL;}
        if(store.frozen(w,at)||store.frozen(w,at.below())){hint(p,"Старый завод на паузе. Его данные сохранены.");return InteractionResult.FAIL;}
        if(store.reserved(dimension(w),at)||store.pending.containsKey(p.getUUID())){hint(p,"Ожидание сохранения предыдущего действия.");return InteractionResult.FAIL;}
        if(g!=null&&!ownsAll(p,g)){hint(p,"Это котёл другого игрока.");return InteractionResult.FAIL;}
        if(g!=null&&g.phase!=READY&&held.is(Items.WATER_BUCKET))return InteractionResult.PASS;
        if(iron)return (g==null?activate(p,w,at):join(p,w,at,hit.getDirection()))?InteractionResult.SUCCESS:InteractionResult.FAIL;
        if(stick)return stir(p,w,at,g)?InteractionResult.SUCCESS:InteractionResult.FAIL;
        if(ingredient)return add(p,w,at,g,held)?InteractionResult.SUCCESS:InteractionResult.FAIL;
        if(g!=null&&p.isShiftKeyDown()&&held.isEmpty()){
            if(g.occupied())return refund(p,g,false)?InteractionResult.SUCCESS:InteractionResult.FAIL;
            return split(p,g,at)?InteractionResult.SUCCESS:InteractionResult.FAIL;
        }
        if(g!=null&&g.phase==READY&&held.isEmpty())return claim(p,g)?InteractionResult.SUCCESS:InteractionResult.FAIL;
        if(g!=null&&g.occupied()){hint(p,g.phase==COOKING?"Варка идёт. Помешайте палкой.":"Котёл занят. Shift+ПКМ пустой рукой — вернуть ингредиенты.");return InteractionResult.FAIL;}
        return InteractionResult.PASS;
    }
    // A native Q/drop action aimed at a pot uses the same durable debit, not an extra spawned input.
    public static boolean throwFromHand(ServerPlayer p,boolean all){
        if(!eligible(p)||!ready()||!validIngredient(p.getMainHandItem()))return false;
        var hit=p.pick(p.blockInteractionRange(),1f,false);if(!(hit instanceof BlockHitResult b)||b.getType()!=HitResult.Type.BLOCK||!station(p.level(),b.getBlockPos()))return false;
        if(store.at(p.level(),b.getBlockPos())==null)return false;var result=use(p,p.level(),InteractionHand.MAIN_HAND,b);return result!=InteractionResult.PASS;
    }
    static Group existingOrFresh(ServerLevel w,BlockPos p,ServerPlayer owner){var g=store.at(w,p);return g==null?fresh(w,owner.getUUID(),p):g;}
    static boolean activate(ServerPlayer p,ServerLevel w,BlockPos at){
        if(store.at(w,at)!=null||store.frozen(w,at.below())||!hardwareAllowed(w,at.below())||!w.hasChunkAt(at.below())||!activeHeat(w.getBlockState(at.below()))){hint(p,"Поставьте работающий источник тепла прямо под котлом.");return false;}
        Group g=fresh(w,p.getUUID(),at);if(!intact(g,w)||!ownsAll(p,g)||!debit(p,List.of(),List.of(g),Items.IRON_INGOT))return false;
        broadcast(g,w,true,false);w.sendParticles(ParticleTypes.END_ROD,at.getX()+.5,at.getY()+.8,at.getZ()+.5,10,.22,.07,.22,.01);
        hint(p,"Варочный котёл готов. Налейте воду, добавьте ингредиенты. Слиток на общей стенке — объединить.");return true;
    }
    static boolean join(ServerPlayer p,ServerLevel w,BlockPos at,Direction face){
        Group a=store.at(w,at);if(a==null)return false;
        if(!a.idle()){hint(p,"Соединять можно только пустые от ингредиентов котлы.");return false;}
        var options=new ArrayList<BlockPos>();for(var d:DIRECTIONS){var q=at.relative(d);if(!station(w,q)||a.cells.contains(q)||store.frozen(w,q)||store.frozen(w,q.below())||!hardwareAllowed(w,q.below()))continue;options.add(q);}
        BlockPos other=null;
        if(face.getAxis().isHorizontal()&&options.contains(at.relative(face)))other=at.relative(face);
        else if(options.size()==1)other=options.getFirst();
        if(other==null){hint(p,"Нажмите слитком на общую боковую стенку двух соседних котлов.");return false;}
        if(!allowed(p,w,other,face.getOpposite())||!p.isWithinBlockInteractionRange(other,1)){hint(p,"Соседний котёл недоступен.");return false;}
        Group b=existingOrFresh(w,other,p);
        if(store.at(w,other)==null&&!activeHeat(w.getBlockState(other.below()))){hint(p,"Соседнему котлу нужен работающий нагрев.");return false;}
        if(!b.idle()||!ownsAll(p,a)||!ownsAll(p,b)){hint(p,"Нельзя соединить чужой или занятый котёл.");return false;}
        if(a.id.equals(b.id))return false;
        if(a.golem!=null&&b.golem!=null){hint(p,"Сначала отвяжите одного из двух големов.");return false;}
        var cells=new ArrayList<BlockPos>();cells.addAll(a.cells);cells.addAll(b.cells);var combined=sorted(cells);
        if(!validShape(combined)){hint(p,"Один котёл — до 25 соединённых ячеек на одном уровне.");return false;}
        var result=a.copy();result.cells=combined;if(result.golem==null)result.golem=b.golem;
        var before=new ArrayList<UUID>();if(store.groups.containsKey(a.id))before.add(a.id);if(store.groups.containsKey(b.id))before.add(b.id);
        if(!debit(p,before,List.of(result),Items.IRON_INGOT)){hint(p,"Слиток не списан или операция ожидает сохранения.");return false;}
        removeFrame(a,w);removeFrame(b,w);broadcast(result,w,heat(w,result).sources>0,false);
        hint(p,"Общий котёл: "+combined.size()+" ячеек. Потрачен 1 железный слиток.");return true;
    }
    static boolean split(ServerPlayer p,Group g,BlockPos cell){
        if(!g.idle()||!ownsAll(p,g)||store.locked(g))return false;
        var left=new ArrayList<>(g.cells);left.remove(cell);var next=new ArrayList<Group>();
        boolean first=true;for(var c:components(left)){var a=g.copy();a.id=first?g.id:UUID.randomUUID();a.cells=c;if(!first)a.golem=null;first=false;next.add(a);}
        if(!store.replace(List.of(g.id),next))return false;
        removeFrame(g,p.level());for(var a:next)broadcast(a,p.level(),heat(p.level(),a).sources>0,false);
        hint(p,"Котёл разъединён. Блоки и вода остались на месте.");return true;
    }
    static boolean add(ServerPlayer p,ServerLevel w,BlockPos at,Group old,ItemStack held){
        if(!validIngredient(held))return false;
        if(old==null){hint(p,"Активируйте котёл железным слитком.");return false;}Group g=old.copy();
        if(g.phase!=INPUT){hint(p,"Варка уже началась.");return false;}
        if(!intact(g,w)||!ownsAll(p,g)||store.locked(g)){hint(p,"Котёл недоступен.");return false;}
        if(water(w,g)==0){hint(p,"Налейте воду в котёл.");return false;}
        if(heat(w,g).sources==0){hint(p,"Нужен работающий источник тепла прямо под котлом.");return false;}
        String key=BrewRecipeBridge.ingredientKey(held);
        var counts=count(g.inputs);int max=Math.min(6,g.cells.size());
        if(counts.getOrDefault(key,0)>=max||!counts.containsKey(key)&&counts.size()>=6||g.inputs.size()>=MAX_INGREDIENTS){hint(p,"В котле уже достаточно этого ингредиента.");return false;}
        var in=new ArrayList<>(g.inputs);in.add(held.copyWithCount(1));g.inputs=List.copyOf(in);
        g.tint=BrewPalette.blendTint(g.tint,BrewPalette.ingredientTint(held),.4f);
        if(!debit(p,List.of(old.id),List.of(g),held.getItem()))return false;
        w.sendParticles(ParticleTypes.SPLASH,at.getX()+.5,at.getY()+.8,at.getZ()+.5,7,.2,.08,.2,.04);
        hint(p,"Ингредиенты: "+g.inputs.size()+" • помешайте палкой, когда всё добавлено.");
        broadcast(g,w,true,false);return true;
    }
    static Map<String,Integer> count(List<ItemStack> in){var m=new LinkedHashMap<String,Integer>();for(var s:in)m.merge(BrewRecipeBridge.ingredientKey(s),1,Integer::sum);return m;}
    static boolean stir(ServerPlayer p,ServerLevel w,BlockPos at,Group g){
        if(g==null||g.inputs.isEmpty()&&g.phase!=READY){hint(p,"Налейте воду, подогрейте котёл и добавьте ингредиенты.");return false;}
        if(g.phase==READY)return claim(p,g);
        if(!intact(g,w)||!ownsAll(p,g)||store.locked(g))return false;
        long now=w.getGameTime();if(now-lastStir.getOrDefault(g.id,-100L)<12)return true;
        Heat heat=heat(w,g);if(heat.sources==0||heat.mixed||water(w,g)==0){hint(p,"Сначала восстановите воду и одинаково работающий нагрев.");return false;}
        var a=g.copy();
        if(a.phase==INPUT){
            var counts=count(a.inputs);
            if(counts.size()<3||counts.values().stream().distinct().count()!=1){hint(p,"Нужен полный набор: одинаковое число единиц каждого ингредиента.");return false;}
            var match=BrewRecipeBridge.match(List.copyOf(counts.keySet()),heat.soul);
            if(!match.known()||match.errors()!=0||match.wrongHeat()||BrewPalette.isRuinedId(match.id())){hint(p,match.wrongHeat()?"Этот рецепт требует другого нагрева.":"Неверный или неполный рецепт. Ингредиенты можно вернуть.");return false;}
            int lots=counts.values().iterator().next();
            if(lots>match.yieldLimit()||lots>a.cells.size()||water(w,a)<lots){hint(p,"Этот рецепт вмещает "+Math.min(match.yieldLimit(),a.cells.size())+" порций; для каждой нужна вода.");return false;}
            a.phase=COOKING;a.qualityCeiling=100;a.waitOne=a.waitTwo=a.unstableTicks=0;a.recipe=match.id();a.duration=Math.max(400,Math.min(3600,match.seconds()*20));a.elapsed=0;a.soul=heat.soul;a.credit=lots;a.mask=1;a.stamp=Math.max(1,System.currentTimeMillis());
        }else{
            if(heat.soul!=a.soul){hint(p,"Верните исходный вид нагрева.");return false;}
            a.mask|=a.elapsed>=a.duration*2/3?4:a.elapsed>=a.duration/3?2:1;
        }
        a.stir++;lastStir.put(a.id,now);
        if(!store.replace(List.of(g.id),List.of(a)))return false;
        w.sendParticles(ParticleTypes.BUBBLE_POP,at.getX()+.5,at.getY()+.8,at.getZ()+.5,15,.3,.1,.3,.04);
        broadcast(a,w,true,false);hint(p,"Смесь перемешана. "+(a.phase==COOKING?"Варка "+Math.round(a.elapsed*100f/a.duration)+"% · чистота "+a.quality()+"%.":""));return true;
    }
    static boolean refund(ServerPlayer p,Group g,boolean salvage){
        if(!g.owns(p.getUUID())||store.locked(g))return false;
        if(g.phase==READY)return claim(p,g);
        if(!salvage&&!ownsAll(p,g))return false;
        if(g.inputs.isEmpty())return false;
        var next=g.copy();next.reset();
        if(!credit(p,List.of(g.id),salvage?List.of():List.of(next),g.inputs)){hint(p,"Освободите место в инвентаре. Ингредиенты сохранены.");return false;}
        if(salvage)removeFrame(g,p.level());else broadcast(next,p.level(),heat(p.level(),next).sources>0,false);
        hint(p,"Ингредиенты возвращены. Вода и блоки не списаны.");return true;
    }
    static boolean claim(ServerPlayer p,Group g){
        if(!eligible(p)||!ready()||!g.owns(p.getUUID())||!g.world.equals(dimension(p.level()))||g.phase!=READY||store.locked(g)||!ownsAll(p,g))return false;
        if(g.cells.stream().noneMatch(q->p.distanceToSqr(Vec3.atCenterOf(q))<=36))return false;
        applyDrain(g,p.level());var a=g.copy();a.reset();
        if(!credit(p,List.of(g.id),List.of(a),g.outputs)){occasionally(p,"Освободите место: готовый продукт сохранён в котле.",p.level().getGameTime());return false;}
        discardPreview(g.id);broadcast(a,p.level(),heat(p.level(),a).sources>0,false);hint(p,"Готово: "+BrewPalette.displayName(g.recipe)+" ×"+g.credit+" · чистота "+g.quality()+"%");return true;
    }
    static AttachmentTarget data(ServerPlayer p){return (AttachmentTarget)p;}
    static java.nio.file.Path playerFile(ServerPlayer p){return p.level().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR).resolve(p.getStringUUID()+".dat");}
    record Receipt(boolean readable,String token){}
    static Receipt primary(ServerPlayer p){
        try{
            var path=playerFile(p);if(!java.nio.file.Files.isRegularFile(path,java.nio.file.LinkOption.NOFOLLOW_LINKS))return new Receipt(false,null);
            var n=net.minecraft.nbt.NbtIo.readCompressed(path,net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            return new Receipt(true,n.getCompound("fabric:attachments").flatMap(t->t.getString(SimpleBrewFrame.RECEIPT_ID)).orElse(null));
        }catch(java.io.IOException|RuntimeException e){return new Receipt(false,null);}
    }
    // Same native player codec; atomic primary rename, before any inventory packet. Never use .dat_old as a receipt.
    static boolean flush(ServerPlayer p,String receipt){
        var path=playerFile(p);java.nio.file.Path temp=null;boolean moved=false;
        try{
            var reporter=new net.minecraft.util.ProblemReporter.Collector(p.problemPath());
            var out=net.minecraft.world.level.storage.TagValueOutput.createWithContext(reporter,p.registryAccess());
            p.saveWithoutId(out);var tag=out.buildResult();
            if(reporter.hasErrors()||!Objects.equals(receipt,tag.getCompound("fabric:attachments").flatMap(t->t.getString(SimpleBrewFrame.RECEIPT_ID)).orElse(null)))return false;
            java.nio.file.Files.createDirectories(path.getParent());
            temp=java.nio.file.Files.createTempFile(path.getParent(),"simple-brew-player-",".tmp");
            net.minecraft.nbt.NbtIo.writeCompressed(tag,temp);
            try(var ch=java.nio.channels.FileChannel.open(temp,java.nio.file.StandardOpenOption.WRITE)){ch.force(true);}
            java.nio.file.Files.move(temp,path,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);moved=true;
            Store.forceDirectory(path.getParent());
            return true;
        }catch(java.io.IOException|RuntimeException e){
            var observed=primary(p);
            if(moved||receipt!=null&&observed.readable&&Objects.equals(receipt,observed.token))return true;
            return false;
        }finally{if(temp!=null)try{java.nio.file.Files.deleteIfExists(temp);}catch(java.io.IOException ignored){}}
    }
    static List<ItemStack> snapshot(Player p){return p.getInventory().getNonEquipmentItems().stream().map(ItemStack::copy).toList();}
    static void restore(Player p,List<ItemStack> items){for(int i=0;i<items.size();i++)p.getInventory().setItem(i,items.get(i).copy());}
    static void receipt(ServerPlayer p,String token){if(token==null)data(p).removeAttached(SimpleBrewFrame.RECEIPT);else data(p).setAttached(SimpleBrewFrame.RECEIPT,token);}
    static boolean initialSave(ServerPlayer p){var old=primary(p);return old.readable||flush(p,data(p).getAttached(SimpleBrewFrame.RECEIPT));}
    static boolean debit(ServerPlayer p,List<UUID> before,List<Group> after,Item expected){
        if(!eligible(p)||!ready()||p.getMainHandItem().isEmpty()||!p.getMainHandItem().is(expected)||!initialSave(p))return false;
        var tx=new Tx(UUID.randomUUID(),p.getUUID(),before,after);
        var original=snapshot(p);String token=data(p).getAttached(SimpleBrewFrame.RECEIPT);
        if(!store.prepare(tx))return false;
        p.getMainHandItem().shrink(1);return finishPayment(p,tx,original,token);
    }
    static List<ItemStack> pack(Player p,List<ItemStack> incoming){
        var slots=new ArrayList<ItemStack>();for(var x:p.getInventory().getNonEquipmentItems())slots.add(x.copy());
        for(var x:incoming){var a=x.copy();for(var s:slots)if(!a.isEmpty()&&!s.isEmpty()&&ItemStack.isSameItemSameComponents(a,s)){int n=Math.min(a.getCount(),s.getMaxStackSize()-s.getCount());if(n>0){s.grow(n);a.shrink(n);}}
            for(int i=0;i<slots.size()&&!a.isEmpty();i++)if(slots.get(i).isEmpty()){int n=Math.min(a.getCount(),a.getMaxStackSize());slots.set(i,a.copyWithCount(n));a.shrink(n);}
            if(!a.isEmpty())return null;
        }return slots;
    }
    static boolean credit(ServerPlayer p,List<UUID> before,List<Group> after,List<ItemStack> items){
        if(!eligible(p)||!ready()||items.isEmpty()||!initialSave(p))return false;
        var slots=pack(p,items);if(slots==null)return false;
        var original=snapshot(p);String token=data(p).getAttached(SimpleBrewFrame.RECEIPT);
        var tx=new Tx(UUID.randomUUID(),p.getUUID(),before,after);if(!store.prepare(tx))return false;
        for(int i=0;i<slots.size();i++)p.getInventory().setItem(i,slots.get(i));return finishPayment(p,tx,original,token);
    }
    static void syncInventory(ServerPlayer p){p.getInventory().setChanged();p.containerMenu.broadcastChanges();p.inventoryMenu.broadcastChanges();}
    static boolean finishPayment(ServerPlayer p,Tx t,List<ItemStack> original,String previous){
        receipt(p,t.id().toString());
        if(flush(p,t.id().toString())){
            // The resulting inventory and receipt are already in the same forced primary player file.
            syncInventory(p);
            if(store.resolve(t,true))return true;
            hint(p,"Сохранение состояния котла отложено; предметы уже сохранены, повторного списания не будет.");return false;
        }
        // No receipt became visible to a client. Undo before returning to the server event loop.
        restore(p,original);receipt(p,previous);syncInventory(p);rolledBack.add(p.getUUID());
        if(flush(p,previous)&&store.resolve(t,false))rolledBack.remove(p.getUUID());
        hint(p,"Сохранение недоступно. Предметы остались в инвентаре; попробуйте позже.");return false;
    }
    static void reconcile(ServerPlayer p){
        var t=store.pending.get(p.getUUID());if(t==null){rolledBack.remove(p.getUUID());return;}
        String token=data(p).getAttached(SimpleBrewFrame.RECEIPT);
        if(t.id().toString().equals(token)){if(flush(p,token)&&store.resolve(t,true))rolledBack.remove(p.getUUID());}
        else{
            // A cold invalid/missing primary remains unresolved, never trust the fallback player file as proof.
            var disk=primary(p);
            if(rolledBack.contains(p.getUUID())){
                if(flush(p,token)&&store.resolve(t,false))rolledBack.remove(p.getUUID());
            }else if(disk.readable&&Objects.equals(disk.token,token)&&store.resolve(t,false))rolledBack.remove(p.getUUID());
        }
    }
    static void complete(Group g,ServerLevel w){
        if(g.phase!=COOKING||g.mask!=7||g.elapsed<g.duration||water(w,g)<g.credit)return;
        var a=g.copy();a.phase=READY;a.elapsed=a.duration;
        var items=new ArrayList<ItemStack>();byte form=BrewGraph.finalForm(g.recipe);
        if(form<=0)form=BrewGraph.OUT_BARREL;
        for(int i=0;i<g.credit;i++){var item=lab.buildProductStack(g.recipe,form,(byte)0,g.quality()/100f,g.stamp);if(item.isEmpty()||BrewRecipeBridge.createProduct(g.recipe,1).isEmpty())return;items.add(item);}
        var ds=new ArrayList<Debit>();int left=g.credit;
        for(var p:g.cells){int from=BrewGraph.waterLevel(w.getBlockState(p));int use=Math.min(left,from);if(use>0){ds.add(new Debit(p,from,from-use));left-=use;}if(left==0)break;}
        if(left!=0)return;
        a.outputs=List.copyOf(items);a.inputs=List.of();a.drain=List.copyOf(ds);a.tint=BrewPalette.tint(a.recipe);
        if(store.replace(List.of(g.id),List.of(a))){applyDrain(a,w);broadcast(a,w,false,false);spit(a,w);w.sendParticles(ParticleTypes.END_ROD,a.anchor().getX()+.5,a.anchor().getY()+1.1,a.anchor().getZ()+.5,18,.3,.2,.3,.035);}
    }
    static void applyDrain(Group g,ServerLevel w){
        if(g.drained)return;
        for(var d:g.drain)if(w.hasChunkAt(d.pos())&&!store.frozen(w,d.pos())&&hardwareAllowed(w,d.pos())&&pot(w.getBlockState(d.pos()))&&BrewGraph.waterLevel(w.getBlockState(d.pos()))==d.initial()){
            var old=w.getBlockState(d.pos());if(d.target()==0)w.setBlockAndUpdate(d.pos(),Blocks.CAULDRON.defaultBlockState());
            else w.setBlockAndUpdate(d.pos(),old.setValue(LayeredCauldronBlock.LEVEL,d.target()));
        }
        g.drained=true;store.write(store.groups,store.pending);
    }
    static void spit(Group g,ServerLevel w){
        Preview v=previews.get(g.id);if(v!=null&&!v.actor.isRemoved())return;
        BlockPos a=g.anchor();var bb=new AABB(a).inflate(4);String tag=previewTag(g);
        var existing=w.getEntitiesOfClass(Display.ItemDisplay.class,bb,x->x.entityTags().contains(tag));
        Display.ItemDisplay actor;
        if(existing.isEmpty()){
            actor=EntityTypes.ITEM_DISPLAY.create(w,EntitySpawnReason.COMMAND);if(actor==null)return;
            actor.addTag(tag);actor.addTag("copimine.simple_brew.preview");actor.setNoGravity(true);
            actor.getSlot(0).set(g.outputs.getFirst().copy());actor.setPos(a.getX()+.5,a.getY()+.9,a.getZ()+.5);if(!w.addFreshEntity(actor))return;
        }else{actor=existing.getFirst();actor.getSlot(0).set(g.outputs.getFirst().copy());for(int i=1;i<existing.size();i++)existing.get(i).discard();}
        previews.put(g.id,new Preview(actor,w.getGameTime()));
    }
    static String previewTag(Group g){return "copimine.simple_brew.preview."+g.id+"."+g.stamp;}
    static void discardPreview(UUID id){var old=previews.remove(id);if(old!=null&&!old.actor.isRemoved())old.actor.discard();}
    static Vec3 previewAt(Group g,long age){
        double t=Math.min(1,age/20.0),h=.9+Math.sin(t*Math.PI)*.9+Math.min(1,t)*.45;
        return new Vec3(g.anchor().getX()+.5,g.anchor().getY()+h+.06*Math.sin(age*.12),g.anchor().getZ()+.5);
    }
    static void advancePreview(Group g,ServerLevel w,long now){
        spit(g,w);var v=previews.get(g.id);if(v==null)return;long age=Math.max(0,now-v.born);
        var pos=previewAt(g,age);v.actor.setPos(pos);v.actor.setYRot((float)(age*5%360));
        var player=w.getServer().getPlayerList().getPlayer(g.owner);
        if(age>=24&&player!=null&&player.level()==w&&player.distanceToSqr(pos)<3.2)claim(player,g);
    }
    static InteractionResult useGolem(Player who,Level level,InteractionHand hand,Entity e,EntityHitResult hit){
        if(!(who instanceof ServerPlayer p)||!(level instanceof ServerLevel w)||!(e instanceof CopperGolem go)||hand!=InteractionHand.MAIN_HAND||!eligible(p)||!ready())return InteractionResult.PASS;
        if(BrewSoot.axe(p.getMainHandItem())&&BrewSoot.band(go)>0)return BrewSoot.scrape(p,go,hand);
        if(!p.isShiftKeyDown()||!p.getMainHandItem().is(Items.STICK))return InteractionResult.PASS;
        if(p.distanceToSqr(go)>25||!w.mayInteract(p,go.blockPosition())||!hardwareAllowed(w,go.blockPosition()))return InteractionResult.FAIL;
        if(BrewContracts.managed(go)||BrewGolemManager.readBoundAnchor(go)!=null){hint(p,"Этот голем закреплён за старым заводом; его назначение сохранено.");return InteractionResult.FAIL;}
        Group prev=store.groups.values().stream().filter(g->go.getUUID().equals(g.golem)).findFirst().orElse(null);
        if(prev!=null){
            if(!prev.owns(p.getUUID())||store.locked(prev)){hint(p,"Голем занят другим игроком.");return InteractionResult.FAIL;}
            var a=prev.copy();a.golem=null;if(store.replace(List.of(prev.id),List.of(a))){go.getNavigation().stop();BrewWork.send(w,go,prev.anchor(),BrewWork.CANCEL,1,prev.tint);hint(p,"Голем освобождён от варки.");return InteractionResult.SUCCESS;}return InteractionResult.FAIL;
        }
        Group g=store.groups.values().stream().filter(x->x.owns(p.getUUID())&&x.golem==null&&x.world.equals(dimension(w))&&!store.locked(x)&&go.distanceToSqr(Vec3.atCenterOf(x.anchor()))<=64&&p.distanceToSqr(Vec3.atCenterOf(x.anchor()))<=64).min(Comparator.comparingDouble(x->go.distanceToSqr(Vec3.atCenterOf(x.anchor())))).orElse(null);
        if(g==null||!ownsAll(p,g)){hint(p,"Поставьте свой простой котёл рядом с големом.");return InteractionResult.FAIL;}
        var a=g.copy();a.golem=go.getUUID();if(!store.replace(List.of(g.id),List.of(a)))return InteractionResult.FAIL;
        hint(p,"Голем будет помогать помешивать смесь.");return InteractionResult.SUCCESS;
    }
    public static boolean workerBusy(CopperGolem go){
        if(!ready()||BrewContracts.managed(go))return false;
        for(var g:store.groups.values())if(go.getUUID().equals(g.golem)&&g.phase==COOKING&&g.world.equals(go.level().dimension().identifier().toString())&&go.distanceToSqr(Vec3.atCenterOf(g.anchor()))<100)return true;
        return false;
    }
    static void worker(Group g,ServerLevel w,long n){
        if(g.golem==null||n%20!=0||!(w.getEntity(g.golem) instanceof CopperGolem go)||!go.isAlive()||go.distanceToSqr(Vec3.atCenterOf(g.anchor()))>100||BrewSoot.fouled(go))return;
        var pos=g.cells.stream().min(Comparator.comparingDouble(x->go.distanceToSqr(Vec3.atCenterOf(x)))).orElse(g.anchor());
        if(go.distanceToSqr(Vec3.atCenterOf(pos))>6.25||!BrewGolemManager.canUseFace(go,pos,3.0)){
            for(var d:DIRECTIONS)for(int dy:new int[]{-1,0}){var q=pos.relative(d).offset(0,dy,0);if(!g.cells.contains(q)&&w.hasChunkAt(q)&&hardwareAllowed(w,q)&&w.getBlockState(q).isAir()&&w.getBlockState(q.above()).isAir()&&w.getBlockState(q.below()).isFaceSturdy(w,q.below(),Direction.UP)){go.getNavigation().moveTo(q.getX()+.5,q.getY(),q.getZ()+.5,1.0);return;}}
            return;
        }
        go.getNavigation().stop();go.getLookControl().setLookAt(pos.getX()+.5,pos.getY()+.8,pos.getZ()+.5);
        int needed=g.elapsed>=g.duration*2/3?4:g.elapsed>=g.duration/3?2:1;
        if((g.mask&needed)==0){g.mask|=needed;g.stir++;BrewWork.send(w,go,pos,BrewWork.STIR,30,g.tint);store.write(store.groups,store.pending);}
        BrewSoot.exhaust(go,.1f);
    }
    static ServerLevel world(String dim){if(store==null)return null;for(var w:store.server.getAllLevels())if(dimension(w).equals(dim))return w;return null;}
    static void broadcast(Group g,ServerLevel w,boolean hot,boolean remove){
        float liquid=remove?0:Math.min(1,water(w,g)/(3f*g.cells.size()));
        float progress=g.duration==0?0:Math.min(1,g.elapsed/(float)g.duration);
        var sprites=new ArrayList<ItemStack>();if(!remove&&g.phase!=READY)for(var item:g.inputs){if(sprites.size()>=8)break;if(sprites.stream().noneMatch(other->ItemStack.isSameItemSameComponents(item,other)))sprites.add(item.copyWithCount(1));}
        var f=new SimpleBrewFrame(g.id,g.world,remove?List.of():g.cells,g.tint,liquid,progress,g.phase,g.stir,hot,remove,sprites);
        for(var p:w.players())if(ServerPlayNetworking.canSend(p,SimpleBrewFrame.ID)&&(remove||g.cells.stream().anyMatch(c->p.distanceToSqr(Vec3.atCenterOf(c))<48*48)))ServerPlayNetworking.send(p,f);
    }
    static void removeFrame(Group g,ServerLevel w){broadcast(g,w,false,true);discardPreview(g.id);}
    static void smoke(Group g,ServerLevel w,long now){
        var a=g.anchor();var s=BrewAir.state(w);
        long cell=BrewAir.cell(a.above());if(s.cells.containsKey(cell)||s.cells.size()<BrewAir.MAX_CELLS)BrewAir.add(s.cells,cell,Math.min(.4,.1+g.cells.size()*.03));
        for(var p:g.cells){w.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,p.getX()+.5,p.getY()+.95,p.getZ()+.5,2,.19,.09,.19,.002);}
        var d=DIRECTIONS[Math.floorMod(now/20+a.getX(),4)];
        for(int i=1;i<=5;i++){var q=a.above().relative(d,i);if(!w.hasChunkAt(q))break;if(w.getBlockState(q).isSolidRender()&&!DungeonModule.protectedBlock(w,q)){BrewAir.mark(s,w,q,d.getOpposite(),3);break;}}
    }
    static void tick(MinecraftServer s){
        if(!ready())return;long n=s.getTickCount();
        if(n%20==0)for(var p:s.getPlayerList().getPlayers())if(eligible(p))reconcile(p);
        for(var g:new ArrayList<>(store.groups.values())){
            if(store.groups.get(g.id)!=g||store.locked(g))continue;
            var w=world(g.world);if(w==null||!readable(g,w))continue;
            if(!intact(g,w)){
                if(g.idle()){
                    var left=g.cells.stream().filter(p->pot(w.getBlockState(p))).toList();if(left.size()!=g.cells.size()){
                        var next=new ArrayList<Group>();boolean first=true;for(var c:components(left)){var a=g.copy();a.id=first?g.id:UUID.randomUUID();a.cells=c;if(!first)a.golem=null;first=false;next.add(a);}
                        if(store.replace(List.of(g.id),next)){removeFrame(g,w);for(var a:next)broadcast(a,w,heat(w,a).sources>0,false);}
                    }
                }else if(n%20==0)removeFrame(g,w); // keep paid escrow untouched until repair or salvage
                continue;
            }
            Heat heat=heat(w,g);boolean hot=heat.sources>0&&!heat.mixed;
            if(g.phase==COOKING&&hot&&heat.soul==g.soul&&water(w,g)>=g.credit){
                worker(g,w,n);
                int ceiling=(g.mask&2)==0?g.duration/3:(g.mask&4)==0?g.duration*2/3:g.duration;
                if(g.elapsed<ceiling)g.elapsed++;else if(g.mask!=7)g.waiting();
                int before=g.tint;g.tint=BrewPalette.blendTint(g.tint,BrewPalette.tint(g.recipe),.035f);
                if(n%20==0){
                    smoke(g,w,n);
                    if(g.elapsed==ceiling&&g.mask!=7){var p=s.getPlayerList().getPlayer(g.owner);if(p!=null&&p.level()==w&&p.distanceToSqr(Vec3.atCenterOf(g.anchor()))<100)occasionally(p,"Помешайте палкой сейчас · чистота "+g.quality()+"%.",n);}
                }
                if(g.elapsed>=g.duration&&g.mask==7){complete(g,w);continue;}
            }
            else if(g.phase==COOKING){
                g.unstable();if(n%20==0){var p=s.getPlayerList().getPlayer(g.owner);if(p!=null&&p.level()==w&&p.distanceToSqr(Vec3.atCenterOf(g.anchor()))<100)occasionally(p,"Возобновите нагрев/воду · чистота "+g.quality()+"%. Рецепт сохранён.",n);}
            }
            if(g.phase==READY){applyDrain(g,w);advancePreview(g,w,w.getGameTime());}
            if(n%20==0)broadcast(g,w,hot,false);
        }
        if(n%20==0){
            BrewAir.step(lab,s);
            // Stale immutable display proxies never yield items and are removed after cold recovery.
            for(var p:s.getPlayerList().getPlayers())for(var a:p.level().getEntitiesOfClass(Display.ItemDisplay.class,p.getBoundingBox().inflate(40),x->x.entityTags().contains("copimine.simple_brew.preview"))){
                boolean live=store.groups.values().stream().anyMatch(g->g.phase==READY&&g.world.equals(dimension(p.level()))&&a.entityTags().contains(previewTag(g)));
                if(!live)a.discard();
            }
        }
        if(n%80==0)store.write(store.groups,store.pending);
    }
}

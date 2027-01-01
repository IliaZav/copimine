package me.copimine.fabric.brew;

import com.google.gson.*;
import java.util.*;
import java.util.function.Predicate;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.server.permissions.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** Admin-only passive diagnostic instrument. No setter for a world block or any machine/inventory field. */
public final class BrewEngineering implements ModInitializer {
    public static final String FLAG="cm_engineer_1",OWNER="cm_engineer_owner";
    public record Status(boolean allowed,boolean open,long tick,String payload) implements CustomPacketPayload {
        public static final Type<Status> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","brew_engineer"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Status> CODEC=StreamCodec.of((buf,s)->{buf.writeBoolean(s.allowed);buf.writeBoolean(s.open);buf.writeVarLong(s.tick);buf.writeUtf(s.payload,32000);},buf->new Status(buf.readBoolean(),buf.readBoolean(),buf.readVarLong(),buf.readUtf(32000)));
        public Type<? extends CustomPacketPayload> type(){return ID;}
    }
    private static final Map<UUID,Long> sent=new HashMap<>(),clicks=new HashMap<>();
    private static final Map<UUID,BlockPos> pinned=new HashMap<>(),ghostOrigins=new HashMap<>();
    private static final Map<UUID,String> dimensions=new HashMap<>();
    @SuppressWarnings({"unchecked","rawtypes"}) static boolean admin(CommandSourceStack src){return ((Predicate)Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).test(src);}
    public static boolean marked(ItemStack s){if(s==null||!s.is(Items.COMPASS))return false;var v=s.get(DataComponents.CUSTOM_DATA);return v!=null&&v.copyTag().getBooleanOr(FLAG,false);}
    public static ItemStack issue(ServerPlayer p,int preset){var a=new ItemStack(Items.COMPASS);var n=new CompoundTag();n.putBoolean(FLAG,true);n.putString(OWNER,p.getUUID().toString());n.putInt("cm_engineer_preset",Math.clamp(preset,0,3));a.set(DataComponents.CUSTOM_DATA,CustomData.of(n));a.set(DataComponents.CUSTOM_NAME,Component.literal("Инженерный визир"));a.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE,true);a.set(DataComponents.LORE,new ItemLore(List.of(Component.literal("ПКМ — паспорт и план · Shift+ПКМ — точка схемы"),Component.literal("Чертёж не ставит и не ломает блоки"))));return a;}
    public static boolean owns(ServerPlayer p,ItemStack s){return marked(s)&&p.getUUID().toString().equals(s.get(DataComponents.CUSTOM_DATA).copyTag().getStringOr(OWNER,""));}
    public static boolean mayUse(ServerPlayer p){return p!=null&&AuthModule.isAuthenticated(p)&&admin(p.createCommandSourceStack())&&owns(p,p.getMainHandItem());}
    static int give(ServerPlayer p,int preset){if(!AuthModule.isAuthenticated(p)||!admin(p.createCommandSourceStack()))return 0;
      var inv=p.getInventory();var item=issue(p,preset);if(!inv.add(item)){p.sendOverlayMessage(Component.literal("Освободи одно место: визир не выдан"));return 0;}p.sendSystemMessage(Component.literal("Инженерный визир: возьми в основную руку, наведи на котёл и нажми ПКМ."));return 1;}
    @Override public void onInitialize(){
        PayloadTypeRegistry.clientboundPlay().register(Status.ID,Status.CODEC);
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(Commands.literal("cmbrew").requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).then(Commands.literal("engineer").requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).executes(c->give(c.getSource().getPlayerOrException(),0)))));
        UseBlockCallback.EVENT.register((p,l,h,hit)->{if(h!=InteractionHand.MAIN_HAND||!marked(p.getItemInHand(h)))return InteractionResult.PASS;
            if(p instanceof ServerPlayer sp)act(sp,hit.getBlockPos(),p.isShiftKeyDown());return InteractionResult.SUCCESS;});
        UseItemCallback.EVENT.register((p,l,h)->{if(h!=InteractionHand.MAIN_HAND||!marked(p.getItemInHand(h)))return InteractionResult.PASS;if(p instanceof ServerPlayer sp)act(sp,null,p.isShiftKeyDown());return InteractionResult.SUCCESS;});
        ServerTickEvents.END_SERVER_TICK.register(s->{long now=s.overworld().getGameTime();if(now%10!=0)return;Set<UUID> online=new HashSet<>();
          for(var p:s.getPlayerList().getPlayers()){var id=p.getUUID();online.add(id);
            if(!mayUse(p)){if(sent.remove(id)!=null)send(p,new Status(false,false,now,""));pinned.remove(id);ghostOrigins.remove(id);dimensions.remove(id);continue;}
            if(!Objects.equals(dimensions.put(id,p.level().dimension().toString()),p.level().dimension().toString())){pinned.remove(id);ghostOrigins.remove(id);}
            if(now-sent.getOrDefault(id,-1000L)>=20)snapshot(p,false);}
          sent.keySet().retainAll(online);pinned.keySet().retainAll(online);ghostOrigins.keySet().retainAll(online);clicks.keySet().retainAll(online);dimensions.keySet().retainAll(online);});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{sent.clear();clicks.clear();pinned.clear();ghostOrigins.clear();dimensions.clear();});
    }
    static void send(ServerPlayer p,Status s){if(ServerPlayNetworking.canSend(p,Status.ID))ServerPlayNetworking.send(p,s);}
    static void act(ServerPlayer p,BlockPos hit,boolean edit){if(!mayUse(p)){send(p,new Status(false,false,p.level().getGameTime(),""));return;}
        long now=p.level().getGameTime();if(now-clicks.getOrDefault(p.getUUID(),-1000L)<3)return;clicks.put(p.getUUID(),now);
        var lab=BrewLabModule.instance();if(!edit&&hit!=null&&lab!=null){
            var s=lab.stillAt(hit);
            if(s!=null&&s.level==p.level()&&s.commissioned)pinned.put(p.getUUID(),s.anchor());
            else {var topo=BrewFactoryInspection.locate(p.level(),hit);
                if(topo!=null)pinned.put(p.getUUID(),topo.anchor());else pinned.remove(p.getUUID());}
        }
        if(edit&&hit!=null&&p.distanceToSqr(Vec3.atCenterOf(hit))<8*8)ghostOrigins.put(p.getUUID(),hit.above());
        snapshot(p,!edit);}
    static void snapshot(ServerPlayer p,boolean menu){
        if(!mayUse(p))return;var level=(ServerLevel)p.level();var lab=BrewLabModule.instance();long now=level.getGameTime();
        var pin=pinned.get(p.getUUID());if(pin!=null&&(p.distanceToSqr(Vec3.atCenterOf(pin))>20*20||!level.hasChunkAt(pin))){pinned.remove(p.getUUID());pin=null;}
        var hit=p.pick(6,1,false);var target=hit instanceof BlockHitResult bh&&hit.getType()==HitResult.Type.BLOCK?bh.getBlockPos():p.blockPosition();
        BrewLabModule.Still s=lab==null?null:lab.stillAt(pin!=null?pin:target);
        if(s!=null&&(s.level!=level||!s.commissioned))s=null;
        var seed=s!=null?s.anchor():pin!=null?pin:target;
        // A deliberately selected dormant vat takes precedence over an unrelated running factory.
        var topo=s!=null?s.topo:level.hasChunkAt(seed)&&BrewGraph.isCauldron(level.getBlockState(seed))?BrewGraph.scan(level,seed):null;
        if(topo==null&&s==null&&lab!=null&&pin==null){
            s=lab.nearestStill(level,target,8);
            if(s!=null&&s.commissioned){seed=s.anchor();topo=s.topo;}else s=null;
        }
        var o=new JsonObject();o.addProperty("dimension",level.dimension().toString());o.addProperty("anchor",seed.asLong());o.addProperty("active",s!=null&&s.commissioned);o.addProperty("tick",now);o.addProperty("preset",p.getMainHandItem().get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("cm_engineer_preset",0));
        var gh=ghostOrigins.get(p.getUUID());if(gh!=null&&p.distanceToSqr(Vec3.atCenterOf(gh))<24*24)o.addProperty("origin",gh.asLong());

        if(topo!=null)describe(o,level,s,topo);else {o.add("nodes",new JsonArray());o.add("edges",new JsonArray());o.addProperty("why","Наведи на котёл или подойди к собранному заводу");}
        var json=o.toString();if(json.length()>32000)return;sent.put(p.getUUID(),now);send(p,new Status(true,menu,now,json));
    }
    static void node(JsonArray arr,Set<BlockPos> known,ServerLevel l,BlockPos p,String role,String issue){if(p==null||arr.size()>=160||!l.hasChunkAt(p)||!known.add(p))return;
        var n=new JsonArray();n.add(p.asLong());n.add(BuiltInRegistries.BLOCK.getKey(l.getBlockState(p).getBlock()).toString());n.add(role);n.add(issue);arr.add(n);}
    static void describe(JsonObject o,ServerLevel l,BrewLabModule.Still s,BrewGraph.Topology t){
        var nodes=new JsonArray();var known=new LinkedHashSet<BlockPos>();var a=t.anchor();o.addProperty("anchor",a.asLong());o.add("nodes",nodes);
        var service=BrewFactoryInspection.service(l,t);
        var start=BrewFactoryInspection.startPoint(l,t);
        if(start!=null)o.addProperty("service",start.asLong());
        if(service!=null)node(nodes,known,l,service.pos(),"service","Люк: Shift+ПКМ железным слитком; после запуска через него подаётся сырьё.");
        for(var e:t.vats())node(nodes,known,l,e,"vat",BrewGraph.waterLevel(l.getBlockState(e))==0?"Нет воды":"");
        for(var e:t.heatBeds())node(nodes,known,l,e,"heat","");
        if(t.heatBeds().isEmpty())for(var e:t.vats())node(nodes,known,l,e.below(),"heat_missing","Поставь магму или горящий источник жара под котёл.");
        node(nodes,known,l,t.valvePos(),t.hasPhysicalValve()?"valve":"tap","");node(nodes,known,l,t.barrelPos(),"receiver","");node(nodes,known,l,t.powderPos(),"tray","");node(nodes,known,l,t.pressPos(),"press","");node(nodes,known,l,t.rackPos(),"rack","");
        for(var e:t.exhausts())node(nodes,known,l,e.pos(),"exhaust","");for(var e:t.pipes())node(nodes,known,l,e,"pipe","");for(var e:t.shell())node(nodes,known,l,e,"shell","");
        var outs=new ArrayList<BlockPos>();for(var pos:new BlockPos[]{t.barrelPos(),t.rackPos(),t.pressPos(),t.powderPos()})if(pos!=null)outs.add(pos);
        var roots=new ArrayList<BlockPos>(t.vats());roots.addAll(t.shell());var flow=StillFlow.trace(roots,t.pipes(),outs);var edges=new JsonArray();for(var edge:flow.edges()){if(edges.size()>=96)break;var q=new JsonArray();q.add(edge.a().asLong());q.add(edge.b().asLong());q.add(edge.carries());edges.add(q);}o.add("edges",edges);
        int wet=0;for(var v:t.vats())if(l.getBlockState(v).is(Blocks.WATER_CAULDRON))wet++;o.addProperty("vats",t.vatCount());o.addProperty("wet",wet);o.addProperty("pipes",t.pipeSpan());o.addProperty("cool",t.pipeCoolingBonus());o.addProperty("purity",t.pipePurityBonus());o.addProperty("fuelSave",t.fuelEfficiency());o.addProperty("exhaust",t.exhausts().size());o.addProperty("pressure",s==null?0:s.pressure);o.addProperty("heat",s==null?0:s.temperature);o.addProperty("fuel",s==null?0:s.fuelTicks);o.addProperty("open",s==null?t.hasPhysicalValve()&&t.valveOpenFromWorld():s.valveOpen);
        BrewContracts.Card exact=null;String suspension="";int assigned=0;
        if(s!=null)for(var g:l.getEntitiesOfClass(CopperGolem.class,new AABB(a).inflate(16))){var c=BrewContracts.read(g);if(c!=null&&c.anchor()==a.asLong()&&c.dimension().equals(BrewContracts.dimension(l))){assigned++;if(exact==null){exact=c;suspension=BrewContracts.check(c,l,s);o.addProperty("soot",BrewSoot.percent(g));}}}
        BlockPos supply=exact==null?null:BlockPos.of(exact.input()),output=exact==null?null:BlockPos.of(exact.output()),suggestion=null;
        for(int d=1;d<=3;d++)for(var dir:Direction.Plane.HORIZONTAL){var q=a.relative(dir,d);if(!l.hasChunkAt(q))continue;if(suggestion==null&&!known.contains(q)&&l.getBlockState(q).canBeReplaced()&&!l.getBlockState(q.below()).getCollisionShape(l,q.below()).isEmpty())suggestion=q;}
        int errors=0;for(int dy=-1;dy<=1;dy++)for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++){var q=a.offset(x,dy,z);if(!l.hasChunkAt(q))continue;var block=l.getBlockState(q);if(!(block.is(Blocks.CHEST)||block.getBlock() instanceof CopperChestBlock))continue;
           boolean in=q.equals(supply),out=q.equals(output);String reason=dy!=0?"Сундук должен быть на высоте котла":x!=0&&z!=0?"Сундук стоит по диагонали":Math.abs(x)+Math.abs(z)>3?"Сундук дальше трёх блоков":BrewContracts.chest(l,q)==null?"Нужен одинарный незапертый сундук без таблицы добычи":in&&BrewContracts.store(exact,l,q,false)==null||out&&BrewContracts.store(exact,l,q,true)==null?"Назначенный сундук заменён; назначь снова":"";
           String role=!reason.isEmpty()?"chest_bad":in&&out?"both":in?"supply":out?"dispatch":"available";if(role.equals("available"))reason="Не назначен. Голем не берёт и не кладёт сюда.";node(nodes,known,l,q,role,reason);if(role.equals("chest_bad"))errors++;}
        if(supply!=null)o.addProperty("supply",supply.asLong());if(output!=null)o.addProperty("output",output.asLong());o.addProperty("assignedWorkers",assigned);if(exact!=null&&!suspension.isEmpty())o.addProperty("stopped",suspension);
        if((supply==null||!suspension.isEmpty())&&suggestion!=null){o.addProperty("suggest",suggestion.asLong());node(nodes,known,l,suggestion,"suggest","Сюда можно вручную поставить сундук, затем назначить его железом");}
        // Look only at the loaded local envelope. A pipe immediately behind one missing connector is specifically diagnosable.
        for(var from:new ArrayList<>(known)){if(!t.vats().contains(from)&&!t.pipes().contains(from)&&!t.shell().contains(from))continue;
          for(var dir:Direction.values()){var gap=from.relative(dir);var after=gap.relative(dir);if(known.contains(gap)||known.contains(after)||!l.hasChunkAt(after)||!l.hasChunkAt(gap)||!l.getBlockState(gap).isAir())continue;
           var b=l.getBlockState(after);if(!BrewGraph.isThinPipe(b)&&!BrewGraph.isBarrel(b)&&!BrewGraph.isPressBlock(b)&&!BrewGraph.isPowderTray(b)&&!BrewGraph.isPhysicalValve(b))continue;
           boolean lever=BrewGraph.isPhysicalValve(b);
           node(nodes,known,l,after,"broken",lever?"Клапан не связан с котлом. Переставь рычаг на корпус или трубу.":"Модуль отделён одним пропущенным блоком");node(nodes,known,l,gap,"gap",lever?"Клапан должен прилегать к установке":"Нужен соединитель, например громоотвод");errors++;}}
        if(s!=null)for(var g:l.getEntitiesOfClass(CopperGolem.class,new AABB(a).inflate(16))){var ws=BrewLabModule.instance().golemManager().workerState(g.getUUID());if(ws!=null&&a.equals(ws.anchor)){o.addProperty("golem",g.blockPosition().asLong());o.addProperty("job",ws.task.name());if(ws.workPos!=null)o.addProperty("work",ws.workPos.asLong());break;}}
        String sizeIssue=s!=null?s.boundsProblem:BrewGraph.limitReason(l,t);
        String readiness=s==null||!s.commissioned?BrewFactoryInspection.activationHint(l,t):null;
        o.addProperty("why",sizeIssue!=null?sizeIssue:readiness!=null?readiness:wet==0?"Для работы налей воду в котёл":!suspension.isEmpty()?suspension:errors>0?"Есть неподключённые или резервные элементы":outs.isEmpty()?"Проверь требуемый выход для выбранного продукта":supply==null?"Ручная варка доступна. Голем необязателен. Для автоматики назначь голема, котёл, подачу и выход железным слитком.":"Связи исправны");}
    static boolean validChest(ServerLevel l,BlockPos q){return l.getBlockState(q).is(Blocks.CHEST)&&l.getBlockEntity(q) instanceof ChestBlockEntity b&&!b.isLocked()&&b.getLootTable()==null;}
}

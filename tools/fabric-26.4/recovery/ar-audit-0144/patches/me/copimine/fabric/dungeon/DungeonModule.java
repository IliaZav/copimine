package me.copimine.fabric.dungeon;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.permissions.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import me.copimine.dungeon.domain.Cuboid;
import me.copimine.fabric.dungeon.DungeonLayout.*;
import static net.minecraft.commands.Commands.*;

public final class DungeonModule implements DedicatedServerModInitializer {
    private static final Path FILE=FabricLoader.getInstance().getConfigDir().resolve("copimine/dungeon.layout");
    private record Selection(String dimension,BlockPos a,BlockPos b) {
        Cuboid bounds(){
            if(a==null||b==null)throw new IllegalArgumentException("Задайте обе точки");
            return new Cuboid(a.getX(),a.getY(),a.getZ(),b.getX(),b.getY(),b.getZ());
        }
    }
    private final Map<UUID,Selection> selections=new HashMap<>();
    private final Set<UUID> wands=new HashSet<>();
    private final Map<String,GateMotion> movement=new LinkedHashMap<>();
    private final Set<String> occupied=new HashSet<>();
    private DungeonLayout layout;
    private static DungeonModule current;
    public static boolean protectedBlock(ServerLevel level,net.minecraft.core.BlockPos pos){
        return current==null||current.layout==null||current.layout.protectedAt(key(level),pos.getX(),pos.getY(),pos.getZ());
    }
    private static String key(Level w){return w.dimension().identifier().toString();}
    private void save(DungeonLayout next) {
        try {next.save(FILE);layout=next;}
        catch(IOException e){throw new IllegalArgumentException("Не удалось сохранить схему данжа",e);}
    }
    private Selection current(ServerPlayer p) {
        var s=selections.get(p.getUUID());
        String dim=key(p.level());
        return s!=null&&dim.equals(s.dimension)?s:new Selection(dim,null,null);
    }
    private int shift(ServerPlayer p,int dx,int dy,int dz){
        var s=current(p);
        if(s.a==null||s.b==null)return fail(p,"Сначала задайте A и B");
        var next=new Selection(s.dimension,s.a.offset(dx,dy,dz),s.b.offset(dx,dy,dz));
        selections.put(p.getUUID(),next);show(p,next.a,next.b);
        p.sendSystemMessage(Component.literal("Выделение сдвинуто на "+dx+" "+dy+" "+dz));
        return 1;
    }
    private int expand(ServerPlayer p,String axis,int amount){
        if(amount<1||amount>256)return fail(p,"Шаг 1..256");
        var s=current(p);
        if(s.a==null||s.b==null)return fail(p,"Сначала задайте A и B");
        Cuboid expanded;
        try {expanded=SelectionExpansion.apply(s.bounds(),axis,amount);}
        catch(IllegalArgumentException ex){return fail(p,ex.getMessage());}
        var next=new Selection(s.dimension,
                new BlockPos(expanded.minX(),expanded.minY(),expanded.minZ()),
                new BlockPos(expanded.maxX(),expanded.maxY(),expanded.maxZ()));
        selections.put(p.getUUID(),next);show(p,next.a,next.b);
        p.sendSystemMessage(Component.literal("Выделение расширено: "+axis+" "+amount));
        return 1;
    }
    private int fail(ServerPlayer p,String text){p.sendSystemMessage(Component.literal(text));return 0;}
    private int point(ServerPlayer p,BlockPos pos,boolean first){
        var s=current(p);
        var next=new Selection(s.dimension,first?pos.immutable():s.a,first?s.b:pos.immutable());
        selections.put(p.getUUID(),next);
        String size=next.a!=null && next.b!=null ? " • "+next.bounds().describe():"";
        p.sendSystemMessage(Component.literal((first?"A ":"B ")+pos.toShortString()+size));
        show(p,next.a,next.b);
        return 1;
    }
    private void show(ServerPlayer p,BlockPos a,BlockPos b) {
        if(ServerPlayNetworking.canSend(p,SelectionFrame.ID))
            ServerPlayNetworking.send(p,new SelectionFrame(key(p.level()),a,b));
    }
    private InteractionResult click(net.minecraft.world.entity.player.Player player,InteractionHand hand,BlockPos pos,boolean first){
        if(player instanceof ServerPlayer p && wands.contains(p.getUUID()) && hand==InteractionHand.MAIN_HAND
                && p.permissions().hasPermission(Permissions.COMMANDS_ADMIN)
                && p.getMainHandItem().getItem()==Items.BLAZE_ROD){
            point(p,pos,first);
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }
    private void edit(ServerPlayer player,Kind kind,String id,String op) {
        var world=player.level();
        var area=layout.find(kind,id);
        if(op.equals("set")){
            if(area!=null)throw new IllegalArgumentException("Это имя занято");
            var b=current(player).bounds();
            area=new Area(id,key(world),kind,b,kind!=Kind.GATE);
            if(!world.isInWorldBounds(new BlockPos(b.minX(),b.minY(),b.minZ()))||
                    !world.isInWorldBounds(new BlockPos(b.maxX(),b.maxY(),b.maxZ())))
                throw new IllegalArgumentException("Выделение за пределами мира");
            if(kind==Kind.GATE && !new GateMotion(area).empty(world))
                throw new IllegalArgumentException("Выделите пустой проём в загруженных чанках");
            save(layout.put(area));
        } else {
            if(area==null || !area.dimension().equals(key(world)))throw new IllegalArgumentException("Область не найдена в этом мире");
            switch(op) {
                case "show" -> {
                    var b=area.box();
                    point(player,new BlockPos(b.minX(),b.minY(),b.minZ()),true);
                    point(player,new BlockPos(b.maxX(),b.maxY(),b.maxZ()),false);
                }
                case "remove" -> {
                    if(kind==Kind.GATE && (movement.containsKey(id)||!new GateMotion(area).empty(world)))
                        throw new IllegalArgumentException("Сначала полностью откройте ворота и очистите проём");
                    save(layout.remove(area));
                    if(kind==Kind.ENTRY)occupied.remove(id);
                }
                case "open","close" -> gate(world,area,op.equals("close"));
                case "enable","disable" -> {
                    boolean enabled=op.equals("enable");
                    save(layout.put(area.toggle(enabled)));
                    if(kind==Kind.ENTRY && !enabled)occupied.remove(id);
                }
                default -> throw new IllegalArgumentException("Неизвестная операция");
            }
        }
        player.sendSystemMessage(Component.literal(kind+" "+id+" • "+op));
    }
    private void gate(ServerLevel world,Area gate,boolean close) {
        var next=gate.toggle(close);
        var plan=new GateMotion(next);
        if(!plan.safe(world))throw new IllegalArgumentException("Проём занят или не загружен");
        if(next.enabled()!=gate.enabled())save(layout.put(next));
        movement.put(gate.name(),plan);
    }
    private LiteralArgumentBuilder<CommandSourceStack> areaCommands(Kind kind) {
        var node=literal(kind.name().toLowerCase(Locale.ROOT));
        var ops=new ArrayList<>(List.of("set","show","remove"));
        ops.addAll(kind==Kind.GATE?List.of("open","close"):List.of("enable","disable"));
        for(String op:ops)node.then(literal(op).then(argument("id",StringArgument.word()).executes(c->{
            try {edit(c.getSource().getPlayerOrException(),kind,StringArgument.getString(c,"id"),op);return 1;}
            catch(IllegalArgumentException ex){c.getSource().sendFailure(Component.literal(ex.getMessage()));return 0;}
        })));
        return node;
    }
    private void tick(MinecraftServer server) {
        if(server.getTickCount()%3!=0)return;
        for(var world:server.getAllLevels()){
            String dim=key(world);
            for(var a:layout.all()){
                if(a.kind()!=Kind.ENTRY || !a.enabled() || !a.dimension().equals(dim))continue;
                var door=layout.find(Kind.GATE,a.name());
                if(door==null||!door.dimension().equals(dim))continue;
                boolean inside=world.players().stream().anyMatch(p->{
                    var pos=p.blockPosition();
                    return p.isAlive()&&!p.isSpectator()&&a.box().contains(pos.getX(),pos.getY(),pos.getZ());
                });
                if(inside) {
                    if(!occupied.contains(a.name()) && !door.enabled()){
                        // Do not consume a new entry while an opening/reconciliation job is pending.
                        // On the next tick without that job, close once if the entrant is still here.
                        if(movement.containsKey(a.name()))continue;
                        try {gate(world,door,true);}
                        catch(IllegalArgumentException e){continue;}
                    }
                    occupied.add(a.name());
                } else occupied.remove(a.name());
            }
            int budget=4;
            var deferred=new LinkedHashMap<String,GateMotion>();
            for(var it=movement.entrySet().iterator();it.hasNext() && budget>0;) {
                var job=it.next();
                Area door=layout.find(Kind.GATE,job.getKey());
                if(door==null){it.remove();continue;}
                if(!door.dimension().equals(dim)||!job.getValue().loaded(world))continue;
                if(!job.getValue().step(world))deferred.put(job.getKey(),job.getValue());
                it.remove();
                budget--;
            }
            movement.putAll(deferred);
        }
    }
    public void onInitializeServer(){
        current=this;
        try {layout=DungeonLayout.load(FILE);}
        catch(IOException e){throw new UncheckedIOException(e);}
        for(var a:layout.all())if(a.kind()==Kind.GATE)movement.put(a.name(),new GateMotion(a));
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            var id=handler.player.getUUID();wands.remove(id);selections.remove(id);
        });
        PlayerBlockBreakEvents.BEFORE.register((world,p,pos,state,block)-> state.getBlock()!=RuneGate.PANEL &&
                !layout.protectedAt(key(world),pos.getX(),pos.getY(),pos.getZ()));
        AttackBlockCallback.EVENT.register((p,w,h,pos,d)->click(p,h,pos,true));
        UseBlockCallback.EVENT.register((p,w,h,hit)->{
            if(w instanceof ServerLevel level && p instanceof ServerPlayer sp
                    && me.copimine.fabric.auth.AuthModule.isAuthenticated(sp)
                    && sp.getItemInHand(h).getItem() instanceof BlockItem
                    && !sp.permissions().hasPermission(Permissions.COMMANDS_ADMIN)){
                var clicked=hit.getBlockPos();
                var target=new net.minecraft.world.item.context.BlockPlaceContext(
                        new net.minecraft.world.item.context.UseOnContext(sp,h,hit)).getClickedPos();
                // Cancel the whole use action before vanilla falls back from the
                // block's interaction to the held item's placement action.
                if(protectedBlock(level,clicked)||protectedBlock(level,target)){
                    sp.sendSystemMessage(Component.literal("Эта территория защищена данжем."));
                    return InteractionResult.FAIL;
                }
            }
            return click(p,h,hit.getBlockPos(),false);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmdungeon").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)));
            root.then(literal("editor").executes(c->{
                var p=c.getSource().getPlayerOrException();
                if(!ServerPlayNetworking.canSend(p,EditorFrame.ID)){
                    c.getSource().sendFailure(Component.literal("Нужен новый мод CopiMine"));
                    return 0;
                }
                var s=current(p);
                var names=layout.all().stream().filter(a->a.dimension().equals(s.dimension))
                        .map(a->a.key()+(a.enabled()?":1":":0")).sorted().toList();
                var boxes=layout.all().stream().filter(a->a.dimension().equals(s.dimension)).map(a->{
                    var b=a.box();
                    int color=switch(a.kind()){case GATE->0xFFC77DFF;case ENTRY->0xFF63E6A0;case REGION->0xFF67C7FF;
                        case ROOM->0xFF9AD7FF;case CORRIDOR->0xFF7FFFD4;case SPAWN->0xFFFFC857;
                        case TRIGGER->0xFFFF6B6B;case SECRET->0xFFFF8FE0;case WAVE->0xFFFF9A55;
                        case MUSIC->0xFF9B7CFF;case CHECKPOINT->0xFFFFFF9A;case CAMERA->0xFFE7C6FF;
                        case ENTRANCE->0xFF63E6A0;case EXIT->0xFFFFB066;};
                    return new EditorFrame.Box(a.dimension(),b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ(),color);
                }).toList();
                ServerPlayNetworking.send(p,new EditorFrame(new SelectionFrame(s.dimension,s.a,s.b),
                        wands.contains(p.getUUID()),names,boxes));
                return 1;
            }));
            for(Kind kind:Kind.values())root.then(areaCommands(kind));
            root.then(literal("list").executes(c->{
                for(var a:layout.all())c.getSource().sendSuccess(()->Component.literal(a.key()+" "+a.dimension()+" "+a.box().describe()+" "+a.enabled()),false);
                return layout.all().size();
            }));
            root.then(literal("wand").executes(c->{
                var p=c.getSource().getPlayerOrException();
                boolean enable=wands.add(p.getUUID());
                if(!enable){wands.remove(p.getUUID());show(p,null,null);}
                p.sendSystemMessage(Component.literal(enable?"Стержень ифрита • ЛКМ A, ПКМ B":"Жезл выключен"));
                return 1;
            }));
            for(boolean first:new boolean[]{true,false})root.then(literal(first?"pos1":"pos2").executes(c->{
                var p=c.getSource().getPlayerOrException();return point(p,p.blockPosition(),first);
            }));
            root.then(literal("shift").then(argument("x",net.minecraft.commands.arguments.IntegerArgument.integer(-256,256))
                .then(argument("y",net.minecraft.commands.arguments.IntegerArgument.integer(-256,256))
                .then(argument("z",net.minecraft.commands.arguments.IntegerArgument.integer(-256,256))
                    .executes(c->shift(c.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"x"),
                        net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"y"),
                        net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"z")))))));
            root.then(literal("expand").then(argument("axis",StringArgument.word())
                .then(argument("amount",net.minecraft.commands.arguments.IntegerArgument.integer(1,256))
                    .executes(c->expand(c.getSource().getPlayerOrException(),
                        StringArgument.getString(c,"axis"),
                        net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"amount"))))));
            var registered=dispatcher.register(root);
            dispatcher.register(literal("dun").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).redirect(registered));
        });
    }
}

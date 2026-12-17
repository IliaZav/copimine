package me.copimine.fabric.narcotics;

import java.util.*;
import me.copimine.fabric.Panel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.sounds.SoundEvents;
import static net.minecraft.commands.Commands.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

final class Laboratory {
    private record Batch(ServerLevel level,BlockPos pos,String id,UUID key,long until,AlchemySession puzzle){}
    private final Map<UUID,Batch> batches=new HashMap<>();
    void register(){
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->batches.remove(handler.player.getUUID()));
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(literal("cmlab").executes(c->{
            var p=c.getSource().getPlayerOrException();
            var b=batches.get(p.getUUID());
            if(b!=null && valid(p,b))display(p,b);
            else Panel.show(p,"recipes",NarcoticsModule.ITEMS.keySet().toArray(String[]::new));
            return 1;
        }).then(literal("start").then(argument("id",net.minecraft.commands.arguments.StringArgument.word()).executes(c->start(c.getSource().getPlayerOrException(),net.minecraft.commands.arguments.StringArgument.getString(c,"id")))))
          .then(literal("step").then(argument("key",net.minecraft.commands.arguments.StringArgument.word()).then(argument("keypad",net.minecraft.commands.arguments.IntegerArgument.integer(0,3))
          .executes(c->step(c.getSource().getPlayerOrException(),net.minecraft.commands.arguments.StringArgument.getString(c,"key"),net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"keypad"))))))));
    }
    private boolean valid(ServerPlayer p,Batch b){
        return p.isAlive() && !p.isSpectator() && p.level()==b.level && b.level.getGameTime()<=b.until
            && p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(b.pos))<=25
            && (b.level.getBlockState(b.pos).is(Blocks.BREWING_STAND)
                || b.level.getBlockState(b.pos).is(me.copimine.fabric.platform.PlatformBlocks.ALCHEMY));
    }
    void openRecipes(ServerPlayer p){
        Panel.show(p,"recipes",NarcoticsModule.ITEMS.keySet().toArray(String[]::new));
    }
    private int start(ServerPlayer p,String id){
        if(!NarcoticsModule.ITEMS.containsKey(id) || p.isSpectator() || !p.isAlive())return 0;
        var old=batches.get(p.getUUID());
        if(old!=null && valid(p,old)){display(p,old);return 0;}
        var hand=p.getMainHandItem();
        if(!(p.pick(5,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
            || !(p.level().getBlockState(hit.getBlockPos()).is(Blocks.BREWING_STAND)
                || p.level().getBlockState(hit.getBlockPos()).is(me.copimine.fabric.platform.PlatformBlocks.ALCHEMY))
            || !hand.is(Items.AMETHYST_SHARD)){
            p.sendSystemMessage(Component.literal("Наведитесь на варочную стойку или алхимический стол с осколком аметиста в руке"));return 0;
        }
        if(!p.getAbilities().instabuild)hand.shrink(1);
        var b=new Batch(p.level(),hit.getBlockPos(),id,UUID.randomUUID(),p.level().getGameTime()+900,
                AlchemySession.begin(p.getRandom().nextInt(997)));
        batches.put(p.getUUID(),b);display(p,b);return 1;
    }
    private void display(ServerPlayer p,Batch b){
        var r=b.puzzle;
        Panel.show(p,"lab",b.id,
            "Энергия "+r.energy()+"%    Стабильность "+r.stability()+"%    Качество "+r.quality()+"%",
            "Печать "+(r.stage()+1)+" / "+AlchemySession.STAGES+"    •    запас "+r.focus(),
            "Совместите метки 0..6: сейчас "+r.dial()+"   →   цель "+r.target(),
            "Руна +1     Пульс +3     Сброс давления     Стабилизация",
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
            int count=quality>=80?3:quality>=55?2:1;
            var out=new ItemStack(NarcoticsModule.ITEMS.get(b.id),count);
            out.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.literal(b.id));
            if(!p.getInventory().add(out) && !out.isEmpty()){
                var drop=new net.minecraft.world.entity.item.ItemEntity(p.level(),p.getX(),p.getY(),p.getZ(),out);
                drop.setTarget(p.getUUID());p.level().addFreshEntity(drop);
            }
            Panel.show(p,"lab",b.id,"Печати собраны • качество "+quality+"%","Получено "+count+" предмет(а)","");
        }else if(r.failed())Panel.show(p,"lab",b.id,"Резонанс потерян","Основа стабилизировалась впустую","");
        else{
            var next=new Batch(b.level,b.pos,b.id,UUID.randomUUID(),b.until,r);
            batches.put(p.getUUID(),next);display(p,next);
        }
        return 1;
    }
}

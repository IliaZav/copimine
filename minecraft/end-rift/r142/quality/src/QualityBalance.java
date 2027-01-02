package me.copimine.fabric.narcotics;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import me.copimine.fabric.narcotics.NarcoticsModule.Narcotic;
import me.copimine.fabric.narcotics.NarcoticsModule.Trip;

/** Authoritative bounded quality for the game's existing fictional potion types. */
public final class QualityBalance {
    private QualityBalance(){}
    public static float life(int grade){
        int q=Math.clamp(grade,0,100);
        return q<=50?.65f+.007f*q:1f+.011f*(q-50);
    }
    static int regenCap(int grade){
        int q=Math.clamp(grade,0,100);
        return q<=50?160+Math.round(1.6f*q):240+Math.round(2.4f*(q-50));
    }
    static int roulettePhases(int grade){
        return grade<15?4:grade<25?5:6;
    }
    static int badPhaseCount(int grade,net.minecraft.util.RandomSource random){return roulettePhases(grade)+random.nextInt(2);}
    static final java.util.Map<Trip,BadSchedule> BAD=new java.util.IdentityHashMap<>();
    static final class BadSchedule {int next,last=-1;BadSchedule(int at){next=at;}}
    static void forgetBad(Trip trip){BAD.remove(trip);}
    static int remaining(net.minecraft.server.level.ServerPlayer player,Trip trip){return trip==null?0:Math.max(1,trip.length()-(player.level().getServer().getTickCount()-trip.start()));}
    // Independent randomized unpleasant events, not linked to the client shader's selection or visual phase.
    static MobEffectInstance[] tickBad(net.minecraft.server.level.ServerPlayer player,Trip trip,int age){
        if(trip==null||trip.type()!=Narcotic.ZHUZEVO||age<0||age>=trip.length())return new MobEffectInstance[0];
        var random=player.getRandom();var schedule=BAD.computeIfAbsent(trip,t->new BadSchedule(age+10+random.nextInt(31)));
        if(age<schedule.next)return new MobEffectInstance[0];
        int idx=random.nextInt(7);if(idx==schedule.last)idx=(idx+1+random.nextInt(6))%7;
        schedule.last=idx;schedule.next=age+30+random.nextInt(61);
        var effects=badPhase(trip,idx);
        for(int i=0;i<effects.length;i++){
            var e=effects[i];effects[i]=new MobEffectInstance(e.getEffect(),Math.max(1,Math.min(e.getDuration(),trip.length()-age)),e.getAmplifier(),e.isAmbient(),e.isVisible(),e.showIcon());
        }return effects;
    }
    static MobEffectInstance bad(net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect,int ticks){return new MobEffectInstance(effect,ticks,0,false,true,true);}
    static MobEffectInstance[] badPhase(Trip trip,int idx){
        if(trip==null||trip.type()!=Narcotic.ZHUZEVO)return new MobEffectInstance[0];
        return switch(Math.floorMod(idx,7)){
            case 0 -> new MobEffectInstance[]{bad(MobEffects.NAUSEA,95),bad(MobEffects.WEAKNESS,85)};
            case 1 -> new MobEffectInstance[]{bad(MobEffects.MINING_FATIGUE,95),bad(MobEffects.HUNGER,75)};
            case 2 -> new MobEffectInstance[]{bad(MobEffects.DARKNESS,80),bad(MobEffects.UNLUCK,95)};
            case 3 -> new MobEffectInstance[]{bad(MobEffects.POISON,55),bad(MobEffects.WEAKNESS,95)};
            case 4 -> new MobEffectInstance[]{bad(MobEffects.HUNGER,95),bad(MobEffects.NAUSEA,75)};
            case 5 -> new MobEffectInstance[]{bad(MobEffects.UNLUCK,95),bad(MobEffects.MINING_FATIGUE,85)};
            default -> new MobEffectInstance[]{bad(MobEffects.DARKNESS,90),bad(MobEffects.POISON,40),bad(MobEffects.NAUSEA,80)};
        };
    }
    static int duration(Narcotic type,int q){
        return type==Narcotic.ZHUZEVO?100*roulettePhases(q):Math.max(100,Math.round(NarcoticsModule.durationFor(type)*life(Math.max(1,q))));
    }
    // Called before grantRaw's existing low-purity decrement and ownership checks. No generic amp multiplication.
    static MobEffectInstance enhance(Trip trip,MobEffectInstance base){
        if(trip==null||trip.type()==Narcotic.ZHUZEVO)return base;
        var type=trip.type();int q=trip.grade();var effect=base.getEffect();int amp=base.getAmplifier(),ticks=base.getDuration();
        if((type==Narcotic.SBP||type==Narcotic.BORSHEVIK)&&effect.equals(MobEffects.REGENERATION))
            ticks=Math.max(1,Math.min(trip.length(),regenCap(q)));
        if(q>=90){
            switch(type){
                case FETA,DRUN -> {if(effect.equals(MobEffects.ABSORPTION))amp=Math.max(amp,1);}
                case KOLA,SBP,SOULFIRE -> {if(effect.equals(MobEffects.HASTE))amp=Math.max(amp,2);}
                case GIRION,ASHVEIL,VOIDTEAR -> {if(effect.equals(MobEffects.RESISTANCE))amp=Math.max(amp,1);}
                case SOS -> {if(effect.equals(MobEffects.STRENGTH))amp=Math.max(amp,2);}
                case CHUPS -> {if(effect.equals(MobEffects.LUCK))amp=Math.max(amp,2);}
                default -> {}
            }
        }
        if(amp==base.getAmplifier()&&ticks==base.getDuration())return base;
        return new MobEffectInstance(effect,ticks,amp,base.isAmbient(),base.isVisible(),base.showIcon());
    }
    static String mastery(Narcotic type){
        return switch(type){
            case FETA,DRUN -> "Поглощение II";
            case KOLA,SOULFIRE -> "Спешка III";
            case GIRION,ASHVEIL,VOIDTEAR -> "Сопротивление II";
            case SBP -> "Спешка III и более долгая регенерация";
            case SOS -> "Сила III";
            case CHUPS -> "Удача III";
            case BORSHEVIK -> "Регенерация II до 18 секунд";
            case ZHUZEVO -> "Только отрицательные состояния";
        };
    }
    static int skillLevel(int nominal,int q){return q<30&&nominal>1?nominal-1:nominal;}
    static String benefit(Narcotic type,int q){
        boolean h=q>=75,m=q>=90;
        return switch(type){
            case FETA -> "Скорость "+skillLevel(3,q)+", Прыгучесть "+skillLevel(2,q)+", Спешка "+skillLevel(h?3:2,q)+", Поглощение "+(m?2:1)+", шаг +0.5";
            case KOLA -> "Скорость "+skillLevel(2,q)+", Спешка "+(m?3:h?2:1)+", плавание и быстрая копка под водой";
            case GIRION -> "Прыгучесть "+skillLevel(4,q)+", Сопротивление "+(m?2:1)+", дальность стройки +"+(h?"2.5":"2")+", плавное падение";
            case SBP -> "Спешка "+(m?3:h?2:1)+", Удача "+(h?2:1)+", Регенерация до "+String.format(java.util.Locale.ROOT,"%.1f",regenCap(q)/20f)+" с"+(q>=80?", Герой деревни":"");
            case SOS -> "Сила "+(m?3:h?2:1)+", Сопротивление "+(q>=85?2:1)+", Поглощение "+(h?2:1)+", стойкость к отбрасыванию";
            case DRUN -> "Скорость "+skillLevel(2,q)+", Поглощение "+(m?2:1)+", скорость атаки +25%, зеркальная невидимость";
            case CHUPS -> "Скорость "+skillLevel(2,q)+", Удача "+(m?3:h?2:1)+", Ночное зрение, радар";
            case BORSHEVIK -> "Снятие яда/иссушения/голода, Регенерация "+(h?2:1)+" до "+String.format(java.util.Locale.ROOT,"%.1f",regenCap(q)/20f)+" с, притяжение опыта";
            case ASHVEIL -> "Огнестойкость, Сила "+(h?2:1)+", Сопротивление "+(m?2:1)+", Ночное зрение";
            case SOULFIRE -> "Подводное дыхание, Спешка "+(m?3:h?2:1)+", плавное падение и астральный пинг";
            case VOIDTEAR -> "Скорость "+skillLevel(2,q)+", Сопротивление "+(m?2:1)+", плавное падение и фазовый рывок";
            case ZHUZEVO -> "Только случайные отрицательные состояния";
        };
    }
    static void tooltip(String id,Narcotic type,ItemStack stack,Consumer<Component> out){
        var data=stack.get(DataComponents.CUSTOM_DATA);
        if(data!=null&&data.copyTag().getBooleanOr("cm_brew_intermediate",false)){
            out.accept(Component.literal("Промежуточный продукт · нельзя употреблять").withStyle(ChatFormatting.GRAY));return;
        }
        int q=ElixirQuality.read(stack,id);int ticks=duration(type,q);
        String time=String.format(java.util.Locale.ROOT,"%.1f",ticks/20f);
        out.accept(Component.literal("Чистота "+q+"% · длительность "+(type==Narcotic.ZHUZEVO?roulettePhases(q)*5+"–"+(roulettePhases(q)+1)*5:time)+" с").withStyle(ChatFormatting.AQUA));
        out.accept(Component.literal((type==Narcotic.ZHUZEVO?"Действие: ":"Польза: ")+benefit(type,q)).withStyle(ChatFormatting.GREEN));
        out.accept(Component.literal("Визуал: "+NarcoticsModule.tripSummary(type)).withStyle(ChatFormatting.LIGHT_PURPLE));
        String tier=q>=90?"Мастерская":q>=75?"Высокая":q<30?"Низкая":"Обычная";
        if(type==Narcotic.ZHUZEVO)out.accept(Component.literal("Полезных эффектов нет.").withStyle(ChatFormatting.GOLD));
        else out.accept(Component.literal(tier+" чистота · "+(q>=90?mastery(type):"при ≥90%: "+mastery(type))).withStyle(ChatFormatting.GRAY));
        out.accept(Component.literal("Повторное употребление может сократить действие.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
